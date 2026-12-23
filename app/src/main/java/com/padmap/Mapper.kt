package com.padmap

import android.os.Handler
import android.os.SystemClock
import kotlin.math.hypot
import kotlin.math.min

/**
 * Logic map phím. Mọi hàm chạy trên cùng một HandlerThread nên không cần khóa.
 *
 * Pointer id: 0 = joystick, 1 = giữ Dash, 2 = flick skill, 3..9 = nút hành động,
 * 11 = ngón kéo của con trỏ (phạt góc / chuột ảo), 12 = tay ảo, 13 = pen, 14 = xoay camera.
 *
 * Chế độ (chọn bằng D-pad): normal = đá bình thường, corner = phạt góc, penalty = đá pen (chưa làm).
 */
private val DPAD = setOf("dup", "ddown", "dleft", "dright")

class Mapper(
    private val cfg: Config,
    private val inj: TouchInjector,
    private val h: Handler,
    absInfo: Map<Int, IntArray>,
    /** Báo vị trí con trỏ cho app vẽ lên màn hình: (hiện?, x, y). */
    private val onCursor: (Boolean, Float, Float) -> Unit = { _, _, _ -> },
    /** Ghi log hành động chạm để kiểm tra lỗi. */
    private val log: (String) -> Unit = {},
    /** Báo layout đang dùng cho app (nhãn nút trên game, tên layout khi đổi). */
    private val onLayout: (String, String) -> Unit = { _, _ -> },
    /** App đang hiện trên cùng (gọi ngoài luồng này vì hơi chậm), "" nếu không biết. */
    private val foreground: () -> String = { "" },
) {
    private val ranges = absInfo
    /** Cò có trục độ nhấn hoạt động (thì bỏ qua tín hiệu nút của cò đó). */
    private val triggerAxes: Set<String> = cfg.axisCodes.filter { (code, name) ->
        (name == "lt" || name == "rt") && absInfo.containsKey(code)
    }.values.toSet()
    private val pressed = HashSet<String>()
    private val axis = HashMap<String, Float>()
    private var sticksDirty = false

    // ---------- Đầu vào ----------

    fun onEvent(type: Int, code: Int, value: Int) {
        when (type) {
            Evdev.EV_KEY -> cfg.buttonCodes[code]?.let { name ->
                // LT/RT gửi cả tín hiệu nút lẫn độ nhấn. Có trục độ nhấn thì bỏ qua tín hiệu nút,
                // nếu không nhả cò sẽ bị tính thành bấm 2 lần.
                if (name in triggerAxes) return
                if (value != 2) setButton(name, value != 0)
            }
            Evdev.EV_ABS -> cfg.axisCodes[code]?.let { name ->
                val flip = code in cfg.flippedAxes
                if (name == "hatx" || name == "haty") { // D-pad dạng trục: -1 / 0 / 1
                    val (neg, pos) = if (name == "hatx") "dleft" to "dright" else "dup" to "ddown"
                    val v = if (flip) -value else value
                    setButton(neg, v < 0); setButton(pos, v > 0)
                    return
                }
                val r = ranges[code] ?: return
                val span = (r[1] - r[0]).toFloat().takeIf { it > 0 } ?: return
                val t = ((value - r[0]) / span).let { if (flip) 1f - it else it } // 0..1
                if (name == "lt" || name == "rt") {
                    // Bấm khi vượt ngưỡng, chỉ tính nhả khi xuống dưới 60% ngưỡng (chống rung)
                    val on = if (name in pressed) t > cfg.triggerThreshold * 0.6f else t > cfg.triggerThreshold
                    setButton(name, on)
                } else {
                    // Macro đang gạt hộ cần này: nhớ vị trí thật, macro xong thì trả lại
                    if (name in emuStick) realStick[name] = t * 2f - 1f
                    else { axis[name] = t * 2f - 1f; sticksDirty = true }
                }
            }
            Evdev.EV_SYN -> if (sticksDirty) { sticksDirty = false; sticksMoved() }
        }
    }

    private fun sticksMoved() {
        updateJoystick()
        when {
            mouseOn -> scheduleCursorTick()
            aimAct != null -> updateAim()
            curLook() != null -> scheduleLook()
            mode == "penalty" -> updatePen()
            mode != "corner" -> updateFlick()
            cornerCursor -> scheduleCursorTick()
            else -> updateHand()
        }
    }

    private fun setButton(name: String, down: Boolean) {
        if (down == (name in pressed)) return
        if (down) pressed.add(name) else pressed.remove(name)

        // ----- D-pad chọn chế độ -----
        cfg.modes[name]?.let { if (down) setMode(it); return }

        // ----- D-pad thay cần trái -----
        if (cfg.dpadJoy && name in DPAD) { updateJoystick(); return }

        // ----- Chuột ảo: nút bật/tắt, cần phải di chuột, A / RT bấm, B tắt -----
        if (cfg.mouseToggle.isNotEmpty()) {
            if (name == cfg.mouseToggle) { if (down) setMouse(!mouseOn); return }
            if (mouseOn) {
                if (name == "a" || name == "rt") {
                    if (down) {
                        if (!cursorTouch) { inj.down(11, cx, cy); cursorTouch = true; log("► CHUỘT bấm (${cx.toInt()}, ${cy.toInt()})") }
                    } else if (cursorTouch && "a" !in pressed && "rt" !in pressed) { inj.up(11); cursorTouch = false }
                    return
                }
                if (name == "b") { if (down) setMouse(false); return }
            }
        }

        // ----- Phạt góc: LT bật/tắt con trỏ, RT chạm tại con trỏ -----
        if (mode == "corner") {
            if (name == cfg.cornerCursorToggle) {
                if (down) setCornerCursor(!cornerCursor)
                return
            }
            if (cornerCursor && name == cfg.cornerTouch) {
                if (down) {
                    inj.down(11, cx, cy); cursorTouch = true
                    log("► CON TRỎ chạm (${cx.toInt()}, ${cy.toInt()})")
                } else if (cursorTouch) {
                    inj.up(11); cursorTouch = false
                }
                return
            }
        }

        if (name == cfg.dashButton) {
            if (down) dashDown() else dashUp()
        }
        if (name in cfg.modifiers) {
            if (down) {
                modUsed.remove(name)
                // Tổ hợp hai nút phụ (vd LT + RB): nút bấm sau là nút chính
                if (name !in cfg.faceButtons) {
                    cfg.bindings.firstOrNull { it.button == name && it.mod != null && it.mod != name && it.mod in pressed && inMode(it) }
                        ?.let { b -> modUsed.add(b.mod!!); modUsed.add(name); acts[name]?.let { finishAct(it) }; startAct(name, b) }
                }
                onModifierPressed()
            } else {
                acts[name]?.let { finishAct(it) }
                held.remove(name)?.release?.invoke()
                if (name in cfg.soloOnRelease) onModifierReleased(name) else modUsed.remove(name)
            }
        }
        if (name in cfg.faceButtons) {
            if (down) onFacePressed(name) else onFaceReleased(name)
        }
    }

    // ---------- Nút hành động: chạm/vuốt theo thời gian giữ ----------

    private inner class Act(val button: String, var binding: Binding, val pid: Int, val c: FloatArray = binding.action.at) {
        val start = SystemClock.uptimeMillis()
        val v get() = binding.action.vec
        /** Bấm đúng chỗ nút tăng tốc đang giữ: xong thì đặt tay giữ lại. */
        var dashLent = false
    }

    private val acts = HashMap<String, Act>()
    private val busyPids = HashSet<Int>()
    private var ticking = false

    private val modUsed = HashSet<String>()

    private fun inMode(b: Binding) = b.action.mode == "all" || b.action.mode == mode

    private fun resolve(button: String): Binding? {
        val withMod = cfg.bindings.firstOrNull { it.button == button && it.mod != null && it.mod in pressed && inMode(it) }
        if (withMod != null) { modUsed.add(withMod.mod!!); return withMod }
        return cfg.bindings.firstOrNull { it.button == button && it.mod == null && inMode(it) }
    }

    /** Nhả nút giữ kèm (LB, LT…) mà chưa dùng cho tổ hợp nào -> chạy thao tác gán cho nút đó bấm riêng. */
    private fun onModifierReleased(name: String) {
        if (name in modUsed) { modUsed.remove(name); return }
        val b = cfg.bindings.firstOrNull { it.button == name && it.mod == null && inMode(it) } ?: return
        if (b.action.kind == "path") { playPath(b.action); return }
        when (b.action.press) {
            "", "turbo" -> quickAct(b.action)
            "seq" -> quickAct(b.action, nextSpot(b.action))
            // Nút phụ bấm riêng thì chỉ chạy lúc nhả: bấm rồi nhả luôn
            else -> { startAct(name, b); held.remove(name)?.release?.invoke() }
        }
    }

    /** Chạm nhanh (hoặc vuốt nhanh nếu có hướng) rồi nhấc tay. */
    private fun quickAct(a: ActionDef, at: FloatArray = a.at, tapMs: Long = 60, then: Boolean = true) {
        val pid = allocPid() ?: return
        inj.down(pid, at[0], at[1])
        val moving = a.vec[0] != 0f || a.vec[1] != 0f
        if (moving) for (i in 1..4) {
            h.postDelayed({ inj.move(pid, at[0] + a.vec[0] * i / 4, at[1] + a.vec[1] * i / 4) }, 10L * i)
        }
        h.postDelayed({ inj.up(pid); busyPids.remove(pid) }, if (moving) 48 else tapMs)
        if (then) a.switchTo.takeIf { it.isNotEmpty() }?.let { m -> h.postDelayed({ setMode(m) }, 80) }
    }

    private fun allocPid(): Int? = (3..9).firstOrNull { it !in busyPids }?.also { busyPids.add(it) }

    private fun startAct(button: String, b: Binding) {
        if (b.action.kind == "path") { playPath(b.action); held[button] = Held(b, now(), {}, {}); return }
        when (b.action.press) {
            "turbo" -> { startTurbo(button, b); return }
            "toggle" -> { startToggle(button, b); return }
            "multi" -> { startMulti(button, b); return }
            "macro" -> { startMacro(button, b); return }
        }
        val pid = allocPid() ?: return
        val a = Act(button, b, pid, if (b.action.press == "seq") nextSpot(b.action) else b.action.at)
        acts[button] = a
        if (b.action.kind == "aim") {
            // Ngắm chiêu: nhấc ngón xoay camera (nếu có), cần phải điều khiển ngón này tới khi nhả nút
            aimAct?.let { finishAct(it) }
            lookUp()
            aimAct = a
        }
        // Đang giữ tăng tốc mà bấm thao tác khác ngay trên nút đó (vd Kỹ thuật nhanh của FC Mobile): nhấc tay giữ ra để game nhận cú chạm mới
        if (dashHeld && !flicking && a.c.contentEquals(cfg.point("dash"))) { inj.up(1); a.dashLent = true }
        inj.down(pid, a.c[0], a.c[1])
        if (b.action.kind == "aim") h.postDelayed({ if (aimAct === a) updateAim() }, 16)
        scheduleTick()
    }

    /** Vuốt đúng đường người dùng đã vẽ, đúng nhịp nhanh chậm. */
    private fun playPath(a: ActionDef) {
        if (a.path.size < 2) return
        val pid = allocPid() ?: return
        fun x(p: FloatArray) = (a.at[0] + p[0]).coerceIn(1f, cfg.screenW - 2)
        fun y(p: FloatArray) = (a.at[1] + p[1]).coerceIn(1f, cfg.screenH - 2)
        inj.down(pid, x(a.path[0]), y(a.path[0]))
        var last = a.path[0]
        for (p in a.path.drop(1)) {
            // Chèn điểm giữa cho cú vuốt liền mạch, không nhảy cóc
            val n = ((p[2] - last[2]) / 8f).toInt().coerceIn(1, 40); val from = last
            for (i in 1..n) { val f = i.toFloat() / n; h.postDelayed({ inj.move(pid, x(from) + (x(p) - x(from)) * f, y(from) + (y(p) - y(from)) * f) }, (from[2] + (p[2] - from[2]) * f).toLong()) }
            last = p
        }
        h.postDelayed({ inj.up(pid); busyPids.remove(pid); after(a) }, last[2].toLong() + 8)
    }

    // ---------- Kiểu bấm: liên tục, bấm để giữ, nhiều lần, lần lượt ----------

    /** Nút đang giữ một kiểu bấm đặc biệt: [release] khi nhả nút, [undo] khi hóa ra người chơi định bấm tổ hợp. */
    private class Held(val b: Binding, val start: Long, val release: () -> Unit, val undo: () -> Unit)
    private val held = HashMap<String, Held>()

    private fun now() = SystemClock.uptimeMillis()
    private fun moving(a: ActionDef) = a.vec[0] != 0f || a.vec[1] != 0f
    private fun after(a: ActionDef) { a.switchTo.takeIf { it.isNotEmpty() }?.let { m -> h.postDelayed({ setMode(m) }, 30) } }

    /** Giữ nút = chạm lặp lại [ActionDef.rate] lần mỗi giây. */
    private fun startTurbo(button: String, b: Binding) {
        val a = b.action
        val period = (1000f / a.rate.coerceIn(2f, 25f)).toLong()
        var alive = true
        if (moving(a)) { // vuốt lặp lại: mỗi vòng một cú vuốt nhanh
            val r = object : Runnable { override fun run() { if (alive) { quickAct(a, then = false); h.postDelayed(this, maxOf(period, 90)) } } }
            val stop = { alive = false; h.removeCallbacks(r) }
            held[button] = Held(b, now(), { stop(); after(a) }, stop); r.run(); return
        }
        val pid = allocPid() ?: return
        var down = false; var t0 = 0L
        val r = object : Runnable {
            override fun run() {
                if (!alive) return
                if (down) { inj.up(pid); down = false; h.postDelayed(this, period - period / 2) }
                else { inj.down(pid, a.at[0], a.at[1]); down = true; t0 = now(); h.postDelayed(this, period / 2) }
            }
        }
        val stop = {
            alive = false; h.removeCallbacks(r)
            // Cú chạm cuối vẫn đủ lâu để game nhận
            val left = if (down) 32 - (now() - t0) else 0
            if (left > 0) h.postDelayed({ inj.up(pid); busyPids.remove(pid) }, left) else { if (down) inj.up(pid); busyPids.remove(pid) }
            Unit
        }
        held[button] = Held(b, now(), { stop(); after(a) }, stop)
        r.run()
    }

    /** Thao tác đang được giữ khóa -> ngón ảo. */
    private val locked = HashMap<String, Pair<ActionDef, Int>>()

    private fun unlock(id: String): Boolean {
        val (_, pid) = locked.remove(id) ?: return false
        inj.up(pid); busyPids.remove(pid); return true
    }

    // Có nút đang giữ khóa hoặc macro lặp mà người chơi thoát ra ngoài thì phải nhả, không để ngón ảo bấm lung tung ở màn hình chính
    private var guardOn = false
    private var guardApp = ""
    private fun guard() { if (!guardOn) { guardOn = true; guardApp = ""; h.post(guardTick) } }
    private val guardTick = object : Runnable {
        override fun run() {
            if (locked.isEmpty() && macros.isEmpty()) { guardOn = false; return }
            val me = this
            kotlin.concurrent.thread {
                val app = try { foreground() } catch (_: Throwable) { "" }
                h.post {
                    if (!guardOn) return@post
                    if (app.isNotEmpty() && app != "shade" && app != "com.android.systemui" && ' ' !in app) {
                        if (guardApp.isEmpty()) guardApp = app
                        else if (app != guardApp) {
                            for (id in locked.keys.toList()) unlock(id)
                            for (m in macros.values.toList()) m.finish()
                            guardOn = false; log("► Rời game: nhả nút đang giữ, dừng macro"); return@post
                        }
                    }
                    h.postDelayed(me, 1200)
                }
            }
        }
    }

    /** Bấm một lần là giữ, bấm lần nữa thì nhả. */
    private fun startToggle(button: String, b: Binding) {
        val a = b.action
        if (unlock(a.id)) { held[button] = Held(b, now(), {}, {}); log("► NHẢ: ${a.id}"); after(a); return }
        val pid = allocPid() ?: return
        inj.down(pid, a.at[0], a.at[1])
        locked[a.id] = a to pid
        if (moving(a)) for (i in 1..6) h.postDelayed({ if (locked[a.id]?.second == pid) inj.move(pid, a.at[0] + a.vec[0] * i / 6, a.at[1] + a.vec[1] * i / 6) }, a.timeMs.coerceAtMost(300) * i / 6)
        held[button] = Held(b, now(), {}, { unlock(a.id) })
        guard()
        log("► GIỮ: ${a.id}")
    }

    /** Bấm một lần, chạm [ActionDef.count] lần. */
    private fun startMulti(button: String, b: Binding) {
        val a = b.action
        var n = 0; var alive = true
        val gap = a.gapMs.coerceIn(if (moving(a)) 80 else 50, 1000)
        val r = object : Runnable {
            override fun run() {
                if (!alive) return
                quickAct(a, tapMs = minOf(45, gap / 2), then = false)
                if (++n < a.count) h.postDelayed(this, gap) else after(a)
            }
        }
        held[button] = Held(b, now(), {}, { alive = false; h.removeCallbacks(r) })
        r.run()
    }

    private val spotNo = HashMap<String, Int>()

    /** Kiểu lần lượt: chỗ chạm của lần bấm này, lần sau sang chỗ kế tiếp. */
    private fun nextSpot(a: ActionDef): FloatArray {
        if (a.spots.isEmpty()) return a.at
        val i = (spotNo[a.id] ?: 0) % a.spots.size
        spotNo[a.id] = i + 1
        return a.spots[i]
    }

    // ---------- Macro: tự bấm hộ một chuỗi nút ----------

    /** Cần đang được macro gạt hộ, và vị trí thật để trả lại. */
    private val emuStick = HashSet<String>()
    private val realStick = HashMap<String, Float>()
    private var macroSwitch = false

    private inner class Macro(val a: ActionDef) {
        var alive = true
        private val pending = ArrayList<() -> Unit>() // việc cần nhả nếu macro bị dừng giữa chừng
        private val token = Any()

        private fun later(ms: Long, f: () -> Unit) { h.postAtTime({ if (alive) f() }, token, now() + ms) }

        fun play() {
            var t = 0L
            for (s in a.steps) { val at = t; later(at) { step(s) }; t += s.next }
            val last = a.steps.lastOrNull() ?: return
            // Vòng sau chờ bước cuối nhả xong
            val end = maxOf(t, t - last.next + last.hold + 20, 40)
            later(end) { if (a.repeat == "once") finish() else play() }
        }

        private fun step(s: MacroStep) {
            if (s.k.startsWith("ls:") || s.k.startsWith("rs:")) {
                val v = stickDir(s.k.substring(3)); val nx = s.k.take(1) + "x"; val ny = s.k.take(1) + "y"
                for (n in listOf(nx, ny)) if (emuStick.add(n)) realStick[n] = axis[n] ?: 0f
                axis[nx] = v[0]; axis[ny] = v[1]; sticksMoved()
                val back = { for (n in listOf(nx, ny)) { emuStick.remove(n); axis[n] = realStick[n] ?: 0f }; sticksMoved() }
                pending.add(back); later(s.hold) { pending.remove(back); back() }
                return
            }
            val parts = s.k.split("+"); val main = parts.last(); val mod = if (parts.size > 1) parts.first() else null
            if (mod == null) cfg.modes[main]?.let { macroSwitch = true; setMode(it); macroSwitch = false; return }
            if (mod == null && main == cfg.dashButton) {
                dashDown(); val up = { if (cfg.dashButton !in pressed) dashUp() }; pending.add(up); later(s.hold) { pending.remove(up); up() }; return
            }
            val b = cfg.bindings.firstOrNull { it.button == main && it.mod == mod && inMode(it) && it.action.press != "macro" } ?: return
            val slot = "~$main"
            acts[slot]?.let { finishAct(it) }; held.remove(slot)?.release?.invoke()
            startAct(slot, b)
            val up = { acts[slot]?.let { finishAct(it) }; held.remove(slot)?.release?.invoke(); Unit }
            pending.add(up); later(s.hold) { pending.remove(up); up() }
        }

        fun finish() {
            if (!alive) return
            alive = false; h.removeCallbacksAndMessages(token)
            for (f in pending.toList()) f()
            pending.clear(); if (macros[a.id] === this) macros.remove(a.id)
        }
    }
    private val macros = HashMap<String, Macro>()

    private fun startMacro(button: String, b: Binding) {
        val a = b.action
        val old = macros[a.id]
        // Đang chạy: kiểu bật/tắt thì dừng, kiểu một lần thì để chạy nốt
        if (old != null) { if (a.repeat != "once") old.finish(); held[button] = Held(b, now(), {}, {}); return }
        if (a.steps.isEmpty()) return
        val m = Macro(a); macros[a.id] = m
        log("► MACRO: ${a.steps.size} bước")
        held[button] = Held(b, now(), { if (a.repeat == "hold") m.finish(); after(a) }, { m.finish() })
        if (a.repeat == "toggle") guard()
        m.play()
    }

    private fun stickDir(d: String): FloatArray {
        val x = (if ("right" in d) 1f else 0f) - (if ("left" in d) 1f else 0f)
        val y = (if ("down" in d) 1f else 0f) - (if ("up" in d) 1f else 0f)
        val m = hypot(x, y).coerceAtLeast(1f)
        return floatArrayOf(x / m, y / m)
    }

    /** Đổi layout: nhả các nút đang giữ khóa và macro chỉ thuộc layout cũ. */
    private fun leaveMode(m: String) {
        for ((id, v) in locked.toList()) if (v.first.mode != "all" && v.first.mode != m) unlock(id)
        if (!macroSwitch) for (x in macros.values.toList()) if (x.a.mode != "all" && x.a.mode != m) x.finish()
    }

    // ---------- Ngắm chiêu (smart cast): giữ nút + gạt cần phải, nhả nút = tung chiêu ----------

    private var aimAct: Act? = null

    private fun updateAim() {
        val a = aimAct ?: return
        val x = axis["rx"] ?: 0f
        val y = axis["ry"] ?: 0f
        val mag = hypot(x, y)
        if (mag < cfg.deadzoneR) { inj.move(a.pid, a.c[0], a.c[1]); return }
        val k = min(mag, 1f) / mag * a.binding.action.radius
        inj.move(a.pid, (a.c[0] + x * k).coerceIn(1f, cfg.screenW - 2), (a.c[1] + y * k).coerceIn(1f, cfg.screenH - 2))
    }

    // ---------- Xoay camera bằng cần phải (game bắn súng, nhập vai) ----------

    private var lookState = 0 // 0 = nhấc, 1 = đang kéo, 2 = vừa nhấc để đặt lại tay
    private var lookX = 0f
    private var lookY = 0f
    private var lookTicking = false
    private var lookLast = 0L
    private var lookIdle = 0L

    private fun curLook(): LookDef? = cfg.looks.firstOrNull { it.mode == mode } ?: cfg.looks.firstOrNull { it.mode == "all" }

    private fun scheduleLook() {
        if (!lookTicking) { lookTicking = true; lookLast = SystemClock.uptimeMillis(); h.post(lookTick) }
    }

    private val lookTick = object : Runnable {
        override fun run() {
            val l = curLook()
            if (l == null || mouseOn || aimAct != null) { lookUp(); lookTicking = false; return }
            val now = SystemClock.uptimeMillis()
            val dt = (now - lookLast).coerceIn(1, 40) / 1000f
            lookLast = now
            val x = axis["rx"] ?: 0f
            val y = axis["ry"] ?: 0f
            val mag = hypot(x, y)
            if (mag < cfg.deadzoneR) {
                // Cần về giữa: giữ tay thêm chút (gạt tiếp thì không phải chạm lại), lâu thì nhấc
                if (lookIdle == 0L) lookIdle = now
                if (lookState == 0 || now - lookIdle > 150) { lookUp(); lookTicking = false; return }
                h.postDelayed(this, 16); return
            }
            lookIdle = 0L
            when (lookState) {
                0, 2 -> { inj.down(14, l.at[0], l.at[1]); lookX = l.at[0]; lookY = l.at[1]; lookState = 1 }
                else -> {
                    // Gạt nhẹ đi chậm cho ngắm chuẩn, gạt mạnh quay nhanh
                    val m = min(mag, 1f)
                    val v = Math.pow(m.toDouble(), 1.6).toFloat() * cfg.screenH * 1.4f * dt
                    val nx = lookX + x / mag * v * l.speed; val ny = lookY + y / mag * v * l.speedY
                    if (Math.abs(nx - l.at[0]) > l.range || Math.abs(ny - l.at[1]) > l.range ||
                        nx < 2f || ny < 2f || nx > cfg.screenW - 3 || ny > cfg.screenH - 3) {
                        // Hết chỗ kéo: nhấc tay, lần sau chạm lại ở giữa vùng xoay
                        inj.up(14); lookState = 2
                    } else { lookX = nx; lookY = ny; inj.move(14, nx, ny) }
                }
            }
            h.postDelayed(this, 8)
        }
    }

    private fun lookUp() {
        if (lookState == 1) inj.up(14)
        lookState = 0; lookIdle = 0L
    }

    // ---------- Chuột ảo ----------

    private var mouseOn = false

    private fun setMouse(on: Boolean) {
        if (on == mouseOn) return
        if (cursorTouch) { inj.up(11); cursorTouch = false }
        if (on) {
            lookUp(); aimAct?.let { finishAct(it) }
            if (cx < 1f || cy < 1f) { cx = cfg.screenW / 2; cy = cfg.screenH / 2 }
        }
        mouseOn = on
        onCursor(on, cx, cy)
        log(if (on) "► BẬT chuột ảo" else "► TẮT chuột ảo")
    }

    private fun onFacePressed(button: String) {
        val b = resolve(button) ?: return
        acts[button]?.let { finishAct(it) }
        held.remove(button)?.release?.invoke()
        startAct(button, b)
    }

    private fun onFaceReleased(button: String) {
        acts.remove(button)?.let { finishAct(it) }
        held.remove(button)?.release?.invoke()
    }

    /** Nhả nút: vuốt nốt quãng còn lại rồi nhấc tay. Bấm nhanh = vuốt nhanh. */
    private fun finishAct(a: Act) {
        acts.remove(a.button)
        if (aimAct === a) aimAct = null
        a.binding.action.switchTo.takeIf { it.isNotEmpty() }?.let { m -> h.postDelayed({ setMode(m) }, 30) }
        val v = a.v
        if (v[0] == 0f && v[1] == 0f) {
            inj.up(a.pid); busyPids.remove(a.pid); dashBack(a); return
        }
        inj.move(a.pid, a.c[0] + v[0], a.c[1] + v[1])
        h.postDelayed({ inj.up(a.pid); busyPids.remove(a.pid); dashBack(a) }, 8)
    }

    private fun dashBack(a: Act) {
        if (a.dashLent) h.postDelayed({ if (dashHeld && !flicking) cfg.point("dash").let { inj.down(1, it[0], it[1]) } }, 40)
    }

    /** Bấm modifier ngay sau nút mặt (trong graceMs) thì đổi sang thao tác đúng. */
    private fun onModifierPressed() {
        val now = SystemClock.uptimeMillis()
        for ((k, x) in held.toList()) {
            if (k.startsWith("~") || x.b.mod != null || now - x.start > cfg.graceMs) continue
            val nb = resolve(k) ?: continue
            if (nb == x.b) continue
            held.remove(k); x.undo(); startAct(k, nb)
        }
        for (a in acts.values.toList()) {
            if (a.button.startsWith("~") || a.binding.mod != null || now - a.start > cfg.graceMs) continue
            val nb = resolve(a.button) ?: continue
            if (nb == a.binding) continue
            if (a.binding.action.press == "seq") spotNo[a.binding.action.id] = (spotNo[a.binding.action.id] ?: 1) - 1
            if (nb.action.press.isEmpty() && a.binding.action.press.isEmpty() && nb.action.at.contentEquals(a.binding.action.at)) {
                a.binding = nb
            } else {
                acts.remove(a.button)
                if (aimAct === a) aimAct = null
                inj.up(a.pid); busyPids.remove(a.pid); dashBack(a)
                startAct(a.button, nb)
            }
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            val now = SystemClock.uptimeMillis()
            var any = false
            for (a in acts.values) {
                val v = a.v
                if (v[0] == 0f && v[1] == 0f) continue
                val p = min(1f, (now - a.start).toFloat() / a.binding.action.timeMs.coerceAtLeast(1))
                inj.move(a.pid, a.c[0] + v[0] * p, a.c[1] + v[1] * p)
                if (p < 1f) any = true
            }
            if (any) h.postDelayed(this, 8) else ticking = false
        }
    }

    private fun scheduleTick() {
        if (!ticking) { ticking = true; h.post(tick) }
    }

    // ---------- Joystick (cần trái) ----------

    // 0 = nhấc, 1 = vừa chạm tâm (chờ game nhận), 2 = đang kéo, 3 = vừa buông (bỏ qua cú nảy của cần)
    private var joyState = 0
    private var lastMag = 0f
    private var lastMagT = 0L
    private var settleSince = 0L
    private var strongCount = 0
    private var releaseT = 0L
    private val joyActivate = Runnable {
        if (joyState == 1) { joyState = 2; jx = 0f; jy = 0f; updateJoystick() }
    }

    // Vị trí ngón ảo hiện tại (so với tâm) và vị trí cần đến
    private var jx = 0f
    private var jy = 0f
    private var tx = 0f
    private var ty = 0f
    private var joyTicking = false

    /**
     * Ngón ảo không nhảy thẳng tới vị trí cần mà trượt tới trong joySmoothMs.
     * Nhảy tức thì giống một cú vuốt rất nhanh, game hiểu nhầm thành thao tác đặc biệt
     * (vd: vừa chuyền xong thì cầu thủ chuyền tự chạy lên).
     */
    private val joyTick = object : Runnable {
        override fun run() {
            if (joyState != 2) { joyTicking = false; return }
            val c = cfg.point("joystick")
            val step = if (cfg.joySmoothMs <= 0) Float.MAX_VALUE
                       else cfg.joystickRadius * 8f / cfg.joySmoothMs
            val dx = tx - jx; val dy = ty - jy
            val d = hypot(dx, dy)
            if (d <= step) { jx = tx; jy = ty } else { jx += dx / d * step; jy += dy / d * step }
            inj.move(0, c[0] + jx, c[1] + jy)
            if (jx == tx && jy == ty) joyTicking = false else h.postDelayed(this, 8)
        }
    }

    private fun updateJoystick() {
        var x = axis["lx"] ?: 0f
        var y = axis["ly"] ?: 0f
        if (cfg.dpadJoy && hypot(x, y) < cfg.deadzone) {
            val dx = (if ("dright" in pressed) 1f else 0f) - (if ("dleft" in pressed) 1f else 0f)
            val dy = (if ("ddown" in pressed) 1f else 0f) - (if ("dup" in pressed) 1f else 0f)
            val d = hypot(dx, dy)
            if (d > 0f) { x = dx / d; y = dy / d }
        }
        val mag = hypot(x, y)
        val c = cfg.point("joystick")
        val now = android.os.SystemClock.uptimeMillis()
        val prevMag = lastMag; val dt = (now - lastMagT).coerceAtLeast(1)
        lastMag = mag; lastMagT = now

        StickTrace.add(now, x, y, joyState)

        // Vừa buông: cần đang nảy qua lại quanh giữa -> không chạm. Chạm lại khi:
        // (1) cần đã đứng yên ở giữa đủ lâu, hoặc (2) người chơi đẩy mạnh hẳn (không phải cú nảy).
        // Quá 120ms sau khi buông thì cú nảy đã hết: coi như bình thường (đẩy nhẹ cũng nhận)
        if (joyState == 3 && now - releaseT > 120) { joyState = 0; settleSince = 0; strongCount = 0 }
        if (joyState == 3) {
            if (mag < cfg.deadzone) {
                if (settleSince == 0L) settleSince = now
                if (now - settleSince >= 50) { joyState = 0; settleSince = 0 }
                strongCount = 0
                return
            }
            settleSince = 0
            if (mag > 0.6f) strongCount++ else strongCount = 0
            if (strongCount < 2) return
            joyState = 0; strongCount = 0 // đẩy thật: chạm lại như mới
        }
        // Buông nhanh: cần bật về giữa nhanh (giảm >= 0.2 mỗi 16ms) -> nhấc ngón NGAY tại chỗ,
        // không để ngón ảo nằm ở mép theo hướng cũ trong lúc cần trượt về -> hết rê thêm.
        val rel = cfg.joyReleaseMag
        if (joyState == 2 && rel > 0f && mag < rel && mag < prevMag && (prevMag - mag) * 16f / dt >= 0.2f) {
            h.removeCallbacks(joyActivate); h.removeCallbacks(joyTick); joyTicking = false
            inj.up(0); joyState = 3; settleSince = 0; strongCount = 0; releaseT = now
            return
        }
        // Vùng đệm: nhả khi < deadzone, chỉ bắt đầu lại khi > deadzone + 0.05
        val threshold = if (joyState == 0) cfg.deadzone + 0.05f else cfg.deadzone
        if (mag < threshold) {
            if (joyState != 0) {
                h.removeCallbacks(joyActivate); h.removeCallbacks(joyTick); joyTicking = false
                inj.up(0); joyState = 0
            }
            return
        }
        when (joyState) {
            0 -> { // chạm tâm trước, đợi game ghi nhận rồi mới kéo
                inj.down(0, c[0], c[1]); joyState = 1
                h.postDelayed(joyActivate, cfg.joyStartDelayMs)
            }
            1 -> {} // đang chờ, joyActivate sẽ kéo theo vị trí cần mới nhất
            else -> {
                // đường cong: đẩy nhẹ thì đi ít (bớt nhạy), đẩy hết cỡ = bán kính đầy đủ như cũ
                val m = min(mag, 1f)
                val s = Math.pow(m.toDouble(), cfg.joyCurve.toDouble()).toFloat() / mag * cfg.joystickRadius
                tx = x * s; ty = y * s
                if (!joyTicking) { joyTicking = true; h.post(joyTick) }
            }
        }
    }

    // ---------- Dash (RT) + flick skill (cần phải) ----------

    private var dashHeld = false
    private var flicking = false
    private var flickArmed = true

    private fun dashDown() {
        dashHeld = true
        if (!flicking) cfg.point("dash").let { inj.down(1, it[0], it[1]) }
    }

    private fun dashUp() {
        dashHeld = false
        inj.up(1)
    }

    // Cần phải: đẩy nhanh = flick; đẩy chậm / giữ = kéo giữ từ nút rDragFrom (ngón ảo đi theo cần, buông = nhấc)
    private var rSince = 0L      // lúc cần phải vừa rời vùng giữa
    private var rDragging = false
    private val rDragCheck = Runnable { updateFlick() }

    private fun rAnchor(): FloatArray? = when {
        cfg.hasPoint(cfg.rDragFrom + "@" + mode) -> cfg.point(cfg.rDragFrom + "@" + mode) // điểm của layout đang dùng
        cfg.hasPoint(cfg.rDragFrom) -> cfg.point(cfg.rDragFrom)
        cfg.hasPoint("dash") -> cfg.point("dash")
        else -> null
    }

    private fun updateFlick() {
        if (!cfg.hasPoint("dash")) return // trò tự tạo không có flick skill
        val x = axis["rx"] ?: 0f
        val y = axis["ry"] ?: 0f
        val mag = hypot(x, y)
        val now = android.os.SystemClock.uptimeMillis()
        if (mag < cfg.flickRearm) {
            flickArmed = true; rSince = 0L; h.removeCallbacks(rDragCheck)
            if (rDragging) { rDragging = false; inj.up(2); flicking = false; if (dashHeld) cfg.point("dash").let { inj.down(1, it[0], it[1]) } }
            return
        }
        if (rDragging) {
            val a = rAnchor() ?: return
            val m = min(mag, 1f) / mag
            inj.move(2, a[0] + x * m * cfg.rDragRadius, a[1] + y * m * cfg.rDragRadius)
            return
        }
        if (!flickArmed) return
        if (rSince == 0L) rSince = now
        // Lên mạnh nhanh (trong rDragDelayMs) = flick như cũ
        if (mag > cfg.flickThreshold && (!cfg.rDrag || now - rSince < cfg.rDragDelayMs)) {
            flickArmed = false
            doFlick(x / mag, y / mag)
            return
        }
        // Đẩy chậm / giữ quá rDragDelayMs mà chưa flick = kéo giữ
        if (cfg.rDrag && !flicking) {
            if (now - rSince >= cfg.rDragDelayMs) {
                val a = rAnchor() ?: return
                flickArmed = false; rDragging = true; flicking = true
                h.removeCallbacks(rDragCheck)
                inj.up(1) // nhấc ngón đang giữ Dash (nếu có) để game nhận cú kéo mới
                inj.down(2, a[0], a[1])
                val m = min(mag, 1f) / mag
                h.postDelayed({ if (rDragging) inj.move(2, a[0] + x * m * cfg.rDragRadius, a[1] + y * m * cfg.rDragRadius) }, 16)
            } else {
                // cần đứng yên thì không có sự kiện mới: tự kiểm tra lại khi đủ thời gian
                h.removeCallbacks(rDragCheck); h.postDelayed(rDragCheck, cfg.rDragDelayMs - (now - rSince) + 2)
            }
        }
    }

    private fun doFlick(dx: Float, dy: Float) {
        if (flicking) return
        flicking = true
        val c = cfg.point("dash")
        inj.up(1) // nhấc ngón đang giữ Dash (nếu có) để game nhận cú vuốt mới
        inj.down(2, c[0], c[1])
        val steps = 10
        val t = cfg.flickTimeMs.coerceAtLeast(steps.toLong())
        for (i in 1..steps) {
            val f = i.toFloat() / steps
            h.postDelayed({ inj.move(2, c[0] + dx * cfg.flickDist * f, c[1] + dy * cfg.flickDist * f) }, t * i / steps)
        }
        h.postDelayed({
            inj.up(2)
            flicking = false
            if (dashHeld) inj.down(1, c[0], c[1])
        }, t + 8)
    }

    // ---------- Chế độ & con trỏ phạt góc ----------

    private var mode = cfg.startMode
    private var cursorTouch = false
    private var cx = cfg.screenW * 0.65f
    private var cy = cfg.screenH * 0.45f
    private var cursorTicking = false
    private var lastTick = 0L

    private var cornerCursor = false

    private fun setMode(m: String) {
        if (m == mode) return
        setCornerCursor(false)
        setMouse(false)
        lookUp()
        aimAct?.let { finishAct(it) }
        handUp()
        penUp()
        leaveMode(m)
        mode = m
        log("► LAYOUT: " + cfg.layoutName(m).uppercase())
        onLayout(m, cfg.layoutName(m))
    }

    /** Báo layout lúc mới chạy để app vẽ đúng nhãn. */
    fun announce() = onLayout(mode, cfg.layoutName(mode))

    private fun setCornerCursor(on: Boolean) {
        if (on == cornerCursor) return
        if (cursorTouch) { inj.up(11); cursorTouch = false }
        handUp()
        cornerCursor = on
        onCursor(on, cx, cy)
        log(if (on) "► BẬT con trỏ" else "► TẮT con trỏ")
    }

    // ----- Tay ảo: cần phải kéo ngón tay trực tiếp, gạt tới đâu ngón tới đó -----

    private var handState = 0 // 0 = nhấc, 1 = vừa chạm, 2 = đang kéo
    private val handActivate = Runnable { if (handState == 1) { handState = 2; updateHand() } }

    private fun updateHand() {
        val x = axis["rx"] ?: 0f
        val y = axis["ry"] ?: 0f
        val mag = hypot(x, y)
        val c = cfg.point("aim")
        val threshold = if (handState == 0) cfg.deadzoneR + 0.05f else cfg.deadzoneR
        if (mag < threshold) { handUp(); return }
        when (handState) {
            0 -> {
                inj.down(12, c[0], c[1]); handState = 1
                log("► TAY ẢO chạm (${c[0].toInt()}, ${c[1].toInt()})")
                h.postDelayed(handActivate, cfg.joyStartDelayMs)
            }
            1 -> {}
            else -> {
                val k = if (mag > 1f) 1f / mag else 1f
                val px = (c[0] + x * k * cfg.aimRadiusX).coerceIn(1f, cfg.screenW - 2)
                val py = (c[1] + y * k * cfg.aimRadiusY).coerceIn(1f, cfg.screenH - 2)
                inj.move(12, px, py)
            }
        }
    }

    private fun handUp() {
        if (handState != 0) {
            h.removeCallbacks(handActivate)
            inj.up(12); handState = 0
        }
    }

    // ----- Đá pen: cần phải = kéo như vuốt tay, buông cần = thả tay (sút / đổ người) -----

    private var penState = 0 // 0 = chờ, 1 = đang kéo, 2 = đã thả (chờ cần về giữa)
    private var penPeak = 0f
    private var penPx = 0f
    private var penPy = 0f

    private fun updatePen() {
        val x = axis["rx"] ?: 0f
        val y = axis["ry"] ?: 0f
        val mag = min(hypot(x, y), 1f)
        val c = cfg.point("pen")
        when (penState) {
            0 -> if (mag > cfg.deadzoneR + 0.05f) {
                inj.down(13, c[0], c[1]); penState = 1; penPeak = 0f
                log("► PEN bắt đầu kéo")
                penMove(x, y, mag, c)
            }
            1 -> {
                if (penPeak > 0.3f && mag < penPeak * cfg.penReleaseRatio) {
                    // Cần đang bật về giữa = người chơi buông tay.
                    // Quay lại vị trí xa nhất, rồi lướt nhanh thêm một đoạn cùng hướng và nhấc tay
                    // giống ngón tay thật đang vuốt thì rời màn hình.
                    penState = 2
                    val dx = penPx - c[0]; val dy = penPy - c[1]
                    val len = hypot(dx, dy).coerceAtLeast(1f)
                    val ext = cfg.penFlickExtra
                    val sx = penPx; val sy = penPy
                    inj.move(13, sx, sy)
                    val steps = 4
                    for (i in 1..steps) {
                        val f = ext * i / steps
                        val qx = (sx + dx / len * f).coerceIn(1f, cfg.screenW - 2)
                        val qy = (sy + dy / len * f).coerceIn(1f, cfg.screenH - 2)
                        h.postDelayed({ inj.move(13, qx, qy) }, cfg.penFlickMs * i / steps)
                    }
                    h.postDelayed({ inj.up(13) }, cfg.penFlickMs + 4)
                    log("► PEN thả (lực ${(penPeak * 100).toInt()}%)")
                } else penMove(x, y, mag, c)
            }
            else -> if (mag < cfg.deadzoneR) penState = 0
        }
    }

    private fun penMove(x: Float, y: Float, mag: Float, c: FloatArray) {
        val raw = hypot(x, y)
        val k = if (raw > 0f) mag / raw else 0f
        val px = (c[0] + x * k * cfg.penRadiusX).coerceIn(1f, cfg.screenW - 2)
        val py = (c[1] + y * k * cfg.penRadiusY).coerceIn(1f, cfg.screenH - 2)
        inj.move(13, px, py)
        if (mag >= penPeak) { penPeak = mag; penPx = px; penPy = py }
    }

    private fun penUp() {
        if (penState == 1) inj.up(13)
        penState = 0
    }

    private fun scheduleCursorTick() {
        if (!cursorTicking) {
            cursorTicking = true; lastTick = SystemClock.uptimeMillis(); h.post(cursorTick)
        }
    }

    /** Cần phải di chuyển con trỏ: gạt nhẹ đi chậm để chọn chính xác, gạt mạnh đi nhanh. */
    private val cursorTick = object : Runnable {
        override fun run() {
            if (!mouseOn && (mode != "corner" || !cornerCursor)) { cursorTicking = false; return }
            val now = SystemClock.uptimeMillis()
            val dt = (now - lastTick).coerceIn(1, 50) / 1000f
            lastTick = now
            val x = axis["rx"] ?: 0f
            val y = axis["ry"] ?: 0f
            val mag = hypot(x, y)
            if (mag < cfg.deadzoneR) { cursorTicking = false; return }
            val speed = cfg.cursorSpeed * cfg.screenH * min(mag, 1f) * min(mag, 1f)
            cx = (cx + x / mag * speed * dt).coerceIn(1f, cfg.screenW - 2)
            cy = (cy + y / mag * speed * dt).coerceIn(1f, cfg.screenH - 2)
            if (cursorTouch) inj.move(11, cx, cy)
            onCursor(true, cx, cy)
            h.postDelayed(this, 16)
        }
    }

    fun release() {
        h.removeCallbacksAndMessages(null)
        acts.clear(); busyPids.clear(); pressed.clear(); held.clear(); locked.clear(); macros.clear(); emuStick.clear(); guardOn = false
        joyState = 0; settleSince = 0; strongCount = 0; joyTicking = false; dashHeld = false; flicking = false; cursorTouch = false
        rDragging = false; rSince = 0L; h.removeCallbacks(rDragCheck)
        if (cornerCursor || mouseOn) onCursor(false, cx, cy)
        cornerCursor = false; handState = 0; penState = 0
        mouseOn = false; aimAct = null; lookState = 0; lookIdle = 0L; lookTicking = false
        mode = cfg.startMode
        inj.upAll()
    }
}


/** Ghi lại giá trị cần trái ~6 giây gần nhất (để đo kiểu nảy của từng tay cầm). */
object StickTrace {
    private const val N = 800
    private val t = LongArray(N); private val xs = FloatArray(N); private val ys = FloatArray(N); private val st = IntArray(N)
    private var i = 0; private var n = 0
    @Synchronized fun add(time: Long, x: Float, y: Float, state: Int) {
        t[i] = time; xs[i] = x; ys[i] = y; st[i] = state; i = (i + 1) % N; if (n < N) n++
    }
    @Synchronized fun dump(): String {
        if (n == 0) return "Chưa có dữ liệu. Vào trận, rê rồi buông cần vài lần, sau đó quay lại đây."
        val sb = StringBuilder("ms,x,y,trạng_thái\n")
        val start = (i - n + N) % N; val t0 = t[start]
        for (k in 0 until n) { val j = (start + k) % N
            sb.append(t[j] - t0).append(',').append(String.format("%.3f", xs[j])).append(',')
                .append(String.format("%.3f", ys[j])).append(',').append(st[j]).append('\n') }
        return sb.toString()
    }
}

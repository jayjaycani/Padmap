package com.padmap

import android.os.Handler
import android.os.SystemClock
import kotlin.math.hypot
import kotlin.math.min

/**
 * Logic map phím. Mọi hàm chạy trên cùng một HandlerThread nên không cần khóa.
 *
 * Pointer id: 0 = joystick, 1 = giữ Dash, 2 = flick skill, 3..9 = nút hành động.
 */
class Mapper(
    private val cfg: Config,
    private val inj: TouchInjector,
    private val h: Handler,
    absInfo: Map<Int, IntArray>,
    /** Báo vị trí con trỏ cho app vẽ lên màn hình: (hiện?, x, y). */
    private val onCursor: (Boolean, Float, Float) -> Unit = { _, _, _ -> },
    /** Ghi log hành động chạm để kiểm tra lỗi. */
    private val log: (String) -> Unit = {},
) {
    private val ranges = absInfo
    private val pressed = HashSet<String>()
    private val axis = HashMap<String, Float>()
    private var sticksDirty = false

    // ---------- Đầu vào ----------

    fun onEvent(type: Int, code: Int, value: Int) {
        when (type) {
            Evdev.EV_KEY -> cfg.buttonCodes[code]?.let { if (value != 2) setButton(it, value != 0) }
            Evdev.EV_ABS -> cfg.axisCodes[code]?.let { name ->
                if (name == "hatx" || name == "haty") { // D-pad dạng trục: -1 / 0 / 1
                    val (neg, pos) = if (name == "hatx") "dleft" to "dright" else "dup" to "ddown"
                    setButton(neg, value < 0); setButton(pos, value > 0)
                    return
                }
                val r = ranges[code] ?: return
                val span = (r[1] - r[0]).toFloat().takeIf { it > 0 } ?: return
                val t = (value - r[0]) / span // 0..1
                if (name == "lt" || name == "rt") {
                    setButton(name, t > cfg.triggerThreshold)
                } else {
                    axis[name] = t * 2f - 1f
                    sticksDirty = true
                }
            }
            Evdev.EV_SYN -> if (sticksDirty) {
                sticksDirty = false
                if (cursorMode) { scheduleCursorTick(); return }
                updateJoystick()
                if (cfg.aimHold in pressed) updateAim() else updateFlick()
            }
        }
    }

    private fun setButton(name: String, down: Boolean) {
        if (down == (name in pressed)) return
        if (down) pressed.add(name) else pressed.remove(name)

        // ----- Chế độ con trỏ -----
        if (name == cfg.cursorToggle) { if (down) setCursorMode(!cursorMode); return }
        if (cursorMode) {
            when (name) {
                "a" -> if (down) {
                    // Ẩn con trỏ trước rồi mới chạm, để lớp con trỏ không chặn cú chạm
                    onCursor(false, cx, cy)
                    cursorPendingUp = false
                    h.postDelayed({
                        if (!cursorMode) return@postDelayed
                        inj.down(11, cx, cy); cursorTouch = true
                        log("► CON TRỎ chạm (${cx.toInt()}, ${cy.toInt()})")
                        if (cursorPendingUp) { // đã nhả A trước khi kịp chạm: vẫn chạm đủ 50ms
                            h.postDelayed({ cursorRelease() }, 50)
                        }
                    }, 30)
                } else {
                    if (cursorTouch) cursorRelease() else cursorPendingUp = true
                }
                "b" -> if (down) setCursorMode(false)
            }
            return
        }

        if (name == cfg.aimHold && !down) aimUp()

        if (name == cfg.dashButton) {
            if (down) dashDown() else dashUp()
        }
        if (name in cfg.modifiers) {
            if (down) { modUsed.remove(name); onModifierPressed() } else onModifierReleased(name)
        }
        if (name in cfg.faceButtons) {
            if (down) onFacePressed(name) else onFaceReleased(name)
        }
    }

    // ---------- Nút hành động: chạm/vuốt theo thời gian giữ ----------

    private inner class Act(val button: String, var binding: Binding, val pid: Int) {
        val start = SystemClock.uptimeMillis()
        val c = cfg.point(binding.target)
    }

    private val acts = HashMap<String, Act>()
    private val busyPids = HashSet<Int>()
    private var ticking = false

    private val modUsed = HashSet<String>()

    private fun resolve(button: String): Binding? {
        val withMod = cfg.bindings.firstOrNull { it.button == button && it.mod != null && it.mod in pressed }
        if (withMod != null) { modUsed.add(withMod.mod!!); return withMod }
        return cfg.bindings.firstOrNull { it.button == button && it.mod == null }
    }

    /** Nhả modifier mà chưa dùng cho tổ hợp nào -> chạm nhanh vào vị trí modTap (vd: LT -> giữa joystick). */
    private fun onModifierReleased(name: String) {
        val target = cfg.modTap[name] ?: return
        if (name in modUsed) { modUsed.remove(name); return }
        val p = cfg.point(target)
        inj.down(10, p[0], p[1])
        h.postDelayed({ inj.up(10) }, 60)
    }

    private fun dirVec(dir: String): FloatArray = when (dir) {
        "up" -> floatArrayOf(0f, -1f)
        "down" -> floatArrayOf(0f, 1f)
        "left" -> floatArrayOf(-1f, 0f)
        "right" -> floatArrayOf(1f, 0f)
        else -> floatArrayOf(0f, 0f)
    }

    private fun allocPid(): Int? = (3..9).firstOrNull { it !in busyPids }?.also { busyPids.add(it) }

    private fun startAct(button: String, b: Binding) {
        val pid = allocPid() ?: return
        val a = Act(button, b, pid)
        acts[button] = a
        inj.down(pid, a.c[0], a.c[1])
        scheduleTick()
    }

    private fun onFacePressed(button: String) {
        val b = resolve(button) ?: return
        acts[button]?.let { finishAct(it) }
        startAct(button, b)
    }

    private fun onFaceReleased(button: String) {
        acts.remove(button)?.let { finishAct(it) }
    }

    /** Nhả nút: vuốt nốt quãng còn lại rồi nhấc tay. Bấm nhanh = vuốt nhanh. */
    private fun finishAct(a: Act) {
        acts.remove(a.button)
        val d = dirVec(a.binding.dir)
        if (d[0] == 0f && d[1] == 0f) {
            inj.up(a.pid); busyPids.remove(a.pid); return
        }
        inj.move(a.pid, a.c[0] + d[0] * cfg.swipeDist, a.c[1] + d[1] * cfg.swipeDist)
        h.postDelayed({ inj.up(a.pid); busyPids.remove(a.pid) }, 8)
    }

    /** Bấm modifier ngay sau nút mặt (trong graceMs) thì đổi sang thao tác đúng. */
    private fun onModifierPressed() {
        val now = SystemClock.uptimeMillis()
        for (a in acts.values.toList()) {
            if (a.binding.mod != null || now - a.start > cfg.graceMs) continue
            val nb = resolve(a.button) ?: continue
            if (nb == a.binding) continue
            if (nb.target == a.binding.target) {
                a.binding = nb
            } else {
                acts.remove(a.button)
                inj.up(a.pid); busyPids.remove(a.pid)
                startAct(a.button, nb)
            }
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            val now = SystemClock.uptimeMillis()
            var any = false
            for (a in acts.values) {
                val d = dirVec(a.binding.dir)
                if (d[0] == 0f && d[1] == 0f) continue
                val p = min(1f, (now - a.start).toFloat() / cfg.swipeTimeMs.coerceAtLeast(1))
                inj.move(a.pid, a.c[0] + d[0] * cfg.swipeDist * p, a.c[1] + d[1] * cfg.swipeDist * p)
                if (p < 1f) any = true
            }
            if (any) h.postDelayed(this, 8) else ticking = false
        }
    }

    private fun scheduleTick() {
        if (!ticking) { ticking = true; h.post(tick) }
    }

    // ---------- Joystick (cần trái) ----------

    // 0 = nhấc, 1 = vừa chạm tâm (chờ game nhận), 2 = đang kéo
    private var joyState = 0
    private val joyActivate = Runnable {
        if (joyState == 1) { joyState = 2; updateJoystick() }
    }

    private fun updateJoystick() {
        val x = axis["lx"] ?: 0f
        val y = axis["ly"] ?: 0f
        val mag = hypot(x, y)
        val c = cfg.point("joystick")
        // Vùng đệm: nhả khi < deadzone, chỉ bắt đầu lại khi > deadzone + 0.05
        val threshold = if (joyState == 0) cfg.deadzone + 0.05f else cfg.deadzone
        if (mag < threshold) {
            if (joyState != 0) {
                h.removeCallbacks(joyActivate)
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
                val s = min(mag, 1f) / mag * cfg.joystickRadius
                inj.move(0, c[0] + x * s, c[1] + y * s)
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

    private fun updateFlick() {
        val x = axis["rx"] ?: 0f
        val y = axis["ry"] ?: 0f
        val mag = hypot(x, y)
        if (mag < cfg.flickRearm) { flickArmed = true; return }
        if (flickArmed && mag > cfg.flickThreshold) {
            flickArmed = false
            doFlick(x / mag, y / mag)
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

    // ---------- Giữ LT + cần phải: kéo tự do biên độ lớn (phạt góc, đá phạt) ----------

    private var aimDown = false

    private fun updateAim() {
        val x = axis["rx"] ?: 0f
        val y = axis["ry"] ?: 0f
        val mag = hypot(x, y)
        val c = cfg.point("aim")
        if (!aimDown) {
            if (mag < cfg.deadzone) return
            inj.down(12, c[0], c[1]); aimDown = true
            log("► PHẠT GÓC bắt đầu kéo (${c[0].toInt()}, ${c[1].toInt()})")
            modUsed.add(cfg.aimHold) // đã dùng LT nên nhả ra không chạm joystick
            h.postDelayed({ if (aimDown) updateAim() }, cfg.joyStartDelayMs)
            return
        }
        val k = if (mag > 1f) 1f / mag else 1f
        val px = (c[0] + x * k * cfg.aimRadiusX).coerceIn(1f, cfg.screenW - 2)
        val py = (c[1] + y * k * cfg.aimRadiusY).coerceIn(1f, cfg.screenH - 2)
        inj.move(12, px, py)
    }

    private fun aimUp() {
        if (aimDown) { inj.up(12); aimDown = false; log("► PHẠT GÓC nhấc tay") }
    }

    // ---------- Con trỏ ảo cho menu ----------

    private var cursorMode = false
    private var cursorTouch = false
    private var cx = cfg.screenW / 2
    private var cy = cfg.screenH / 2
    private var cursorTicking = false
    private var lastTick = 0L

    private var cursorPendingUp = false

    private fun cursorRelease() {
        inj.up(11); cursorTouch = false; cursorPendingUp = false
        if (cursorMode) h.postDelayed({ if (cursorMode && !cursorTouch) onCursor(true, cx, cy) }, 50)
    }

    private fun setCursorMode(on: Boolean) {
        if (on == cursorMode) return
        // nhấc hết ngón đang giữ khi chuyển chế độ
        h.removeCallbacksAndMessages(null)
        acts.clear(); busyPids.clear(); ticking = false; cursorTicking = false
        joyState = 0; flicking = false; aimDown = false; cursorTouch = false
        if (dashHeld) dashHeld = false
        inj.upAll()
        cursorMode = on
        log(if (on) "► BẬT con trỏ" else "► TẮT con trỏ")
        onCursor(on, cx, cy)
    }

    private fun scheduleCursorTick() {
        if (!cursorTicking) {
            cursorTicking = true; lastTick = SystemClock.uptimeMillis(); h.post(cursorTick)
        }
    }

    private val cursorTick = object : Runnable {
        override fun run() {
            if (!cursorMode) { cursorTicking = false; return }
            val now = SystemClock.uptimeMillis()
            val dt = (now - lastTick).coerceIn(1, 50) / 1000f
            lastTick = now
            val x = axis["lx"] ?: 0f
            val y = axis["ly"] ?: 0f
            val mag = hypot(x, y)
            if (mag < cfg.deadzone) { cursorTicking = false; return }
            // bình phương độ gạt: gạt nhẹ đi chậm để chọn chính xác, gạt mạnh đi nhanh
            val speed = cfg.cursorSpeed * cfg.screenH * min(mag, 1f) * min(mag, 1f)
            cx = (cx + x / mag * speed * dt).coerceIn(0f, cfg.screenW - 1)
            cy = (cy + y / mag * speed * dt).coerceIn(0f, cfg.screenH - 1)
            if (cursorTouch) inj.move(11, cx, cy) else onCursor(true, cx, cy)
            h.postDelayed(this, 16)
        }
    }

    fun release() {
        h.removeCallbacksAndMessages(null)
        acts.clear(); busyPids.clear(); pressed.clear()
        joyState = 0; dashHeld = false; flicking = false; aimDown = false
        if (cursorMode) { cursorMode = false; onCursor(false, cx, cy) }
        inj.upAll()
    }
}

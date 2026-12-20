package com.padmap

import android.os.Handler
import android.os.SystemClock
import kotlin.math.hypot
import kotlin.math.min

/**
 * Logic map phím. Mọi hàm chạy trên cùng một HandlerThread nên không cần khóa.
 *
 * Pointer id: 0 = joystick, 1 = giữ Dash, 2 = flick skill, 3..9 = nút hành động,
 * 11 = ngón kéo của con trỏ (chế độ phạt góc).
 *
 * Chế độ (chọn bằng D-pad): normal = đá bình thường, corner = phạt góc, penalty = đá pen (chưa làm).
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
                if (name == "hatx" || name == "haty") { // D-pad dạng trục: -1 / 0 / 1
                    val (neg, pos) = if (name == "hatx") "dleft" to "dright" else "dup" to "ddown"
                    setButton(neg, value < 0); setButton(pos, value > 0)
                    return
                }
                val r = ranges[code] ?: return
                val span = (r[1] - r[0]).toFloat().takeIf { it > 0 } ?: return
                val t = (value - r[0]) / span // 0..1
                if (name == "lt" || name == "rt") {
                    // Bấm khi vượt ngưỡng, chỉ tính nhả khi xuống dưới 60% ngưỡng (chống rung)
                    val on = if (name in pressed) t > cfg.triggerThreshold * 0.6f else t > cfg.triggerThreshold
                    setButton(name, on)
                } else {
                    axis[name] = t * 2f - 1f
                    sticksDirty = true
                }
            }
            Evdev.EV_SYN -> if (sticksDirty) {
                sticksDirty = false
                updateJoystick()
                when {
                    mode == "penalty" -> updatePen()
                    mode != "corner" -> updateFlick()
                    cornerCursor -> scheduleCursorTick()
                    else -> updateHand()
                }
            }
        }
    }

    private fun setButton(name: String, down: Boolean) {
        if (down == (name in pressed)) return
        if (down) pressed.add(name) else pressed.remove(name)

        // ----- D-pad chọn chế độ -----
        cfg.modes[name]?.let { if (down) setMode(it); return }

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
                if (name in cfg.soloOnRelease) onModifierReleased(name) else modUsed.remove(name)
            }
        }
        if (name in cfg.faceButtons) {
            if (down) onFacePressed(name) else onFaceReleased(name)
        }
    }

    // ---------- Nút hành động: chạm/vuốt theo thời gian giữ ----------

    private inner class Act(val button: String, var binding: Binding, val pid: Int) {
        val start = SystemClock.uptimeMillis()
        val c = binding.action.at
        val v get() = binding.action.vec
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
        quickAct(b.action)
    }

    /** Chạm nhanh (hoặc vuốt nhanh nếu có hướng) rồi nhấc tay. */
    private fun quickAct(a: ActionDef) {
        val pid = allocPid() ?: return
        inj.down(pid, a.at[0], a.at[1])
        val moving = a.vec[0] != 0f || a.vec[1] != 0f
        if (moving) for (i in 1..4) {
            h.postDelayed({ inj.move(pid, a.at[0] + a.vec[0] * i / 4, a.at[1] + a.vec[1] * i / 4) }, 10L * i)
        }
        h.postDelayed({ inj.up(pid); busyPids.remove(pid) }, if (moving) 48 else 60)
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
        val v = a.v
        if (v[0] == 0f && v[1] == 0f) {
            inj.up(a.pid); busyPids.remove(a.pid); return
        }
        inj.move(a.pid, a.c[0] + v[0], a.c[1] + v[1])
        h.postDelayed({ inj.up(a.pid); busyPids.remove(a.pid) }, 8)
    }

    /** Bấm modifier ngay sau nút mặt (trong graceMs) thì đổi sang thao tác đúng. */
    private fun onModifierPressed() {
        val now = SystemClock.uptimeMillis()
        for (a in acts.values.toList()) {
            if (a.binding.mod != null || now - a.start > cfg.graceMs) continue
            val nb = resolve(a.button) ?: continue
            if (nb == a.binding) continue
            if (nb.action.at.contentEquals(a.binding.action.at)) {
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
        val x = axis["lx"] ?: 0f
        val y = axis["ly"] ?: 0f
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
        handUp()
        penUp()
        mode = m
        log("► LAYOUT: " + cfg.layoutName(m).uppercase())
    }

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
        val threshold = if (handState == 0) cfg.deadzone + 0.05f else cfg.deadzone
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
            0 -> if (mag > cfg.deadzone + 0.05f) {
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
            else -> if (mag < cfg.deadzone) penState = 0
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
            if (mode != "corner" || !cornerCursor) { cursorTicking = false; return }
            val now = SystemClock.uptimeMillis()
            val dt = (now - lastTick).coerceIn(1, 50) / 1000f
            lastTick = now
            val x = axis["rx"] ?: 0f
            val y = axis["ry"] ?: 0f
            val mag = hypot(x, y)
            if (mag < cfg.deadzone) { cursorTicking = false; return }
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
        acts.clear(); busyPids.clear(); pressed.clear()
        joyState = 0; settleSince = 0; strongCount = 0; joyTicking = false; dashHeld = false; flicking = false; cursorTouch = false
        rDragging = false; rSince = 0L; h.removeCallbacks(rDragCheck)
        if (cornerCursor) onCursor(false, cx, cy)
        cornerCursor = false; handState = 0; penState = 0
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

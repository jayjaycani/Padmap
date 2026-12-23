package com.padmap

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent

/**
 * Bắt tổ hợp nút bấm thật trên tay cầm (dùng ở màn Bố trí nút và trong bút nổi).
 * Chờ nhả hết nút mới chốt: "a" hoặc "rb+a" (nút giữ trước + nút bấm sau).
 */
class PadCapture {
    /** Đang chờ tổ hợp; null = không bắt (vẫn nuốt nút tay cầm để B không thành nút Back). */
    var onCombo: ((String) -> Unit)? = null
        set(v) { field = v; held.clear(); gesture.clear() }

    private val held = LinkedHashSet<String>()
    private val gesture = ArrayList<String>()
    private val axisSeen = HashSet<String>()
    /** Báo từng nút vừa bấm (màn chỉnh dùng để nhảy tới chấm của nút đó). */
    var onPress: ((String) -> Unit)? = null
    var onRelease: ((String) -> Unit)? = null
    /** Nút đang giữ kèm lúc bấm [n] (vd RB khi bấm A). */
    fun heldWith(n: String): String? = held.firstOrNull { it != n }
    private val hatOn = HashSet<String>()
    private var ltOn = false
    private var rtOn = false

    private fun press(n: String) {
        if (held.add(n)) { gesture.add(n); onPress?.invoke(n) }
    }

    private fun release(n: String) {
        if (held.remove(n)) onRelease?.invoke(n)
        val cb = onCombo
        // Chờ nhả hết mới chốt: cò LT/RT nhả lệch nhịp không làm mất nút còn lại
        if (cb != null && gesture.isNotEmpty() && held.isEmpty()) {
            val combo = if (gesture.size == 1) gesture[0] else gesture.first() + "+" + gesture.last()
            gesture.clear()
            onCombo = null
            cb(combo)
        }
        if (held.isEmpty()) gesture.clear()
    }

    /** Nút tay cầm -> ghi nhận; trả true nếu đã xử lý. */
    fun handleKey(e: KeyEvent): Boolean {
        val fromPad = e.source and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD ||
            e.source and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK
        val n = PadLabel.nameOf(e) ?: return false
        // Phím D-pad của điện thoại/bàn phím thì để mặc định; nút tay cầm thì giữ lại (B không thành Back)
        if (n.startsWith("d") && !fromPad) return false
        // Cò LT/RT gửi cả phím lẫn trục: đã có trục thì bỏ phím để khỏi nhả sớm
        if (n in axisSeen) return true
        if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) press(n)
        else if (e.action == KeyEvent.ACTION_UP) release(n)
        return true
    }

    companion object {
        private fun alt(e: MotionEvent): Boolean { val d = e.device ?: return false; fun has(a: Int) = d.getMotionRange(a) != null
            return has(MotionEvent.AXIS_RX) && has(MotionEvent.AXIS_RY) && !has(MotionEvent.AXIS_LTRIGGER) && !has(MotionEvent.AXIS_BRAKE) }

        /** Cần phải (x, y), theo trục đã dạy lại nếu có. */
        fun right(e: MotionEvent): Pair<Float, Float> {
            val a = alt(e)
            fun ax(n: String, std: Int) = PadLabel.axisOf(n)?.let { (k, flip) -> e.getAxisValue(k).let { if (flip) -it else it } } ?: e.getAxisValue(std)
            return ax("rx", if (a) MotionEvent.AXIS_RX else MotionEvent.AXIS_Z) to ax("ry", if (a) MotionEvent.AXIS_RY else MotionEvent.AXIS_RZ)
        }

        /** Độ nhấn cò 0..1, theo trục đã dạy lại nếu có. */
        fun trigger(e: MotionEvent, n: String): Float {
            PadLabel.axisOf(n)?.let { (a, flip) ->
                val r = e.device?.getMotionRange(a, e.source); val v = e.getAxisValue(a)
                val t = if (r != null && r.range > 0) (v - r.min) / r.range else v
                return if (flip) 1f - t else t
            }
            if (alt(e)) { // cò nằm ở trục Z / RZ (tay cầm kiểu XInput mà máy không có bảng riêng)
                val a = if (n == "lt") MotionEvent.AXIS_Z else MotionEvent.AXIS_RZ; val r = e.device?.getMotionRange(a) ?: return 0f
                return if (r.range > 0) (e.getAxisValue(a) - r.min) / r.range else 0f
            }
            return if (n == "lt") maxOf(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE))
                else maxOf(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS))
        }
    }

    /** Cò LT/RT dạng trục; cần analog bị nuốt luôn để không điều khiển giao diện. */
    fun handleMotion(e: MotionEvent): Boolean {
        if (e.source and InputDevice.SOURCE_JOYSTICK != InputDevice.SOURCE_JOYSTICK) return false
        val lt = trigger(e, "lt"); val rt = trigger(e, "rt")
        if (lt > 0.05f) axisSeen.add("lt")
        if (rt > 0.05f) axisSeen.add("rt")
        if (!ltOn && lt > 0.5f) { ltOn = true; press("lt") } else if (ltOn && lt < 0.3f) { ltOn = false; release("lt") }
        // D-pad dạng trục (đa số tay cầm)
        val hx = e.getAxisValue(MotionEvent.AXIS_HAT_X); val hy = e.getAxisValue(MotionEvent.AXIS_HAT_Y)
        for ((n, on) in listOf("dleft" to (hx < -.5f), "dright" to (hx > .5f), "dup" to (hy < -.5f), "ddown" to (hy > .5f)))
            if (on) { if (hatOn.add(n)) press(n) } else if (hatOn.remove(n)) release(n)
        if (!rtOn && rt > 0.5f) { rtOn = true; press("rt") } else if (rtOn && rt < 0.3f) { rtOn = false; release("rt") }
        return true
    }
}

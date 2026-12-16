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
    private var ltOn = false
    private var rtOn = false

    private fun press(n: String) {
        if (held.add(n)) gesture.add(n)
    }

    private fun release(n: String) {
        held.remove(n)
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

    private fun keyName(code: Int): String? = when (code) {
        KeyEvent.KEYCODE_BUTTON_A -> "a"; KeyEvent.KEYCODE_BUTTON_B -> "b"
        KeyEvent.KEYCODE_BUTTON_X -> "x"; KeyEvent.KEYCODE_BUTTON_Y -> "y"
        KeyEvent.KEYCODE_BUTTON_L1 -> "lb"; KeyEvent.KEYCODE_BUTTON_R1 -> "rb"
        KeyEvent.KEYCODE_BUTTON_L2 -> "lt"; KeyEvent.KEYCODE_BUTTON_R2 -> "rt"
        KeyEvent.KEYCODE_BUTTON_THUMBL -> "l3"; KeyEvent.KEYCODE_BUTTON_THUMBR -> "r3"
        KeyEvent.KEYCODE_BUTTON_SELECT -> "select"; KeyEvent.KEYCODE_BUTTON_START -> "start"
        KeyEvent.KEYCODE_DPAD_UP -> "dup"; KeyEvent.KEYCODE_DPAD_DOWN -> "ddown"
        KeyEvent.KEYCODE_DPAD_LEFT -> "dleft"; KeyEvent.KEYCODE_DPAD_RIGHT -> "dright"
        else -> null
    }

    /** Nút tay cầm -> ghi nhận; trả true nếu đã xử lý. */
    fun handleKey(e: KeyEvent): Boolean {
        val fromPad = e.source and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD ||
            e.source and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK
        val n = keyName(e.keyCode) ?: return false
        // Phím D-pad của điện thoại/bàn phím thì để mặc định; nút tay cầm thì giữ lại (B không thành Back)
        if (n.startsWith("d") && !fromPad) return false
        // Cò LT/RT gửi cả phím lẫn trục: đã có trục thì bỏ phím để khỏi nhả sớm
        if (n in axisSeen) return true
        if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) press(n)
        else if (e.action == KeyEvent.ACTION_UP) release(n)
        return true
    }

    /** Cò LT/RT dạng trục; cần analog bị nuốt luôn để không điều khiển giao diện. */
    fun handleMotion(e: MotionEvent): Boolean {
        if (e.source and InputDevice.SOURCE_JOYSTICK != InputDevice.SOURCE_JOYSTICK) return false
        val lt = maxOf(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE))
        val rt = maxOf(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS))
        if (lt > 0.05f) axisSeen.add("lt")
        if (rt > 0.05f) axisSeen.add("rt")
        if (!ltOn && lt > 0.5f) { ltOn = true; press("lt") } else if (ltOn && lt < 0.3f) { ltOn = false; release("lt") }
        if (!rtOn && rt > 0.5f) { rtOn = true; press("rt") } else if (rtOn && rt < 0.3f) { rtOn = false; release("rt") }
        return true
    }
}

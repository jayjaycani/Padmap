package com.padmap

import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.MotionEvent
import java.lang.reflect.Method

/** Giả lập multi-touch bằng InputManager.injectInputEvent (cần quyền shell). */
class TouchInjector {
    private val target: Any
    private val inject: Method

    init {
        var t: Any? = null
        var m: Method? = null
        try { // Android 14+
            val c = Class.forName("android.hardware.input.InputManagerGlobal")
            t = c.getMethod("getInstance").invoke(null)
            m = c.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
        } catch (_: Throwable) {
        }
        if (t == null || m == null) {
            val c = Class.forName("android.hardware.input.InputManager")
            t = c.getMethod("getInstance").invoke(null)
            m = c.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
        }
        target = t!!
        inject = m!!
    }

    // Mã ngón trong app (0, 1, 11, 12...) -> số ngón gửi cho game.
    // Game (Unity) chỉ nhận ngón số 0..9, nên mỗi lần chạm lấy số nhỏ nhất đang trống,
    // giống cách màn hình cảm ứng thật đánh số ngón tay.
    private val phys = HashMap<Int, Int>()
    private val ids = ArrayList<Int>() // số ngón thật đang chạm, theo thứ tự
    private val xs = HashMap<Int, Float>()
    private val ys = HashMap<Int, Float>()
    private var downTime = 0L

    fun isDown(id: Int) = id in phys

    fun down(id: Int, x: Float, y: Float) {
        if (id in phys) { move(id, x, y); return }
        val p = (0..9).firstOrNull { it !in ids } ?: return // đã đủ 10 ngón
        phys[id] = p
        if (ids.isEmpty()) downTime = SystemClock.uptimeMillis()
        ids.add(p); xs[p] = x; ys[p] = y
        val idx = ids.indexOf(p)
        send(
            if (ids.size == 1) MotionEvent.ACTION_DOWN
            else MotionEvent.ACTION_POINTER_DOWN or (idx shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        )
    }

    fun move(id: Int, x: Float, y: Float) {
        val p = phys[id] ?: return
        xs[p] = x; ys[p] = y
        send(MotionEvent.ACTION_MOVE)
    }

    fun up(id: Int) {
        val p = phys.remove(id) ?: return
        val idx = ids.indexOf(p)
        send(
            if (ids.size == 1) MotionEvent.ACTION_UP
            else MotionEvent.ACTION_POINTER_UP or (idx shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        )
        ids.removeAt(idx); xs.remove(p); ys.remove(p)
    }

    fun upAll() {
        for (id in phys.keys.toList()) up(id)
    }

    private fun send(action: Int) {
        val n = ids.size
        val props = Array(n) { i ->
            MotionEvent.PointerProperties().apply { id = ids[i]; toolType = MotionEvent.TOOL_TYPE_FINGER }
        }
        val coords = Array(n) { i ->
            MotionEvent.PointerCoords().apply {
                x = xs[ids[i]]!!; y = ys[ids[i]]!!; pressure = 1f; size = 1f
            }
        }
        val ev = MotionEvent.obtain(
            downTime, SystemClock.uptimeMillis(), action, n, props, coords,
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0
        )
        try {
            inject.invoke(target, ev, 0) // 0 = async
        } finally {
            ev.recycle()
        }
    }
}

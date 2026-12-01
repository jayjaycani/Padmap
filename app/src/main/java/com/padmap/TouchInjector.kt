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

    private val ids = ArrayList<Int>()
    private val xs = HashMap<Int, Float>()
    private val ys = HashMap<Int, Float>()
    private var downTime = 0L

    fun isDown(id: Int) = id in ids

    fun down(id: Int, x: Float, y: Float) {
        if (id in ids) { move(id, x, y); return }
        if (ids.isEmpty()) downTime = SystemClock.uptimeMillis()
        ids.add(id); xs[id] = x; ys[id] = y
        val idx = ids.indexOf(id)
        send(
            if (ids.size == 1) MotionEvent.ACTION_DOWN
            else MotionEvent.ACTION_POINTER_DOWN or (idx shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        )
    }

    fun move(id: Int, x: Float, y: Float) {
        if (id !in ids) return
        xs[id] = x; ys[id] = y
        send(MotionEvent.ACTION_MOVE)
    }

    fun up(id: Int) {
        if (id !in ids) return
        val idx = ids.indexOf(id)
        send(
            if (ids.size == 1) MotionEvent.ACTION_UP
            else MotionEvent.ACTION_POINTER_UP or (idx shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        )
        ids.removeAt(idx); xs.remove(id); ys.remove(id)
    }

    fun upAll() {
        for (id in ids.toList()) up(id)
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

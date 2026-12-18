package com.padmap

import android.os.SystemClock
import android.view.InputDevice
import org.json.JSONObject
import kotlin.concurrent.thread
import kotlin.math.abs

/**
 * Chạy trong phần chạy nền (quyền shell).
 *
 * 1. Giấu tay cầm khỏi game: tắt thiết bị ở tầng Android (game không thấy tay cầm nên giữ điều khiển cảm ứng),
 *    còn PadMap vẫn đọc tay cầm trực tiếp từ /dev/input.
 * 2. Tự đá AI liên tục: chụp màn hình vài giây một lần; thấy đúng màn đã đánh dấu (màu tại điểm khớp) thì chạm vào đó.
 */
class AutoPlay(private val inj: TouchInjector, private val log: (String) -> Unit) {

    // ---------- Giấu tay cầm ----------

    private val hidden = ArrayList<Int>()

    private fun inputManager(): Any? = try {
        Class.forName("android.hardware.input.InputManagerGlobal").getMethod("getInstance").invoke(null)
    } catch (_: Throwable) {
        try { Class.forName("android.hardware.input.InputManager").getMethod("getInstance").invoke(null) } catch (_: Throwable) { null }
    }

    private fun setEnabled(id: Int, on: Boolean): Boolean {
        val im = inputManager() ?: return false
        return try {
            im.javaClass.getMethod(if (on) "enableInputDevice" else "disableInputDevice", Int::class.javaPrimitiveType).invoke(im, id); true
        } catch (e: Throwable) { log("Không giấu được tay cầm: ${e.cause ?: e}"); false }
    }

    /** Tắt tay cầm có tên [name] ở tầng Android. */
    @Synchronized fun hidePad(name: String) {
        if (hidden.isNotEmpty()) return
        for (id in InputDevice.getDeviceIds()) {
            val d = InputDevice.getDevice(id) ?: continue
            val pad = d.sources and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD ||
                d.sources and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK
            if (pad && (d.name.contains(name, true) || name.contains(d.name, true)) && setEnabled(id, false)) hidden.add(id)
        }
        if (hidden.isNotEmpty()) log("► Đã giấu tay cầm khỏi game")
    }

    @Synchronized fun showPad() {
        for (id in hidden) setEnabled(id, true)
        if (hidden.isNotEmpty()) log("Đã trả tay cầm lại cho Android")
        hidden.clear()
    }

    // ---------- Chụp màn hình ----------

    private class Shot(val w: Int, val h: Int, val px: ByteArray, val off: Int) {
        /** Màu trung bình 5x5 quanh (x, y) dạng 0xRRGGBB. */
        fun color(x: Int, y: Int): Int {
            var r = 0; var g = 0; var b = 0; var n = 0
            for (dy in -2..2) for (dx in -2..2) {
                val xx = (x + dx).coerceIn(0, w - 1); val yy = (y + dy).coerceIn(0, h - 1)
                val i = off + (yy * w + xx) * 4
                r += px[i].toInt() and 255; g += px[i + 1].toInt() and 255; b += px[i + 2].toInt() and 255; n++
            }
            return ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
        }
    }

    private fun capture(): Shot? = try {
        val p = ProcessBuilder("screencap").redirectErrorStream(false).start()
        val data = p.inputStream.use { it.readBytes() }
        p.waitFor()
        if (data.size < 16) null else {
            fun int(o: Int) = (data[o].toInt() and 255) or ((data[o + 1].toInt() and 255) shl 8) or
                ((data[o + 2].toInt() and 255) shl 16) or ((data[o + 3].toInt() and 255) shl 24)
            val w = int(0); val h = int(4)
            val off = data.size - w * h * 4 // đầu file 12 hoặc 16 byte tùy bản Android
            if (w <= 0 || h <= 0 || off < 12) null else Shot(w, h, data, off)
        }
    } catch (e: Throwable) { log("Không chụp được màn hình: $e"); null }

    /** Màu tại điểm (tỉ lệ màn hình) – dùng khi người dùng đánh dấu điểm. */
    fun sample(fx: Float, fy: Float): String {
        val s = capture() ?: return "ERR"
        return s.color((fx * s.w).toInt(), (fy * s.h).toInt()).toString()
    }

    // ---------- Tự đá liên tục ----------

    private class P(val fx: Float, val fy: Float, val color: Int, val counts: Boolean)

    @Volatile private var running = false
    @Volatile private var done = 0
    @Volatile private var target = 0
    private var worker: Thread? = null

    private fun close(a: Int, b: Int) = abs((a shr 16 and 255) - (b shr 16 and 255)) +
        abs((a shr 8 and 255) - (b shr 8 and 255)) + abs((a and 255) - (b and 255)) < 50

    private fun tap(x: Float, y: Float) = synchronized(inj) {
        inj.down(40, x, y); SystemClock.sleep(60); inj.up(40)
    }

    fun start(json: String): String {
        stop()
        val j = JSONObject(json)
        val arr = j.optJSONArray("points") ?: return "Chưa có điểm nào"
        val pts = (0 until arr.length()).map { arr.getJSONObject(it) }
            .map { P(it.getDouble("x").toFloat(), it.getDouble("y").toFloat(), it.getInt("color"), it.optBoolean("counts")) }
        if (pts.isEmpty()) return "Chưa có điểm nào"
        target = j.optInt("matches", 5); done = 0; running = true
        worker = thread(name = "autoplay") {
            log("► Tự đá: bắt đầu, $target trận")
            while (running) {
                val s = capture()
                if (s != null) {
                    val hit = pts.firstOrNull { close(s.color((it.fx * s.w).toInt(), (it.fy * s.h).toInt()), it.color) }
                    if (hit != null) {
                        tap(hit.fx * s.w, hit.fy * s.h)
                        if (hit.counts) {
                            done++; log("► Tự đá: xong $done/$target trận")
                            if (done >= target) { running = false; log("► Tự đá: đủ $target trận, dừng"); break }
                        }
                        SystemClock.sleep(3000) // chờ màn chuyển, tránh bấm 2 lần
                        continue
                    }
                }
                SystemClock.sleep(2000)
            }
        }
        return "Đang tự đá: 0/$target trận"
    }

    fun stop() { running = false; worker?.interrupt(); worker = null }

    fun status(): String = if (running) "Đang tự đá: $done/$target trận" else if (done > 0) "Đã dừng sau $done trận" else "Đang tắt"

    fun handle(cmd: String): String {
        val parts = cmd.split(" ", limit = 2)
        return when (parts[0]) {
            "start" -> start(parts.getOrElse(1) { "{}" })
            "stop" -> { stop(); "Đã dừng tự đá" }
            "status" -> status()
            "sample" -> parts.getOrElse(1) { "" }.split(" ").let { sample(it[0].toFloat(), it[1].toFloat()) }
            "hide" -> { hidePad(parts.getOrElse(1) { "" }); if (hidden.isEmpty()) "fail" else "ok" }
            "show" -> { showPad(); "ok" }
            else -> "?"
        }
    }
}

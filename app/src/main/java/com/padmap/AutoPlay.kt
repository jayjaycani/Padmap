package com.padmap

import android.os.SystemClock
import android.util.Base64
import android.view.InputDevice
import org.json.JSONArray
import org.json.JSONObject
import kotlin.concurrent.thread
import kotlin.math.abs

/**
 * Chạy trong phần chạy nền (quyền shell).
 *
 * 1. Giấu tay cầm khỏi game: tắt thiết bị ở tầng Android, PadMap vẫn đọc trực tiếp /dev/input.
 * 2. Tự đá theo quy tắc: chụp màn hình định kỳ; quy tắc nào thấy đúng mẫu ảnh (so một lưới màu nhỏ,
 *    không phụ thuộc độ phân giải) thì làm hành động của quy tắc đó: chạm / chạm liên tục tới khi hết / vuốt.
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

    // ---------- Chụp màn hình + so mẫu ----------

    private class Shot(val w: Int, val h: Int, val px: ByteArray, val off: Int) {
        fun at(x: Int, y: Int, k: Int) = px[off + (y.coerceIn(0, h - 1) * w + x.coerceIn(0, w - 1)) * 4 + k].toInt() and 255
    }

    private fun capture(): Shot? = try {
        val p = ProcessBuilder("screencap").start()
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

    /** Lưới màu gw x gh của vùng (x, y, w, h) theo tỉ lệ màn hình. Mỗi ô lấy trung bình 9 điểm. */
    private fun sample(s: Shot, x: Double, y: Double, w: Double, h: Double, gw: Int, gh: Int): ByteArray {
        val out = ByteArray(gw * gh * 3)
        val cw = w * s.w / gw; val ch = h * s.h / gh
        var n = 0
        for (j in 0 until gh) for (i in 0 until gw) {
            val cx = (x + (i + 0.5) / gw * w) * s.w; val cy = (y + (j + 0.5) / gh * h) * s.h
            var r = 0; var g = 0; var b = 0
            for (dy in -1..1) for (dx in -1..1) {
                val px = (cx + dx * cw / 4).toInt(); val py = (cy + dy * ch / 4).toInt()
                r += s.at(px, py, 0); g += s.at(px, py, 1); b += s.at(px, py, 2)
            }
            out[n++] = (r / 9).toByte(); out[n++] = (g / 9).toByte(); out[n++] = (b / 9).toByte()
        }
        return out
    }

    /** So sau khi trừ màu trung bình (bỏ qua nền đổi sáng/tối, vd chữ trắng trên nền tím đậm nhạt khác nhau). */
    private fun ndiff(a: ByteArray, b: ByteArray): Double {
        val n = a.size / 3; var out = 0.0
        for (k in 0 until 3) {
            var ma = 0.0; var mb = 0.0
            for (i in 0 until n) { ma += a[i * 3 + k].toInt() and 255; mb += b[i * 3 + k].toInt() and 255 }
            ma /= n; mb /= n
            for (i in 0 until n) out += abs(((a[i * 3 + k].toInt() and 255) - ma) - ((b[i * 3 + k].toInt() and 255) - mb))
        }
        return out / a.size
    }

    private fun diff(a: ByteArray, b: ByteArray): Double {
        var sum = 0L
        for (i in a.indices) sum += abs((a[i].toInt() and 255) - (b[i].toInt() and 255))
        return sum.toDouble() / a.size
    }

    /** Cắt mẫu cho quy tắc mới (người dùng vừa khoanh vùng). */
    fun grab(x: Double, y: Double, w: Double, h: Double): String {
        val s = capture() ?: return "ERR"
        val gw = (w * s.w / 16).toInt().coerceIn(4, 24); val gh = (h * s.h / 16).toInt().coerceIn(3, 16)
        val d = sample(s, x, y, w, h, gw, gh)
        return JSONObject().put("gw", gw).put("gh", gh).put("data", Base64.encodeToString(d, Base64.NO_WRAP)).toString()
    }

    // ---------- Quy tắc ----------

    private class Rule(j: JSONObject) {
        val id = j.optString("id", "")
        val name = j.optString("name", "Quy tắc")
        /** Chỉ làm khi lần chạm trước là một trong các quy tắc này (trong afterMs); không thì chạm elseTap (vd nút Back). */
        val after: Set<String>? = j.optJSONArray("after")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }
        val afterMs = j.optLong("afterMs", 90_000)
        val elseTap = j.optJSONArray("elseTap")
        val x = j.getDouble("x"); val y = j.getDouble("y"); val w = j.getDouble("w"); val h = j.getDouble("h")
        val gw = j.getInt("gw"); val gh = j.getInt("gh")
        val data: ByteArray = Base64.decode(j.getString("data"), Base64.DEFAULT)
        val sx0 = j.optDouble("sx0", x); val sx1 = j.optDouble("sx1", x)
        val sy0 = j.optDouble("sy0", y); val sy1 = j.optDouble("sy1", y)
        val norm = j.optBoolean("norm", false)
        /** Làm liên tiếp chừng này lần mà không có bước nào khác chen vào → coi như xong hết, tự dừng. */
        val stopAfter = j.optInt("stopAfter", 0)
        val thr = j.optDouble("thr", 25.0)
        val act = j.optString("act", "tap")
        val tx = j.optDouble("tx", Double.NaN); val ty = j.optDouble("ty", Double.NaN)
        val sw = j.optJSONArray("sw")
        val counts = j.optBoolean("counts", false)
    }

    /** Vị trí khớp (góc trên trái vùng) hoặc null. */
    private fun find(s: Shot, r: Rule): Pair<Double, Double>? {
        val stepX = r.w / r.gw / 2; val stepY = r.h / r.gh / 2
        var best = Double.MAX_VALUE; var bx = r.sx0; var by = r.sy0
        var x = r.sx0
        while (x <= r.sx1 + 1e-9) {
            var y = r.sy0
            while (y <= r.sy1 + 1e-9) {
                val g = sample(s, x, y, r.w, r.h, r.gw, r.gh)
                val d = if (r.norm) ndiff(r.data, g) else diff(r.data, g)
                if (d < best) { best = d; bx = x; by = y }
                y += stepY
            }
            x += stepX
        }
        return if (best <= r.thr) bx to by else null
    }

    private fun tap(x: Float, y: Float) = synchronized(inj) {
        inj.down(40, x, y); SystemClock.sleep(60); inj.up(40)
    }

    private fun swipe(s: Shot, a: JSONArray) = synchronized(inj) {
        val x1 = (a.getDouble(0) * s.w).toFloat(); val y1 = (a.getDouble(1) * s.h).toFloat()
        val x2 = (a.getDouble(2) * s.w).toFloat(); val y2 = (a.getDouble(3) * s.h).toFloat()
        inj.down(41, x1, y1)
        for (k in 1..20) { SystemClock.sleep(20); inj.move(41, x1 + (x2 - x1) * k / 20, y1 + (y2 - y1) * k / 20) }
        SystemClock.sleep(150) // giữ lại chút để danh sách không trôi quá
        inj.up(41)
    }

    @Volatile private var running = false
    @Volatile private var done = 0
    @Volatile private var target = 0
    @Volatile private var last = ""
    @Volatile private var paused = false
    @Volatile private var endMsg = ""
    private var run = 0
    private var lastRuleId = ""
    @Volatile private var away = false
    private var pkg = ""
    private var lastId = ""
    private var lastT = 0L

    @Volatile private var manual = false
    @Volatile private var warn = ""
    private var blackN = 0

    private fun isBlack(s: Shot): Boolean {
        var sum = 0L; var n = 0
        for (j in 1..9) for (i in 1..16) { val x = s.w * i / 17; val y = s.h * j / 10; sum += s.at(x, y, 0) + s.at(x, y, 1) + s.at(x, y, 2); n++ }
        return sum / (n * 3) < 6
    }
    private var worker: Thread? = null

    /**
     * Gói của cửa sổ đang được dùng thật (mCurrentFocus). Màn tắt → "screen-off"; màn khóa → systemui.
     * Không đọc được → null (coi như rời game cho an toàn).
     */
    private fun sh(cmd: String): String = try {
        val p = ProcessBuilder("sh", "-c", cmd).start()
        p.inputStream.bufferedReader().readText().also { p.waitFor() }
    } catch (_: Throwable) { "" }

    /** app = app đang được focus (bỏ qua cửa sổ nổi như thanh quay màn, bàn phím); cur = cửa sổ đang focus. */
    private class Focus(val app: String?, val cur: String?, val screenOff: Boolean)

    private fun focus(): Focus {
        val power = sh("dumpsys power | grep -m1 'mWakefulness='")
        if (power.contains("mWakefulness=") && !power.contains("mWakefulness=Awake")) return Focus(null, null, true)
        var out = sh("dumpsys window displays | grep -E 'mCurrentFocus=|mFocusedApp='")
        if (!out.contains("mFocusedApp=") && !out.contains("mCurrentFocus=")) out = sh("dumpsys window | grep -E 'mCurrentFocus=|mFocusedApp='")
        var app = Regex("""mFocusedApp=.*?ActivityRecord\{\S+ u\d+ ([\w.]+)/""").find(out)?.groupValues?.get(1)
        val cur = Regex("""mCurrentFocus=Window\{\S+ u\d+ ([^}\s]+)""").find(out)?.groupValues?.get(1)
        if (app == null && cur != null && cur.contains("/")) app = cur.substringBefore("/")
        if (app == null) app = Regex(""" u\d+ ([\w.]+)/""").find(sh("dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity'"))?.groupValues?.get(1)
        return Focus(app, cur, false)
    }

    private fun isAway(): Boolean {
        if (pkg.isEmpty()) return false
        val f = focus()
        if (f.screenOff) return true
        val c = f.cur.orEmpty()
        if (c.contains("NotificationShade") || c.contains("Keyguard") || c.contains("StatusBar") || c.contains("ShadeWindow")) return true
        return f.app != pkg
    }

    fun start(json: String): String {
        stop()
        val j = JSONObject(json)
        val arr = j.optJSONArray("rules") ?: JSONArray()
        val rules = (0 until arr.length()).map { arr.getJSONObject(it) }.filter { it.optBoolean("on", true) }
            .mapNotNull { try { Rule(it) } catch (_: Throwable) { null } }
        if (rules.isEmpty()) return "Chưa có quy tắc nào đang bật"
        target = j.optInt("matches", 0); done = 0; last = ""; running = true; paused = false; away = false
        endMsg = ""; run = 0; lastRuleId = ""
        pkg = j.optString("pkg", ""); lastId = ""; lastT = 0L
        manual = j.optBoolean("manual", false)
        if (manual) { pkg = ""; paused = true } // thủ công: chờ người dùng vào game rồi bấm Tiếp tục
        val gapMs = j.optLong("countGapMs", 120_000)
        worker = thread(name = "autoplay") {
            log("► Tự đá: bắt đầu, " + (if (target > 0) "$target trận" else "không giới hạn") + ", ${rules.size} quy tắc")
            var lastCount = 0L
            try {
                while (running) {
                    if (pkg.isNotEmpty()) {
                        val wasAway = away
                        away = isAway()
                        if (away != wasAway) log(if (away) "Tự đá: rời game → tạm dừng" else "Tự đá: vào lại game")
                    }
                    if (paused || away) { SystemClock.sleep(1000); continue }
                    val s = capture()
                    if (s != null) {
                        if (isBlack(s)) { blackN++; if (blackN == 8) { warn = "Không nhìn được màn hình game (màn đen). Game có thể đang chặn chụp màn hình, vd nằm trong Thư mục bảo mật."; log("Tự đá: $warn") } }
                        else { blackN = 0; warn = "" }
                    }
                    val hit = s?.let { sh -> rules.firstNotNullOfOrNull { r -> find(sh, r)?.let { r to it } } }
                    if (s == null || hit == null) { SystemClock.sleep(1500); continue }
                    val (r, pos) = hit
                    val (fx, fy) = pos
                    last = r.name
                    val px = if (r.tx.isNaN()) ((fx + r.w / 2) * s.w).toFloat() else (r.tx * s.w).toFloat()
                    val py = if (r.ty.isNaN()) ((fy + r.h / 2) * s.h).toFloat() else (r.ty * s.h).toFloat()
                    val now = SystemClock.uptimeMillis()
                    // Vừa đá xong (không phải vừa bấm Continue/Next) → bấm Back ra danh sách để xem tích xanh
                    if (r.after != null && r.elseTap != null && !(lastId in r.after && now - lastT < r.afterMs)) {
                        tap((r.elseTap.getDouble(0) * s.w).toFloat(), (r.elseTap.getDouble(1) * s.h).toFloat())
                        lastId = "back"; lastT = now; last = "Back (ra danh sách)"
                        log("Tự đá: thấy To Match nhưng trước đó không phải Continue/Next (${lastId.ifEmpty { "chưa có" }}) → Back ra danh sách")
                        SystemClock.sleep(2500); continue
                    }
                    val newMatch = r.counts && now - lastCount > gapMs
                    if (newMatch && target > 0 && done >= target) { log("► Tự đá: đủ $target trận"); endMsg = "Đã đá đủ $target trận"; running = false; break }
                    run = if (r.id == lastRuleId) run + 1 else 1
                    lastRuleId = r.id
                    if (r.stopAfter > 0 && run > r.stopAfter) { log("► Tự đá: hết sự kiện"); endMsg = "Đã xong hết sự kiện"; running = false; break }
                    val prevId = lastId
                    lastId = r.id; lastT = now
                    when (r.act) {
                        "swipe" -> r.sw?.let { swipe(s, it) }
                        "repeat" -> {
                            // chạm liên tục tới khi mẫu biến mất (tối đa ~40 lần)
                            var k = 0
                            while (running && k < 40) {
                                tap(px, py); SystemClock.sleep(450); k++
                                val s2 = capture() ?: break
                                if (find(s2, r) == null) break
                            }
                        }
                        else -> tap(px, py)
                    }
                    log("Tự đá: ${r.name}" + if (r.id == "tomatch") " (trước đó: ${prevId.ifEmpty { "chưa có" }})" else "")
                    if (newMatch) { lastCount = now; done++; log("► Tự đá: vào trận $done/$target") }
                    SystemClock.sleep(if (r.act == "swipe") 1500 else 2500)
                }
            } catch (_: InterruptedException) {}
            log("► Tự đá: đã dừng")
        }
        return "Đang tự đá"
    }

    fun stop() { running = false; paused = false; worker?.interrupt(); worker = null }

    /** Cho nút nổi: {"st":"run|pause|away|off","done":n,"target":n,"last":"..."} */
    fun state(): String {
        if (running && pkg.isNotEmpty()) away = isAway() // đọc tươi, không dùng kết quả cũ của vòng chạy
        return JSONObject().put("st", when {
        !running -> "off"; away -> "away"; paused -> "pause"; else -> "run"
    }).put("done", done).put("target", target).put("last", last).put("end", endMsg).put("warn", warn).toString()
    }

    private fun resume(): String {
        if (manual) {
            // thủ công: game nào đang mở lúc bấm Tiếp tục thì theo dõi game đó (hỗ trợ bản nhân bản)
            val t = focus().app
            if (t != null && !t.startsWith("com.padmap") && t != "com.android.systemui") { pkg = t; log("Tự đá: theo dõi $t") }
            lastId = ""; lastT = 0L
        }
        paused = false
        return "ok"
    }

    fun status(): String = when {
        running -> "Đang tự đá: trận $done" + (if (target > 0) "/$target" else "") + if (last.isNotEmpty()) " · vừa làm: $last" else ""
        endMsg.isNotEmpty() -> "$endMsg ($done trận)"
        done > 0 -> "Đã dừng sau $done trận"
        else -> "Đang tắt"
    }

    fun handle(cmd: String): String {
        val parts = cmd.split(" ", limit = 2)
        val arg = parts.getOrElse(1) { "" }
        return when (parts[0]) {
            "start" -> start(arg.ifEmpty { "{}" })
            "stop" -> { stop(); "Đã dừng tự đá" }
            "status" -> status()
            "state" -> state()
            "pause" -> { paused = true; "ok" }
            "resume" -> resume()
            "grab" -> arg.split(" ").map { it.toDouble() }.let { grab(it[0], it[1], it[2], it[3]) }
            "hide" -> { hidePad(arg); if (hidden.isEmpty()) "fail" else "ok" }
            "show" -> { showPad(); "ok" }
            else -> "?"
        }
    }
}

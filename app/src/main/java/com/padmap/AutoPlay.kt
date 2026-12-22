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
            scrW = w; scrH = h
            if (w <= 0 || h <= 0 || off < 12) null else Shot(w, h, data, off)
        }
    } catch (e: Throwable) { log("Không chụp được màn hình: $e"); null }

    /** Lưới màu gw x gh của vùng (x, y, w, h) tính bằng điểm ảnh. Mỗi ô lấy trung bình 9 điểm. */
    private fun samplePx(s: Shot, x: Double, y: Double, w: Double, h: Double, gw: Int, gh: Int): IntArray {
        val out = IntArray(gw * gh * 3)
        val cw = w / gw; val ch = h / gh
        var n = 0
        for (j in 0 until gh) for (i in 0 until gw) {
            val cx = x + (i + 0.5) * cw; val cy = y + (j + 0.5) * ch
            var r = 0; var g = 0; var b = 0
            for (dy in -1..1) for (dx in -1..1) {
                val px = (cx + dx * cw / 4).toInt(); val py = (cy + dy * ch / 4).toInt()
                r += s.at(px, py, 0); g += s.at(px, py, 1); b += s.at(px, py, 2)
            }
            out[n++] = r / 9; out[n++] = g / 9; out[n++] = b / 9
        }
        return out
    }

    private fun score(t: IntArray, g: IntArray, norm: Boolean): Double {
        val n = t.size / 3; var out = 0.0
        for (k in 0 until 3) {
            var mt = 0.0; var mg = 0.0
            if (norm) { for (i in 0 until n) { mt += t[i * 3 + k]; mg += g[i * 3 + k] }; mt /= n; mg /= n }
            for (i in 0 until n) out += abs((t[i * 3 + k] - mt) - (g[i * 3 + k] - mg))
        }
        return out / t.size
    }

    /** Ảnh thu nhỏ (cao ~360 điểm) để dò thô nhanh trên cả vùng rộng. */
    private class Small(s: Shot) {
        val f = maxOf(1, Math.round(s.h / 360.0).toInt())
        val w = s.w / f; val h = s.h / f
        val r = IntArray(w * h); val g = IntArray(w * h); val b = IntArray(w * h)
        init {
            val ff = f * f
            for (y in 0 until h) for (x in 0 until w) {
                var sr = 0; var sg = 0; var sb = 0
                for (yy in 0 until f) {
                    var o = s.off + ((y * f + yy) * s.w + x * f) * 4
                    for (xx in 0 until f) {
                        sr += s.px[o].toInt() and 255; sg += s.px[o + 1].toInt() and 255; sb += s.px[o + 2].toInt() and 255; o += 4
                    }
                }
                val i = y * w + x; r[i] = sr / ff; g[i] = sg / ff; b[i] = sb / ff
            }
        }
    }

    /** Cắt mẫu cho quy tắc mới (người dùng vừa khoanh vùng). Kích thước tính theo chiều cao màn hình để không méo. */
    fun grab(x: Double, y: Double, w: Double, h: Double): String {
        val s = capture() ?: return "ERR"
        val gw = (w * s.w / 16).toInt().coerceIn(4, 24); val gh = (h * s.h / 16).toInt().coerceIn(3, 16)
        val d = samplePx(s, x * s.w, y * s.h, w * s.w, h * s.h, gw, gh)
        val cx = x + w / 2; val cy = y + h / 2
        return JSONObject().put("gw", gw).put("gh", gh)
            .put("data", Base64.encodeToString(ByteArray(d.size) { d[it].toByte() }, Base64.NO_WRAP))
            .put("wh", w * s.w / s.h).put("hh", h)
            .put("region", JSONArray(listOf(cx - 0.08, cy - 0.08, cx + 0.08, cy + 0.08))).toString()
    }

    // ---------- Quy tắc ----------

    private class Rule(j: JSONObject) {
        val id = j.optString("id", "")
        val name = j.optString("name", "Quy tắc")
        /** Chỉ làm khi lần chạm trước là một trong các quy tắc này (trong afterMs); không thì bấm elseRule / elseTap (nút Back). */
        val after: Set<String>? = j.optJSONArray("after")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }
        val afterMs = j.optLong("afterMs", 90_000)
        val elseTap = j.optJSONArray("elseTap")
        val elseRule = j.optString("elseRule", "")
        val helper = j.optBoolean("helper", false)
        /** Chỉ làm khi trên màn cũng thấy một trong các bước này (vd vuốt thẻ chỉ khi đang ở danh sách sự kiện). */
        val requires: List<String>? = j.optJSONArray("requires")?.let { a -> (0 until a.length()).map { a.getString(it) } }
        /** Bước chỉ nhận bằng đọc chữ (không có mẫu hình): vòng nhận hình bỏ qua. */
        val ocrOnly = j.optBoolean("ocr", false) && !j.has("data")
        val gw = j.optInt("gw", 1); val gh = j.optInt("gh", 1)
        val data: IntArray = Base64.decode(j.optString("data", ""), Base64.DEFAULT).let { d -> IntArray(d.size) { d[it].toInt() and 255 } }
        // Mẫu mới: kích thước theo chiều cao màn (wh, hh) + vùng tìm tâm (region). Mẫu cũ: x, y, w, h theo tỉ lệ màn.
        val newFmt = j.has("wh")
        val wh = j.optDouble("wh", 0.0); val hh = j.optDouble("hh", 0.0)
        val region: DoubleArray = j.optJSONArray("region")?.let { a -> DoubleArray(4) { a.getDouble(it) } } ?: run {
            val x = j.optDouble("x"); val y = j.optDouble("y"); val w = j.optDouble("w"); val h = j.optDouble("h")
            doubleArrayOf(j.optDouble("sx0", x) + w / 2 - 0.01, j.optDouble("sy0", y) + h / 2 - 0.01,
                j.optDouble("sx1", x) + w / 2 + 0.01, j.optDouble("sy1", y) + h / 2 + 0.01)
        }
        val oldW = j.optDouble("w", 0.0); val oldH = j.optDouble("h", 0.0)
        /** Nút trên thẻ sự kiện: bỏ qua nếu góc trên phải của thẻ có tích (dx, dy, bán kính theo chiều cao màn). */
        val noTick: DoubleArray? = j.optJSONArray("noTick")?.let { a -> DoubleArray(3) { a.getDouble(it) } }
        val norm = j.optBoolean("norm", false)
        /** Làm liên tiếp chừng này lần mà không có bước nào khác chen vào → coi như xong hết, tự dừng. */
        val stopAfter = j.optInt("stopAfter", 0)
        val thr = j.optDouble("thr", 25.0)
        val act = j.optString("act", "tap")
        val tx = j.optDouble("tx", Double.NaN); val ty = j.optDouble("ty", Double.NaN)
        val sw = j.optJSONArray("sw")
        val counts = j.optBoolean("counts", false)

        fun pw(s: Shot) = if (newFmt) wh * s.h else oldW * s.w
        fun ph(s: Shot) = if (newFmt) hh * s.h else oldH * s.h
    }

    /** Một chỗ khớp: góc trên trái + kích thước (điểm ảnh). */
    private class Hit(val score: Double, val x: Double, val y: Double, val w: Double, val h: Double) {
        val cx get() = x + w / 2
        val cy get() = y + h / 2
    }

    /** Tìm mọi chỗ khớp trong vùng của quy tắc: dò thô trên ảnh nhỏ rồi so kỹ ở độ phân giải gốc. Sắp từ trái sang phải. */
    private fun findAll(s: Shot, sm: Small, r: Rule, maxN: Int): List<Hit> {
        val f = sm.f
        val pw = r.pw(s); val ph = r.ph(s)
        val tw = pw / f; val th = ph / f
        if (tw < 2 || th < 2) return emptyList()
        val x0 = maxOf(0, (r.region[0] * sm.w - tw / 2).toInt()); val x1 = minOf(sm.w - tw.toInt() - 1, (r.region[2] * sm.w - tw / 2).toInt())
        val y0 = maxOf(0, (r.region[1] * sm.h - th / 2).toInt()); val y1 = minOf(sm.h - th.toInt() - 1, (r.region[3] * sm.h - th / 2).toInt())
        if (x1 < x0 || y1 < y0) return emptyList()
        val n = r.gw * r.gh
        val ox = IntArray(n); val oy = IntArray(n)
        for (j in 0 until r.gh) for (i in 0 until r.gw) { ox[j * r.gw + i] = ((i + 0.5) * tw / r.gw).toInt(); oy[j * r.gw + i] = ((j + 0.5) * th / r.gh).toInt() }
        val t = r.data
        var tmr = 0.0; var tmg = 0.0; var tmb = 0.0
        if (r.norm) { for (k in 0 until n) { tmr += t[k * 3]; tmg += t[k * 3 + 1]; tmb += t[k * 3 + 2] }; tmr /= n; tmg /= n; tmb /= n }
        val coarse = r.thr * 1.8 + 4
        var limit = coarse * n * 3
        val cs = ArrayList<DoubleArray>()
        for (y in y0..y1) for (x in x0..x1) {
            var sum = 0.0
            if (!r.norm) {
                var k = 0
                while (k < n) {
                    val i = (y + oy[k]) * sm.w + x + ox[k]
                    sum += abs(sm.r[i] - t[k * 3]) + abs(sm.g[i] - t[k * 3 + 1]) + abs(sm.b[i] - t[k * 3 + 2])
                    if (sum > limit) break
                    k++
                }
            } else {
                var gr = 0.0; var gg = 0.0; var gb = 0.0
                for (k in 0 until n) { val i = (y + oy[k]) * sm.w + x + ox[k]; gr += sm.r[i]; gg += sm.g[i]; gb += sm.b[i] }
                gr /= n; gg /= n; gb /= n
                for (k in 0 until n) {
                    val i = (y + oy[k]) * sm.w + x + ox[k]
                    sum += abs((sm.r[i] - gr) - (t[k * 3] - tmr)) + abs((sm.g[i] - gg) - (t[k * 3 + 1] - tmg)) + abs((sm.b[i] - gb) - (t[k * 3 + 2] - tmb))
                }
            }
            if (sum <= limit) {
                cs.add(doubleArrayOf(sum / (n * 3), x.toDouble(), y.toDouble()))
                if (cs.size >= 3000) { // giữ 600 chỗ giống nhất, siết ngưỡng dò thô theo đó
                    cs.sortBy { it[0] }
                    while (cs.size > 600) cs.removeAt(cs.size - 1)
                    limit = cs.last()[0] * n * 3
                }
            }
        }
        cs.sortBy { it[0] }
        val picked = ArrayList<DoubleArray>()
        for (c in cs) {
            if (picked.size >= maxN * 3) break
            if (picked.any { abs(it[1] - c[1]) < tw / 2 && abs(it[2] - c[2]) < th / 2 }) continue
            picked.add(c)
        }
        val out = ArrayList<Hit>()
        val offs = doubleArrayOf(-1.0, -0.5, 0.0, 0.5, 1.0)
        for (c in picked) {
            var best = Double.MAX_VALUE; var bx = 0.0; var by = 0.0
            for (dy in offs) for (dx in offs) {
                val x = (c[1] + dx) * f; val y = (c[2] + dy) * f
                val sc = score(t, samplePx(s, x, y, pw, ph, r.gw, r.gh), r.norm)
                if (sc < best) { best = sc; bx = x; by = y }
            }
            if (best <= r.thr) out.add(Hit(best, bx, by, pw, ph))
        }
        out.sortBy { it.x }
        return out.take(maxN)
    }

    private var scrW = 0; private var scrH = 0
    private fun tap(x0: Float, y0: Float) = synchronized(inj) {
        var x = x0; var y = y0
        if (x < 0 || y < 0) { // vị trí cố định theo tỉ lệ (tx, ty) của bước, khi lệnh đến từ bộ đọc chữ
            val r = curById[lastId]; if (scrW == 0) capture()
            if (r != null && !r.tx.isNaN()) x = (r.tx * scrW).toFloat()
            if (r != null && !r.ty.isNaN()) y = (r.ty * scrH).toFloat()
        }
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

    // ---- Chống kẹt / văng game / giảm sáng ----
    /** Lần cuối có hành động (hoặc vừa bắt đầu / vào lại game). */
    @Volatile private var lastActT = 0L
    /** 0 = bình thường, 1 = thử bấm chữ thoát (Close, OK…), 2 = đã bấm phím Back, 3 = báo kẹt. */
    @Volatile private var stuck = 0
    private var stuckAt = 0L
    private var rescueN = 0
    private var startWall = 0L
    @Volatile private var endWall = 0L
    private var relaunchN = 0
    private var gameUser = 0
    private var awayAt = 0L
    private var crashCheck = false
    private var dim = false
    private var dimmed = false
    private val brightFile = java.io.File("/data/local/tmp/padmap_bright")

    private fun setDim(on: Boolean) {
        if (on == dimmed) return
        try {
            if (on) {
                val b = sh("settings get system screen_brightness").trim(); val m = sh("settings get system screen_brightness_mode").trim()
                if (!brightFile.exists()) brightFile.writeText("$b $m")
                sh("settings put system screen_brightness_mode 0; settings put system screen_brightness 4")
            } else restoreBright()
            dimmed = on
        } catch (_: Throwable) {}
    }

    /** Trả độ sáng cũ (cả khi lần trước phần chạy nền bị tắt giữa chừng). */
    fun restoreBright() {
        try {
            if (!brightFile.exists()) return
            val p = brightFile.readText().trim().split(" ")
            if (p.getOrNull(0)?.toIntOrNull() != null) sh("settings put system screen_brightness ${p[0]}")
            if (p.getOrNull(1)?.toIntOrNull() != null) sh("settings put system screen_brightness_mode ${p[1]}")
            brightFile.delete()
        } catch (_: Throwable) {}
        dimmed = false
    }

    private fun gameAlive(): Boolean = pkg.isEmpty() || sh("pidof $pkg").isNotBlank()

    /** Mở lại game (đúng người dùng: máy chính / Thư mục bảo mật / bản nhân bản). */
    private fun relaunch() {
        val comp = sh("cmd package resolve-activity --brief --user $gameUser -c android.intent.category.LAUNCHER $pkg").trim().lines().lastOrNull()?.trim().orEmpty()
        if (comp.contains("/")) sh("am start --user $gameUser -n $comp")
        else sh("monkey -p $pkg -c android.intent.category.LAUNCHER 1")
    }

    /** Thời gian tối đa đứng yên trước khi coi là kẹt: trong trận lâu hơn nhiều. */
    private fun stuckLimit(): Long = if (lastId == "tomatch" || lastId == "skip" || lastId == "replay") 20 * 60_000L else 3 * 60_000L

    private fun checkStuck() {
        val now = SystemClock.uptimeMillis()
        if (lastActT == 0L) lastActT = now
        val idle = now - lastActT
        when {
            stuck == 0 && idle > stuckLimit() -> { stuck = 1; stuckAt = now; rescueN = 0; log("Tự đá: đứng yên ${idle / 1000}s → thử bấm chữ thoát (Close / OK / Retry…)") }
            stuck == 1 && (now - stuckAt > 45_000 || rescueN >= 3) -> {
                stuck = 2; stuckAt = now; sh("input keyevent 4"); log("Tự đá: vẫn kẹt → bấm phím Back")
            }
            stuck == 2 && now - stuckAt > 60_000 -> {
                stuck = 3; stuckAt = now
                warn = "Có vẻ bị kẹt ở một màn lạ. Vào xem giúp, PadMap vẫn đang chờ."; log("Tự đá: $warn")
            }
            stuck == 3 && now - stuckAt > 5 * 60_000 -> { stuck = 1; stuckAt = now; rescueN = 0 } // thử lại vòng gỡ kẹt
        }
    }

    private fun acted() {
        lastActT = SystemClock.uptimeMillis()
        if (stuck != 0) { if (stuck == 3) warn = ""; log("Tự đá: hết kẹt") }
        stuck = 0; rescueN = 0
    }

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
    private class Focus(val app: String?, val cur: String?, val screenOff: Boolean, val user: Int = 0)

    private fun focus(): Focus {
        val power = sh("dumpsys power | grep -m1 'mWakefulness='")
        if (power.contains("mWakefulness=") && !power.contains("mWakefulness=Awake")) return Focus(null, null, true)
        var out = sh("dumpsys window displays | grep -E 'mCurrentFocus=|mFocusedApp='")
        if (!out.contains("mFocusedApp=") && !out.contains("mCurrentFocus=")) out = sh("dumpsys window | grep -E 'mCurrentFocus=|mFocusedApp='")
        val m = Regex("""mFocusedApp=.*?ActivityRecord\{\S+ u(\d+) ([\w.]+)/""").find(out)
        var app = m?.groupValues?.get(2)
        val user = m?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val cur = Regex("""mCurrentFocus=Window\{\S+ u\d+ ([^}\s]+)""").find(out)?.groupValues?.get(1)
        if (app == null && cur != null && cur.contains("/")) app = cur.substringBefore("/")
        if (app == null) app = Regex(""" u\d+ ([\w.]+)/""").find(sh("dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity'"))?.groupValues?.get(1)
        return Focus(app, cur, false, user)
    }

    private fun isAway(): Boolean {
        if (pkg.isEmpty()) return false
        val f = focus()
        if (f.screenOff) return true
        val c = f.cur.orEmpty()
        if (c.contains("NotificationShade") || c.contains("Keyguard") || c.contains("StatusBar") || c.contains("ShadeWindow")) return true
        if (f.app == pkg) gameUser = f.user
        return f.app != pkg
    }

    /** App đang mở (cho tự bật map khi mở game). "off" = màn tắt, "shade" = đang kéo thông báo / khóa màn. */
    fun foreground(): String {
        val f = focus()
        if (f.screenOff) return "off"
        val c = f.cur.orEmpty()
        if (c.contains("NotificationShade") || c.contains("Keyguard") || c.contains("StatusBar") || c.contains("ShadeWindow")) return "shade"
        return f.app ?: ""
    }

    private var curRules: List<Rule> = emptyList()
    private var curById: Map<String, Rule> = emptyMap()
    private var lastCount = 0L
    private var gapMs = 120_000L
    /** Không cho 2 hành động chồng nhau (vòng nhận hình + lệnh từ bộ đọc chữ). */
    private val actLock = Any()
    @Volatile private var busyUntil = 0L

    /** Kết quả: 0 = đã làm, 1 = đã bấm Back, -1 = dừng hẳn. */
    private fun act(r: Rule, px: Float, py: Float, s: Shot?, sm: Small?): Int = synchronized(actLock) {
        last = r.name
        acted()
        val now = SystemClock.uptimeMillis()
        // Vừa đá xong (không phải vừa bấm Continue/Next) → bấm Back ra danh sách để xem tích xanh
        if (r.after != null && (r.elseTap != null || r.elseRule.isNotEmpty()) && !(lastId in r.after && now - lastT < r.afterMs)) {
            val sh = s ?: capture()
            val back = if (sh != null) curById[r.elseRule]?.let { findAll(sh, sm ?: Small(sh), it, 1).firstOrNull() } else null
            if (back != null) tap(back.cx.toFloat(), back.cy.toFloat())
            else if (r.elseTap != null && sh != null) tap((r.elseTap.getDouble(0) * sh.w).toFloat(), (r.elseTap.getDouble(1) * sh.h).toFloat())
            log("Tự đá: thấy To Match nhưng trước đó không phải Continue/Next (${lastId.ifEmpty { "chưa có" }}) → Back ra danh sách")
            lastId = "back"; lastT = now; last = "Back (ra danh sách)"
            busyUntil = now + 2500
            return 1
        }
        val newMatch = r.counts && now - lastCount > gapMs
        if (newMatch && target > 0 && done >= target) { log("► Tự đá: đủ $target trận"); endMsg = "Đã đá đủ $target trận"; running = false; return -1 }
        run = if (r.id == lastRuleId) run + 1 else 1
        lastRuleId = r.id
        if (r.stopAfter > 0 && run > r.stopAfter) { log("► Tự đá: hết sự kiện"); endMsg = "Đã xong hết sự kiện"; running = false; return -1 }
        val prevId = lastId
        lastId = r.id; lastT = now
        when (r.act) {
            "swipe" -> if (s != null) r.sw?.let { swipe(s, it) }
            "repeat" -> {
                // chạm liên tục tới khi hết (tối đa ~40 lần). Bước đọc chữ (không có mẫu hình) thì chạm 6 lần.
                var k = 0
                while (running && k < 40) {
                    tap(px, py); SystemClock.sleep(450); k++
                    if (r.ocrOnly) { if (k >= 6) break; continue }
                    val s2 = capture() ?: break
                    if (findAll(s2, Small(s2), r, 1).isEmpty()) break
                }
            }
            else -> tap(px, py)
        }
        log("Tự đá: ${r.name}" + (if (r.id == "tomatch") " (trước đó: ${prevId.ifEmpty { "chưa có" }})" else "") + if (s == null) " [đọc chữ]" else "")
        if (newMatch) { lastCount = now; done++; log("► Tự đá: vào trận $done/$target") }
        busyUntil = SystemClock.uptimeMillis() + if (r.act == "swipe") 1500 else 2500
        return 0
    }

    /** Bộ đọc chữ (trong app) thấy chữ của bước [id] tại (x, y) điểm ảnh → làm bước đó. */
    private fun hitFromOcr(id: String, x: Float, y: Float): String {
        if (!running || paused || away) return "skip"
        if (SystemClock.uptimeMillis() < busyUntil) return "busy"
        if (id.startsWith("rescue")) {
            // Chữ thoát (Close, OK…) chỉ bấm khi đã đứng yên quá lâu, tránh bấm nhầm lúc bình thường
            if (stuck != 1) return "off"
            synchronized(actLock) { tap(x, y); rescueN++; last = "Gỡ kẹt: bấm \"${id.removePrefix("rescue_")}\""; log("Tự đá: $last"); busyUntil = SystemClock.uptimeMillis() + 3000 }
            return "ok"
        }
        val r = curRules.firstOrNull { it.id == id } ?: return "off"
        val res = act(r, if (r.tx.isNaN()) x else -1f, if (r.ty.isNaN()) y else -1f, null, null)
        return if (res >= 0) "ok" else "stop"
    }

    /** Ảnh màn hình hiện tại (JPEG, base64) cho bộ đọc chữ trong app. */
    private fun shotJpeg(): String {
        val s = capture() ?: return "ERR"
        return try {
            val bmp = android.graphics.Bitmap.createBitmap(s.w, s.h, android.graphics.Bitmap.Config.ARGB_8888)
            bmp.copyPixelsFromBuffer(java.nio.ByteBuffer.wrap(s.px, s.off, s.w * s.h * 4))
            val out = java.io.ByteArrayOutputStream()
            bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, out); bmp.recycle()
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } catch (e: Throwable) { log("Tự đá: không gửi được ảnh màn: $e"); "ERR" }
    }

    fun start(json: String): String {
        stop()
        val j = JSONObject(json)
        val arr = j.optJSONArray("rules") ?: JSONArray()
        val all = (0 until arr.length()).map { arr.getJSONObject(it) }.mapNotNull { j -> try { Rule(j) to j.optBoolean("on", true) } catch (_: Throwable) { null } }
        val byId = all.associate { it.first.id to it.first } // gồm cả bước đang tắt / bước phụ (tích, Back) để tra cứu
        val rules = all.filter { it.second }.map { it.first }
        if (rules.none { !it.helper }) return "Chưa có quy tắc nào đang bật"
        curRules = rules; curById = byId
        target = j.optInt("matches", 0); done = 0; last = ""; running = true; paused = false; away = false
        endMsg = ""; run = 0; lastRuleId = ""; lastCount = 0L; busyUntil = 0L
        pkg = j.optString("pkg", ""); lastId = ""; lastT = 0L
        manual = j.optBoolean("manual", false)
        if (manual) { pkg = ""; paused = true } // thủ công: chờ người dùng vào game rồi bấm Tiếp tục
        gapMs = j.optLong("countGapMs", 120_000)
        dim = j.optBoolean("dim", false); restoreBright()
        lastActT = 0L; stuck = 0; rescueN = 0; relaunchN = 0; crashCheck = false
        startWall = System.currentTimeMillis(); endWall = 0L
        worker = thread(name = "autoplay") {
            log("► Tự đá: bắt đầu, " + (if (target > 0) "$target trận" else "không giới hạn") + ", ${rules.size} quy tắc")
            try {
                while (running) {
                    if (pkg.isNotEmpty()) {
                        val wasAway = away
                        away = isAway()
                        if (away != wasAway) {
                            log(if (away) "Tự đá: rời game → tạm dừng" else "Tự đá: vào lại game")
                            if (away && !paused) { awayAt = SystemClock.uptimeMillis(); crashCheck = true }
                            if (!away) lastActT = SystemClock.uptimeMillis()
                        }
                        // Game văng / tự tắt (tiến trình mất ngay khi rời game) → tự mở lại, tối đa 5 lần
                        if (away && crashCheck) {
                            val since = SystemClock.uptimeMillis() - awayAt
                            if (since > 15_000) crashCheck = false
                            else if (since > 2500 && !focus().screenOff && !gameAlive()) {
                                crashCheck = false
                                if (relaunchN < 5) { relaunchN++; log("Tự đá: game bị văng → mở lại (lần $relaunchN)"); relaunch(); lastActT = SystemClock.uptimeMillis() }
                                else { warn = "Game văng nhiều lần, PadMap không mở lại nữa."; log("Tự đá: $warn") }
                            }
                        }
                    }
                    setDim(dim && !paused && !away)
                    if (paused || away) { SystemClock.sleep(1000); continue }
                    checkStuck()
                    val wait = busyUntil - SystemClock.uptimeMillis()
                    if (wait > 0) { SystemClock.sleep(wait); continue }
                    val s = capture()
                    if (s != null) {
                        if (isBlack(s)) { blackN++; if (blackN == 8) { warn = "Không nhìn được màn hình game (màn đen). Game có thể đang chặn chụp màn hình, vd nằm trong Thư mục bảo mật."; log("Tự đá: $warn") } }
                        else { blackN = 0; warn = "" }
                    }
                    if (s == null) { SystemClock.sleep(1500); continue }
                    val sm = Small(s)
                    var tickCache: List<Hit>? = null
                    fun ticks(): List<Hit> = tickCache ?: (byId["tick"]?.let { findAll(s, sm, it, 10) } ?: emptyList()).also { tickCache = it }
                    var hit: Pair<Rule, Hit>? = null
                    for (r in rules) {
                        if (r.helper || r.ocrOnly) continue
                        val h = if (r.noTick != null) {
                            // nút trên thẻ sự kiện: chọn nút đầu tiên (từ trái) mà thẻ chưa có tích
                            findAll(s, sm, r, 6).firstOrNull { b ->
                                val ex = b.cx + r.noTick[0] * s.h; val ey = b.cy + r.noTick[1] * s.h; val rad = r.noTick[2] * s.h
                                ex < s.w - rad && ticks().none { abs(it.cx - ex) < rad && abs(it.cy - ey) < rad }
                            }
                        } else findAll(s, sm, r, 1).firstOrNull()
                        if (h != null && r.requires != null && r.requires.none { id -> byId[id]?.let { findAll(s, sm, it, 1).isNotEmpty() } == true }) continue
                        if (h != null) { hit = r to h; break }
                    }
                    if (hit == null) { SystemClock.sleep(1500); continue }
                    val (r, hp) = hit
                    if (SystemClock.uptimeMillis() < busyUntil) continue // bộ đọc chữ vừa làm trong lúc dò
                    val px = if (r.tx.isNaN()) hp.cx.toFloat() else (r.tx * s.w).toFloat()
                    val py = if (r.ty.isNaN()) hp.cy.toFloat() else (r.ty * s.h).toFloat()
                    if (act(r, px, py, s, sm) < 0) break
                }
            } catch (_: InterruptedException) {}
            setDim(false)
            endWall = System.currentTimeMillis()
            log("► Tự đá: đã dừng")
        }
        return "Đang tự đá"
    }

    fun stop() {
        running = false; paused = false; worker?.interrupt(); worker = null
        if (dimmed) setDim(false)
        if (endWall == 0L && startWall != 0L) endWall = System.currentTimeMillis()
    }

    /** Cho nút nổi: {"st":"run|pause|away|off","done":n,"target":n,"last":"..."} */
    fun state(): String {
        if (running && pkg.isNotEmpty()) away = isAway() // đọc tươi, không dùng kết quả cũ của vòng chạy
        return JSONObject().put("st", when {
        !running -> "off"; away -> "away"; paused -> "pause"; else -> "run"
    }).put("done", done).put("target", target).put("last", last).put("end", endMsg).put("warn", warn)
        .put("stuck", stuck).put("secs", if (startWall == 0L) 0 else ((if (endWall != 0L) endWall else System.currentTimeMillis()) - startWall) / 1000)
        .put("relaunch", relaunchN).toString()
    }

    private fun resume(): String {
        if (manual) {
            // thủ công: game nào đang mở lúc bấm Tiếp tục thì theo dõi game đó (hỗ trợ bản nhân bản)
            val t = focus().app
            if (t != null && !t.startsWith("com.padmap") && t != "com.android.systemui") { pkg = t; log("Tự đá: theo dõi $t") }
            lastId = ""; lastT = 0L
        }
        paused = false
        lastActT = SystemClock.uptimeMillis(); stuck = 0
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
            "fg" -> foreground()
            "shot" -> shotJpeg()
            "hit" -> arg.split(" ").let { hitFromOcr(it[0], it[1].toFloat(), it[2].toFloat()) }
            "pause" -> { paused = true; "ok" }
            "resume" -> resume()
            "grab" -> arg.split(" ").map { it.toDouble() }.let { grab(it[0], it[1], it[2], it[3]) }
            "hide" -> { hidePad(arg); if (hidden.isEmpty()) "fail" else "ok" }
            "show" -> { showPad(); "ok" }
            else -> "?"
        }
    }
}

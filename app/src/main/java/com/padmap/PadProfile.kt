package com.padmap

import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Mã nút và trục thật của tay cầm đang cắm. Mỗi hãng gửi mã khác nhau (nút Vuông của PlayStation trùng mã với Y của Xbox,
 * cần phải và cò nằm ở trục khác…), nên PadMap đọc đúng bảng phím mà Android đang dùng cho tay cầm đó.
 * Chạy trong tiến trình quyền shell.
 */
class PadProfile(
    val name: String, val vendor: Int, val product: Int, val version: Int,
    /** Tệp bảng phím Android đang dùng, "" nếu phải tự đoán. */
    val layout: String,
    val buttons: Map<Int, String>, val axes: Map<Int, String>,
    /** Trục chạy ngược chiều. */
    val flipped: Set<Int>,
    /** Tên trục theo Android (để màn bấm thử đọc đúng trục đã dạy lại). */
    val axisNames: Map<Int, String>,
) {
    val key get() = key(vendor, product)

    /** Áp phần người dùng tự dạy lại (nút sáng sai chỗ). */
    fun with(cal: JSONObject?): PadProfile {
        if (cal == null) return this
        fun merge(base: Map<Int, String>, o: JSONObject?): Map<Int, String> {
            if (o == null) return base
            val m = LinkedHashMap(base)
            for (n in o.keys()) { val code = o.optInt(n, -1); m.entries.removeAll { it.value == n || it.key == code }; if (code >= 0) m[code] = n }
            return m
        }
        val ax = merge(axes, cal.optJSONObject("axes"))
        val flip = cal.optJSONObject("flip")
        return PadProfile(name, vendor, product, version, layout, merge(buttons, cal.optJSONObject("buttons")), ax,
            ax.filter { (c, n) -> if (flip?.has(n) == true) flip.optBoolean(n) else c in flipped }.keys, axisNames)
    }

    fun toJson(): JSONObject = JSONObject().put("name", name).put("key", key).put("vendor", vendor).put("product", product).put("layout", layout)
        .put("buttons", JSONObject().also { o -> buttons.forEach { (c, n) -> o.put(n, c) } })
        .put("axes", JSONObject().also { o -> axes.forEach { (c, n) -> o.put(n, c) } })
        .put("axisNames", JSONObject().also { o -> axisNames.forEach { (c, n) -> o.put(c.toString(), n) } })

    companion object {
        fun key(vendor: Int, product: Int) = "%04x:%04x".format(vendor, product)

        private val KEYS = mapOf("BUTTON_A" to "a", "BUTTON_B" to "b", "BUTTON_X" to "x", "BUTTON_Y" to "y", "BUTTON_L1" to "lb", "BUTTON_R1" to "rb",
            "BUTTON_L2" to "lt", "BUTTON_R2" to "rt", "BUTTON_THUMBL" to "l3", "BUTTON_THUMBR" to "r3", "BUTTON_SELECT" to "select", "BUTTON_START" to "start",
            "DPAD_UP" to "dup", "DPAD_DOWN" to "ddown", "DPAD_LEFT" to "dleft", "DPAD_RIGHT" to "dright", "BUTTON_C" to "c", "BUTTON_Z" to "z")
        private val AXES = mapOf("X" to "lx", "Y" to "ly", "Z" to "rx", "RZ" to "ry", "LTRIGGER" to "lt", "RTRIGGER" to "rt", "BRAKE" to "lt", "GAS" to "rt",
            "HAT_X" to "hatx", "HAT_Y" to "haty")

        private val cache = HashMap<String, PadProfile>()

        /** Đọc hồ sơ của thiết bị đang mở. [abs]: hàm lấy [min, max, flat, giá trị lúc này] của một trục. */
        fun read(fd: Int, path: String, name: String): PadProfile? {
            val id = Evdev.ids(fd) ?: return null
            val keys = Evdev.codes(fd, Evdev.EV_KEY)?.toSet() ?: return null
            val axes = Evdev.codes(fd, Evdev.EV_ABS)?.toSet() ?: return null
            val ck = "${id.joinToString()}|$name|${keys.size}|${axes.size}"
            cache[ck]?.let { return it }
            val file = androidLayout(path) ?: findLayout(id[1], id[2], id[3], name)
            val text = file?.let { try { File(it).readText() } catch (_: Throwable) { null } }
            val p = build(name, id, file.takeIf { text != null } ?: "", text ?: GENERIC, keys, axes) { Evdev.absInfo(fd, it) }
            if (text != null) cache[ck] = p
            return p
        }

        private class Kl(val keys: Map<Int, String>, val axes: Map<Int, String>, val inverted: Set<Int>)

        private fun num(s: String): Int? = if (s.startsWith("0x") || s.startsWith("0X")) s.drop(2).toIntOrNull(16) else s.toIntOrNull()

        private fun parse(text: String): Kl {
            val k = LinkedHashMap<Int, String>(); val a = LinkedHashMap<Int, String>(); val inv = HashSet<Int>()
            for (line in text.lineSequence()) {
                val t = line.substringBefore('#').trim().split(Regex("\\s+"))
                if (t.size < 3) continue
                when (t[0]) {
                    "key" -> num(t[1])?.let { k[it] = t[2] } // "key usage …" không phải mã nút
                    "axis" -> { val c = num(t[1]) ?: continue
                        when (t[2]) { "invert" -> { t.getOrNull(3)?.let { a[c] = it }; inv.add(c) }; "split" -> {}; else -> a[c] = t[2] } }
                }
            }
            return Kl(k, a, inv)
        }

        internal fun build(name: String, id: IntArray, file: String, text: String, keys: Set<Int>, axes: Set<Int>, info: (Int) -> IntArray?): PadProfile {
            val kl = parse(text)
            val b = LinkedHashMap<Int, String>()
            for ((c, n) in kl.keys) if (c in keys) KEYS[n]?.let { b[c] = it } // hai mã cùng một nút (vd D-pad) thì nhận cả hai
            // Vài tay cầm dùng phím Back / Menu làm Select / Start
            for ((n, to) in listOf("BACK" to "select", "MENU" to "start")) if (to !in b.values) kl.keys.entries.firstOrNull { it.value == n && it.key in keys }?.let { b[it.key] = to }
            // Tay cầm đời cũ (mã joystick 288…299) không có trong bảng phím: theo thứ tự nút phổ biến của DirectInput
            if (b.values.none { it == "a" } && 288 in keys) listOf("x", "a", "b", "y", "lb", "rb", "lt", "rt", "select", "start", "l3", "r3")
                .forEachIndexed { i, n -> if (288 + i in keys && n !in b.values) b[288 + i] = n }

            val a = LinkedHashMap<Int, String>()
            fun code(n: String) = kl.axes.entries.firstOrNull { it.value == n && it.key in axes }?.key
            for ((c, n) in kl.axes) if (c in axes) AXES[n]?.let { if (it !in a.values) a[c] = it }
            // Bảng phím chung không biết đâu là cò, đâu là cần phải: nhìn khoảng giá trị và vị trí lúc để yên
            val rx = code("RX"); val ry = code("RY"); val z = code("Z"); val rz = code("RZ")
            fun rest(c: Int?): Float? { val r = c?.let(info) ?: return null; val span = (r[1] - r[0]).toFloat(); return if (span > 0) (r[3] - r[0]) / span else null }
            /** true = cò, false = cần, null = không chắc. */
            fun trigger(c: Int): Boolean? {
                val r = info(c) ?: return null
                if (r[0] < 0) return false
                if ((code("X")?.let(info)?.get(0) ?: 0) < 0) return true // cần có số âm mà trục này thì không
                val mid = rest(code("X")) ?: return null
                return if (abs(mid - .5f) < .2f) (rest(c) ?: .5f) < .12f else null // cần trái chưa báo vị trí thật thì chưa biết
            }
            if (rx != null && ry != null) {
                fun set(c: Int, n: String) { a.values.removeAll { it == n }; a[c] = n }
                if (z == null || rz == null) { set(rx, "rx"); set(ry, "ry") }
                else if ("lt" !in a.values && "rt" !in a.values) {
                    val tz = trigger(z)
                    if (tz == true || (tz == null && trigger(rx) != true)) { a.remove(z); a.remove(rz); set(rx, "rx"); set(ry, "ry"); set(z, "lt"); set(rz, "rt") }
                    else if (trigger(rx) == true) { set(rx, "lt"); set(ry, "rt") }
                }
            }
            // Bảng phím của máy thiếu nút hay trục nào thì lấy theo bảng chung, không để nút đó thành nút chết
            val g = parse(GENERIC)
            for ((c, n) in g.keys) { val k = KEYS[n] ?: continue; if (c in keys && c !in b && k !in b.values && k != "c" && k != "z") b[c] = k }
            for ((c, n) in g.axes) { val k = AXES[n] ?: continue; if (c in axes && c !in a && k !in a.values) a[c] = k }
            return PadProfile(name, id[1], id[2], id[3], file, b, a, kl.inverted.filter { it in a }.toSet(), kl.axes.filterKeys { it in axes })
        }

        /** Hỏi thẳng Android đang dùng bảng phím nào cho thiết bị này. */
        private fun androidLayout(path: String): String? = try {
            val p = ProcessBuilder("dumpsys", "-t", "3", "input").redirectErrorStream(true).start()
            var cur = ""; var found: String? = null
            p.inputStream.bufferedReader().useLines { ls ->
                for (l in ls) {
                    val t = l.trim()
                    if (t.startsWith("Path: ")) cur = t.substring(6).trim()
                    else if (cur == path && t.startsWith("KeyLayoutFile: ")) { found = t.substring(15).trim(); break }
                }
            }
            p.waitFor(200, TimeUnit.MILLISECONDS); p.destroy()
            found?.takeIf { it.isNotEmpty() && File(it).canRead() }
        } catch (_: Throwable) { null }

        /** Tự tìm theo cùng quy tắc với Android khi không hỏi được. */
        private fun findLayout(v: Int, p: Int, ver: Int, name: String): String? {
            val roots = listOf("/product", "/system_ext", "/odm", "/vendor", "/system").map { "$it/usr/keylayout" }
            val names = listOf("Vendor_%04x_Product_%04x_Version_%04x".format(v, p, ver), "Vendor_%04x_Product_%04x".format(v, p),
                name.map { if (it.isLetterOrDigit() || it == '-' || it == '_') it else '_' }.joinToString(""), "Generic")
            for (n in names) for (r in roots) { val f = File("$r/$n.kl"); if (f.canRead()) return f.path }
            return null
        }

        /** Bảng phím chung của Android, phòng khi máy không cho đọc tệp nào. */
        internal const val GENERIC = """
key 158 BACK
key 139 MENU
key 304 BUTTON_A
key 305 BUTTON_B
key 306 BUTTON_C
key 307 BUTTON_X
key 308 BUTTON_Y
key 309 BUTTON_Z
key 310 BUTTON_L1
key 311 BUTTON_R1
key 312 BUTTON_L2
key 313 BUTTON_R2
key 314 BUTTON_SELECT
key 315 BUTTON_START
key 317 BUTTON_THUMBL
key 318 BUTTON_THUMBR
key 544 DPAD_UP
key 545 DPAD_DOWN
key 546 DPAD_LEFT
key 547 DPAD_RIGHT
axis 0x00 X
axis 0x01 Y
axis 0x02 Z
axis 0x03 RX
axis 0x04 RY
axis 0x05 RZ
axis 0x09 GAS
axis 0x0a BRAKE
axis 0x10 HAT_X
axis 0x11 HAT_Y
"""
    }
}

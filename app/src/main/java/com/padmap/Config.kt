package com.padmap

import org.json.JSONObject

/** Một thao tác đã quy ra pixel: chạm/vuốt từ [at] theo vector [vec] (0 = chạm). */
class ActionDef(val id: String, val at: FloatArray, val vec: FloatArray, val mode: String, val timeMs: Long,
                /** "" = chạm/vuốt; "aim" = giữ nút rồi gạt cần phải để ngắm (smart cast). */
                val kind: String = "", val radius: Float = 0f,
                /** Bấm xong thì chuyển sang layout này (vd Lên xe -> Lái xe). */
                val switchTo: String = "",
                /** Kiểu bấm: "" theo tay, "turbo", "toggle", "multi", "seq", "macro" (xem [Press]). */
                val press: String = "", val rate: Float = 10f, val count: Int = 2, val gapMs: Long = 90,
                /** Các chỗ chạm lần lượt (kiểu "seq"), gồm cả chỗ đầu. */
                val spots: List<FloatArray> = emptyList(),
                val steps: List<MacroStep> = emptyList(), val repeat: String = "once",
                /** Vuốt theo đường vẽ tay (kind = "path"): các điểm [dx, dy, ms] so với chỗ bắt đầu, tính bằng pixel. */
                val path: List<FloatArray> = emptyList())

/** Một bước của macro: bấm [k] (nút, tổ hợp hoặc hướng cần như "rs:right"), giữ [hold] ms, bước sau bắt đầu sau [next] ms. */
class MacroStep(val k: String, val hold: Long, val next: Long)

/** Vùng xoay camera bằng cần phải: ngón ảo kéo liên tục từ [at], ra quá [range] thì đặt lại tay. */
class LookDef(val at: FloatArray, val mode: String, val range: Float, val speed: Float, val speedY: Float = speed)

/** Một tổ hợp nút -> thao tác. mod = nút giữ kèm (RB, LB, LT…), null nếu bấm riêng. */
data class Binding(val button: String, val mod: String?, val action: ActionDef)

/** Hướng vuốt theo tên. */
fun dirOf(d: String): FloatArray = when (d) {
    "up" -> floatArrayOf(0f, -1f); "down" -> floatArrayOf(0f, 1f)
    "left" -> floatArrayOf(-1f, 0f); "right" -> floatArrayOf(1f, 0f)
    else -> floatArrayOf(0f, 0f)
}

class Config(json: String) {
    val raw = JSONObject(json)
    val screenW = raw.getDouble("screenW").toFloat()
    val screenH = raw.getDouble("screenH").toFloat()
    val deviceName: String = raw.optString("deviceName", "GameSir")
    val grab = raw.optBoolean("grab", true)

    /** Mã nút và trục của tay cầm. Mặc định theo cấu hình, có hồ sơ tay cầm thật thì dùng hồ sơ ([usePad]). */
    var buttonCodes: Map<Int, String> = raw.getJSONObject("buttons").let { o ->
        o.keys().asSequence().associateBy({ o.getInt(it) }, { it })
    }
        private set
    var axisCodes: Map<Int, String> = raw.getJSONObject("axes").let { o ->
        o.keys().asSequence().associateBy({ o.getInt(it) }, { it })
    }
        private set
    var flippedAxes: Set<Int> = emptySet(); private set

    /** Dùng mã thật của tay cầm đang cắm (sau khi áp phần người dùng tự dạy lại). */
    fun usePad(p0: PadProfile) {
        val p = p0.with(raw.optJSONObject("padCal")?.optJSONObject(p0.key))
        // Hồ sơ thiếu nút chính hoặc cần trái thì không đáng tin, giữ mã mặc định
        if (listOf("a", "b", "x", "y").count { it in p.buttons.values } >= 3 || raw.optJSONObject("padCal")?.has(p0.key) == true) buttonCodes = p.buttons
        if ("lx" in p.axes.values && "ly" in p.axes.values) { axisCodes = p.axes; flippedAxes = p.flipped }
    }
    private val pos = raw.getJSONObject("pos")

    fun hasPoint(name: String) = pos.has(name)

    /** Tọa độ pixel của một nút trên màn hình (config lưu theo tỉ lệ 0..1). */
    fun point(name: String): FloatArray {
        val a = pos.getJSONArray(name)
        return floatArrayOf(a.getDouble(0).toFloat() * screenW, a.getDouble(1).toFloat() * screenH)
    }

    // Khoảng cách tính theo tỉ lệ chiều cao màn hình
    val joystickRadius = raw.optDouble("joystickRadius", 0.16).toFloat() * screenH
    val joyStartDelayMs = raw.optLong("joyStartDelayMs", 30)
    val swipeDist = raw.optDouble("swipeDist", 0.12).toFloat() * screenH
    val swipeTimeMs = raw.optLong("swipeTimeMs", 300)
    val flickDist = raw.optDouble("flickDist", 0.2).toFloat() * screenH
    val flickTimeMs = raw.optLong("flickTimeMs", 120)
    val deadzone = raw.optDouble("deadzone", 0.15).toFloat()
    /** Vùng chết của cần phải (không đặt thì theo cần trái). */
    val deadzoneR = raw.optDouble("deadzoneR", raw.optDouble("deadzone", 0.15)).toFloat()
    val flickThreshold = raw.optDouble("flickThreshold", 0.7).toFloat()
    val flickRearm = raw.optDouble("flickRearm", 0.3).toFloat()
    /** Cần phải đẩy chậm / giữ = kéo giữ từ một nút (vd Chuyền có vạch ngắm). Đẩy nhanh vẫn là flick. */
    val rDrag = raw.optBoolean("rDrag", true)
    val rDragFrom = raw.optString("rDragFrom", "dash")
    val rDragRadius = raw.optDouble("rDragRadius", 0.15).toFloat() * screenH
    val rDragDelayMs = raw.optLong("rDragDelayMs", 70)
    val triggerThreshold = raw.optDouble("triggerThreshold", 0.3).toFloat()
    val graceMs = raw.optLong("graceMs", 40)
    val aimHold: String = raw.optString("aimHold", "lt")
    val aimRadiusX = raw.optDouble("aimRadiusX", 0.3).toFloat() * screenW
    val aimRadiusY = raw.optDouble("aimRadiusY", 0.45).toFloat() * screenH
    val cursorToggle: String = raw.optString("cursorToggle", "select")
    val cursorSpeed = raw.optDouble("cursorSpeed", 1.5).toFloat()
    /** Các layout (bộ nút theo hoàn cảnh: đá thường, phạt góc…): id, tên, nút chuyển sang. */
    val layouts: List<Triple<String, String, String>> = raw.optJSONArray("layouts")?.let { arr ->
        (0 until arr.length()).map { arr.getJSONObject(it) }
            .map { Triple(it.getString("id"), it.optString("name", it.getString("id")), it.optString("key", "")) }
    } ?: emptyList()
    /** Nút -> layout. */
    val modes: Map<String, String> = if (raw.has("layouts"))
        layouts.filter { it.third.isNotEmpty() }.associate { it.third to it.first }
    else raw.optJSONObject("modes")?.let { o ->
        o.keys().asSequence().associateWith { o.getString(it) }
    } ?: mapOf("dup" to "normal", "dright" to "corner", "ddown" to "penalty")
    /** Layout lúc bắt đầu: "normal" nếu có, không thì layout đầu tiên. */
    val startMode: String = when {
        layouts.isEmpty() -> "normal"
        layouts.any { it.first == "normal" } -> "normal"
        else -> layouts[0].first
    }
    fun layoutName(id: String): String = layouts.firstOrNull { it.first == id }?.second ?: when (id) {
        "corner" -> "Phạt góc"; "penalty" -> "Penalty"; else -> "Đá thường"
    }
    val cornerCursorToggle: String = raw.optString("cornerCursorToggle", "lt")
    val cornerTouch: String = raw.optString("cornerTouch", "rt")
    val joySmoothMs = raw.optLong("joySmoothMs", 60)
    /** Buông cần: cần bật về nhanh và đã xuống dưới mức này thì nhấc ngón ngay (0 = tắt). */
    val joyReleaseMag = raw.optDouble("joyReleaseMag", 0.5).toFloat()
    /** Đường cong cần trái: >1 = đẩy nhẹ thì ngón ảo đi ít hơn (bớt nhạy), đẩy hết cỡ vẫn như cũ. */
    val joyCurve = raw.optDouble("joyCurve", 1.3).toFloat()
    val penRadiusX = raw.optDouble("penRadiusX", 0.3).toFloat() * screenW
    val penRadiusY = raw.optDouble("penRadiusY", 0.5).toFloat() * screenH
    /** Cần tụt xuống dưới tỉ lệ này so với lúc đẩy xa nhất = buông tay. */
    /** Lúc thả: lướt nhanh thêm đoạn này (tỉ lệ chiều cao) trong penFlickMs rồi mới nhấc tay. */
    val penFlickExtra = raw.optDouble("penFlickExtra", 0.15).toFloat() * screenH
    val penFlickMs = raw.optLong("penFlickMs", 30)
    val penReleaseRatio = raw.optDouble("penReleaseRatio", 0.6).toFloat()

    /**
     * Danh sách thao tác (người dùng xem và sửa được trong màn Bố trí nút):
     * {id, name, group, mode, at: "tên điểm", dir: tap|up|down|left|right|to, to: "tên điểm", combos: ["a","rb+a"]}
     */
    val bindings: List<Binding> = run {
        val arr = raw.optJSONArray("actions") ?: return@run emptyList()
        val out = ArrayList<Binding>()
        for (i in 0 until arr.length()) {
            val a = arr.getJSONObject(i)
            val dir = a.optString("dir", "tap")
            // Macro không có chỗ chạm riêng: nó bấm hộ các nút đã gán
            val at = if (dir == "macro") floatArrayOf(0f, 0f) else try { point(a.getString("at")) } catch (_: Exception) { continue }
            if (a.optString("id") == "dash") continue // Dash xử lý riêng (giữ nút = giữ tay)
            if (dir == "look") continue // xoay camera chạy theo cần phải, không gán nút
            // Độ nhạy riêng của từng thao tác; không đặt thì theo độ nhạy chung
            val dist = if (a.has("dist")) a.getDouble("dist").toFloat() * screenH else swipeDist
            val vec = if (dir == "to") {
                val t = try { point(a.getString("to")) } catch (_: Exception) { at }
                floatArrayOf(t[0] - at[0], t[1] - at[1])
            } else dirOf(dir).let { floatArrayOf(it[0] * dist, it[1] * dist) }
            val aim = dir == "aim"
            val def = ActionDef(a.optString("id", "a$i"), at, if (aim || dir == "look") floatArrayOf(0f, 0f) else vec,
                a.optString("mode", "all"), a.optLong("timeMs", swipeTimeMs),
                if (aim) "aim" else if (dir == "path") "path" else "", if (aim) a.optDouble("dist", 0.14).toFloat() * screenH else 0f,
                a.optString("switch", ""),
                press = if (dir == "macro") "macro" else if (aim) "" else a.optString("press", ""),
                rate = a.optDouble("rate", 10.0).toFloat(), count = a.optInt("count", 2).coerceIn(2, 5), gapMs = a.optLong("gap", 90),
                spots = a.optJSONArray("seq")?.let { q -> listOf(at) + (0 until q.length()).mapNotNull { k -> try { point(q.getString(k)) } catch (_: Exception) { null } } } ?: emptyList(),
                steps = a.optJSONArray("steps")?.let { q -> (0 until q.length()).map { k -> q.getJSONObject(k) }.take(64)
                    .map { o -> MacroStep(o.optString("k"), o.optLong("hold", 60).coerceIn(16, 10_000), o.optLong("next", 120).coerceIn(16, 10_000)) } } ?: emptyList(),
                repeat = a.optString("repeat", "once"),
                path = if (dir != "path") emptyList() else a.optJSONArray("path")?.let { q ->
                    // Thời gian vuốt chỉnh được: kéo giãn hoặc nén nhịp đã vẽ
                    val pts = (0 until q.length()).map { k -> q.getJSONArray(k) }; val end = pts.lastOrNull()?.optDouble(2, 0.0) ?: 0.0
                    val k = if (end > 0) a.optDouble("pathMs", end) / end else 1.0
                    pts.map { floatArrayOf(it.getDouble(0).toFloat() * screenW, it.getDouble(1).toFloat() * screenH, (it.getDouble(2) * k).toFloat()) }
                } ?: emptyList())
            val combos = a.optJSONArray("combos") ?: continue
            for (c in 0 until combos.length()) {
                val parts = combos.getString(c).split("+").map { it.trim() }.filter { it.isNotEmpty() }
                when (parts.size) {
                    1 -> out.add(Binding(parts[0], null, def))
                    2 -> out.add(Binding(parts[1], parts[0], def))
                }
            }
        }
        out
    }
    /** Nút Dash: nút đơn đầu tiên gán cho thao tác "dash" (RT mặc định). */
    val dashButton: String = run {
        val arr = raw.optJSONArray("actions")
        if (arr != null) for (i in 0 until arr.length()) {
            val a = arr.getJSONObject(i)
            if (a.optString("id") != "dash") continue
            val c = a.optJSONArray("combos") ?: return@run ""
            for (k in 0 until c.length()) if (!c.getString(k).contains("+")) return@run c.getString(k)
            return@run ""
        }
        // Có danh sách thao tác mà không có Dash (trò tự tạo) thì không có nút Dash
        if (arr != null) "" else raw.optString("dashButton", "rt")
    }
    /** Các vùng xoay camera (thao tác "look"), theo layout. */
    val looks: List<LookDef> = run {
        val arr = raw.optJSONArray("actions") ?: return@run emptyList()
        (0 until arr.length()).map { arr.getJSONObject(it) }.filter { it.optString("dir") == "look" }.mapNotNull { a ->
            val at = try { point(a.getString("at")) } catch (_: Exception) { return@mapNotNull null }
            LookDef(at, a.optString("mode", "all"), a.optDouble("dist", 0.22).toFloat() * screenH,
                a.optDouble("speed", 1.0).toFloat(), a.optDouble("speedY", a.optDouble("speed", 1.0)).toFloat())
        }
    }
    /** D-pad thay cần trái (khi D-pad không dùng để chuyển layout). */
    val dpadJoy = raw.optBoolean("dpadJoy", false)
    /** Chuột ảo cho trò tự tạo: nút bật/tắt ("" = không có). eFootball dùng con trỏ phạt góc riêng. */
    val mouseToggle: String = if (raw.has("mouseToggle")) raw.optString("mouseToggle", "")
        else if (pos.has("dash") || bindings.any { it.button == "select" || it.mod == "select" }) "" else "select"

    val modifiers: Set<String> = bindings.mapNotNull { it.mod }.toSet()
    /** Nút bấm riêng mà cũng là nút giữ kèm: chỉ chạy lúc nhả nếu không dùng cho tổ hợp. */
    val soloOnRelease: Set<String> = bindings.filter { it.mod == null && it.button in modifiers }.map { it.button }.toSet()
    val faceButtons: Set<String> = bindings.map { it.button }.toSet() - soloOnRelease

    companion object {
        /** Tăng số này khi đổi cấu hình mặc định để app tự cập nhật. */
        const val VERSION = 19

        /** Nâng cấu hình đã lưu lên bản mới, giữ các chỉnh sửa của bạn. */
        fun upgrade(cur: String?, saved: Int): String {
            if (cur == null || saved < 2) return DEFAULT
            return try {
                val j = JSONObject(cur)
                val d = JSONObject(DEFAULT_OLD)
                if (saved < 3) {
                    j.put("joystickRadius", 0.16); j.put("joyStartDelayMs", 30)
                }
                if (saved < 4) {
                    for (key in listOf("buttons", "axes", "pos")) {
                        val src = d.getJSONObject(key)
                        val dst = j.optJSONObject(key) ?: JSONObject().also { j.put(key, it) }
                        for (k in src.keys()) if (!dst.has(k)) dst.put(k, src.get(k))
                    }
                    j.put("modTap", d.getJSONObject("modTap"))
                    val b = j.getJSONArray("bindings")
                    val db = d.getJSONArray("bindings")
                    for (i in 0 until db.length()) {
                        val o = db.getJSONObject(i)
                        if (o.getString("button").startsWith("d")) b.put(o)
                    }
                }
                if (saved < 5) {
                    j.getJSONObject("pos").put("aim", d.getJSONObject("pos").get("aim"))
                    for (k in listOf("aimRadiusX", "aimRadiusY", "cursorSpeed")) d.opt(k)?.let { j.put(k, it) }
                }
                if (saved < 15) {
                    // Bắt đầu từ quả bóng như vuốt tay; chừa chỗ để lướt thêm lúc thả
                    j.getJSONObject("pos").put("pen", d.getJSONObject("pos").get("pen"))
                    for (k in listOf("penRadiusX", "penRadiusY", "penFlickExtra", "penFlickMs")) j.put(k, d.get(k))
                }
                if (saved < 14) {
                    // Pen không sút ra ngoài được: cho kéo tới tận mép màn hình (kể cả góc chéo)
                    j.put("penRadiusX", d.get("penRadiusX")); j.put("penRadiusY", d.get("penRadiusY"))
                }
                if (saved < 13) {
                    j.getJSONObject("pos").put("pen", d.getJSONObject("pos").get("pen"))
                    for (k in listOf("penRadiusX", "penRadiusY", "penReleaseRatio")) j.put(k, d.get(k))
                }
                if (saved < 12) {
                    // Kéo hết cỡ cần phải phải đủ dài để thanh lực phạt góc lên tối đa
                    j.put("aimRadiusX", d.get("aimRadiusX")); j.put("aimRadiusY", d.get("aimRadiusY"))
                }
                if (saved < 11) {
                    // Chỉnh theo video kéo tay: bắt đầu ~(0.67, 0.55), biên độ ngang ~±0.12, dọc ~±0.28
                    j.getJSONObject("pos").put("aim", d.getJSONObject("pos").get("aim"))
                    j.put("aimRadiusX", d.get("aimRadiusX")); j.put("aimRadiusY", d.get("aimRadiusY"))
                }
                if (saved < 10) {
                    j.put("cornerCursorToggle", d.get("cornerCursorToggle"))
                    val pos = j.getJSONObject("pos")
                    if (!pos.has("aim")) pos.put("aim", d.getJSONObject("pos").get("aim"))
                    for (k in listOf("aimRadiusX", "aimRadiusY")) if (!j.has(k)) j.put(k, d.get(k))
                }
                if (saved < 9) {
                    // D-pad giờ dùng để chọn chế độ: bỏ các nút D-pad cũ
                    val b = j.getJSONArray("bindings")
                    for (i in b.length() - 1 downTo 0) if (b.getJSONObject(i).getString("button").startsWith("d")) b.remove(i)
                    j.put("modes", d.getJSONObject("modes"))
                    j.put("cornerTouch", d.get("cornerTouch")); j.put("joySmoothMs", d.get("joySmoothMs"))
                    j.remove("cursorToggle"); j.remove("aimHold")
                }
                if (saved < 8) {
                    val mt = j.optJSONObject("modTap") ?: JSONObject().also { j.put("modTap", it) }
                    mt.put("lb", "pass")
                }
                if (saved < 7) {
                    j.getJSONObject("pos").put("aim", d.getJSONObject("pos").get("aim"))
                    j.put("aimRadiusX", d.get("aimRadiusX")); j.put("aimRadiusY", d.get("aimRadiusY"))
                }
                if (saved < 6) {
                    j.getJSONObject("pos").put("aim", d.getJSONObject("pos").get("aim"))
                    j.put("aimRadiusY", d.get("aimRadiusY"))
                }
                if (saved < 16) toActions(j)
                if (saved < 17) addDash(j)
                if (saved < 18) ensureLayouts(j)
                if (saved < 19) {
                    // Bớt nhạy cần trái: vùng chết 0.15 → 0.17, thêm đường cong khi đẩy nhẹ
                    if (Math.abs(j.optDouble("deadzone", 0.15) - 0.15) < 1e-6) j.put("deadzone", 0.17)
                    if (!j.has("joyCurve")) j.put("joyCurve", 1.3)
                }
                j.toString(2)
            } catch (_: Exception) { DEFAULT }
        }

        private val TARGET_NAME = mapOf("pass" to "Chuyền", "through" to "Chọc khe", "shoot" to "Sút")
        private val DIR_NAME = linkedMapOf("tap" to "Chạm", "up" to "Vuốt lên", "down" to "Vuốt xuống",
            "left" to "Vuốt trái", "right" to "Vuốt phải")

        /** Chuyển kiểu cũ (bindings + modTap) sang danh sách thao tác, giữ nguyên tổ hợp đã gán. */
        fun toActions(j: JSONObject) {
            if (j.has("actions")) return
            val combos = LinkedHashMap<String, MutableList<String>>()
            j.optJSONArray("bindings")?.let { b ->
                for (i in 0 until b.length()) {
                    val o = b.getJSONObject(i)
                    val t = o.getString("target"); if (t !in TARGET_NAME) continue
                    val key = t + "_" + o.optString("dir", "tap")
                    val mod = o.optString("mod", "")
                    combos.getOrPut(key) { ArrayList() }.add(if (mod.isEmpty()) o.getString("button") else "$mod+${o.getString("button")}")
                }
            }
            val mt = j.optJSONObject("modTap")
            mt?.optString("lb", "")?.takeIf { it == "pass" }?.let { combos.getOrPut("pass_tap") { ArrayList() }.add("lb") }
            val actions = org.json.JSONArray()
            for ((t, tn) in TARGET_NAME) for ((d, dn) in DIR_NAME) {
                actions.put(JSONObject().put("id", "${t}_$d").put("name", "$tn · $dn").put("group", tn)
                    .put("mode", "all").put("at", t).put("dir", d)
                    .put("combos", org.json.JSONArray(combos["${t}_$d"] ?: emptyList<String>())))
            }
            val jt = if (mt?.optString("lt", "") == "joystick") listOf("lt") else emptyList()
            actions.put(JSONObject().put("id", "joy_tap").put("name", "Chạm giữa joystick").put("group", "Khác")
                .put("mode", "all").put("at", "joystick").put("dir", "tap").put("combos", org.json.JSONArray(jt)))
            j.put("actions", actions)
            j.remove("bindings"); j.remove("modTap")
            addDash(j)
        }

        private val LAYOUT_NAME = mapOf("normal" to "Đá thường", "corner" to "Phạt góc", "penalty" to "Penalty")

        /** Tạo danh sách layout từ kiểu cũ "modes" (nút D-pad -> chế độ), giữ "modes" khớp theo. */
        fun ensureLayouts(j: JSONObject) {
            if (j.has("layouts")) return
            val arr = org.json.JSONArray()
            val m = j.optJSONObject("modes")
            if (m != null) {
                // Giữ thứ tự quen thuộc: thường, phạt góc, pen
                val keys = m.keys().asSequence().toList().sortedBy {
                    when (m.optString(it)) { "normal" -> 0; "corner" -> 1; "penalty" -> 2; else -> 3 }
                }
                for (k in keys) {
                    val id = m.optString(k)
                    arr.put(JSONObject().put("id", id).put("name", LAYOUT_NAME[id] ?: id).put("key", k))
                }
            }
            j.put("layouts", arr)
        }

        /** Cấu hình cho trò tự tạo: chỉ có joystick, chưa có thao tác nào, không có chế độ riêng của eFootball. */
        fun blank(): String {
            val j = JSONObject(DEFAULT)
            j.put("actions", org.json.JSONArray())
            j.put("modes", JSONObject())
            j.put("layouts", org.json.JSONArray())
            val pos = JSONObject().put("joystick", j.getJSONObject("pos").getJSONArray("joystick"))
            j.put("pos", pos)
            j.put("mouseToggle", "select")
            return j.toString(2)
        }

        /** Dash thành một thao tác thường: đổi nút được, RT dùng làm nút phụ cho tổ hợp được. */
        fun addDash(j: JSONObject) {
            val old = j.optJSONArray("actions") ?: return
            for (i in 0 until old.length()) if (old.getJSONObject(i).optString("id") == "dash") return
            val btn = j.optString("dashButton", "rt").ifEmpty { "rt" }
            val out = org.json.JSONArray()
            out.put(JSONObject().put("id", "dash").put("name", "Dash (giữ để chạy nhanh)").put("group", "Di chuyển")
                .put("mode", "all").put("at", "dash").put("dir", "tap").put("combos", org.json.JSONArray(listOf(btn))))
            for (i in 0 until old.length()) out.put(old.get(i))
            j.put("actions", out)
            j.remove("dashButton")
        }

        private val DEFAULT_OLD = """
{
  "deviceName": "GameSir",
  "grab": true,
  "buttons": {"a":304, "b":305, "x":307, "y":308, "lb":310, "rb":311, "lt":312, "rt":313, "select":314, "start":315, "l3":317, "r3":318, "dup":544, "ddown":545, "dleft":546, "dright":547},
  "axes": {"lx":0, "ly":1, "rx":2, "ry":5, "lt":10, "rt":9, "hatx":16, "haty":17},
  "pos": {
    "joystick": [0.153, 0.766],
    "pass":     [0.766, 0.823],
    "through":  [0.791, 0.600],
    "shoot":    [0.894, 0.544],
    "dash":     [0.886, 0.805],
    "ck1":      [0.860, 0.205],
    "ck2":      [0.860, 0.344],
    "ck3":      [0.860, 0.483],
    "ck4":      [0.860, 0.622],
    "aim":      [0.670, 0.550],
    "pen":      [0.500, 0.650]
  },
  "penRadiusX": 0.3,
  "penRadiusY": 0.5,
  "penReleaseRatio": 0.6,
  "penFlickExtra": 0.15,
  "penFlickMs": 30,
  "aimRadiusX": 0.3,
  "aimRadiusY": 0.45,
  "modes": {"dup": "normal", "dright": "corner", "ddown": "penalty"},
  "cornerCursorToggle": "lt",
  "cornerTouch": "rt",
  "joySmoothMs": 60,
  "cursorSpeed": 1.5,
  "modTap": {"lt": "joystick", "lb": "pass"},
  "joystickRadius": 0.16,
  "joyStartDelayMs": 30,
  "swipeDist": 0.12,
  "swipeTimeMs": 300,
  "flickDist": 0.2,
  "flickTimeMs": 120,
  "deadzone": 0.17,
  "joyCurve": 1.3,
  "flickThreshold": 0.7,
  "flickRearm": 0.3,
  "triggerThreshold": 0.3,
  "graceMs": 40,
  "dashButton": "rt",
  "bindings": [
    {"button":"a",             "target":"pass",    "dir":"tap"},
    {"button":"a", "mod":"rb", "target":"pass",    "dir":"left"},
    {"button":"x",             "target":"pass",    "dir":"up"},
    {"button":"x", "mod":"rb", "target":"pass",    "dir":"right"},

    {"button":"y",             "target":"through", "dir":"tap"},
    {"button":"y", "mod":"rb", "target":"through", "dir":"left"},
    {"button":"y", "mod":"lb", "target":"through", "dir":"up"},
    {"button":"y", "mod":"lt", "target":"through", "dir":"right"},

    {"button":"b",             "target":"shoot",   "dir":"tap"},
    {"button":"b", "mod":"rb", "target":"shoot",   "dir":"down"},
    {"button":"b", "mod":"lb", "target":"shoot",   "dir":"up"},
    {"button":"b", "mod":"lt", "target":"shoot",   "dir":"left"}
  ]
}
""".trimIndent()

        /** Cấu hình mặc định = bộ phím eFootball, dưới dạng danh sách thao tác. */
        val DEFAULT: String by lazy { JSONObject(DEFAULT_OLD).also { toActions(it); ensureLayouts(it) }.toString(2) }
    }
}

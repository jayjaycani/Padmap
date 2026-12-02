package com.padmap

import org.json.JSONObject

data class Binding(val button: String, val mod: String?, val target: String, val dir: String)

class Config(json: String) {
    val raw = JSONObject(json)
    val screenW = raw.getDouble("screenW").toFloat()
    val screenH = raw.getDouble("screenH").toFloat()
    val deviceName: String = raw.optString("deviceName", "GameSir")
    val grab = raw.optBoolean("grab", true)

    val buttonCodes: Map<Int, String> = raw.getJSONObject("buttons").let { o ->
        o.keys().asSequence().associateBy({ o.getInt(it) }, { it })
    }
    val axisCodes: Map<Int, String> = raw.getJSONObject("axes").let { o ->
        o.keys().asSequence().associateBy({ o.getInt(it) }, { it })
    }
    private val pos = raw.getJSONObject("pos")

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
    val flickThreshold = raw.optDouble("flickThreshold", 0.7).toFloat()
    val flickRearm = raw.optDouble("flickRearm", 0.3).toFloat()
    val triggerThreshold = raw.optDouble("triggerThreshold", 0.3).toFloat()
    val graceMs = raw.optLong("graceMs", 40)
    val aimHold: String = raw.optString("aimHold", "lt")
    val aimRadiusX = raw.optDouble("aimRadiusX", 0.3).toFloat() * screenW
    val aimRadiusY = raw.optDouble("aimRadiusY", 0.45).toFloat() * screenH
    val cursorToggle: String = raw.optString("cursorToggle", "select")
    val cursorSpeed = raw.optDouble("cursorSpeed", 1.5).toFloat()
    /** Nút D-pad -> chế độ. */
    val modes: Map<String, String> = raw.optJSONObject("modes")?.let { o ->
        o.keys().asSequence().associateWith { o.getString(it) }
    } ?: mapOf("dup" to "normal", "dright" to "corner", "ddown" to "penalty")
    val cornerCursorToggle: String = raw.optString("cornerCursorToggle", "lt")
    val cornerTouch: String = raw.optString("cornerTouch", "rt")
    val joySmoothMs = raw.optLong("joySmoothMs", 60)
    val penRadiusX = raw.optDouble("penRadiusX", 0.3).toFloat() * screenW
    val penRadiusY = raw.optDouble("penRadiusY", 0.5).toFloat() * screenH
    /** Cần tụt xuống dưới tỉ lệ này so với lúc đẩy xa nhất = buông tay. */
    /** Lúc thả: lướt nhanh thêm đoạn này (tỉ lệ chiều cao) trong penFlickMs rồi mới nhấc tay. */
    val penFlickExtra = raw.optDouble("penFlickExtra", 0.15).toFloat() * screenH
    val penFlickMs = raw.optLong("penFlickMs", 30)
    val penReleaseRatio = raw.optDouble("penReleaseRatio", 0.6).toFloat()
    val dashButton: String = raw.optString("dashButton", "rt")

    val bindings: List<Binding> = raw.getJSONArray("bindings").let { arr ->
        (0 until arr.length()).map {
            val b = arr.getJSONObject(it)
            Binding(
                b.getString("button"),
                b.optString("mod", "").ifEmpty { null },
                b.getString("target"),
                b.optString("dir", "tap"),
            )
        }
    }
    /** Modifier bấm riêng (không kèm nút nào) thì chạm vào vị trí này. */
    val modTap: Map<String, String> = raw.optJSONObject("modTap")?.let { o ->
        o.keys().asSequence().associateWith { o.getString(it) }
    } ?: emptyMap()
    val modifiers: Set<String> = bindings.mapNotNull { it.mod }.toSet()
    val faceButtons: Set<String> = bindings.map { it.button }.toSet()

    companion object {
        /** Tăng số này khi đổi cấu hình mặc định để app tự cập nhật. */
        const val VERSION = 15

        /** Nâng cấu hình đã lưu lên bản mới, giữ các chỉnh sửa của bạn. */
        fun upgrade(cur: String?, saved: Int): String {
            if (cur == null || saved < 2) return DEFAULT
            return try {
                val j = JSONObject(cur)
                val d = JSONObject(DEFAULT)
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
                j.toString(2)
            } catch (_: Exception) { DEFAULT }
        }

        val DEFAULT = """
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
  "deadzone": 0.15,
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
    }
}

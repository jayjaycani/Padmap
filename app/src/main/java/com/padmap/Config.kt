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
    val modifiers: Set<String> = bindings.mapNotNull { it.mod }.toSet()
    val faceButtons: Set<String> = bindings.map { it.button }.toSet()

    companion object {
        /** Tăng số này khi đổi cấu hình mặc định để app tự cập nhật. */
        const val VERSION = 3

        /** Các giá trị buộc cập nhật khi nâng version (giữ nguyên chỉnh sửa khác của bạn). */
        val UPGRADES: Map<Int, Map<String, Any>> = mapOf(
            3 to mapOf("joystickRadius" to 0.16, "joyStartDelayMs" to 30),
        )

        val DEFAULT = """
{
  "deviceName": "GameSir",
  "grab": true,
  "buttons": {"a":304, "b":305, "x":307, "y":308, "lb":310, "rb":311, "lt":312, "rt":313, "select":314, "start":315, "l3":317, "r3":318},
  "axes": {"lx":0, "ly":1, "rx":2, "ry":5, "lt":10, "rt":9},
  "pos": {
    "joystick": [0.153, 0.766],
    "pass":     [0.766, 0.823],
    "through":  [0.791, 0.600],
    "shoot":    [0.894, 0.544],
    "dash":     [0.886, 0.805]
  },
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

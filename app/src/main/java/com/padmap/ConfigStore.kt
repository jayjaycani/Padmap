package com.padmap

import android.content.Context
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min

/** Đọc/ghi cấu hình trong app (dùng chung cho mọi màn hình). */
object ConfigStore {
    private fun prefs(c: Context) = c.getSharedPreferences("padmap", Context.MODE_PRIVATE)

    fun loadText(c: Context): String {
        val p = prefs(c)
        val saved = p.getInt("cfgVersion", 0)
        if (saved < Config.VERSION) {
            p.edit().putString("config", Config.upgrade(p.getString("config", null), saved))
                .putInt("cfgVersion", Config.VERSION).apply()
        }
        return p.getString("config", null) ?: Config.DEFAULT
    }

    fun load(c: Context): JSONObject = try { JSONObject(loadText(c)) } catch (_: Exception) { JSONObject(Config.DEFAULT) }

    fun save(c: Context, j: JSONObject) = saveText(c, j.toString(2))

    fun saveText(c: Context, text: String) {
        prefs(c).edit().putString("config", text).putInt("cfgVersion", Config.VERSION).apply()
    }

    /** Kích thước màn hình theo chiều ngang (game chạy ngang): rộng > cao. */
    fun screen(c: Context): Pair<Int, Int> {
        val wm = c.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val (w, h) = if (Build.VERSION.SDK_INT >= 30) {
            wm.maximumWindowMetrics.bounds.let { it.width() to it.height() }
        } else {
            val m = DisplayMetrics()
            @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(m)
            m.widthPixels to m.heightPixels
        }
        return max(w, h) to min(w, h)
    }

    /** Cấu hình gửi cho service: thêm kích thước màn hình. */
    fun prepared(c: Context, text: String = loadText(c)): String {
        val j = JSONObject(text)
        val (w, h) = screen(c)
        j.put("screenW", w); j.put("screenH", h)
        return j.toString()
    }

    // ----- Tiện ích cho danh sách thao tác -----

    fun actions(j: JSONObject): JSONArray = j.optJSONArray("actions") ?: JSONArray().also { j.put("actions", it) }

    fun combos(a: JSONObject): MutableList<String> {
        val arr = a.optJSONArray("combos") ?: return ArrayList()
        return (0 until arr.length()).map { arr.getString(it) }.toMutableList()
    }

    fun setCombos(a: JSONObject, list: List<String>) { a.put("combos", JSONArray(list)) }

    /** Tên hiển thị của một nút / tổ hợp, vd "rb+a" -> "RB + A". */
    fun pretty(combo: String): String = combo.split("+").joinToString(" + ") { prettyKey(it.trim()) }

    fun prettyKey(k: String): String = when (k) {
        "dup" -> "D-pad ↑"; "ddown" -> "D-pad ↓"; "dleft" -> "D-pad ←"; "dright" -> "D-pad →"
        "select" -> "Select"; "start" -> "Start"
        else -> k.uppercase()
    }
}

/** Kết nối tới service điều khiển (dùng chung giữa các màn hình trong app). */
object Bridge {
    @Volatile var svc: IMapperService? = null
    /** Đang map phím (người dùng đã bấm Chạy và chưa Dừng). */
    @Volatile var running = false

    /** Nạp lại cấu hình mới nếu đang chạy. Gọi ngoài luồng giao diện. */
    fun reload(c: Context): String? {
        val s = svc ?: return null
        if (!running) return null
        return try { s.start(ConfigStore.prepared(c)) } catch (e: Throwable) { "Lỗi: $e" }
    }
}

package com.padmap

import android.content.Context
import android.net.Uri
import android.util.Base64
import org.json.JSONObject
import java.io.File

/**
 * Sao lưu / khôi phục toàn bộ: mọi trò (bộ phím, vị trí, layout, các bước Đá AI / tự bấm),
 * game đã chọn, ảnh thẻ, các tùy chọn. Không gồm phần kích hoạt (khóa ghép nối của máy này).
 */
object Backup {
    private const val MAGIC = "padmap-backup"

    private fun keep(k: String) = k == "games" || k == "activeGame" || k == "autoFit" || k == "aiDim" || k == "aiAlert" || k == "aiNet" || k == "gameOrder" || k == "hideEfb" || k == "theme" || k == "padCal" || k == "padStyle" ||
        k == "labels" || k == "labelAlpha" || k == "layoutChip" || k == "layoutBuzz" ||
        k.startsWith("config") || k.startsWith("cfgVersion") || k.startsWith("pkg_") || k.startsWith("autoMap_") ||
        k.startsWith("ready_") || k.startsWith("auto_") || k.startsWith("quick_")

    fun export(c: Context): String {
        val p = c.getSharedPreferences("padmap", Context.MODE_PRIVATE)
        val prefs = JSONObject()
        for ((k, v) in p.all) {
            if (!keep(k) || v == null) continue
            val t = when (v) { is Boolean -> "b"; is Int -> "i"; is Long -> "l"; is Float -> "f"; else -> "s" }
            prefs.put(k, JSONObject().put("t", t).put("v", v.toString()))
        }
        val icons = JSONObject()
        c.filesDir.listFiles()?.filter { it.name.startsWith("icon_") && it.name.endsWith(".png") }?.forEach {
            icons.put(it.name, Base64.encodeToString(it.readBytes(), Base64.NO_WRAP))
        }
        return JSONObject().put("type", MAGIC).put("ver", 1).put("at", System.currentTimeMillis())
            .put("prefs", prefs).put("icons", icons).toString()
    }

    /** null = thành công, khác null = lỗi. */
    fun import(c: Context, text: String): String? = try {
        val j = JSONObject(text)
        if (j.optString("type") != MAGIC) "File này không phải bản sao lưu PadMap"
        else {
            val prefs = j.getJSONObject("prefs")
            val p = c.getSharedPreferences("padmap", Context.MODE_PRIVATE)
            val e = p.edit()
            for (k in p.all.keys) if (keep(k)) e.remove(k)
            for (k in prefs.keys()) {
                if (!keep(k)) continue
                val o = prefs.getJSONObject(k); val v = o.getString("v")
                when (o.getString("t")) {
                    "b" -> e.putBoolean(k, v.toBoolean()); "i" -> e.putInt(k, v.toInt())
                    "l" -> e.putLong(k, v.toLong()); "f" -> e.putFloat(k, v.toFloat()); else -> e.putString(k, v)
                }
            }
            e.commit()
            j.optJSONObject("icons")?.let { ic ->
                c.filesDir.listFiles()?.filter { it.name.startsWith("icon_") }?.forEach { it.delete() }
                for (k in ic.keys()) if (k.matches(Regex("icon_[\\w-]+\\.png"))) File(c.filesDir, k).writeBytes(Base64.decode(ic.getString(k), Base64.DEFAULT))
            }
            null
        }
    } catch (e: Throwable) { "Không đọc được file: ${e.message ?: e}" }

    fun write(c: Context, uri: Uri): String? = try {
        c.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(export(c).toByteArray()) }; null
    } catch (e: Throwable) { "Không lưu được: ${e.message ?: e}" }

    fun read(c: Context, uri: Uri): String? = try {
        import(c, c.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) })
    } catch (e: Throwable) { "Không mở được file: ${e.message ?: e}" }
}

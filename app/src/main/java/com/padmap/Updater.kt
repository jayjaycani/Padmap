package com.padmap

import android.app.Activity
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/** Báo có bản mới (đọc bản phát hành mới nhất trên GitHub). Khi chuyển repo sang Private thì đổi URL này. */
object Updater {
    private const val API = "https://api.github.com/repos/jayjaycani/Padmap/releases/latest"

    fun check(a: Activity, onNew: (tag: String, url: String) -> Unit) {
        val p = a.getSharedPreferences("padmap", Activity.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        // Có kết quả cũ thì hiện ngay; hỏi lại GitHub tối đa 6 giờ một lần
        val cachedTag = p.getString("updTag", null)
        val cachedUrl = p.getString("updUrl", null)
        fun newer(tag: String) = tag.removePrefix("build-").toIntOrNull()?.let { it + 100 > BuildConfig.VERSION_CODE } == true
        if (cachedTag != null && cachedUrl != null && newer(cachedTag)) onNew(cachedTag, cachedUrl)
        if (now - p.getLong("updAt", 0) < 6 * 3600_000L) return
        thread {
            try {
                val c = URL(API).openConnection() as HttpURLConnection
                c.connectTimeout = 8000; c.readTimeout = 8000
                c.setRequestProperty("Accept", "application/vnd.github+json")
                val j = JSONObject(c.inputStream.bufferedReader().readText())
                val tag = j.getString("tag_name")
                val url = j.optJSONArray("assets")?.optJSONObject(0)?.optString("browser_download_url") ?: j.getString("html_url")
                p.edit().putLong("updAt", now).putString("updTag", tag).putString("updUrl", url).apply()
                if (newer(tag)) a.runOnUiThread { if (!a.isFinishing) onNew(tag, url) }
            } catch (_: Throwable) {}
        }
    }
}

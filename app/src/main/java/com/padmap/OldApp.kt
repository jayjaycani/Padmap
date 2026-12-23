package com.padmap

import android.app.Activity
import android.content.Context
import android.util.Xml
import android.widget.Toast
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import kotlin.concurrent.thread

/**
 * Chuyển từ PadMap bản cũ (com.padmap, tới bản 0.75) sang app mới: lấy thẳng bộ phím, vị trí, ảnh thẻ qua phần chạy nền,
 * người dùng không phải tự sao lưu rồi khôi phục.
 */
object OldApp {
    private const val PKG = "com.padmap"
    private fun prefs(c: Context) = c.getSharedPreferences("padmap", Context.MODE_PRIVATE)

    /** Mở lần đầu mà máy có PadMap cũ: người quen rồi, bỏ phần giới thiệu, chỉ nói việc cần làm. Trả true nếu đúng là người quen. */
    fun hello(a: Activity, done: () -> Unit): Boolean {
        if (a.packageName == PKG || !GameApps.installed(a, PKG)) return false
        prefs(a).edit().putBoolean("introSeen", true).putBoolean("tipDone", true).putBoolean("coach_main", true).apply()
        Dlg(a).setTitle("Chào mừng sang app mới").setMessage("Từ giờ PadMap là app này, bản cũ không cập nhật nữa. App mới cần kích hoạt lại một lần. Kích hoạt xong PadMap mang bộ phím cũ sang cho bạn.")
            .setPositiveButton("Kích hoạt") { _, _ -> if (Bridge.svc == null) a.startActivity(android.content.Intent(a, SetupActivity::class.java)) else ask(a, done) }
            .setNegativeButton("Để sau") { _, _ -> if (Bridge.svc != null) ask(a, done) }.show()
        return true
    }

    /** Hỏi một lần khi đã kích hoạt và máy còn app cũ. Trả true nếu vừa hỏi. */
    fun ask(a: Activity, done: () -> Unit): Boolean {
        if (a.packageName == PKG || prefs(a).getBoolean("oldAsked", false) || Bridge.svc !is SocketMapper || !GameApps.installed(a, PKG)) return false
        prefs(a).edit().putBoolean("oldAsked", true).apply()
        Dlg(a).setTitle("Mang bộ phím cũ sang đây?").setMessage("Máy có PadMap bản cũ. Mọi trò, bộ phím, vị trí nút và ảnh thẻ sẽ được chép sang app này. Bản cũ vẫn giữ nguyên, chép xong bạn gỡ đi là được.")
            .setPositiveButton("Mang sang") { _, _ -> thread {
                val e = bring(a.applicationContext)
                a.runOnUiThread { if (!a.isFinishing && !a.isDestroyed) { Toast.makeText(a, e ?: "Đã chép xong, giờ có thể gỡ PadMap cũ", Toast.LENGTH_LONG).show(); if (e == null) done() } }
            } }.setNegativeButton("Bắt đầu mới", null).show()
        return true
    }

    /** null = xong. Gọi ngoài luồng giao diện. */
    fun bring(c: Context): String? = try {
        val s = Bridge.svc as SocketMapper
        val old = JSONObject(); val x = Xml.newPullParser(); x.setInput(s.autoWait("cu", 8000).reader())
        while (x.next() != XmlPullParser.END_DOCUMENT) if (x.eventType == XmlPullParser.START_TAG) {
            val k = x.getAttributeValue(null, "name") ?: continue
            val t = when (x.name) { "boolean" -> "b"; "int" -> "i"; "long" -> "l"; "float" -> "f"; "string" -> "s"; else -> continue }
            old.put(k, JSONObject().put("t", t).put("v", if (t == "s") x.nextText() else x.getAttributeValue(null, "value")))
        }
        if (old.length() == 0) "PadMap cũ chưa có gì để chép"
        else {
            val icons = JSONObject(); var name = ""
            for (l in s.autoWait("cuanh", 15000).lines()) if (l.startsWith("#icon_")) name = l.drop(1).trim() else if (l.length > 100 && name.isNotEmpty()) { icons.put(name, l.trim()); name = "" }
            Backup.import(c, JSONObject().put("type", "padmap-backup").put("ver", 1).put("prefs", old).put("icons", icons).toString())
        }
    } catch (e: Throwable) { "Chưa chép được (${e.javaClass.simpleName}). Dùng Sao lưu ở app cũ rồi Khôi phục ở đây." }
}

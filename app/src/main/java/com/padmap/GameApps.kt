package com.padmap

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import org.json.JSONObject
import kotlin.concurrent.thread

/** Gắn mỗi trò với app game đã cài: lấy icon thật và mở thẳng game. */
object GameApps {
    /** Gói của eFootball trên Android. */
    const val EFOOTBALL_PKG = "jp.konami.pesam"

    class App(val label: String, val pkg: String, val icon: Drawable)

    private fun prefs(c: Context) = c.getSharedPreferences("padmap", Context.MODE_PRIVATE)

    fun pkgOf(c: Context, id: String): String? =
        prefs(c).getString("pkg_$id", null) ?: if (id == ConfigStore.EFOOTBALL && installed(c, EFOOTBALL_PKG)) EFOOTBALL_PKG else null

    fun setPkg(c: Context, id: String, pkg: String?) = prefs(c).edit().apply {
        if (pkg == null) remove("pkg_$id") else putString("pkg_$id", pkg)
    }.apply()

    private fun iconFile(c: Context, id: String) = java.io.File(c.filesDir, "icon_$id.png")

    fun customIcon(c: Context, id: String?): Drawable? {
        val f = id?.let { iconFile(c, it) } ?: return null
        if (!f.exists()) return null
        return android.graphics.BitmapFactory.decodeFile(f.path)?.let { android.graphics.drawable.BitmapDrawable(c.resources, it) }
    }

    fun hasCustomIcon(c: Context, id: String) = iconFile(c, id).exists()
    fun clearCustomIcon(c: Context, id: String) { iconFile(c, id).delete() }

    /** Lưu ảnh người dùng chọn (cắt vuông, thu về 192px). */
    fun saveCustomIcon(c: Context, id: String, uri: android.net.Uri): Boolean = try {
        val src = c.contentResolver.openInputStream(uri)!!.use { android.graphics.BitmapFactory.decodeStream(it) }
        val side = minOf(src.width, src.height)
        val sq = android.graphics.Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
        val out = android.graphics.Bitmap.createScaledBitmap(sq, 192, 192, true)
        iconFile(c, id).outputStream().use { out.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        true
    } catch (_: Throwable) { false }

    fun installed(c: Context, pkg: String) = c.packageManager.getLaunchIntentForPackage(pkg) != null

    fun icon(c: Context, pkg: String?): Drawable? =
        pkg?.let { try { c.packageManager.getApplicationIcon(it) } catch (_: Exception) { null } }

    fun label(c: Context, pkg: String): String =
        try { c.packageManager.getApplicationLabel(c.packageManager.getApplicationInfo(pkg, 0)).toString() } catch (_: Exception) { pkg }

    fun launch(c: Context, pkg: String): Boolean {
        val i = c.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }

    /** Các app mở được từ màn hình chính (trừ chính PadMap), xếp theo tên. */
    fun list(c: Context): List<App> {
        val pm = c.packageManager
        val q = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(q, 0)
            .map { it.activityInfo.packageName }.distinct()
            .filter { it != c.packageName }
            .map { App(label(c, it), it, pm.getApplicationIcon(it)) }
            .sortedBy { it.label.lowercase() }
    }

    /** Hộp chọn app đã cài (nạp danh sách ở luồng nền vì có máy nhiều app). */
    fun pick(a: Activity, title: String, onPick: (App) -> Unit) {
        val listView = ListView(a)
        val dlg = AlertDialog.Builder(a).setTitle(title).setView(listView).setNegativeButton("Hủy", null).create()
        dlg.show()
        thread {
            val apps = list(a)
            a.runOnUiThread {
                listView.adapter = object : BaseAdapter() {
                    override fun getCount() = apps.size
                    override fun getItem(p: Int) = apps[p]
                    override fun getItemId(p: Int) = p.toLong()
                    override fun getView(p: Int, cv: View?, parent: ViewGroup): View {
                        val row = (cv as? LinearLayout) ?: LinearLayout(a).apply {
                            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                            val pd = Ui.dp(a, 12f); setPadding(pd, pd / 2, pd, pd / 2)
                            addView(ImageView(a), LinearLayout.LayoutParams(Ui.dp(a, 40f), Ui.dp(a, 40f)))
                            addView(TextView(a).apply { textSize = 16f; setPadding(Ui.dp(a, 14f), 0, 0, 0) })
                        }
                        (row.getChildAt(0) as ImageView).setImageDrawable(apps[p].icon)
                        (row.getChildAt(1) as TextView).text = apps[p].label
                        return row
                    }
                }
                listView.setOnItemClickListener { _, _, p, _ -> dlg.dismiss(); onPick(apps[p]) }
            }
        }
    }
}

/** Xuất / nhập bộ phím dạng đoạn chữ (gửi qua Zalo, Messenger…). */
object Share {
    private const val TAG = "PADMAP1:"

    fun export(c: Context): String {
        val j = ConfigStore.load(c)
        val out = JSONObject()
        for (k in listOf("actions", "pos", "posRef", "posBy", "names", "layouts", "modes")) j.opt(k)?.let { out.put(k, it) }
        for (k in j.keys()) if (k.endsWith("Ms") || k.endsWith("Dist") || k.contains("Radius") || k in setOf("deadzone", "cursorSpeed", "penReleaseRatio"))
            out.put(k, j.get(k))
        out.put("game", ConfigStore.activeGame(c).name)
        val b64 = android.util.Base64.encodeToString(out.toString().toByteArray(), android.util.Base64.NO_WRAP)
        return TAG + b64
    }

    /** Trả null nếu nhập xong, hoặc lý do lỗi. */
    fun import(c: Context, text: String): String? {
        val t = text.trim()
        val raw = try {
            if (t.startsWith(TAG)) String(android.util.Base64.decode(t.removePrefix(TAG), android.util.Base64.DEFAULT))
            else t
        } catch (_: Exception) { return "Mã không đúng." }
        val j = try { JSONObject(raw) } catch (_: Exception) { return "Mã không đúng hoặc bị thiếu." }
        if (!j.has("actions") || !j.has("pos")) return "Mã không có bộ phím."
        val cur = ConfigStore.load(c)
        for (k in j.keys()) if (k != "game") cur.put(k, j.get(k))
        ConfigStore.save(c, cur)
        return null
    }
}

package com.padmap

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import org.json.JSONObject
import kotlin.concurrent.thread

/** Gắn mỗi trò với app game đã cài: lấy icon thật và mở thẳng game. */
object GameApps {
    /** Người dùng đang ở ngoài game của bộ phím đang dùng (màn chính, PadMap, app khác). Gọi ngoài luồng giao diện. */
    fun away(c: Context): Boolean {
        val s = Bridge.svc ?: return false
        val pkg = pkgOf(c, ConfigStore.activeId(c)) ?: return false
        val fg = try { s.auto("fg") } catch (_: Throwable) { return false }
        return fg.isNotEmpty() && fg != "shade" && fg != "com.android.systemui" && !fg.contains(' ') && (fg == "off" || fg != pkg)
    }

    /** Gói của eFootball trên Android. */
    const val EFOOTBALL_PKG = "jp.konami.pesam"

    class App(val label: String, val pkg: String, val game: Boolean)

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
    /** Đổi khi người dùng đổi ảnh riêng (0 = không có ảnh riêng). */
    fun customIconStamp(c: Context, id: String): Long = iconFile(c, id).lastModified()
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

    /** Các app mở được từ màn hình chính (trừ chính PadMap): game trước, rồi theo tên. */
    fun list(c: Context): List<App> {
        val pm = c.packageManager
        val q = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        return pm.queryIntentActivities(q, 0)
            .map { it.activityInfo.packageName }.distinct()
            .filter { it != c.packageName }
            .map { p ->
                val ai = try { pm.getApplicationInfo(p, 0) } catch (_: Exception) { null }
                App(label(c, p), p, ai != null && (ai.category == android.content.pm.ApplicationInfo.CATEGORY_GAME ||
                    ai.flags and android.content.pm.ApplicationInfo.FLAG_IS_GAME != 0))
            }
            .sortedWith(compareBy({ !it.game }, { it.label.lowercase() }))
    }

    /** Hộp chọn app đã cài: game lên đầu (nạp danh sách ở luồng nền vì có máy nhiều app). */
    fun pick(a: Activity, title: String, onPick: (App) -> Unit) {
        val listView = ListView(a).apply { minimumHeight = Ui.dp(a, 320f) }
        val wait = android.widget.ProgressBar(a).apply { indeterminateTintList = android.content.res.ColorStateList.valueOf(Ui.ACCENT) }
        val dlg = Dlg(a).setTitle(title).setView(listView)
        listView.addFooterView(LinearLayout(a).apply { gravity = Gravity.CENTER; setPadding(0, Ui.dp(a, 60f), 0, Ui.dp(a, 60f)); addView(wait, LinearLayout.LayoutParams(Ui.dp(a, 34f), Ui.dp(a, 34f))) }.also { listView.tag = it }, null, false)
        listView.adapter = android.widget.ArrayAdapter<String>(a, android.R.layout.simple_list_item_1)
        dlg.show()
        thread {
            val apps = list(a)
            // Dòng = tên nhóm (String) hoặc app
            val rows = ArrayList<Any>()
            val games = apps.filter { it.game }
            if (games.isNotEmpty()) { rows.add("Game"); rows.addAll(games); rows.add("Ứng dụng khác") }
            rows.addAll(apps.filter { !it.game })
            a.runOnUiThread {
                (listView.tag as? View)?.let { listView.removeFooterView(it) }
                listView.adapter = object : BaseAdapter() {
                    override fun getCount() = rows.size
                    override fun getItem(p: Int) = rows[p]
                    override fun getItemId(p: Int) = p.toLong()
                    override fun getViewTypeCount() = 2
                    override fun getItemViewType(p: Int) = if (rows[p] is String) 0 else 1
                    override fun isEnabled(p: Int) = rows[p] is App
                    override fun getView(p: Int, cv: View?, parent: ViewGroup): View {
                        val it = rows[p]
                        if (it is String) return (cv as? TextView ?: Ui.text(a, "", 14f, Ui.MUTED, true).apply { setPadding(Ui.dp(a, 22f), Ui.dp(a, 14f), 0, Ui.dp(a, 6f)) }).apply { text = it }
                        val app = it as App
                        val row = (cv as? LinearLayout) ?: LinearLayout(a).apply {
                            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                            setPadding(Ui.dp(a, 22f), Ui.dp(a, 8f), Ui.dp(a, 22f), Ui.dp(a, 8f))
                            addView(android.widget.FrameLayout(a), LinearLayout.LayoutParams(Ui.dp(a, 46f), Ui.dp(a, 46f)))
                            addView(Ui.text(a, "", 16f, Ui.TEXT, true).apply { setPadding(Ui.dp(a, 16f), 0, 0, 0); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, Ui.lp(w = 0, weight = 1f))
                        }
                        (row.getChildAt(0) as ViewGroup).apply {
                            removeAllViews(); addView(GameIcon(a, "pick", app.pkg, app.label, 46f), android.widget.FrameLayout.LayoutParams(-1, -1))
                        }
                        (row.getChildAt(1) as TextView).text = app.label
                        return row
                    }
                }
                listView.setOnItemClickListener { _, _, p, _ -> (rows.getOrNull(p) as? App)?.let { x -> dlg.closeThen { onPick(x) } } }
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

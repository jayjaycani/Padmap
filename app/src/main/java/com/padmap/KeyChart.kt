package com.padmap

import android.app.Activity
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.io.File
import kotlin.concurrent.thread

/** Bảng phím: nút nào làm gì trong từng layout. Dùng cho màn xem, bảng xem nhanh trong game và ảnh gửi bạn bè. */
object KeyChart {
    /** [id]: thao tác tương ứng, để chạm vào là sửa được (null = nút cố định). */
    class Item(val combo: String, val what: String, val id: String? = null)
    private val ORDER = listOf("a", "b", "x", "y", "lb", "rb", "lt", "rt", "l3", "r3", "select", "start", "c", "z", "dup", "dright", "ddown", "dleft")

    /** "Chuyền · Vuốt lên" thành "Chuyền ↑" cho gọn. */
    fun short(a: JSONObject): String {
        var n = a.optString("name", "?").substringBefore(" (")
        for ((k, v) in listOf(" · Chạm / giữ" to "", " · Chạm" to "", " · Vuốt lên" to " ↑", " · Vuốt xuống" to " ↓", " · Vuốt trái" to " ←", " · Vuốt phải" to " →", " · Vẽ đường vuốt" to "")) n = n.replace(k, v)
        return n.replace(" · ", " ").replace(Regex(" (?=[↑↓←→])"), "\u00A0") // mũi tên không rớt dòng một mình
    }

    private fun rank(k: String) = ORDER.indexOf(k).let { if (it < 0) 99 else it }

    /** Mọi nút đang có việc trong layout: nút đơn trước, tổ hợp sau. */
    fun items(c: Context, cfg: JSONObject, layout: String?): Triple<List<Item>, List<Item>, List<String>> {
        val acts = ConfigStore.actions(cfg).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.filter { val m = it.optString("mode", "all"); m == "all" || layout == null || m == layout }
        val one = ArrayList<Item>(); val two = ArrayList<Item>()
        val efb = ConfigStore.isEfootball(c)
        one += Item("ls:", "Di chuyển")
        val look = acts.firstOrNull { it.optString("dir") == "look" }
        when {
            look != null -> one += Item("rs:", "Xoay camera")
            efb && layout == "corner" -> one += Item("rs:", "Kéo hướng đá phạt góc")
            efb && layout == "penalty" -> one += Item("rs:", "Kéo rồi buông để sút pen")
            efb -> one += Item("rs:", "Gạt: skill, giữ: kéo Dash")
            ConfigStore.hasFlick(cfg) -> one += Item("rs:", "Kỹ thuật theo hướng gạt")
        }
        // Chạm mấy lần là cách game nhận thao tác, người chơi vẫn chỉ bấm một lần nên không cần ghi ra
        fun note(a: JSONObject) = if (a.optString("press") == "multi") "" else Press.summary(a).let { if (it.isEmpty()) "" else " (" + it.replaceFirstChar { ch -> ch.lowercase() } + ")" }
        for (a in acts) for (k in ConfigStore.combos(a)) (if ('+' in k) two else one) += Item(k, short(a) + note(a), a.optString("id"))
        val lays = ConfigStore.layoutList(cfg)
        if (lays.size > 1) for (l in lays) l.optString("key").takeIf { it.isNotEmpty() }?.let { one += Item(it, "Sang " + l.optString("name")) }
        ConfigStore.mouseKey(cfg).takeIf { it.isNotEmpty() }?.let { one += Item(it, "Bật chuột ảo") }
        val used = (one + two).flatMap { it.combo.split("+") }.toSet()
        val free = ORDER.filter { it !in used && it != "c" && it != "z" && !(cfg.optBoolean("dpadJoy") && it.startsWith("d")) }
        return Triple(one.sortedBy { if (it.combo.contains(':')) -1 else rank(it.combo) }, two.sortedBy { rank(it.combo.substringBefore('+')) * 100 + rank(it.combo.substringAfter('+')) }, free)
    }

    fun cell(c: Context, i: Item, h: Float, size: Float, minIcon: Float, onTap: ((String) -> Unit)?): View = LinearLayout(c).apply {
        if (onTap != null && i.id != null) { isClickable = true; isFocusable = true; foreground = Ui.ripple(c, 12f); setOnClickListener { onTap(i.id) } }
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, Ui.dp(c, 6f), Ui.dp(c, 8f), Ui.dp(c, 6f))
        val icon = ComboView(c, i.combo, h)
        addView(LinearLayout(c).apply { minimumWidth = Ui.dp(c, minIcon); addView(icon) }, LinearLayout.LayoutParams(-2, -2))
        addView(Ui.text(c, i.what, size, Ui.TEXT, true).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(Ui.dp(c, if (minIcon == 0f) 8f else 10f), 0, 0, 0); setLineSpacing(0f, 1.02f) }, Ui.lp(w = 0, weight = 1f))
    }

    private fun grid(c: Context, list: List<Item>, cols: Int, h: Float, size: Float, minIcon: Float, onTap: ((String) -> Unit)?) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        for (line in list.chunked(cols)) addView(LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            for (k in 0 until cols) addView(line.getOrNull(k)?.let { cell(c, it, h, size, minIcon, onTap) } ?: View(c), LinearLayout.LayoutParams(0, -2, 1f))
        })
    }

    /** Bảng của một layout. [cols] cột cho nút đơn; tổ hợp dài hơn nên ít cột hơn. */
    fun view(c: Context, cfg: JSONObject, layout: String?, cols: Int, small: Boolean = false, onTap: ((String) -> Unit)? = null): LinearLayout = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        val (one, two, free) = items(c, cfg, layout)
        val h = if (small) 25f else 31f; val sz = if (small) 13f else 14.5f
        if (one.size <= 1 && two.isEmpty()) { addView(Ui.text(c, "Chưa gán nút nào", 15f, Ui.MUTED)); return@apply }
        addView(grid(c, one, cols, h, sz, h * 1.35f, onTap))
        if (two.isNotEmpty()) {
            addView(View(c).apply { setBackgroundColor(Ui.LINE) }, LinearLayout.LayoutParams(-1, maxOf(1, Ui.dp(c, 1f))).apply { topMargin = Ui.dp(c, 8f); bottomMargin = Ui.dp(c, 8f) })
            // Tổ hợp dài hơn nút đơn: thu nhỏ một chút cho vừa hai cột
            addView(grid(c, two, if (small) maxOf(2, cols - 1) else maxOf(1, cols), if (small) h else 26f, if (small) sz else 13.5f, 0f, onTap))
        }
        if (free.isNotEmpty() && !small) addView(Ui.text(c, "Nút còn trống: " + free.joinToString(", ") { ConfigStore.prettyKey(it) }, 13f, Ui.MUTED).apply { setPadding(0, Ui.dp(c, 12f), 0, 0) })
    }

    /** Vẽ bảng của một layout thành ảnh: tên game, tên layout, dòng PadMap ở cuối. */
    fun bitmap(c: Context, cfg: JSONObject, layout: String?): Bitmap {
        val pad = Ui.dp(c, 24f)
        val box = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Ui.BG); setPadding(pad, pad, pad, pad) }
        box.addView(Ui.text(c, ConfigStore.activeGame(c).name, 26f, Ui.TEXT, true))
        val many = ConfigStore.layoutList(cfg).size > 1 && layout != null
        box.addView(Ui.text(c, "Bảng phím tay cầm" + if (many) " · " + ConfigStore.layoutName(cfg, layout!!) else "", 15f, Ui.ACCENT_TEXT, true).apply { setPadding(0, Ui.dp(c, 2f), 0, 0) })
        box.addView(LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL; background = Ui.bg(Ui.CARD, 24f, null, c); val p = Ui.dp(c, 16f); setPadding(p, p, p, p); addView(view(c, cfg, layout, 2))
        }, Ui.lp(top = Ui.dp(c, 16f)))
        box.addView(LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, Ui.dp(c, 18f), 0, 0)
            addView(android.widget.ImageView(c).apply { setImageDrawable(Mascot(Mascot.Mood.HAPPY)) }, LinearLayout.LayoutParams(Ui.dp(c, 30f), Ui.dp(c, 30f)))
            addView(Ui.text(c, "Chơi game cảm ứng bằng tay cầm với PadMap", 13.5f, Ui.MUTED, true).apply { setPadding(Ui.dp(c, 10f), 0, 0, 0) })
        })
        val w = Ui.dp(c, 420f)
        box.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        box.layout(0, 0, w, box.measuredHeight)
        return Bitmap.createBitmap(w, box.measuredHeight.coerceAtLeast(1), Bitmap.Config.ARGB_8888).also { box.draw(Canvas(it)) }
    }

    fun share(a: Activity, cfg: JSONObject, layout: String?) {
        val bmp = bitmap(a, cfg, layout)
        thread {
            val f = File(a.cacheDir, "share").apply { mkdirs() }.let { File(it, "PadMap-bang-phim.png") }
            val ok = try { f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } } catch (_: Throwable) { false }
            a.runOnUiThread {
                if (!ok) { Toast.makeText(a, "Không tạo được ảnh", Toast.LENGTH_SHORT).show(); return@runOnUiThread }
                val u = ShareProvider.uri(a, f.name)
                a.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, u)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = android.content.ClipData.newRawUri("", u) }, "Gửi bảng phím"))
            }
        }
    }
}

/** Màn Bảng phím: xem từng layout, gửi ảnh. */
class KeyChartActivity : Activity(), NeedsPad {
    private lateinit var body: LinearLayout
    private var layout: String? = null
    private lateinit var pad: PadView
    private lateinit var detail: LinearLayout
    private var sel: String? = null
    private val real = PadCapture().apply { onPress = { pick(it) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        Ui.applyTheme(this)
        super.onCreate(savedInstanceState)
        Bridge.pauseForEdit(this) // để bấm nút thật là thấy nó làm gì
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        layout = ConfigStore.layoutList(ConfigStore.load(this)).firstOrNull()?.getString("id")
        Ui.screen(this, "Bảng phím", body, Ui.footer(this, Ui.button(this, "Sửa nút") { edit(null) },
            Ui.button(this, "Gửi ảnh", primary = true) { KeyChart.share(this, ConfigStore.load(this), layout) }))
    }

    override fun onResume() { super.onResume(); PadLabel.refresh(this); render() }

    private fun render() {
        body.removeAllViews()
        val cfg = ConfigStore.load(this); val lays = ConfigStore.layoutList(cfg)
        body.addView(Ui.text(this, ConfigStore.activeGame(this).name + ". Bấm nút thật hoặc chạm nút trên hình để xem nó làm gì.", 14.5f, Ui.MUTED).apply { setPadding(Ui.dp(context, 4f), 0, Ui.dp(context, 4f), Ui.dp(context, 14f)) })
        if (lays.size > 1) body.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(Ui.choices(context, lays.map { it.optString("name") }, lays.indexOfFirst { it.getString("id") == layout }.coerceAtLeast(0)) { layout = lays[it].getString("id"); render() })
        }, Ui.lp().apply { bottomMargin = Ui.dp(this@KeyChartActivity, 14f) })
        pad = PadView(this)
        pad.setOnTouchListener { v, e -> if (e.actionMasked == android.view.MotionEvent.ACTION_UP) pad.keyAt(e.x, e.y)?.let { v.performClick(); pick(it) }; true }
        detail = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, Ui.dp(context, 12f), 0, 0); minimumHeight = Ui.dp(context, 60f); gravity = Gravity.CENTER_VERTICAL }
        body.addView(Ui.card(this).apply { val p = Ui.dp(context, 16f); setPadding(p, Ui.dp(context, 18f), p, p); addView(pad); addView(detail) }, Ui.lp().apply { bottomMargin = Ui.dp(this@KeyChartActivity, 14f) })
        pick(sel)
        val wide = resources.configuration.screenWidthDp >= 560
        body.addView(Ui.card(this).apply { val p = Ui.dp(context, 16f); setPadding(p, p, p, p); tag = "chart"; addView(KeyChart.view(context, cfg, layout, if (wide) 3 else 2) { edit(it) }) })
    }

    /** Nút vừa bấm (thật hoặc trên hình): sáng lên, ghi mọi việc nó đang làm, chưa làm gì thì gán được luôn. */
    private fun pick(k: String?) {
        sel = k; pad.only(when (k) { "ls" -> "l3"; "rs" -> "r3"; else -> k }); detail.removeAllViews()
        if (k == null) { detail.addView(Ui.text(this, "Chọn một nút", 14.5f, Ui.MUTED).apply { gravity = Gravity.CENTER }); return }
        val keys = when (k) { "ls" -> listOf("ls:", "l3"); "rs" -> listOf("rs:", "r3"); else -> listOf(k) }
        val (one, two, _) = KeyChart.items(this, ConfigStore.load(this), layout)
        val hits = (one + two).filter { i -> i.combo.split("+").any { it in keys } }
        for (i in hits) detail.addView(KeyChart.cell(this, i, 30f, 15f, 76f) { edit(it) })
        val key = keys.last()
        if (hits.none { it.combo == key }) detail.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(LinearLayout(context).apply { minimumWidth = Ui.dp(context, 76f); addView(ComboView(context, key, 30f)) }, LinearLayout.LayoutParams(-2, -2))
            addView(Ui.text(context, if (hits.isEmpty()) "Chưa dùng" else "Bấm riêng: chưa dùng", 15f, Ui.MUTED).apply { setPadding(Ui.dp(context, 10f), 0, 0, 0) }, Ui.lp(w = 0, weight = 1f))
            addView(Ui.link(context, R.drawable.ic_plus, "Gán", 14.5f) { assign(key) })
        }, Ui.lp(top = Ui.dp(this, 4f)))
    }

    /** Gán nút còn trống cho một thao tác có sẵn trong layout đang xem. */
    private fun assign(key: String) {
        val cfg = ConfigStore.load(this)
        val list = ConfigStore.actions(cfg).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
            .filter { val m = it.optString("mode", "all"); (m == "all" || layout == null || m == layout) && it.optString("dir") != "look" }
        if (list.isEmpty()) { edit(null); return }
        Dlg(this).setTitle("${ConfigStore.prettyKey(key)} dùng để").setItems((list.map { a -> KeyChart.short(a) + (ConfigStore.combos(a).firstOrNull()?.let { " (" + ConfigStore.pretty(it) + ")" } ?: "") }).toTypedArray()) { _, w ->
            ConfigStore.setCombos(list[w], ConfigStore.combos(list[w]) + key); ConfigStore.save(this, cfg); render()
        }.show()
    }

    override fun dispatchKeyEvent(e: android.view.KeyEvent): Boolean = if (real.handleKey(e)) true else super.dispatchKeyEvent(e)
    override fun dispatchGenericMotionEvent(e: android.view.MotionEvent): Boolean = if (real.handleMotion(e)) true else super.dispatchGenericMotionEvent(e)

    /** Sang màn Gán nút, mở sẵn thao tác [id] nếu có. */
    private fun edit(id: String?) {
        startActivity(Intent(this, BindingsActivity::class.java).putExtra("edit", id).putExtra("layout", layout))
    }
}

/** Cho app khác đọc đúng tệp ảnh trong thư mục chia sẻ tạm (chỉ khi được cấp quyền kèm lời gửi). */
class ShareProvider : ContentProvider() {
    private fun file(u: Uri) = File(File(context!!.cacheDir, "share"), File(u.lastPathSegment ?: "").name)
    override fun onCreate() = true
    override fun getType(uri: Uri) = uri.path.orEmpty().let { if (it.endsWith(".png")) "image/png" else if (it.endsWith(".apk")) "application/vnd.android.package-archive" else "text/plain" }
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor = ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY)
    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor {
        val cols = p ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE); val f = file(uri)
        return MatrixCursor(cols).apply { addRow(cols.map { when (it) { OpenableColumns.DISPLAY_NAME -> f.name; OpenableColumns.SIZE -> f.length(); else -> null } }) }
    }
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, s: String?, a: Array<out String>?) = 0
    companion object { fun uri(c: Context, name: String): Uri = Uri.parse("content://${c.packageName}.share/$name") }
}

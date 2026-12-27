package com.padmap

import android.app.Activity
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import kotlin.concurrent.thread

/**
 * Trang của một trò chơi. Trên cùng là tranh nền pha từ icon game, nút Chơi và Đặt nút;
 * bên dưới là các thiết lập hay dùng, việc ít dùng nằm trong tờ trượt.
 */
class GameActivity : Activity() {
    private lateinit var title: TextView
    private lateinit var sub: TextView
    private lateinit var barTitle: TextView
    private lateinit var ai: AiCard
    private var aiOn = false
    private var aiStatus = ""
    private lateinit var id: String
    private var pkg: String? = null
    private var efb = false

    override fun onCreate(savedInstanceState: Bundle?) {
        Ui.applyTheme(this)
        super.onCreate(savedInstanceState)
        intent.getStringExtra("id")?.let { ConfigStore.setActive(this, it) }
        // Đổi trò khi đang chạy: nạp luôn bộ phím của trò này
        thread { Bridge.reload(this) }
        id = ConfigStore.activeId(this)
        pkg = GameApps.pkgOf(this, id)
        val name = ConfigStore.activeGame(this).name
        efb = ConfigStore.isEfootball(this) || name.startsWith("eFootball")

        val side = Ui.sidePad(this, Ui.dp(this, 20f))
        fun inset(top: Float) = Ui.lp(top = Ui.dp(this, top)).apply { marginStart = side; marginEnd = side }
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        // ---- Đầu trang: tranh nền, icon, tên ----
        val hero = Hero(this)
        hero.addView(GameIcon(this, id, pkg, name, 104f, shadow = true).apply {
            (layoutParams as LinearLayout.LayoutParams).gravity = Gravity.CENTER_HORIZONTAL
        })
        title = Ui.text(this, name, 27f, Ui.TEXT, true).apply { gravity = Gravity.CENTER; setPadding(side, Ui.dp(context, 16f), side, 0) }
        sub = Ui.text(this, "", 14f, Ui.MUTED).apply { gravity = Gravity.CENTER; setPadding(side, Ui.dp(context, 3f), side, 0) }
        hero.addView(title); hero.addView(sub)
        GameArt.load(this, id, pkg, name) { hero.art = it.cover; hero.invalidate() }
        body.addView(hero)

        // ---- Hai nút chính ----
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; tag = "c:quick" }
        val can = pkg != null && GameApps.installed(this, pkg!!)
        row.addView(if (can) Ui.pill(this, R.drawable.ic_play, "Chơi", Ui.ACCENT, Ui.ON_ACCENT) { play() }
            else Ui.pill(this, R.drawable.ic_games, "Chọn game", Ui.ACCENT, Ui.ON_ACCENT) { pickGame() }, LinearLayout.LayoutParams(0, Ui.dp(this, 56f), 1f))
        row.addView(Ui.pill(this, R.drawable.ic_move, "Đặt nút", Ui.CARD2, Ui.TEXT) { openLayoutEditor() },
            LinearLayout.LayoutParams(0, Ui.dp(this, 56f), 1f).apply { marginStart = Ui.dp(this@GameActivity, 10f) })
        body.addView(row, inset(18f))

        // ---- Đá AI / tự bấm ----
        ai = AiCard(this, { toggleAuto() }, null, efb)
        body.addView(ai, inset(14f))
        showAi()

        // ---- Thiết lập hay dùng ----
        // Người mới chỉ cần Chơi + Đặt nút: phần chỉnh chi tiết gập lại, bấm mới mở (nhớ lần sau)
        val gp = getSharedPreferences("padmap", MODE_PRIVATE)
        val adv = setup().apply { visibility = if (gp.getBoolean("gameAdv", false)) View.VISIBLE else View.GONE }
        val fold = Ui.card(this)
        fun foldRow(): View = Ui.row(this, R.drawable.ic_tune, "Thiết lập nâng cao", "Gán nút, bảng phím, độ nhạy và vài tùy chọn khác",
            value = if (adv.visibility == View.VISIBLE) "Thu gọn" else "Mở", divider = false) {
            val open = adv.visibility != View.VISIBLE; adv.visibility = if (open) View.VISIBLE else View.GONE
            gp.edit().putBoolean("gameAdv", open).apply(); fold.removeViewAt(1); fold.addView(foldRow())
        }.apply { tag = "c:adv" }
        fold.addView(captureRow()); fold.addView(foldRow())
        body.addView(fold, inset(14f))
        body.addView(adv, inset(10f))

        // ---- Việc ít dùng: mở thành tờ trượt ----
        val more = Ui.card(this).apply { tag = "c:more" }
        more.addView(Ui.row(this, if (efb) R.drawable.ic_ball else R.drawable.ic_touch, if (efb) "Tùy chọn Đá AI" else "Tùy chọn tự bấm", "Bước tự bấm, giảm sáng, báo khi xong") { aiSheet() })
        more.addView(Ui.row(this, R.drawable.ic_image, "Game, ảnh và màn hình", "Đổi game, ảnh thẻ, canh theo màn, " + if (id == ConfigStore.EFOOTBALL) "tablet" else "xóa") { gameSheet() })
        more.addView(Ui.row(this, R.drawable.ic_share, "Chia sẻ bộ phím", "Gửi bạn bè hoặc chuyển sang máy khác", divider = false) { shareSheet() })
        body.addView(more, inset(14f))
        body.addView(Ui.even(Ui.text(this, "Nút Bắt đầu ở Trang chủ dùng bộ phím của trò bạn mở gần nhất.", 13f, Ui.MUTED)).apply {
            gravity = Gravity.CENTER; setPadding(0, Ui.dp(context, 18f), 0, Ui.dp(context, 26f))
        }, inset(0f))

        // ---- Thanh đầu nổi trên tranh, có nền khi cuộn ----
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val glass = Color.argb(84, 0, 0, 0)
        val back = Ui.iconButton(this, R.drawable.ic_back, "Quay lại", Color.WHITE, glass) { finish() }
        val help = Ui.iconButton(this, R.drawable.ic_help, "Xem hướng dẫn màn này", Color.WHITE, glass) { Coach.show(window.decorView as ViewGroup, "game", coachSteps()) }
        barTitle = Ui.text(this, name, 18f, Ui.TEXT, true).apply { gravity = Gravity.CENTER; alpha = 0f; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        bar.addView(back); bar.addView(barTitle, Ui.lp(w = 0, weight = 1f)); bar.addView(help)
        val barBg = View(this).apply { setBackgroundColor(Ui.BG); alpha = 0f }

        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; addView(body) }
        val root = FrameLayout(this).apply { setBackgroundColor(Ui.BG) }
        root.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        root.addView(barBg, FrameLayout.LayoutParams(-1, 0))
        root.addView(bar, FrameLayout.LayoutParams(-1, -2))
        var solid = false
        scroll.setOnScrollChangeListener { _, _, y, _, _ ->
            val a = ((y - (title.top - barBg.height).toFloat()) / Ui.dp(this, 26f)).coerceIn(0f, 1f)
            barBg.alpha = a; barTitle.alpha = a
            if ((a > .5f) != solid) {
                solid = a > .5f
                for (b in listOf(back, help)) { b.imageTintList = android.content.res.ColorStateList.valueOf(if (solid) Ui.TEXT else Color.WHITE); b.background = if (solid) null else Ui.bg(glass, 22f, null, this) }
                Ui.barIcons(this, dark = solid && Ui.light)
            }
        }
        root.setOnApplyWindowInsetsListener { _, ins ->
            val b = Ui.bars(ins); val p = Ui.dp(this, 12f)
            bar.setPadding(p + b[0], b[1] + Ui.dp(this, 6f), p + b[2], Ui.dp(this, 6f))
            barBg.layoutParams = barBg.layoutParams.apply { height = b[1] + Ui.dp(this@GameActivity, 56f) }
            hero.setPadding(0, b[1] + Ui.dp(this, 52f), 0, 0)
            scroll.setPadding(0, 0, 0, b[3])
            ins
        }
        setContentView(root)
        Ui.drawBehindBars(this)
        Ui.barIcons(this, dark = false)
        Coach.auto(this, "game", coachSteps())
    }

    /** Nền đầu trang: tranh mờ của game, tan dần vào nền app. */
    private class Hero(c: android.content.Context) : LinearLayout(c) {
        var art: android.graphics.Bitmap? = null
        private val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        private val dst = android.graphics.Rect()
        init { orientation = VERTICAL; setWillNotDraw(false) }
        override fun onDraw(c: Canvas) {
            val a = art ?: return
            val s = maxOf(width, height)
            dst.set((width - s) / 2, (height - s) / 2, (width + s) / 2, (height + s) / 2)
            p.shader = null; p.alpha = 255
            c.save(); c.clipRect(0, 0, width, height - 3); c.drawBitmap(a, null, dst, p); c.restore()
            val bg = Ui.BG
            p.shader = LinearGradient(0f, 0f, 0f, height.toFloat(), intArrayOf(Color.argb(46, 0, 0, 0), bg and 0x00FFFFFF, bg and 0x00FFFFFF or (0xB8 shl 24), bg), floatArrayOf(0f, .28f, .74f, .97f), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)
        }
    }

    // ---------- Các nhóm thiết lập ----------

    /** Đặt nút tự động: luôn hiện, kể cả khi phần nâng cao đang gập. */
    private fun captureRow(): View {
        val cfg = ConfigStore.load(this)
        return if (efb) Ui.row(this, R.drawable.ic_camera, "Tự đặt nút từ ảnh game", "Mở màn chỉnh nút của game rồi bấm chụp. Dễ nhất khi đổi máy") { startCapture() }.apply { tag = "c:capture" }
        else Ui.row(this, R.drawable.ic_target, "Đặt nút nhanh", "Vào trận, chạm vào từng nút của game",
            value = if (QuickPlace.steps(cfg, null).isNotEmpty() && !QuickPlace.done(this)) "Chưa đặt" else null, chevron = true) { startQuick() }.apply { tag = "c:capture" }
    }

    private fun setup(): LinearLayout {
        val card = Ui.card(this).apply { tag = "c:setup" }
        val cfg = ConfigStore.load(this)
        card.addView(Ui.row(this, R.drawable.ic_keys, "Gán nút", "Phím, tổ hợp phím, layout D‑pad") { openBindings() })
        card.addView(Ui.row(this, R.drawable.ic_card, "Bảng phím", "Nút nào làm gì, gửi ảnh cho bạn bè") { startActivity(Intent(this, KeyChartActivity::class.java)) })
        card.addView(Ui.row(this, R.drawable.ic_tune, "Độ nhạy", if (efb) "Cần trái, vuốt, gạt cần phải, phạt góc" else "Cần, cò, độ dài và tốc độ vuốt") { startActivity(Intent(this, SensitivityActivity::class.java)) })
        card.addView(Ui.row(this, R.drawable.ic_text, "Hiển thị khi chơi", "Tên nút trên game, tên layout, rung") { displaySheet() })
        card.addView(Ui.switchRow(this, R.drawable.ic_bolt, "Tự bật khi mở game", if (pkg == null) "Chọn game trước để dùng" else "Vào game là chạy, thoát thì tắt", AutoMap.isOn(this, id), divider = !efb) { on ->
            val g = ConfigStore.activeGame(this)
            if (pkg == null) { pickGame(); false }
            // Trò tự thêm chưa hỏi về rủi ro: hỏi trước, đồng ý thì vẽ lại trang với công tắc đã bật
            else if (on && Risky.mustAsk(this, id, pkg, g.name)) { Risky.gate(this, id, pkg, g.name) { AutoMap.set(this, id, true); recreate() }; false }
            else { AutoMap.set(this, id, on); true }
        }.apply { tag = "c:automap" })
        if (!efb) {
            val mk = ConfigStore.mouseKey(cfg)
            card.addView(Ui.row(this, R.drawable.ic_mouse, "Chuột ảo", if (mk.isEmpty()) "Con trỏ để bấm menu bằng tay cầm" else "Cần phải di chuyển, A bấm, B tắt",
                value = if (mk.isEmpty()) "Tắt" else ConfigStore.prettyKey(mk)) { pickMouseKey() })
            card.addView(Ui.switchRow(this, R.drawable.ic_stick, "D‑pad thay cần trái", "Khi cần trái hỏng hoặc bị trôi", cfg.optBoolean("dpadJoy", false)) { on -> dpadJoy(on) })
            val tpl = Templates.byId(cfg.optString("template"))
            card.addView(Ui.row(this, R.drawable.ic_layout, "Bố cục mẫu", "Thay hết nút bằng bố cục có sẵn", value = tpl?.name ?: "Trống", divider = false) { template(tpl?.id) })
        }
        return card
    }

    private fun sheet(title: String, fill: LinearLayout.(Dlg) -> Unit) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; val p = Ui.dp(context, 4f); setPadding(p, 0, p, 0) }
        val d = Dlg(this).setTitle(title).setView(box)
        box.fill(d); d.show()
    }

    private fun aiSheet() = sheet(if (efb) "Tùy chọn Đá AI" else "Tùy chọn tự bấm") { d ->
        val prefs = getSharedPreferences("padmap", MODE_PRIVATE)
        addView(Ui.row(context, R.drawable.ic_touch, "Bật thủ công", if (efb) "Máy có nhiều tài khoản: tự vào bản game muốn đá" else "Tự vào game rồi bấm Tiếp tục trên nút AI") { d.closeThen { if (aiOn) toast("Đang chạy, dừng trước đã") else toggleAuto(manual = true) } })
        addView(Ui.row(context, R.drawable.ic_list, "Các bước tự bấm", "Bật, tắt, thêm bước, giới hạn số trận") { d.closeThen { startActivity(Intent(this@GameActivity, AutoRulesActivity::class.java)) } })
        addView(Ui.switchRow(context, R.drawable.ic_eye_off, "Giấu tay cầm khỏi game", "Để vừa cầm tay cầm vừa cho máy tự đá", ConfigStore.load(context).optBoolean("hidePad", false)) { on ->
            val c = ConfigStore.load(this@GameActivity); c.put("hidePad", on); ConfigStore.save(this@GameActivity, c); thread { Bridge.reload(this@GameActivity) }; true
        })
        if (efb) addView(Ui.switchRow(context, R.drawable.ic_reset, "Tự nối lại mạng khi game xoay mãi", "Xoay quá 20 giây thì tắt Wi-Fi rồi bật lại. Đang dùng 4G/5G thì tắt bật 4G/5G", prefs.getBoolean("aiNet", true)) { on -> prefs.edit().putBoolean("aiNet", on).apply(); true })
        addView(Ui.switchRow(context, R.drawable.ic_dim, "Giảm sáng khi tự chạy", "Đỡ nóng, đỡ tốn pin. Tạm dừng là sáng lại", prefs.getBoolean("aiDim", false)) { on -> prefs.edit().putBoolean("aiDim", on).apply(); true })
        addView(Ui.switchRow(context, R.drawable.ic_bell, "Rung và chuông khi xong", "Báo cả khi bị kẹt ở màn lạ", prefs.getBoolean("aiAlert", true), divider = false) { on -> prefs.edit().putBoolean("aiAlert", on).apply(); true })
    }

    /** Những thứ hiện đè lên game. Dùng chung cho mọi trò. */
    private fun displaySheet() = sheet("Hiển thị khi chơi") { _ ->
        val p = getSharedPreferences("padmap", MODE_PRIVATE)
        val dim = Press.slider(context, "Độ đậm tên nút", p.getInt("labelAlpha", 72).toDouble(), 20.0, 78.0, 2.0, { "${it.toInt()}%" }) {
            p.edit().putInt("labelAlpha", it.toInt()).apply(); OverlayService.instance?.hud?.refresh()
        }.apply { setPadding(Ui.dp(context, 18f), 0, Ui.dp(context, 18f), Ui.dp(context, 10f)); visibility = if (p.getBoolean("labels", false)) View.VISIBLE else View.GONE }
        addView(Ui.switchRow(context, R.drawable.ic_text, "Tên nút trên game", "Ký hiệu nút tay cầm hiện cạnh từng nút của game", p.getBoolean("labels", false)) { on ->
            p.edit().putBoolean("labels", on).apply(); dim.visibility = if (on) View.VISIBLE else View.GONE; OverlayService.instance?.hud?.setLabels(on); true
        })
        addView(dim)
        addView(Ui.switchRow(context, R.drawable.ic_layout, "Tên layout khi đổi", "Hiện một nhịp ở đầu màn hình", p.getBoolean("layoutChip", true)) { on -> p.edit().putBoolean("layoutChip", on).apply(); true })
        addView(Ui.switchRow(context, R.drawable.ic_vibrate, "Rung khi đổi layout", "Rung tay cầm nếu có mô tơ, không thì rung máy", p.getBoolean("layoutBuzz", false), divider = false) { on -> p.edit().putBoolean("layoutBuzz", on).apply(); true })
    }

    private fun gameSheet() = sheet("Game, ảnh và màn hình") { d ->
        val a = this@GameActivity; val gid = a.id; val own = GameApps.hasCustomIcon(a, gid); val mine = gid != ConfigStore.EFOOTBALL
        addView(Ui.row(a, R.drawable.ic_games, "Game sẽ mở", "Khi bấm Chơi", value = pkg?.let { GameApps.label(a, it) } ?: "Chưa chọn") { d.closeThen { pickGame() } })
        addView(Ui.row(a, R.drawable.ic_image, if (own) "Đổi ảnh riêng" else "Chọn ảnh từ thư viện", "Ảnh hiện trên thẻ trò chơi") {
            d.closeThen { startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), PICK_IMG) }
        })
        if (own) addView(Ui.row(a, R.drawable.ic_x, "Bỏ ảnh riêng", if (pkg != null) "Dùng lại icon của game" else "Dùng lại chữ cái đầu") { d.closeThen { GameApps.clearCustomIcon(a, gid); recreate() } })
        addView(Ui.switchRow(a, R.drawable.ic_phone, "Tự canh theo màn hình", "Vị trí nút tự đổi giữa điện thoại và tablet. Máy này: ${Fit.bucketName(ConfigStore.bucketNow(a))}", ConfigStore.autoFit(a), divider = mine || pkg != null) { on ->
            ConfigStore.setAutoFit(a, on); thread { Bridge.reload(a) }; true
        })
        if (pkg != null && Shortcuts.canPin(a)) addView(Ui.row(a, R.drawable.ic_home_add, "Lối tắt ra màn hình chính", "Một chạm là bật map và vào game", divider = mine) { d.closeThen { Shortcuts.pin(a, gid) } })
        if (mine) {
            addView(Ui.row(a, R.drawable.ic_edit, "Đổi tên") { d.closeThen { rename() } })
            addView(Ui.row(a, R.drawable.ic_trash, "Xóa trò này", "Xóa cả bộ phím và vị trí", divider = false, chevron = false, danger = true) { d.closeThen { delete() } })
        }
    }

    private fun shareSheet() = sheet("Chia sẻ bộ phím") { d ->
        val a = this@GameActivity
        addView(Ui.row(a, R.drawable.ic_share, "Gửi bộ phím", "Gửi mã qua Zalo, Messenger hoặc lưu lại") { d.closeThen {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, Share.export(a)), "Gửi bộ phím"))
        } })
        addView(Ui.row(a, R.drawable.ic_import, "Nhập bộ phím", "Dán mã bắt đầu bằng PADMAP1:", divider = false) { d.closeThen { importCode() } })
    }

    private fun importCode() {
        val f = Ui.field(this, "Dán mã vào đây").apply { minLines = 3; gravity = Gravity.TOP }
        Dlg(this).setTitle("Nhập bộ phím").setMessage("Bộ phím hiện tại của trò này sẽ được thay.").setView(f)
            .setPositiveButton("Nhập") { _, _ ->
                val err = Share.import(this, f.text.toString())
                toast(err ?: "Đã nhập bộ phím")
                if (err == null) { thread { Bridge.reload(this) }; recreate() }
            }.setNegativeButton("Hủy", null).show()
    }

    private fun template(cur: String?) {
        Templates.choose(this, cur ?: Templates.guess(pkg, ConfigStore.activeGame(this).name), "Đổi bố cục mẫu") { t ->
            Dlg(this).setTitle("Thay toàn bộ nút?")
                .setMessage("Các nút và vị trí đang có của trò này sẽ bị thay bằng " + (Templates.byId(t)?.let { "bố cục ${it.name}" } ?: "bố cục trống") + ".")
                .setPositiveButton("Thay") { _, _ ->
                    if (t != null) ConfigStore.applyTemplate(this, t)
                    else { val c = JSONObject(Config.blank()); ConfigStore.load(this).let { o -> for (k in listOf("deviceName", "axes", "buttons")) o.opt(k)?.let { c.put(k, it) } }; ConfigStore.save(this, c) }
                    thread { Bridge.reload(this) }; recreate()
                }.setNegativeButton("Hủy", null).show()
        }
    }

    /** Bật / tắt D-pad thay cần trái. Trả false nếu còn phải hỏi (công tắc giữ nguyên, hỏi xong tự nạp lại). */
    private fun dpadJoy(on: Boolean): Boolean {
        val dirs = setOf("dup", "ddown", "dleft", "dright")
        val c = ConfigStore.load(this)
        val used = ConfigStore.actions(c).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
            .filter { x -> ConfigStore.combos(x).any { it.split("+").any { k -> k.trim() in dirs } } }
        fun apply() {
            if (on) for (x in used) ConfigStore.setCombos(x, ConfigStore.combos(x).filter { cb -> cb.split("+").none { k -> k.trim() in dirs } })
            c.put("dpadJoy", on); ConfigStore.save(this, c); thread { Bridge.reload(this) }
        }
        if (on && used.isNotEmpty()) {
            Dlg(this).setTitle("D‑pad đang được gán")
                .setMessage("Đang dùng cho: " + used.joinToString(", ") { it.optString("name") } + ". Bật thì các nút này bỏ gán D‑pad.")
                .setPositiveButton("Bật") { _, _ -> apply(); recreate() }.setNegativeButton("Hủy", null).show()
            return false
        }
        apply(); return true
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun pickGame() = GameApps.pick(this, "Chọn game cho \"${ConfigStore.activeGame(this).name}\"") { a ->
        Risky.confirm(this, a.pkg, a.label) { GameApps.setPkg(this, id, a.pkg); recreate() }
    }

    /** Chơi: giao cho màn chính (tự kích hoạt nếu cần, bật map phím, nút nổi, rồi mở game). */
    private fun play() {
        ConfigStore.setActive(this, id)
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("act", "play"))
    }

    private fun coachSteps() = listOf(
        Coach.Step(null, "Trang của trò chơi", "Việc hay dùng nằm ở trên. Việc ít dùng nằm trong ba dòng cuối, bấm vào là mở ra."),
        Coach.Step("c:quick", "Chơi và Đặt nút", "Chơi: bật map phím rồi mở game.\nĐặt nút: vào game, kéo từng chấm tới đúng nút trên màn hình."),
        Coach.Step("c:ai", if (efb) "Đá AI" else "Tự bấm theo hình", if (efb) "PadMap mở game, tự vào sự kiện VS AI và tự bấm qua mọi màn giữa các trận tới khi xong hết sự kiện."
            else "Khoanh một hình trên màn game, PadMap tự chạm khi thấy hình đó."),
        Coach.Step("c:setup", "Thiết lập", if (efb) "Tự đặt nút từ ảnh: vào Cài đặt nút (Button Configuration) của game, tab Attacking, bấm nút chụp nổi. PadMap tự đặt chấm đúng chỗ.\nGán nút và độ nhạy cũng ở đây."
            else "Đặt nút nhanh: vào trận, PadMap hỏi nút nào thì bạn chạm vào nút đó của game.\nGán nút, độ nhạy, chuột ảo để bấm menu, bố cục mẫu theo thể loại."),
        Coach.Step("c:more", "Thêm", "Tùy chọn tự đá, đổi game và ảnh thẻ, gửi bộ phím cho bạn bè."),
    )

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode == PICK_IMG && resultCode == RESULT_OK && uri != null) {
            val ok = GameApps.saveCustomIcon(this, ConfigStore.activeId(this), uri)
            Toast.makeText(this, if (ok) "Đã đổi ảnh" else "Không đọc được ảnh này", Toast.LENGTH_SHORT).show()
            recreate()
        }
    }

    companion object { private const val PICK_IMG = 41 }

    private fun startCapture() = startInGame(OverlayService.ACTION_CAPTURE)
    private fun startQuick() {
        if (pkg == null) { toast("Chọn game trước, để PadMap mở đúng game"); pickGame(); return }
        startInGame(OverlayService.ACTION_QUICK)
    }

    /** Hiện nút nổi của [action] rồi mở game, người chơi vào đúng màn thì bấm. */
    private fun startInGame(action: String) = Need.active(this) { Need.overlay(this) { inGame(action) } }
    private fun inGame(action: String) {
        val g = ConfigStore.activeGame(this); val p = GameApps.pkgOf(this, g.id)
        Risky.gate(this, g.id, p, g.name) {
            startForegroundService(Intent(this, OverlayService::class.java).setAction(action))
            p?.takeIf { GameApps.installed(this, it) }?.let { GameApps.launch(this, it) }
        }
    }

    private fun showAi() {
        val last = getSharedPreferences("padmap", MODE_PRIVATE).getString("aiLast", null)
        val idle = if (last != null) "Lần trước: $last" else if (efb && Cloud.free(this)) "Bản miễn phí: ${Cloud.state(this)?.freeAi ?: Free.AI_WEEK} trận mỗi tuần" else if (efb) "Để máy tự đá hết sự kiện" else "Tự chạm khi thấy đúng hình đã khoanh"
        ai.show(if (efb) "Đá AI" else "Tự bấm theo hình", if (aiOn || aiStatus.isNotEmpty()) aiStatus.ifEmpty { idle } else idle, aiOn)
    }

    private fun toggleAuto(manual: Boolean = false) {
        val s = Bridge.svc ?: run { Need.active(this) { toggleAuto(manual) }; return }
        if (aiOn) { thread { val r = try { s.auto("stop") } catch (e: Throwable) { "Lỗi: $e" }; runOnUiThread { aiOn = false; aiStatus = r; showAi() } }; return }
        val go = {
            AutoStart.start(this, manual, launch = true) { ok, r ->
                aiOn = ok; aiStatus = if (ok) r else ""; showAi()
                if (!ok) toast(r)
            }
        }
        Need.overlay(this) { if (efb) Risky.confirmAutoplay(this) { go() } else go() }
    }

    override fun onResume() {
        super.onResume()
        Bridge.resumeAfterEdit(this)
        AutoMap.ensure(this)
        showAi()
        Bridge.svc?.let { sv -> thread {
            val st = try { sv.auto("status") } catch (_: Throwable) { "" }
            runOnUiThread { aiOn = st.startsWith("Đang tự"); aiStatus = st.takeIf { it != "Đang tắt" } ?: ""; showAi() }
        } }
        val cfg = ConfigStore.load(this)
        val n = ConfigStore.actions(cfg).length(); val l = ConfigStore.layoutList(cfg).size
        sub.text = if (n == 0) "Chưa đặt nút" else if (l > 1) "$l bộ nút, đổi bằng D‑pad" else "Đã có bộ nút"
    }

    /** Màn Bố trí nút cần đọc tay cầm trực tiếp: tạm dừng map phím, quay lại thì chạy tiếp. */
    private fun openBindings() {
        Bridge.pauseForEdit(this)
        startActivity(Intent(this, BindingsActivity::class.java))
    }

    private fun openLayoutEditor() = Need.overlay(this) {
        startForegroundService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_EDIT))
        Toast.makeText(this, "Mở game, rồi bấm nút tay cầm nổi trên màn hình", Toast.LENGTH_LONG).show()
    }

    /** Chọn nút bật chuột ảo; nút đang gán cho thao tác khác thì hỏi bỏ gán. */
    private fun pickMouseKey() {
        val keys = listOf("select", "start", "l3", "r3", "")
        val labels = keys.map { if (it.isEmpty()) "Tắt chuột ảo" else ConfigStore.prettyKey(it) }.toTypedArray()
        Dlg(this).setTitle("Nút bật chuột ảo").setSingleChoiceItems(labels, keys.indexOf(ConfigStore.mouseKey(ConfigStore.load(this)))) { _, w ->
            val k = keys[w]
            val c = ConfigStore.load(this)
            val used = ConfigStore.actions(c).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
                .filter { x -> k.isNotEmpty() && ConfigStore.combos(x).any { cb -> cb.split("+").any { it.trim() == k } } }
            val layoutKey = ConfigStore.layoutList(c).firstOrNull { it.optString("key") == k }
            if (layoutKey != null) { Toast.makeText(this, "${ConfigStore.prettyKey(k)} đang dùng để đổi layout", Toast.LENGTH_LONG).show(); return@setSingleChoiceItems }
            val apply = {
                for (x in used) ConfigStore.setCombos(x, ConfigStore.combos(x).filter { cb -> cb.split("+").none { it.trim() == k } })
                c.put("mouseToggle", k); ConfigStore.save(this, c); thread { Bridge.reload(this) }; recreate()
            }
            if (used.isNotEmpty()) Dlg(this).setTitle("${ConfigStore.prettyKey(k)} đang được gán")
                .setMessage("Đang dùng cho: " + used.joinToString(", ") { it.optString("name") } + ". Dùng làm nút chuột ảo thì bỏ gán ở đó.")
                .setPositiveButton("Đồng ý") { _, _ -> apply() }.setNegativeButton("Hủy", null).show()
            else apply()
        }.show()
    }

    private fun rename() {
        val f = Ui.field(this, "Tên trò chơi", ConfigStore.activeGame(this).name)
        Dlg(this).setTitle("Đổi tên trò chơi").setView(f)
            .setPositiveButton("Lưu") { _, _ ->
                ConfigStore.renameGame(this, ConfigStore.activeId(this), f.text.toString()); recreate()
            }.setNegativeButton("Hủy", null).show()
    }

    private fun delete() {
        Dlg(this).setTitle("Xóa \"${ConfigStore.activeGame(this).name}\"?")
            .setMessage("Bộ phím và vị trí của trò này sẽ mất hẳn.")
            .setPositiveButton("Xóa") { _, _ ->
                ConfigStore.deleteGame(this, ConfigStore.activeId(this)); thread { Bridge.reload(this) }; finish()
            }.setNegativeButton("Thôi", null).show()
    }
}

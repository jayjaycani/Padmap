package com.padmap

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import rikka.shizuku.Shizuku
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private var svc: IMapperService?
        get() = Bridge.svc
        set(v) { Bridge.svc = v; if (v != null) AutoMap.ensure(this) }
    private val ui = Handler(Looper.getMainLooper())
    private var lastEnsured: IMapperService? = null
    private val prefs by lazy { getSharedPreferences("padmap", MODE_PRIVATE) }

    private lateinit var face: ImageView
    private lateinit var stateTitle: TextView
    private lateinit var stateText: TextView
    private lateinit var diagBtn: TextView
    private lateinit var wifiBtn: TextView
    private var lastResult: String? = null
    private lateinit var mainBtn: Button
    private lateinit var logView: TextView
    private lateinit var gamesBox: GameGrid
    private var dragOrder: MutableList<String>? = null
    private lateinit var updateBox: LinearLayout
    private var busy = false
    private var polling = false

    // ----- Shizuku: vẫn giữ làm phương án dự phòng (mục Công cụ) -----
    private val args by lazy {
        Shizuku.UserServiceArgs(ComponentName(packageName, MapperService::class.java.name))
            .daemon(true).processNameSuffix("mapper").debuggable(BuildConfig.DEBUG).version(BuildConfig.VERSION_CODE)
    }
    private val conn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (binder != null && binder.pingBinder()) {
                svc = IMapperService.Stub.asInterface(binder); refresh("Đã kết nối qua Shizuku.")
            }
        }
        override fun onServiceDisconnected(name: ComponentName?) { svc = null; refresh("Mất kết nối Shizuku.") }
    }
    private val permListener = Shizuku.OnRequestPermissionResultListener { _, r ->
        if (r == PackageManager.PERMISSION_GRANTED) bindShizuku() else refresh("Bạn đã từ chối quyền Shizuku.")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        Ui.applyTheme(this)
        super.onCreate(savedInstanceState)
        Shizuku.addRequestPermissionResultListener(permListener)

        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        Ui.fitInsets(body, Ui.dp(this, 20f))

        // ---- Đầu trang: logo + tên ----
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(ImageView(this).apply {
            setImageDrawable(Mascot(Mascot.Mood.HAPPY))
        }, LinearLayout.LayoutParams(Ui.dp(this, 48f), Ui.dp(this, 48f)))
        val names = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dp(context, 12f), 0, 0, 0) }
        names.addView(Ui.text(this, "PadMap", 24f, Ui.TEXT, true))
        names.addView(Ui.text(this, "Tay cầm thành cảm ứng · bản ${BuildConfig.VERSION_NAME}", 13f, Ui.MUTED))
        head.addView(names)
        body.addView(head)

        // ---- Thẻ trạng thái + nút chính ----
        val card = Ui.card(this).apply {
            val p = Ui.dp(context, 18f); setPadding(p, p, p, p)
            background = Ui.bg(Ui.CARD, 18f, Ui.LINE, context)
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        face = ImageView(this).apply { setImageDrawable(Mascot(Mascot.Mood.SLEEP)) }
        row.addView(face, LinearLayout.LayoutParams(Ui.dp(this, 52f), Ui.dp(this, 52f)))
        stateTitle = Ui.text(this, "", 18f, Ui.TEXT, true).apply { setPadding(Ui.dp(context, 14f), 0, 0, 0) }
        row.addView(stateTitle, Ui.lp(w = 0, weight = 1f))
        card.addView(row)
        stateText = Ui.text(this, "", 14f, Ui.MUTED).apply { setPadding(0, Ui.dp(context, 8f), 0, Ui.dp(context, 14f)) }
        card.addView(stateText)
        diagBtn = Ui.text(this, "Chi tiết lỗi ›", 13f, Ui.ACCENT_TEXT, true).apply {
            setPadding(0, 0, 0, Ui.dp(context, 12f)); visibility = View.GONE
            setOnClickListener { SetupActivity.showDiag(this@MainActivity) }
        }
        card.addView(diagBtn)
        wifiBtn = Ui.text(this, "Mở Gỡ lỗi qua Wi‑Fi ›", 14f, Ui.ACCENT_TEXT, true).apply {
            setPadding(0, 0, 0, Ui.dp(context, 12f)); visibility = View.GONE
            setOnClickListener { SetupActivity.openWireless(this@MainActivity) }
        }
        card.addView(wifiBtn)
        mainBtn = Ui.button(this, "", primary = true) { onMain() }.apply { minHeight = Ui.dp(context, 54f); textSize = 17f }
        card.addView(mainBtn)
        card.tag = "c:status"; mainBtn.tag = "c:mainbtn"
        body.addView(card, Ui.lp(top = Ui.dp(this, 18f)))

        updateBox = Ui.card(this).apply { visibility = View.GONE }
        body.addView(updateBox, Ui.lp(top = Ui.dp(this, 12f)))

        // ---- Trò chơi ----
        body.addView(Ui.header(this, "Trò chơi"))
        gamesBox = GameGrid(this).apply {
            tag = "c:games"
            onDragOver = { id, to ->
                val o = dragOrder ?: ConfigStore.games(this@MainActivity).map { it.id }.toMutableList()
                o.remove(id); o.add(to.coerceIn(0, o.size), id); dragOrder = o
                renderGames(id)
            }
            onDrop = { _ -> dragOrder?.let { ConfigStore.setOrder(this@MainActivity, it) }; dragOrder = null; renderGames() }
            onDragEnd = { dragOrder = null; renderGames() }
            onHold = { id -> ConfigStore.games(this@MainActivity).firstOrNull { it.id == id }?.let { gameMenu(it.id, it.name) } }
        }
        body.addView(gamesBox)

        // ---- Cài đặt & trợ giúp (gọn: 2 dòng, mục con nằm trong) ----
        body.addView(Ui.header(this, "Khác"))
        val tools = Ui.card(this).apply { tag = "c:tools" }
        tools.addView(tile(R.drawable.ic_gear, "Cài đặt", "Kích hoạt, bấm thử tay cầm, sao lưu, tắt PadMap", true) {
            startActivity(Intent(this, SettingsActivity::class.java))
        })
        tools.addView(tile(R.drawable.ic_help, "Trợ giúp", "Hướng dẫn, hỗ trợ & góp ý, điều khoản", false) {
            startActivity(Intent(this, HelpActivity::class.java))
        }.apply { tag = "c:guide" })
        body.addView(tools)

        logView = TextView(this).apply {
            typeface = Typeface.MONOSPACE; textSize = 12f; setTextColor(Ui.MUTED)
            setPadding(0, Ui.dp(context, 12f), 0, 0); visibility = View.GONE
        }
        body.addView(logView)

        setContentView(ScrollView(this).apply { setBackgroundColor(Ui.BG); addView(body) })
        refresh(null)
        Coach.auto(this, "main", coachSteps())
        Coach.helpButton(this, "main") { coachSteps() }
        themeButton()
    }

    /** Nút đổi nền tối / sáng ở góc trên phải (giữ lâu: Theo máy). */
    private fun themeButton() {
        val root = window.decorView as android.view.ViewGroup
        val b = ImageView(this).apply {
            setImageResource(if (Ui.light) R.drawable.ic_moon else R.drawable.ic_sun)
            imageTintList = android.content.res.ColorStateList.valueOf(Ui.TEXT)
            val p = Ui.dp(context, 8f); setPadding(p, p, p, p)
            background = Ui.bg(Ui.CARD, 18f, Ui.LINE, context); elevation = Ui.dp(context, 4f).toFloat()
            contentDescription = if (Ui.light) "Chuyển nền tối" else "Chuyển nền sáng"
            val prefs = getSharedPreferences("padmap", MODE_PRIVATE)
            setOnClickListener { prefs.edit().putInt("theme", if (Ui.light) 0 else 1).apply(); recreate() }
            setOnLongClickListener {
                prefs.edit().putInt("theme", 2).apply()
                Toast.makeText(this@MainActivity, "Giao diện: theo máy", Toast.LENGTH_SHORT).show(); recreate(); true
            }
        }
        val s = Ui.dp(this, 36f)
        root.addView(b, android.widget.FrameLayout.LayoutParams(s, s, Gravity.TOP or Gravity.END).apply {
            topMargin = Ui.dp(this@MainActivity, 44f); rightMargin = Ui.dp(this@MainActivity, 60f)
        })
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        when (intent.getStringExtra("act")) {
            "shizuku" -> connectShizuku()
            "kill" -> killService()
            "devices" -> call { it.listDevices() }
        }
    }

    private fun coachSteps() = listOf(
        Coach.Step(null, "Chào mừng đến PadMap 👋", "PadMap biến tay cầm thành thao tác chạm trên màn hình, để chơi game cảm ứng (vd eFootball) bằng tay cầm.\n\nMình sẽ chỉ nhanh từng phần. Bấm Tiếp để xem, hoặc Bỏ qua."),
        Coach.Step("c:status", "Thẻ trạng thái", "Cho biết PadMap đã kích hoạt chưa và tay cầm đã kết nối chưa.\n• Tay cầm cười: đang chạy.\n• Buồn: chưa thấy tay cầm.\n• Ngủ: đang tắt.\nGặp lỗi thì bấm \"Chi tiết lỗi\" ngay trong thẻ."),
        Coach.Step("c:mainbtn", "Nút chính", "Lần đầu: bấm để kích hoạt (PadMap dẫn bạn bật Gỡ lỗi qua Wi‑Fi và ghép nối, làm 1 lần).\nTừ lần sau: bấm để bật / tắt map phím."),
        Coach.Step("c:games", "Trò chơi", "Mỗi ô là một game, có bộ phím riêng.\n• Chạm vào ô: đặt nút, độ nhạy, đá AI…\n• ▶ Chơi: bật map phím và mở game luôn.\n• Giữ rồi kéo một ô: đổi chỗ. Giữ yên rồi thả: đổi tên, xóa.\n• + Tạo trò mới: thêm game khác (chọn từ app đã cài)."),
        Coach.Step("c:tools", "Cài đặt", "Kích hoạt lại, bấm thử tay cầm, sao lưu / khôi phục, tắt hẳn PadMap.\nNút mặt trăng / mặt trời ở góc trên: đổi nền tối / sáng."),
        Coach.Step("c:guide", "Quên cách dùng?", "Vào Trợ giúp › Hướng dẫn sử dụng để đọc lại, hoặc bấm \"Xem lại hướng dẫn từ đầu\" để mọi màn hiện lại hướng dẫn như mới cài.\nMỗi màn cũng có nút ? ở góc trên phải."),
    )

    private fun tile(icon: Int, title: String, sub: String, divider: Boolean, onClick: () -> Unit) =
        tile(this, icon, title, sub, divider, onClick)

    /** Danh sách trò chơi dạng lưới 2 cột + ô "Tạo trò mới". */
    private fun renderGames(lifted: String? = null) {
        gamesBox.removeAllViews()
        val active = ConfigStore.activeId(this)
        var list = ConfigStore.games(this)
        dragOrder?.let { o -> list = list.sortedBy { o.indexOf(it.id).let { i -> if (i < 0) 999 else i } } }
        val cells = list.map { g -> gameCell(g.id, g.name, if (g.id == active) "Đang dùng" else "Bấm để thiết lập",
            g.id == active) { startActivity(Intent(this, GameActivity::class.java).putExtra("id", g.id)) }
            .apply { tag = "game:${g.id}"; if (g.id == lifted) alpha = 0.25f } } +
            listOf(newCell())
        var row: LinearLayout? = null
        cells.forEachIndexed { i, v ->
            if (i % 2 == 0) {
                row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                gamesBox.addView(row, Ui.lp(top = if (i == 0) 0 else Ui.dp(this, 10f)))
            }
            row!!.addView(v, LinearLayout.LayoutParams(0, Ui.dp(this, 132f), 1f).apply {
                if (i % 2 == 0) marginEnd = Ui.dp(this@MainActivity, 5f) else marginStart = Ui.dp(this@MainActivity, 5f)
            })
        }
        if (cells.size % 2 == 1) row!!.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f).apply { marginStart = Ui.dp(this@MainActivity, 5f) })
    }

    private fun gameCell(id: String, name: String, sub: String, active: Boolean, onClick: () -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        val p = Ui.dp(context, 14f); setPadding(p, p, p, p)
        background = Ui.bg(Ui.CARD, 16f, if (active) Ui.ACCENT else Ui.LINE, context)
        val pkg = GameApps.pkgOf(context, id)
        val top = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(gameBadge(context, name, 44f, pkg, id))
        top.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        if (pkg != null && GameApps.installed(context, pkg)) top.addView(Ui.text(context, "▶ Chơi", 13f, Ui.ON_ACCENT, true).apply {
            setPadding(Ui.dp(context, 12f), Ui.dp(context, 7f), Ui.dp(context, 12f), Ui.dp(context, 7f))
            background = Ui.bg(Ui.ACCENT, 10f, null, context)
            setOnClickListener { play(id, pkg) }
        })
        addView(top, Ui.lp())
        addView(View(context), LinearLayout.LayoutParams(1, 0, 1f))
        val nm = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        nm.addView(Ui.text(context, name, 16f, Ui.TEXT, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, Ui.lp(w = 0, weight = 1f))
        if (Risky.isRisky(pkg, name)) nm.addView(Ui.text(context, "!", 13f, Ui.ON_ACCENT, true).apply {
            gravity = Gravity.CENTER; background = Ui.bg(android.graphics.Color.rgb(245, 184, 61), 10f, null, context)
            contentDescription = "Game dễ bị khóa nick"
            setOnClickListener { Risky.info(this@MainActivity, name) }
        }, LinearLayout.LayoutParams(Ui.dp(context, 20f), Ui.dp(context, 20f)))
        addView(nm, Ui.lp())
        addView(Ui.text(context, sub, 12f, if (active) Ui.ACCENT_TEXT else Ui.MUTED))
        isClickable = true
        foreground = Ui.ripple(context, 16f)
        setOnClickListener { onClick() }
    }

    /** Giữ yên thẻ trò chơi rồi thả: đổi tên, xóa (eFootball gốc thì ẩn). Kéo thẻ để đổi chỗ. */
    private fun gameMenu(id: String, name: String) {
        val ids = ConfigStore.games(this).map { it.id }
        val acts = ArrayList<Pair<String, () -> Unit>>()
        if (id != ConfigStore.EFOOTBALL) {
            acts += "Đổi tên" to {
                val f = android.widget.EditText(this).apply { setText(name); setSelectAllOnFocus(true) }
                android.app.AlertDialog.Builder(this).setTitle("Đổi tên").setView(f)
                    .setPositiveButton("Lưu") { _, _ -> ConfigStore.renameGame(this, id, f.text.toString()); renderGames() }.setNegativeButton("Hủy", null).show()
            }
            acts += "Xóa" to {
                android.app.AlertDialog.Builder(this).setTitle("Xóa \"$name\"?").setMessage("Bộ phím và vị trí của trò này sẽ mất hẳn.")
                    .setPositiveButton("Xóa") { _, _ -> ConfigStore.deleteGame(this, id); thread { Bridge.reload(this) }; renderGames(); refresh(null) }
                    .setNegativeButton("Thôi", null).show()
            }
        } else if (ids.size > 1) acts += "Ẩn eFootball gốc" to {
            android.app.AlertDialog.Builder(this).setTitle("Ẩn eFootball gốc?")
                .setMessage("Bộ phím gốc vẫn được giữ. Hiện lại: Cài đặt › Hiện lại eFootball gốc.")
                .setPositiveButton("Ẩn") { _, _ -> ConfigStore.setEfbHidden(this, true); thread { Bridge.reload(this) }; renderGames(); refresh(null) }
                .setNegativeButton("Thôi", null).show()
        }
        if (acts.isEmpty()) { Toast.makeText(this, "Kéo thẻ để đổi chỗ", Toast.LENGTH_SHORT).show(); return }
        android.app.AlertDialog.Builder(this).setTitle(name).setItems(acts.map { it.first }.toTypedArray()) { _, w ->
            acts[w].second(); renderGames()
        }.show()
    }

    private fun newCell() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
        background = GradientDrawable().apply {
            cornerRadius = Ui.dp(context, 16f).toFloat(); setColor(Color.TRANSPARENT)
            setStroke(Ui.dp(context, 2f), Ui.LINE, Ui.dp(context, 8f).toFloat(), Ui.dp(context, 6f).toFloat())
        }
        addView(Ui.text(context, "+", 34f, Ui.ACCENT_TEXT, true).apply { gravity = Gravity.CENTER })
        addView(Ui.text(context, "Tạo trò mới", 14f, Ui.TEXT, true).apply { gravity = Gravity.CENTER })
        isClickable = true
        setOnClickListener { createGame() }
    }

    /** ▶ Chơi: dùng bộ phím của trò này, bật map phím rồi mở thẳng game. */
    private fun play(id: String, pkg: String) {
        ConfigStore.setActive(this, id)
        renderGames()
        pendingLaunch = pkg
        if (svc == null) activate(thenStart = true)
        else if (Bridge.running) { thread { Bridge.reload(this) }; launchPending() }
        else run()
    }

    private var pendingLaunch: String? = null

    private fun launchPending() {
        val pkg = pendingLaunch ?: return
        pendingLaunch = null
        ui.postDelayed({ GameApps.launch(this, pkg) }, 400)
    }

    private fun createGame() {
        android.app.AlertDialog.Builder(this).setTitle("Tạo trò mới")
            .setItems(arrayOf("Chọn game đã cài trên máy", "Tự đặt tên")) { _, w ->
                if (w == 0) GameApps.pick(this, "Chọn game") { app ->
                    Risky.confirm(this, app.pkg, app.label) {
                        Templates.choose(this, Templates.guess(app.pkg, app.label), "Bố cục cho ${app.label}") { t ->
                            val g = ConfigStore.addGame(this, app.label, Templates.build(t) ?: Config.blank())
                            GameApps.setPkg(this, g.id, app.pkg)
                            openNewGame(g.id, t != null)
                        }
                    }
                } else createGameByName()
            }.show()
    }

    private fun createGameByName() {
        val f = android.widget.EditText(this).apply { hint = "Tên trò chơi (vd: FC Mobile, PUBG…)" }
        android.app.AlertDialog.Builder(this).setTitle("Tạo trò mới").setView(f)
            .setMessage("Bước sau chọn bố cục mẫu (bắn súng, MOBA, bóng đá…) hoặc để trống.")
            .setPositiveButton("Tiếp") { _, _ ->
                val name = f.text.toString()
                Templates.choose(this, Templates.guess(name), "Bố cục cho ${name.trim().ifEmpty { "trò mới" }}") { t ->
                    val g = ConfigStore.addGame(this, name, Templates.build(t) ?: Config.blank())
                    openNewGame(g.id, t != null)
                }
            }.setNegativeButton("Hủy", null).show()
    }

    private fun openNewGame(id: String, templated: Boolean) {
        startActivity(Intent(this, GameActivity::class.java).putExtra("id", id))
        android.widget.Toast.makeText(this, if (templated) "Đã tạo. Bấm \"Đặt nút bằng tay\", vào game kéo các chấm khớp với nút của bạn."
            else "Đã tạo trò trống. Bấm \"Đặt nút bằng tay\" để thêm nút.", android.widget.Toast.LENGTH_LONG).show()
    }

    companion object {
        private const val REQ_BACKUP = 51
        private const val REQ_RESTORE = 52
        fun tile(ctx: android.content.Context, icon: Int, title: String, sub: String, divider: Boolean, onClick: () -> Unit) =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            val p = Ui.dp(ctx, 14f); setPadding(p, Ui.dp(ctx, 12f), p, Ui.dp(ctx, 12f))
            if (divider) background = android.graphics.drawable.LayerDrawable(arrayOf(
                android.graphics.drawable.ColorDrawable(Ui.LINE),
                android.graphics.drawable.ColorDrawable(Ui.CARD))).apply { setLayerInset(1, 0, 0, 0, 1) }
            val ic = ImageView(ctx).apply {
                setImageResource(icon); imageTintList = android.content.res.ColorStateList.valueOf(Ui.ACCENT_TEXT)
                val ip = Ui.dp(ctx, 9f); setPadding(ip, ip, ip, ip)
                background = Ui.bg(Ui.ACCENT_SOFT, 12f, null, ctx)
            }
            addView(ic, LinearLayout.LayoutParams(Ui.dp(ctx, 42f), Ui.dp(ctx, 42f)))
            val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dp(ctx, 14f), 0, 0, 0) }
            col.addView(Ui.text(ctx, title, 16f, Ui.TEXT, true))
            col.addView(Ui.text(ctx, sub, 13f, Ui.MUTED))
            addView(col, Ui.lp(w = 0, weight = 1f))
            addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_chev); imageTintList = android.content.res.ColorStateList.valueOf(Ui.MUTED) },
                LinearLayout.LayoutParams(Ui.dp(ctx, 22f), Ui.dp(ctx, 22f)))
            isClickable = true
            foreground = Ui.ripple(ctx)
            setOnClickListener { onClick() }
        }


        /** Ô tròn có chữ cái đầu của trò chơi, màu theo tên. */
        fun gameBadge(ctx: android.content.Context, name: String, sizeDp: Float, pkg: String? = null, id: String? = null): View {
            // Ảnh riêng người dùng chọn > icon của game > chữ cái đầu
            (GameApps.customIcon(ctx, id) ?: GameApps.icon(ctx, pkg))?.let { d ->
                return ImageView(ctx).apply {
                    setImageDrawable(d)
                    layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, sizeDp), Ui.dp(ctx, sizeDp))
                }
            }
            val hues = intArrayOf(Color.rgb(255, 154, 60), Color.rgb(76, 175, 255), Color.rgb(120, 210, 110),
                Color.rgb(235, 100, 140), Color.rgb(170, 130, 255), Color.rgb(255, 205, 70))
            val col = hues[Math.floorMod(name.hashCode(), hues.size)]
            return TextView(ctx).apply {
                text = name.trim().take(1).uppercase().ifEmpty { "?" }
                textSize = sizeDp * 0.42f; gravity = Gravity.CENTER; setTextColor(col)
                typeface = Typeface.DEFAULT_BOLD
                background = Ui.bg(Color.argb(40, Color.red(col), Color.green(col), Color.blue(col)), sizeDp / 3.2f, null, ctx)
                layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, sizeDp), Ui.dp(ctx, sizeDp))
            }
        }
    }

    // ---------- Trạng thái ----------

    private fun refresh(msg: String?) = ui.post {
        val s = svc
        if (s != null && s !== lastEnsured) { lastEnsured = s; AutoMap.ensure(this) }
        val (color, title, def, btn) = when {
            busy -> Quad(Ui.ACCENT, "Đang kích hoạt…", "Chờ vài giây.", "Đang kích hoạt…")
            s == null -> Quad(Color.rgb(120, 128, 140), "Chưa kích hoạt",
                "Bấm Kích hoạt. Lần đầu cần bật Gỡ lỗi không dây và ghép nối (làm một lần).", "Kích hoạt")
            Bridge.running -> Quad(Color.rgb(76, 214, 120), "Đang chạy · ${ConfigStore.activeGame(this).name}",
                padLine() + " Mở game và chơi.", "■  Dừng")
            else -> Quad(Color.rgb(255, 196, 70), "Đã kích hoạt · chưa bật map phím",
                "Bộ phím: ${ConfigStore.activeGame(this).name}. " + padLine() + " Bấm Bắt đầu hoặc ▶ Chơi.", "▶  Bắt đầu")
        }
        val hasPad = android.view.InputDevice.getDeviceIds().any { id -> android.view.InputDevice.getDevice(id)?.let { it.sources and android.view.InputDevice.SOURCE_GAMEPAD == android.view.InputDevice.SOURCE_GAMEPAD } == true }
        face.setImageDrawable(Mascot(when {
            s == null || busy -> Mascot.Mood.SLEEP
            !hasPad -> Mascot.Mood.SAD
            Bridge.running -> Mascot.Mood.HAPPY
            else -> Mascot.Mood.SLEEP
        }))
        stateTitle.text = title
        stateText.text = friendly(msg) ?: def
        diagBtn.visibility = if (s == null && Starter.lastDiag != null) View.VISIBLE else View.GONE
        wifiBtn.visibility = if (s == null && lastResult == Starter.NEED_WIRELESS) View.VISIBLE else View.GONE
        mainBtn.text = btn
        mainBtn.isEnabled = !busy
    }

    /** Tay cầm đang kết nối (Android thấy được). */
    private fun padLine(): String {
        val pads = android.view.InputDevice.getDeviceIds().toList().mapNotNull { android.view.InputDevice.getDevice(it) }
            .filter { it.sources and android.view.InputDevice.SOURCE_GAMEPAD == android.view.InputDevice.SOURCE_GAMEPAD }
        return if (pads.isEmpty()) "Chưa thấy tay cầm." else "Tay cầm: ${pads.first().name} ✓."
    }

    /** Đổi kết quả kỹ thuật từ phần chạy nền thành câu dễ hiểu (chi tiết vẫn xem ở Xem mã nút). */
    private fun friendly(msg: String?): String? {
        if (msg == null) return null
        if (msg.startsWith("PadMap ") && msg.contains("đang chạy")) {
            val pad = msg.substringAfter(": ", "").substringBefore(" (/dev").trim()
            return "Tay cầm: ${pad.ifEmpty { "đã kết nối" }} ✓. Mở game và chơi."
        }
        if (msg.startsWith("Không tìm thấy tay cầm")) return "Chưa thấy tay cầm. Bật tay cầm lên, PadMap sẽ tự nhận và chạy."
        return msg
    }

    private data class Quad(val a: Int, val b: String, val c: String, val d: String)

    private fun onMain() {
        when {
            svc == null -> activate(thenStart = true)
            Bridge.running -> { Bridge.running = false; call { it.stop(); "Đã dừng." } }
            else -> run()
        }
    }

    /** Nối tới PadMap nền; nếu chưa chạy thì tự khởi động qua Gỡ lỗi không dây. */
    private fun activate(thenStart: Boolean, silent: Boolean = false) {
        if (busy) return
        busy = !silent; refresh(null)
        thread {
            val r = Starter.ensure(this)
            lastResult = r
            busy = false
            when {
                r == null -> { refresh(if (thenStart) null else "Đã kích hoạt."); if (thenStart) ui.post { run() } }
                silent -> refresh(null)
                r == Starter.NEED_PAIR -> { refresh("Cần ghép nối lần đầu."); ui.post { startActivity(Intent(this, SetupActivity::class.java)) } }
                else -> refresh(SetupActivity.explain(r))
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (svc == null) activate(thenStart = false, silent = true)
        Bridge.resumeAfterEdit(this)
        AutoMap.ensure(this)
        renderGames()
        if (!prefs.getBoolean("introSeen", false)) startActivity(Intent(this, IntroActivity::class.java))
        Updater.check(this) { tag, url -> showUpdate(tag, url) }
        refresh(null)
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permListener)
        polling = false
        super.onDestroy()
    }

    /** Màn Bố trí nút cần đọc tay cầm trực tiếp: tạm dừng map phím, quay lại thì chạy tiếp. */
    private fun openBindings() {
        val s = svc
        if (s != null && Bridge.running) {
            prefs.edit().putBoolean("resumeAfterEdit", true).apply()
            Bridge.running = false
            thread { try { s.stop() } catch (_: Throwable) {} }
        }
        startActivity(Intent(this, BindingsActivity::class.java))
    }

    private fun openLayoutEditor() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            refresh("Bật \"Hiển thị trên ứng dụng khác\" cho PadMap rồi bấm lại Chỉnh vị trí.")
            return
        }
        startForegroundService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_EDIT))
        refresh("Mở game, rồi bấm nút ✎ màu cam nổi trên màn hình để chỉnh vị trí.")
    }

    private fun connectShizuku() {
        if (!Shizuku.pingBinder()) { refresh("Shizuku chưa chạy. Mở app Shizuku → Start."); return }
        if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) bindShizuku() else Shizuku.requestPermission(1)
    }

    private fun bindShizuku() {
        try { Shizuku.bindUserService(args, conn) } catch (e: Throwable) { refresh("Lỗi Shizuku: $e") }
    }

    private fun killService() {
        val s = svc
        thread { try { s?.destroy() } catch (_: Throwable) {} }
        try { Shizuku.unbindUserService(args, conn, true) } catch (_: Throwable) {}
        stopService(Intent(this, OverlayService::class.java))
        svc = null
        Bridge.running = false
        refresh("Đã tắt PadMap.")
    }

    private fun call(block: (IMapperService) -> String) {
        val s = svc ?: run { refresh("Chưa kích hoạt. Bấm Kích hoạt trước."); return }
        thread {
            val r = try { block(s) } catch (e: Throwable) { "Lỗi: ${e.message ?: e}" }
            refresh(r)
        }
    }

    private fun run() {
        val prepared = ConfigStore.prepared(this, ConfigStore.loadText(this))
        // Con trỏ ảo cần quyền hiển thị trên ứng dụng khác
        if (!Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            refresh("Bật \"Hiển thị trên ứng dụng khác\" cho PadMap rồi bấm Bắt đầu lại (để thấy con trỏ).")
            if (!prefs.getBoolean("askedOverlay", false)) { prefs.edit().putBoolean("askedOverlay", true).apply(); return }
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 2)
        }
        try { startForegroundService(Intent(this, OverlayService::class.java)) } catch (_: Throwable) {}
        Bridge.running = true
        refresh("Đang khởi động…")
        call { it.setCallback(OverlayService.callback); it.start(prepared) }
        firstPlacementHint()
        launchPending()
    }

    /** Lần đầu chơi một trò trên máy này: nhắc đặt vị trí điểm chạm cho khớp nút trong game. */
    private fun firstPlacementHint() {
        val key = "placed_" + ConfigStore.activeId(this) + "_" + ConfigStore.bucketNow(this)
        if (prefs.getBoolean(key, false)) return
        prefs.edit().putBoolean(key, true).apply()
        if (pendingLaunch != null) return // vào game luôn: để nút ✎ nhắc trong game
        android.app.AlertDialog.Builder(this).setTitle("Đặt vị trí lần đầu")
            .setMessage("Mỗi máy và mỗi cách bố trí nút trong game một khác. Mở game, vào một trận, bấm nút ✎ màu cam rồi kéo các vòng tròn đè đúng lên nút trong game, bấm Lưu. Làm một lần là xong.")
            .setPositiveButton("Đã hiểu", null).show()
    }

    private fun showUpdate(tag: String, url: String) {
        if (::updateBox.isInitialized.not()) return
        updateBox.removeAllViews()
        updateBox.addView(tile(R.drawable.ic_bolt, "Có bản mới: $tag", "Bấm để tải về rồi cài đè (giữ nguyên cấu hình)", false) {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        })
        updateBox.visibility = View.VISIBLE
    }

    private fun toggleLog() {
        polling = !polling
        logView.visibility = if (polling) View.VISIBLE else View.GONE
        if (!polling) return
        val r = object : Runnable {
            override fun run() {
                if (!polling) return
                val s = svc
                if (s != null) thread {
                    val t = try { s.log } catch (e: Throwable) { "Lỗi: $e" }
                    ui.post { logView.text = t }
                }
                ui.postDelayed(this, 400)
            }
        }
        ui.post(r)
    }
}

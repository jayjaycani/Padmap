package com.padmap

import android.animation.ValueAnimator
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.hardware.input.InputManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import rikka.shizuku.Shizuku
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.hypot

/** Màn chính: Trang chủ (sân khấu trạng thái + game), Trò chơi (lưới thẻ), Cài đặt. */
class MainActivity : Activity() {
    private var svc: IMapperService?
        get() = Bridge.svc
        set(v) { Bridge.svc = v; if (v != null) AutoMap.ensure(this) }
    private val ui = Handler(Looper.getMainLooper())
    private var lastEnsured: IMapperService? = null
    private val prefs by lazy { getSharedPreferences("padmap", MODE_PRIVATE) }

    private lateinit var stage: Stage
    private lateinit var diagBtn: TextView
    private lateinit var wifiBtn: TextView
    private lateinit var updateBox: LinearLayout
    private lateinit var noticeBox: LinearLayout
    private lateinit var shelf: LinearLayout
    private lateinit var aiCard: AiCard
    private lateinit var gamesBox: GameGrid
    private lateinit var topShade: View
    private lateinit var homeScroll: ScrollView
    private var dragOrder: MutableList<String>? = null
    private var lastResult: String? = null
    private var busy = false
    private var barTop = 0
    /** Các khối ở Trang chủ thụt lề theo màn (kệ game thì tràn mép). */
    private val insetViews = ArrayList<View>()

    private val pages = ArrayList<View>()
    private val navItems = ArrayList<NavItem>()
    private var tab = 0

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
        tab = savedInstanceState?.getInt("tab") ?: lastTab

        val frame = FrameLayout(this)
        fun page(b: LinearLayout): ScrollView = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; addView(b)
        }.also { frame.addView(it, FrameLayout.LayoutParams(-1, -1)); pages.add(it) }
        homeScroll = page(homePage())
        val games = page(gamesPage())
        settingsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val settings = page(settingsBox)
        // Dải nền sau thanh trạng thái khi cuộn quá sân khấu
        topShade = View(this).apply { setBackgroundColor(Ui.BG); alpha = 0f }
        frame.addView(topShade, FrameLayout.LayoutParams(-1, 0))
        homeScroll.setOnScrollChangeListener { _, _, y, _, _ -> shade(y) }

        val nav = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(NavItem(R.drawable.ic_home, R.drawable.ic_home_on, "Trang chủ", "c:navhome"), NavItem(R.drawable.ic_games, R.drawable.ic_games_on, "Trò chơi", "c:navgames"),
            NavItem(R.drawable.ic_gear, R.drawable.ic_gear_on, "Cài đặt", "c:navset")).forEachIndexed { i, it ->
            navItems.add(it); it.setOnClickListener { showTab(i, true) }
            nav.addView(it, LinearLayout.LayoutParams(0, -2, 1f))
        }
        val navBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(Ui.BG)
            addView(View(context).apply { setBackgroundColor(Ui.LINE) }, LinearLayout.LayoutParams(-1, maxOf(1, Ui.dp(context, .75f))))
            addView(nav)
        }

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Ui.BG) }
        root.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(navBox)
        root.setOnApplyWindowInsetsListener { _, insets ->
            val b = Ui.bars(insets); barTop = b[1]
            stage.setInsets(b[1], b[0], b[2])
            val side = Ui.sidePad(this, Ui.dp(this, 20f), b[0] + b[2]) - Ui.dp(this, 20f)
            // Trang chủ: các khối dưới sân khấu thụt theo, riêng kệ game trượt tràn mép
            val edge = Ui.dp(this, 20f)
            for (v in insetViews) v.layoutParams = (v.layoutParams as LinearLayout.LayoutParams).apply { marginStart = side + edge + b[0]; marginEnd = side + edge + b[2] }
            shelf.setPadding(side + edge + b[0], 0, side + edge + b[2], 0)
            for (s in listOf(games, settings)) s.setPadding(side + b[0], b[1], side + b[2], 0)
            topShade.layoutParams = topShade.layoutParams.apply { height = b[1] }
            nav.setPadding(side + b[0], 0, side + b[2], 0)
            navBox.setPadding(0, 0, 0, b[3])
            insets
        }
        setContentView(root)
        Ui.drawBehindBars(this)
        mailDot()
        showTab(tab, false)
        refresh(null)
        if (savedInstanceState == null) act(intent)
    }

    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putInt("tab", tab) }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (tab != 0) showTab(0, true) else @Suppress("DEPRECATION") super.onBackPressed() }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        SettingsPage.onResult(this, requestCode, resultCode, data)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        act(intent)
    }

    /** Việc được giao từ màn khác (Cài đặt, trang trò chơi). */
    private fun act(i: Intent) {
        when (i.getStringExtra("act")) {
            "shizuku" -> { showTab(0, false); connectShizuku() }
            "kill" -> { showTab(0, false); killService() }
            "play" -> {
                showTab(0, false)
                // Lối tắt ngoài màn hình chính ghi rõ trò nào; trò đã xóa thì thôi
                val want = i.getStringExtra("game"); i.removeExtra("game")
                val id = if (want == null) ConfigStore.activeId(this) else ConfigStore.games(this).firstOrNull { it.id == want }?.id
                if (id == null) Toast.makeText(this, "Trò này không còn trong PadMap", Toast.LENGTH_LONG).show()
                else GameApps.pkgOf(this, id)?.takeIf { GameApps.installed(this, it) }?.let { play(id, it) } ?: startActivity(Intent(this, GameActivity::class.java).putExtra("id", id))
            }
        }
        i.removeExtra("act")
    }

    // ---------- Khung: tab, thanh trạng thái ----------

    /** Một mục ở thanh dưới: biểu tượng đặc + nền viên thuốc khi đang mở. */
    private inner class NavItem(private val off: Int, private val on: Int, label: String, tg: String) : LinearLayout(this@MainActivity) {
        private val pill = View(context).apply { background = Ui.bg(Ui.ACCENT_SOFT, 17f, null, context); alpha = 0f }
        private val icon = ImageView(context)
        private val text = Ui.text(context, label, 12f, Ui.MUTED, true).apply { gravity = Gravity.CENTER; includeFontPadding = false }
        /** Chấm cam: trong mục này có thứ chưa xem. */
        val dot = View(context).apply { background = Ui.bg(Ui.ACCENT, 5f, null, context); visibility = View.GONE }
        init {
            orientation = VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; tag = tg
            setPadding(0, Ui.dp(context, 9f), 0, Ui.dp(context, 11f))
            val f = FrameLayout(context)
            f.addView(pill, FrameLayout.LayoutParams(-1, -1))
            f.addView(icon, FrameLayout.LayoutParams(Ui.dp(context, 25f), Ui.dp(context, 25f), Gravity.CENTER))
            f.addView(dot, FrameLayout.LayoutParams(Ui.dp(context, 9f), Ui.dp(context, 9f), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { leftMargin = Ui.dp(context, 24f); topMargin = Ui.dp(context, 3f) })
            addView(f, LayoutParams(Ui.dp(context, 62f), Ui.dp(context, 33f)))
            addView(text, Ui.lp(w = -2, top = Ui.dp(context, 5f)))
            isClickable = true; isFocusable = true; contentDescription = label
        }
        fun set(sel: Boolean, anim: Boolean) {
            isSelected = sel
            val c = if (sel) Ui.ACCENT_TEXT else Ui.MUTED
            icon.setImageResource(if (sel) on else off); icon.imageTintList = ColorStateList.valueOf(c); text.setTextColor(c)
            pill.animate().cancel()
            if (sel && anim) { pill.scaleX = .45f; pill.alpha = 0f; pill.animate().scaleX(1f).alpha(1f).setDuration(200).start() }
            else { pill.scaleX = 1f; pill.alpha = if (sel) 1f else 0f }
        }
    }

    /** Có thư trả lời chưa đọc: chấm ở tab Cài đặt. */
    private fun mailDot() {
        val c = Cloud.state(this); val n = Inbox.unread(this) + (c?.unread ?: 0)
        navItems.lastOrNull()?.dot?.visibility = if (n > 0) View.VISIBLE else View.GONE
        val sig = "$n/${c?.plan}/${c?.email}/${c?.canLogin}/${c?.end?.let { (it - Cloud.now(this)) / 3600 }}"
        if (sig == settingsSig) return
        settingsSig = sig
        settingsBox.removeAllViews(); settingsBox.addView(pageTitle("Cài đặt")); settingsBox.addView(SettingsPage.build(this))
    }
    private var settingsSig = ""
    private lateinit var settingsBox: LinearLayout

    private fun showTab(i: Int, anim: Boolean) {
        val change = tab != i
        tab = i; lastTab = i
        pages.forEachIndexed { k, v ->
            v.animate().cancel(); v.alpha = 1f; v.translationY = 0f
            v.visibility = if (k == i) View.VISIBLE else View.GONE
            if (k == i && anim && change && ValueAnimator.areAnimatorsEnabled()) {
                v.alpha = 0f; v.translationY = Ui.dp(this, 10f).toFloat(); v.animate().alpha(1f).translationY(0f).setDuration(190).start()
            }
        }
        navItems.forEachIndexed { k, it -> it.set(k == i, anim && change) }
        shade(homeScroll.scrollY)
    }

    /** Thanh trạng thái: trong suốt trên sân khấu, có nền khi nội dung cuộn lên dưới nó. */
    private fun shade(y: Int) {
        if (!::topShade.isInitialized) return
        val a = if (tab != 0 || barTop == 0) 0f else ((y - (stage.height - barTop * 2f)) / barTop).coerceIn(0f, 1f)
        topShade.alpha = a
        val dark = if (tab == 0 && a < .5f) stageDarkIcons else Ui.light
        Ui.barIcons(this, dark)
    }
    private var stageDarkIcons = Ui.light

    private fun pageTitle(t: String, right: View? = null) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(Ui.dp(context, 22f), Ui.dp(context, 8f), Ui.dp(context, 20f), 0)
        minimumHeight = Ui.dp(context, 64f)
        addView(Ui.text(context, t, 28f, Ui.TEXT, true), Ui.lp(w = 0, weight = 1f))
        if (right != null) addView(right)
    }

    // ---------- Trang chủ ----------

    private fun homePage(): LinearLayout {
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, Ui.dp(context, 18f)) }
        stage = Stage(this, { onMain() }, { startActivity(Intent(this, SetupActivity::class.java)) }, { startActivity(Intent(this, PadTestActivity::class.java)) },
            { startActivity(Intent(this, if (Cloud.state(this)?.account != null) AccountActivity::class.java else BuyActivity::class.java)) })
        stage.addBarButton(if (Ui.light) R.drawable.ic_moon else R.drawable.ic_sun, if (Ui.light) "Chuyển nền tối" else "Chuyển nền sáng",
            { prefs.edit().putInt("theme", if (Ui.light) 0 else 1).apply(); recreate() },
            { prefs.edit().putInt("theme", 2).apply(); Toast.makeText(this, "Giao diện: theo máy", Toast.LENGTH_SHORT).show(); recreate() })
        stage.addBarButton(R.drawable.ic_help, "Xem hướng dẫn màn này", { Coach.show(window.decorView as ViewGroup, "main", coachSteps()) })
        // Việc cần làm ngay khi kích hoạt lỗi: hiện ngay trên sân khấu
        fun link(icon: Int, t: String, f: () -> Unit) = Ui.link(this, icon, t, 14f, Ui.TEXT) { f() }.apply {
            minHeight = Ui.dp(context, 42f); setPadding(Ui.dp(context, 14f), 0, Ui.dp(context, 16f), 0); visibility = View.GONE
            stage.links.addView(this, LinearLayout.LayoutParams(-2, -2).apply { val m = Ui.dp(this@MainActivity, 4f); setMargins(m, m, m, m) })
        }
        wifiBtn = link(R.drawable.ic_bolt, "Mở Gỡ lỗi không dây") { SetupActivity.openWireless(this) }
        diagBtn = link(R.drawable.ic_info, "Chi tiết lỗi") { SetupActivity.showDiag(this) }
        stage.tag = "c:status"; stage.mainButton.tag = "c:mainbtn"
        stage.onScene = { l -> stageDarkIcons = l == Stage.Look.DAY || Ui.light; shade(homeScroll.scrollY) }
        body.addView(stage)

        val side = Ui.sidePad(this, Ui.dp(this, 20f))
        insetViews.clear()
        fun put(v: View, top: Float) { body.addView(v, Ui.lp(top = Ui.dp(this, top)).apply { marginStart = side; marginEnd = side }); insetViews.add(v) }
        noticeBox = Ui.card(this).apply { visibility = View.GONE; tag = "c:notice" }
        put(noticeBox, 14f)
        updateBox = Ui.card(this).apply { visibility = View.GONE; tag = "c:update" }
        put(updateBox, 14f)

        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(Ui.text(this, "Trò chơi", 20f, Ui.TEXT, true), Ui.lp(w = 0, weight = 1f))
        head.addView(Ui.text(this, "Tất cả", 14.5f, Ui.ACCENT_TEXT, true).apply {
            val p = Ui.dp(context, 10f); setPadding(p, p, p, p); foreground = Ui.ripple(context, 14f); setOnClickListener { showTab(1, true) }
        }, Ui.lp(w = -2).apply { marginEnd = -Ui.dp(this@MainActivity, 10f) })
        put(head, 9f)
        shelf = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; tag = "c:quick"; setPadding(side, 0, side, 0) }
        body.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; clipToPadding = false; addView(shelf) }, Ui.lp())

        aiCard = AiCard(this, { toggleAi() }, { startActivity(Intent(this, GameActivity::class.java).putExtra("id", ConfigStore.activeId(this))) })
        put(aiCard, 12f)

        if (!prefs.getBoolean("tipDone", false)) put(tip(body), 12f)
        return body
    }

    /** Lời mời xem hướng dẫn cho người mới; mở hoặc tắt một lần là không hiện nữa. */
    private fun tip(body: LinearLayout) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(Ui.dp(context, 18f), Ui.dp(context, 14f), Ui.dp(context, 6f), Ui.dp(context, 14f))
        background = Ui.bg(Ui.CARD, 24f, null, context)
        fun gone() { prefs.edit().putBoolean("tipDone", true).apply(); body.removeView(this) }
        addView(ImageView(context).apply { setImageResource(R.drawable.ic_book); imageTintList = ColorStateList.valueOf(Ui.ACCENT_TEXT) },
            LinearLayout.LayoutParams(Ui.dp(context, 25f), Ui.dp(context, 25f)))
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL; setPadding(Ui.dp(context, 15f), 0, 0, 0)
            addView(Ui.text(context, "Mới dùng PadMap?", 15.5f, Ui.TEXT, true))
            addView(Ui.text(context, "Xem cách dùng trong 1 phút", 13f, Ui.MUTED).apply { setPadding(0, Ui.dp(context, 2f), 0, 0) })
        }, Ui.lp(w = 0, weight = 1f))
        addView(Ui.iconButton(context, R.drawable.ic_x, "Ẩn lời mời này", Ui.MUTED, pad = 13f) { gone() })
        isClickable = true; foreground = Ui.ripple(context, 24f)
        setOnClickListener { gone(); startActivity(Intent(this@MainActivity, IntroActivity::class.java)) }
    }

    private fun cover(g: ConfigStore.Game, iconDp: Float): GameCover {
        val pkg = GameApps.pkgOf(this, g.id)
        val can = pkg != null && GameApps.installed(this, pkg)
        val tpl = if (g.id == ConfigStore.EFOOTBALL || Ready.LIST.any { it.template == ConfigStore.templateId(this, g.id) }) "Bộ phím có sẵn" else ConfigStore.templateName(this, g.id) ?: "Tự đặt nút"
        return GameCover(this, g.id, g.name, tpl, g.id == ConfigStore.activeId(this), iconDp,
            { startActivity(Intent(this, GameActivity::class.java).putExtra("id", g.id)) },
            if (can) ({ play(g.id, pkg!!) }) else null,
            if (Risky.isRisky(pkg, g.name)) ({ Risky.info(this, g.name, pkg) }) else null)
    }

    private fun addTile(onClick: () -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
        background = Ui.bg(Ui.CARD, 24f, null, context)
        addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_plus); imageTintList = ColorStateList.valueOf(Ui.ACCENT_TEXT)
            val p = Ui.dp(context, 13f); setPadding(p, p, p, p); background = Ui.bg(Ui.CARD2, 25f, null, context)
        }, LinearLayout.LayoutParams(Ui.dp(context, 50f), Ui.dp(context, 50f)))
        addView(Ui.text(context, "Thêm game", 14f, Ui.TEXT, true).apply { gravity = Gravity.CENTER; setPadding(0, Ui.dp(context, 10f), 0, 0) })
        isClickable = true; isFocusable = true; foreground = Ui.ripple(context, 24f); setOnClickListener { onClick() }
        Ui.press(this)
    }

    /** Kệ game ở Trang chủ. Một game thì thẻ rộng vừa màn, nhiều game thì vuốt ngang. */
    private fun renderShelf() {
        shelf.removeAllViews()
        val games = ConfigStore.games(this)
        val gap = Ui.dp(this, 12f); val h = Ui.dp(this, 158f); val addW = Ui.dp(this, 124f)
        val room = resources.displayMetrics.widthPixels - 2 * Ui.sidePad(this, Ui.dp(this, 20f))
        val w = if (games.size == 1) minOf(room - gap - addW, Ui.dp(this, 330f)) else Ui.dp(this, 196f)
        // Game đang dùng đứng đầu kệ
        for (g in games.sortedBy { if (it.id == ConfigStore.activeId(this)) 0 else 1 })
            shelf.addView(cover(g, 66f).apply { setOnLongClickListener { gameMenu(g.id, g.name); true } }, LinearLayout.LayoutParams(w, h).apply { marginEnd = gap })
        shelf.addView(addTile { createGame() }, LinearLayout.LayoutParams(addW, h))
    }

    // ---------- Trang Trò chơi ----------

    private fun gamesPage(): LinearLayout {
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, Ui.dp(context, 24f)) }
        body.addView(pageTitle("Trò chơi", Ui.pill(this, R.drawable.ic_plus, "Thêm", Ui.ACCENT_SOFT, Ui.ACCENT_TEXT, 42f, 14.5f, 17f) { createGame() }))
        gamesBox = GameGrid(this).apply {
            tag = "c:games"; val p = Ui.dp(context, 20f); setPadding(p, Ui.dp(context, 10f), p, 0)
            onDragOver = { id, to ->
                val o = dragOrder ?: ConfigStore.games(this@MainActivity).map { it.id }.toMutableList()
                o.remove(id); o.add(to.coerceIn(0, o.size), id); dragOrder = o
                renderGrid(id)
            }
            onDrop = { _ -> dragOrder?.let { ConfigStore.setOrder(this@MainActivity, it) }; dragOrder = null; renderGames() }
            onDragEnd = { dragOrder = null; renderGrid() }
            onHold = { id -> ConfigStore.games(this@MainActivity).firstOrNull { it.id == id }?.let { gameMenu(it.id, it.name) } }
        }
        body.addView(gamesBox)
        body.addView(Ui.even(Ui.text(this, "Giữ thẻ một lúc để đổi tên hoặc xóa, giữ rồi kéo để đổi chỗ", 13f, Ui.MUTED)).apply {
            gravity = Gravity.CENTER; setPadding(Ui.dp(context, 24f), Ui.dp(context, 18f), Ui.dp(context, 24f), 0)
        })
        return body
    }

    private fun renderGames() { renderShelf(); renderGrid() }

    /** Lưới 2 cột (tablet 3 đến 4 cột) + ô thêm game. */
    private fun renderGrid(lifted: String? = null) {
        gamesBox.removeAllViews()
        var list = ConfigStore.games(this)
        dragOrder?.let { o -> list = list.sortedBy { o.indexOf(it.id).let { i -> if (i < 0) 999 else i } } }
        val cells: List<View> = list.map { g -> cover(g, 74f).apply { tag = "game:${g.id}"; if (g.id == lifted) alpha = 0.22f } } + addTile { createGame() }
        val cols = (resources.configuration.screenWidthDp.coerceAtMost(640) / 190).coerceIn(2, 4)
        val half = Ui.dp(this, 6f)
        cells.chunked(cols).forEachIndexed { i, line ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (k in 0 until cols) row.addView(line.getOrNull(k) ?: View(this), LinearLayout.LayoutParams(0, Ui.dp(this, 194f), 1f).apply {
                if (k > 0) marginStart = half; if (k < cols - 1) marginEnd = half
            })
            gamesBox.addView(row, Ui.lp(top = if (i == 0) 0 else half * 2))
        }
    }

    private fun coachSteps() = listOf(
        Coach.Step(null, "Chào mừng đến PadMap", "PadMap biến tay cầm thành thao tác chạm trên màn hình, để chơi game cảm ứng (vd eFootball) bằng tay cầm.\n\nMình sẽ chỉ nhanh từng phần."),
        Coach.Step("c:status", "Nhìn màu là biết", "Màu đêm: chưa kích hoạt. Màu bình minh: sẵn sàng. Màu cam rực: đang chạy.\nTay cầm buồn là chưa kết nối tay cầm thật. Chạm hai ô nhỏ để xem chi tiết."),
        Coach.Step("c:mainbtn", "Nút chính", "Lần đầu: bấm để kích hoạt (có hướng dẫn từng bước, làm 1 lần).\nTừ lần sau: bấm để bật hoặc tắt map phím."),
        Coach.Step("c:quick", "Game của bạn", "Bấm nút tròn để bật map phím và vào game luôn. Chạm vào thẻ để đặt nút, chỉnh độ nhạy, Đá AI."),
        Coach.Step("c:navgames", "Trò chơi", "Danh sách đầy đủ: thêm game mới, kéo để đổi chỗ, đổi tên, xóa."),
        Coach.Step("c:navset", "Cài đặt", "Kích hoạt lại, bấm thử tay cầm, giao diện, sao lưu, hướng dẫn, hỗ trợ."),
    )

    /** Giữ thẻ trò chơi: đổi tên, xóa (eFootball gốc thì ẩn), đưa lối tắt ra màn hình chính. Trả về hàm đóng menu. */
    private fun gameMenu(id: String, name: String): (() -> Unit)? {
        val ids = ConfigStore.games(this).map { it.id }
        val acts = ArrayList<Pair<String, () -> Unit>>()
        if (id != ConfigStore.EFOOTBALL) {
            acts += "Đổi tên" to {
                val f = Ui.field(this, "Tên trò chơi", name)
                Dlg(this).setTitle("Đổi tên").setView(f)
                    .setPositiveButton("Lưu") { _, _ -> ConfigStore.renameGame(this, id, f.text.toString()); renderGames() }.setNegativeButton("Hủy", null).show()
            }
            acts += "Xóa" to {
                Dlg(this).setTitle("Xóa \"$name\"?").setMessage("Bộ phím và vị trí của trò này sẽ mất hẳn.")
                    .setPositiveButton("Xóa") { _, _ -> ConfigStore.deleteGame(this, id); thread { Bridge.reload(this) }; renderGames(); refresh(null) }
                    .setNegativeButton("Thôi", null).show()
            }
        } else if (ids.size > 1) acts += "Ẩn eFootball gốc" to {
            Dlg(this).setTitle("Ẩn eFootball gốc?")
                .setMessage("Bộ phím gốc vẫn được giữ. Hiện lại: Cài đặt › Hiện lại eFootball gốc.")
                .setPositiveButton("Ẩn") { _, _ -> ConfigStore.setEfbHidden(this, true); thread { Bridge.reload(this) }; renderGames(); refresh(null) }
                .setNegativeButton("Thôi", null).show()
        }
        if (Shortcuts.canPin(this)) acts.add(0, "Đưa ra màn hình chính" to { Shortcuts.pin(this, id) })
        if (acts.isEmpty()) { Toast.makeText(this, "Kéo thẻ để đổi chỗ", Toast.LENGTH_SHORT).show(); return null }
        val d = Dlg(this).setTitle(name).setItems(acts.map { it.first }, acts.map { when (it.first) { "Xóa" -> R.drawable.ic_trash; "Đổi tên" -> R.drawable.ic_edit; "Đưa ra màn hình chính" -> R.drawable.ic_home_add; else -> R.drawable.ic_eye_off } }.toIntArray()) { _, w ->
            acts[w].second(); renderGames()
        }.show()
        return { d.dismiss() }
    }

    /** ▶ Chơi: dùng bộ phím của trò này, bật map phím rồi mở thẳng game. */
    private fun play(id: String, pkg: String) = Risky.gate(this, id, pkg, ConfigStore.games(this).firstOrNull { it.id == id }?.name) {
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
        val ready = Ready.missing(this)
        Dlg(this).setTitle("Thêm game")
            .setItems(ready.map { "${it.name}, có sẵn bộ phím" } + listOf("Chọn game đã cài trên máy", "Tự đặt tên"), IntArray(ready.size) { R.drawable.ic_ball } + intArrayOf(R.drawable.ic_games, R.drawable.ic_edit)) { _, k ->
                val w = k - ready.size
                if (w < 0) addReady(ready[k])
                else if (w == 0) GameApps.pick(this, "Chọn game") { app ->
                    Ready.confirm(this, app.pkg, app.label) { Risky.confirm(this, app.pkg, app.label) {
                        Templates.choose(this, Templates.guess(app.pkg, app.label), "Bố cục cho ${app.label}") { t ->
                            val g = ConfigStore.addGame(this, app.label, Templates.build(t) ?: Config.blank())
                            GameApps.setPkg(this, g.id, app.pkg)
                            openNewGame(g.id, t != null)
                        }
                    } }
                } else createGameByName()
            }.show()
    }

    /** Thêm trò có bộ phím dựng sẵn, kể cả khi máy chưa cài game (cài xong thì tự gắn vào, xem [Ready.sync]). */
    private fun addReady(p: Ready.Preset) {
        val hit = p.pkgs.firstOrNull { GameApps.installed(this, it.first) }
        Risky.confirm(this, hit?.first ?: p.pkgs.first().first, p.name) {
            val g = Ready.add(this, p, hit?.first, hit?.second ?: p.name, asked = true)
            if (hit != null) { openNewGame(g.id, true); return@confirm }
            startActivity(Intent(this, GameActivity::class.java).putExtra("id", g.id))
            Toast.makeText(this, "Đã thêm. Máy chưa cài ${p.name}, cài xong là PadMap tự gắn vào đây.", Toast.LENGTH_LONG).show()
        }
    }

    private fun createGameByName() {
        val f = Ui.field(this, "Vd: Blue Lock, PUBG…")
        Dlg(this).setTitle("Tên trò chơi").setView(f)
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
        Toast.makeText(this, if (templated) "Đã tạo. Bấm \"Đặt nút nhanh\" rồi vào trận, chạm lần lượt vào từng nút của game."
            else "Đã tạo trò trống. Bấm \"Đặt nút\" để thêm nút.", Toast.LENGTH_LONG).show()
    }

    // ---------- Trạng thái ----------

    /** Tay cầm Android đang thấy. */
    private fun pad(): InputDevice? = InputDevice.getDeviceIds().toList().mapNotNull { InputDevice.getDevice(it) }
        .firstOrNull { it.sources and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD && !it.isVirtual }

    private fun refresh(msg: String?) = ui.post {
        val s = svc
        if (s != null && s !== lastEnsured) { lastEnsured = s; AutoMap.ensure(this) }
        val pad = pad(); val has = pad != null
        PadLabel.refresh(this)
        val run = s != null && Bridge.running
        val cs = Cloud.state(this); val over = s != null && !run && !busy && locked()
        planText(cs).let { stage.plan(it?.first, it?.second ?: true) }
        diagBtn.visibility = if (s == null && !busy && Starter.lastDiag != null) View.VISIBLE else View.GONE
        wifiBtn.visibility = if (s == null && !busy && lastResult == Starter.NEED_WIRELESS) View.VISIBLE else View.GONE
        stage.update(
            when { run -> Stage.Look.DAY; s != null && !over -> Stage.Look.DAWN; else -> Stage.Look.NIGHT },
            when { s == null || busy || over -> Mascot.Mood.SLEEP; !has -> Mascot.Mood.SAD; run -> Mascot.Mood.HAPPY; else -> Mascot.Mood.READY },
            when { busy -> "Đang kích hoạt…"; s == null -> "Chưa kích hoạt"; run && !has -> "Đang chờ tay cầm"; run -> "Đang chạy"; over -> "Hết dùng thử"; else -> "Sẵn sàng" },
            friendly(msg) ?: if (over) "Bộ phím và cài đặt của bạn vẫn còn nguyên" else null,
            if (s != null) "Đã kích hoạt" else "Chưa kích hoạt", s != null,
            pad?.let { it.name + (PadLabel.battery(it)?.let { b -> "  $b%" } ?: "") } ?: "Chưa có tay cầm", has,
            when { busy -> "Chờ vài giây"; checking -> "Đang kiểm tra…"; s == null -> "Kích hoạt"; run -> "Dừng"; over -> "Mở khóa để chơi"; else -> "Bắt đầu" },
            when { s == null -> R.drawable.ic_bolt; run -> R.drawable.ic_stop; over -> R.drawable.ic_unlock; else -> R.drawable.ic_play }, busy || checking)
    }

    /** Thông báo từ phần chạy nền: bỏ câu đã có trên sân khấu, giữ câu cần đọc. */
    private fun friendly(msg: String?): String? {
        if (msg == null) return null
        if (msg.startsWith("PadMap ") && msg.contains("đang chạy")) return null
        if (msg.startsWith("HET")) return Gate.reason(this)
        if (msg.trim() in setOf("Đã kích hoạt.", "Đã dừng.", "Đã kết nối qua Shizuku.", "Đang khởi động…")) return null
        if (msg.startsWith("Không tìm thấy tay cầm")) return "Bật tay cầm lên, PadMap sẽ tự nhận và chạy"
        return msg
    }

    /** Hết dùng thử giờ vẫn chơi được bản miễn phí (xem [Free]) nên nút chính không còn bị khóa. */
    @Suppress("SameReturnValue") private fun locked() = false

    /** Chữ ở ô thứ ba trên sân khấu, và nó có ổn không. Đã mua hoặc đang miễn phí thì không cần nói gì. */
    private fun planText(s: Cloud.State?): Pair<String, Boolean>? = when {
        s == null -> null
        s.plan == "new" -> "Dùng thử ${s.trialDays} ngày" to true
        s.plan == "trial" -> { val left = s.end - Cloud.now(this); if (left <= 0) "Hết dùng thử" to false else "Còn ${Gate.left(left)} dùng thử" to (left > 86_400) }
        s.plan == "over" -> "Bản miễn phí · Mở khóa" to false
        s.plan == "blocked" -> "Tài khoản đang bị khóa" to false
        s.plan == "full" && !s.seat -> "Đang chơi ở máy khác" to false
        else -> null
    }

    private var mainAt = 0L
    private fun onMain() {
        // Bấm đúp (tay hoặc nút A) thì tính một lần, không bật rồi tắt ngay
        val now = android.os.SystemClock.uptimeMillis(); if (now - mainAt < 900) return
        mainAt = now
        if (svc != null && Bridge.running) { Bridge.running = false; OverlayService.instance?.hud?.reset(); call { it.stop(); "Đã dừng." }; return }
        if (svc != null && locked()) { startActivity(Intent(this, BuyActivity::class.java)); return }
        val g = ConfigStore.activeGame(this)
        Risky.gate(this, g.id, GameApps.pkgOf(this, g.id), g.name) { if (svc == null) activate(thenStart = true) else run() }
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
                r == null -> {
                    refresh(if (thenStart) null else "Đã kích hoạt.")
                    if (!thenStart) ui.post { if (!isFinishing && !isDestroyed && hasWindowFocus() && prefs.getBoolean("introSeen", false)) OldApp.ask(this) { recreate() } }
                    // Phần nền vẫn đang map từ trước (app vừa bị hệ thống tắt): dựng lại nút nổi
                    if (Bridge.running && OverlayService.instance == null && Settings.canDrawOverlays(this)) try { startForegroundService(Intent(this, OverlayService::class.java)) } catch (_: Throwable) {}
                    ui.post { if (thenStart) run() else if (aiAfter) { aiAfter = false; toggleAi() } else aiState() }
                }
                silent -> refresh(null)
                r == Starter.NEED_PAIR -> { refresh("Cần ghép nối lần đầu."); ui.post { startActivity(Intent(this, SetupActivity::class.java)) } }
                else -> refresh(SetupActivity.explain(r))
            }
        }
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

    /** Đang hỏi máy chủ xem có được chơi không (chỉ khi chưa có vé trên máy). */
    private var checking = false

    private fun run() = Gate.pass(this, { checking = it; refresh(null) }) { run0() }

    private fun run0() {
        val prepared = ConfigStore.prepared(this, ConfigStore.loadText(this))
        // Con trỏ ảo cần quyền hiển thị trên ứng dụng khác
        if (!Settings.canDrawOverlays(this) && !prefs.getBoolean("askedOverlay", false)) {
            val on = { prefs.edit().putBoolean("askedOverlay", true).apply(); run0() } // hỏi một lần; bỏ qua thì tay cầm vẫn chạy, chỉ thiếu nút nổi
            Need.overlay(this, on, on); return
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 2)
        }
        try { startForegroundService(Intent(this, OverlayService::class.java)) } catch (_: Throwable) {}
        Bridge.running = true
        refresh("Đang khởi động…")
        call { it.setCallback(OverlayService.callback); it.start(prepared).also { r -> if (r.startsWith("HET")) Bridge.running = false } }
        firstPlacementHint()
        launchPending()
    }

    /** Lần đầu chơi một trò trên máy này: nhắc đặt vị trí điểm chạm cho khớp nút trong game. */
    private fun firstPlacementHint() {
        val key = "placed_" + ConfigStore.activeId(this) + "_" + ConfigStore.bucketNow(this)
        if (prefs.getBoolean(key, false)) return
        prefs.edit().putBoolean(key, true).apply()
        if (pendingLaunch != null) return // vào game luôn: để nút nổi nhắc trong game
        Dlg(this).setTitle("Đặt vị trí lần đầu")
            .setMessage("Mỗi máy và mỗi cách bố trí nút trong game một khác. Mở game, vào một trận, bấm nút tay cầm nổi › Sửa vị trí nút, rồi kéo các vòng tròn đè đúng lên nút trong game và bấm Lưu. Làm một lần là xong.")
            .setPositiveButton("Đã hiểu", null).show()
    }

    private val padWatch = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(id: Int) { refresh(null) }
        override fun onInputDeviceRemoved(id: Int) { refresh(null) }
        override fun onInputDeviceChanged(id: Int) {}
    }

    override fun onResume() {
        super.onResume()
        if (svc == null) activate(thenStart = false, silent = true)
        Bridge.resumeAfterEdit(this)
        AutoMap.ensure(this)
        renderGames()
        // Máy vừa cài game có bộ phím sẵn (vd FC Mobile): thêm luôn vào danh sách
        thread { val add = Ready.sync(this); if (add.isNotEmpty()) ui.post { if (!isFinishing) { renderGames(); Toast.makeText(this, "Đã thêm sẵn bộ phím ${add.joinToString(", ")}", Toast.LENGTH_LONG).show() } } }
        // Mỗi lần mở chỉ hiện một thứ, theo thứ tự cần kíp; hướng dẫn từng bước để sau cùng
        if (!prefs.getBoolean("introSeen", false)) { if (!OldApp.hello(this) { recreate() }) startActivity(Intent(this, IntroActivity::class.java)) }
        else if (!mustUpdate() && !Inbox.askSent(this) { mailDot() } && !Crash.ask(this) && !Inbox.popup(this) && !Chat.popup(this) && !OldApp.ask(this) { recreate() } && !News.auto(this) && tab == 0) Coach.auto(this, "main", coachSteps())
        if (Cloud.on) {
            Cloud.watchers.add(cloudWatch); cloudWatch()
            // Lần đầu mở (đang xem giới thiệu) thì chưa hỏi máy chủ
            val must = !pinged; pinged = true
            if (prefs.getBoolean("introSeen", false)) thread { try { if (must || Cloud.age(this) > 30) Cloud.ping(applicationContext, Bridge.running); Gate.after(applicationContext); ui.post { if (!isFinishing && !isDestroyed && !mustUpdate()) Chat.popup(this) } } catch (_: Throwable) {} }
        } else thread { if (Inbox.poll(this, 10 * 60_000L).isNotEmpty()) ui.post { if (!isFinishing && !isDestroyed) { Inbox.popup(this); mailDot() } } }
        mailDot()
        thread { Shortcuts.update(this) }
        Updater.check(this) { showUpdate() }
        showUpdate()
        // Vừa tự cập nhật xong (app được cài đè rồi mở lại)
        val from = prefs.getInt("updFrom", 0)
        if (from != 0) { prefs.edit().remove("updFrom").apply(); if (from < BuildConfig.VERSION_CODE) Toast.makeText(this, "Đã cập nhật lên bản ${BuildConfig.VERSION_NAME}", Toast.LENGTH_LONG).show() }
        (getSystemService(INPUT_SERVICE) as InputManager).registerInputDeviceListener(padWatch, ui)
        aiState()
        refresh(null)
    }

    override fun onPause() {
        (getSystemService(INPUT_SERVICE) as InputManager).unregisterInputDeviceListener(padWatch)
        Cloud.watchers.remove(cloudWatch)
        super.onPause()
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permListener)
        super.onDestroy()
    }

    /** Đẩy cần thật thì mắt linh vật nhìn theo: biết ngay tay cầm có nhận. */
    override fun dispatchGenericMotionEvent(e: MotionEvent): Boolean {
        if (tab == 0 && e.source and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK) {
            val lx = e.getAxisValue(MotionEvent.AXIS_X); val ly = e.getAxisValue(MotionEvent.AXIS_Y)
            val rx = e.getAxisValue(MotionEvent.AXIS_Z); val ry = e.getAxisValue(MotionEvent.AXIS_RZ)
            val left = hypot(lx, ly) >= hypot(rx, ry)
            stage.stick(if (left) lx else rx, if (left) ly else ry)
            if (abs(e.getAxisValue(MotionEvent.AXIS_HAT_X)) < .5f && abs(e.getAxisValue(MotionEvent.AXIS_HAT_Y)) < .5f && maxOf(hypot(lx, ly), hypot(rx, ry)) > .1f) return true
        }
        return super.dispatchGenericMotionEvent(e)
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (tab == 0 && e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0 && KeyEvent.isGamepadButton(e.keyCode)) stage.poke()
        return super.dispatchKeyEvent(e)
    }

    // ---------- Đá AI ngay ở Trang chủ ----------

    private var aiOn = false
    private var aiAfter = false

    private fun aiState() {
        val g = ConfigStore.activeGame(this)
        val efb = ConfigStore.isEfootball(this) || g.name.startsWith("eFootball")
        aiCard.visibility = if (efb) View.VISIBLE else View.GONE
        if (!efb) return
        aiCard.show("Đá AI", aiSub(), aiOn)
        val s = svc ?: return
        thread {
            val st = try { s.auto("status") } catch (_: Throwable) { "" }
            ui.post { aiOn = st.startsWith("Đang tự"); aiCard.show("Đá AI", if (aiOn) st else aiSub(), aiOn) }
        }
    }

    private fun aiSub() = prefs.getString("aiLast", null)?.let { "Lần trước: $it" } ?: if (Cloud.free(this)) "Bản miễn phí: ${Cloud.state(this)?.freeAi ?: Free.AI_WEEK} trận mỗi tuần" else "Để máy tự đá hết sự kiện"

    private fun toggleAi() {
        val s = svc ?: run { aiAfter = true; activate(thenStart = false); return }
        if (aiOn) { thread { val r = try { s.auto("stop") } catch (e: Throwable) { "Lỗi: $e" }; ui.post { aiOn = false; aiCard.show("Đá AI", r, false) } }; return }
        Need.overlay(this) { Risky.confirmAutoplay(this) {
            AutoStart.start(this, manual = false, launch = true) { ok, r ->
                aiOn = ok; aiCard.show("Đá AI", if (ok) r else aiSub(), ok)
                if (!ok) Toast.makeText(this, r, Toast.LENGTH_LONG).show()
            }
        } }
    }

    /** Tình trạng từ máy chủ vừa đổi: sân khấu, chấm báo, bản mới, thông báo chung. */
    private val cloudWatch: () -> Unit = { if (!isDestroyed) { refresh(null); mailDot(); showUpdate(); showNotice() } }

    /** Thông báo chung của PadMap (vd game vừa cập nhật), ẩn rồi thì thôi. */
    private fun showNotice() {
        val n = Cloud.state(this)?.notice; val id = n?.optInt("id") ?: 0
        if (id == 0 || prefs.getInt("noticeSeen", 0) >= id) { noticeBox.visibility = View.GONE; return }
        if (noticeBox.tag == id && noticeBox.visibility == View.VISIBLE) return
        noticeBox.removeAllViews(); noticeBox.tag = id
        noticeBox.addView(Ui.row(this, R.drawable.ic_news, n!!.optString("title"), n.optString("text").ifEmpty { null }, divider = false,
            trailing = Ui.iconButton(this, R.drawable.ic_x, "Ẩn thông báo", Ui.MUTED, pad = 13f) { prefs.edit().putInt("noticeSeen", id).apply(); showNotice() }) {
            Dlg(this).setTitle(n.optString("title")).setMessage(n.optString("text")).setPositiveButton("Đã hiểu", null).show()
        })
        noticeBox.visibility = View.VISIBLE
    }

    private var updMsg: String? = null
    private fun showUpdate() {
        if (!::updateBox.isInitialized) return
        val n = Updater.known(this)
        if (n == null) { updateBox.visibility = View.GONE; return }
        updateBox.removeAllViews()
        updateBox.addView(Ui.row(this, R.drawable.ic_download, "Có bản mới ${n.name}", updMsg ?: n.notes.ifEmpty { "Giữ nguyên bộ phím và cài đặt" }, value = if (Updater.working) null else "Cập nhật", divider = false, chevron = false) { update(n) })
        updateBox.visibility = View.VISIBLE
    }

    private fun update(n: Updater.New) {
        if (Updater.working) return
        if (Bridge.running) { Bridge.running = false; OverlayService.instance?.hud?.reset(); call { it.stop(); "Đã dừng." } }
        fun say(m: String?) = ui.post { if (!isDestroyed) { updMsg = m; showUpdate(); mustText?.let { it.text = m ?: ""; it.visibility = if (m == null) View.GONE else View.VISIBLE } } }
        say("Đang tải…")
        Updater.run(applicationContext, n, { pc -> if (pc % 4 == 0 || pc == 100) say(if (pc >= 100) "Đang cài, PadMap sẽ tự mở lại" else "Đang tải $pc%") }) { e -> say(e) }
        showUpdate()
    }

    /** Vừa mở app thì hỏi máy chủ ngay; qua lại giữa các màn thì nửa phút một lần là đủ. */
    private var pinged = false
    private var mustText: android.widget.TextView? = null
    private var mustDlg: Dlg? = null
    /** Bản đang dùng quá cũ (máy chủ không còn nhận): phải cập nhật mới dùng tiếp. */
    private fun mustUpdate(): Boolean {
        val n = Updater.known(this)?.takeIf { it.must } ?: return false
        if (mustDlg != null) return true
        val t = Dlg.note(this, "").apply { visibility = View.GONE }.also { mustText = it }
        mustDlg = Dlg(this).setTitle("Cần cập nhật để chơi tiếp").setMessage("Bản ${BuildConfig.VERSION_NAME} đã cũ, một số thứ không còn chạy đúng. Cập nhật mất khoảng một phút, bộ phím và cài đặt giữ nguyên.").setView(t).setCancelable(false)
            .setPositiveButton("Cập nhật") { _, _ -> mustDlg = null; update(n); ui.postDelayed({ if (!isDestroyed && !isFinishing && !Updater.working) mustUpdate() }, 4000) }
            .setNegativeButton("Tải bằng trình duyệt") { _, _ -> mustDlg = null; Updater.browser(this, n) }.show()
        return true
    }

    companion object {
        /** Tab đang mở (giữ khi đổi giao diện / quay lại). */
        var lastTab = 0

        /** Dòng danh sách dùng ở các màn phụ. */
        fun tile(ctx: android.content.Context, icon: Int, title: String, sub: String, divider: Boolean, onClick: () -> Unit): LinearLayout =
            Ui.row(ctx, icon, title, sub, divider = divider, onClick = onClick)
    }
}

/** Thẻ Đá AI: nền sân cỏ có vạch, trạng thái và nút bật / dừng. */
class AiCard(c: android.content.Context, onToggle: () -> Unit, onOpen: (() -> Unit)?, private val pitch: Boolean = true) : LinearLayout(c) {
    private val name = Ui.text(c, "", 16.5f, if (pitch) Color.WHITE else Ui.TEXT, true).apply { typeface = Ui.font(c, 700) }
    private val sub = Ui.text(c, "", 13f, if (pitch) Color.argb(225, 255, 255, 255) else Ui.MUTED).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(0, Ui.dp(c, 2f), 0, 0) }
    private val btn = Ui.button(c, "", false) { onToggle() }.apply { minHeight = Ui.dp(c, 42f); setPadding(Ui.dp(c, 20f), 0, Ui.dp(c, 20f), 0) }

    init {
        orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; tag = "c:ai"
        minimumHeight = Ui.dp(c, 88f)
        setPadding(Ui.dp(c, 16f), Ui.dp(c, 14f), Ui.dp(c, 14f), Ui.dp(c, 14f))
        background = if (pitch) Pitch(Ui.dp(c, 24f).toFloat(), Ui.dp(c, 1f).toFloat()) else Ui.bg(Ui.CARD, 24f, null, c)
        addView(ImageView(c).apply {
            setImageResource(if (pitch) R.drawable.ic_ball else R.drawable.ic_touch); imageTintList = ColorStateList.valueOf(if (pitch) Color.WHITE else Ui.ACCENT_TEXT)
            val p = Ui.dp(c, 11f); setPadding(p, p, p, p); background = Ui.bg(if (pitch) Color.argb(44, 255, 255, 255) else Ui.CARD2, 24f, null, c)
        }, LayoutParams(Ui.dp(c, 48f), Ui.dp(c, 48f)))
        addView(LinearLayout(c).apply { orientation = VERTICAL; setPadding(Ui.dp(c, 13f), 0, Ui.dp(c, 10f), 0); addView(name); addView(sub) }, Ui.lp(w = 0, weight = 1f))
        addView(btn, LayoutParams(-2, Ui.dp(c, 42f)))
        if (onOpen != null) { isClickable = true; isFocusable = true; foreground = Ui.ripple(c, 24f, onDark = true); setOnClickListener { onOpen() } }
    }

    fun show(title: String, text: String, on: Boolean) {
        name.text = title; sub.text = text
        btn.text = if (on) "Dừng" else "Bật"
        btn.setTextColor(if (!pitch) Ui.TEXT else if (on) Color.WHITE else Color.rgb(11, 63, 40))
        btn.background = Ui.bg(if (!pitch) Ui.CARD2 else if (on) Color.rgb(8, 40, 26) else Color.WHITE, 100f, null, context)
        btn.foreground = Ui.ripple(context, 100f, onDark = if (pitch) on else !Ui.light)
    }

    /** Sân cỏ: xanh đậm, vạch giữa sân, vòng tròn và vòng cấm. */
    private class Pitch(private val rad: Float, private val u: Float) : android.graphics.drawable.Drawable() {
        private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        private val r = android.graphics.RectF()
        private val clip = android.graphics.Path()
        override fun draw(c: android.graphics.Canvas) {
            r.set(bounds); val w = r.width(); val h = r.height()
            p.style = android.graphics.Paint.Style.FILL; p.alpha = 255
            p.shader = android.graphics.LinearGradient(0f, 0f, w, h, Color.rgb(13, 74, 48), Color.rgb(27, 122, 78), android.graphics.Shader.TileMode.CLAMP)
            c.drawRoundRect(r, rad, rad, p); p.shader = null
            c.save(); clip.reset(); clip.addRoundRect(r, rad, rad, android.graphics.Path.Direction.CW); c.clipPath(clip)
            p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = u * 2; p.color = Color.argb(30, 255, 255, 255)
            val x = w * .62f
            c.drawLine(x, 0f, x, h, p); c.drawCircle(x, h / 2, h * .38f, p)
            c.drawRect(w - u * 46, h * .16f, w + u * 4, h * .84f, p); c.drawRect(w - u * 20, h * .32f, w + u * 4, h * .68f, p)
            c.restore()
        }
        override fun getOutline(o: android.graphics.Outline) { o.setRoundRect(bounds, rad) }
        override fun setAlpha(a: Int) {}
        override fun setColorFilter(f: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }
}

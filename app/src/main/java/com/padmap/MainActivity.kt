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

    private lateinit var actLine: TextView
    private lateinit var padLineView: TextView
    private lateinit var quickBox: LinearLayout
    private val pages = ArrayList<View>()
    private val navItems = ArrayList<LinearLayout>()
    private var tab = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        Ui.applyTheme(this)
        super.onCreate(savedInstanceState)
        Shizuku.addRequestPermissionResultListener(permListener)
        tab = savedInstanceState?.getInt("tab") ?: lastTab

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Ui.BG) }

        // ---- Thanh trên: logo + tên, nút giao diện, nút hướng dẫn ----
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(context, 16f), 0, Ui.dp(context, 8f), 0)
        }
        top.addView(ImageView(this).apply { setImageDrawable(Mascot(Mascot.Mood.HAPPY)) },
            LinearLayout.LayoutParams(Ui.dp(this, 34f), Ui.dp(this, 34f)))
        top.addView(Ui.text(this, "PadMap", 21f, Ui.TEXT, true).apply { setPadding(Ui.dp(context, 10f), 0, 0, 0) },
            Ui.lp(w = 0, weight = 1f))
        fun topBtn(icon: Int, desc: String, f: () -> Unit, long: (() -> Unit)? = null) = top.addView(ImageView(this).apply {
            setImageResource(icon); imageTintList = android.content.res.ColorStateList.valueOf(Ui.TEXT)
            val p = Ui.dp(context, 10f); setPadding(p, p, p, p); contentDescription = desc
            isClickable = true; foreground = Ui.ripple(context, 22f)
            setOnClickListener { f() }
            if (long != null) setOnLongClickListener { long(); true }
        }, LinearLayout.LayoutParams(Ui.dp(this, 44f), Ui.dp(this, 44f)))
        topBtn(if (Ui.light) R.drawable.ic_moon else R.drawable.ic_sun, if (Ui.light) "Chuyển nền tối" else "Chuyển nền sáng",
            { prefs.edit().putInt("theme", if (Ui.light) 0 else 1).apply(); lastTab = tab; recreate() },
            { prefs.edit().putInt("theme", 2).apply(); Toast.makeText(this, "Giao diện: theo máy", Toast.LENGTH_SHORT).show(); lastTab = tab; recreate() })
        topBtn(R.drawable.ic_help, "Xem hướng dẫn màn này", {
            Coach.show(window.decorView as android.view.ViewGroup, "main", if (tab == 1) gamesSteps() else coachSteps())
        })
        root.addView(top, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 56f)))

        // ---- Các trang ----
        val frame = android.widget.FrameLayout(this)
        fun page(b: LinearLayout): View {
            val pad = Ui.dp(this, 16f); b.setPadding(pad, Ui.dp(this, 4f), pad, Ui.dp(this, 24f))
            return ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(b) }.also { frame.addView(it); pages.add(it) }
        }
        page(homePage())
        page(gamesPage())
        page(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(SettingsPage.build(this@MainActivity)) })
        root.addView(frame, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        // ---- Thanh dưới: 3 tab ----
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = android.graphics.drawable.LayerDrawable(arrayOf(
                android.graphics.drawable.ColorDrawable(Ui.LINE), android.graphics.drawable.ColorDrawable(Ui.CARD))).apply { setLayerInset(1, 0, 1, 0, 0) }
        }
        listOf(Triple(R.drawable.ic_home, "Trang chủ", "c:navhome"), Triple(R.drawable.ic_games, "Trò chơi", "c:navgames"),
            Triple(R.drawable.ic_gear, "Cài đặt", "c:navset")).forEachIndexed { i, (ic, label, tg) ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; tag = tg
                setPadding(0, Ui.dp(context, 10f), 0, Ui.dp(context, 8f))
                addView(ImageView(context).apply { val p = Ui.dp(context, 4f); setPadding(p, p, p, p); setImageResource(ic) },
                    LinearLayout.LayoutParams(Ui.dp(context, 60f), Ui.dp(context, 30f)))
                addView(Ui.text(context, label, 12f, Ui.MUTED, true).apply { gravity = Gravity.CENTER; setPadding(0, Ui.dp(context, 3f), 0, 0) })
                isClickable = true
                setOnClickListener { showTab(i) }
            }
            navItems.add(item)
            nav.addView(item, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(nav)

        // Thanh trạng thái / điều hướng của máy
        root.setOnApplyWindowInsetsListener { _, insets ->
            val b = if (Build.VERSION.SDK_INT >= 30)
                insets.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout()).let { intArrayOf(it.left, it.top, it.right, it.bottom) }
            else @Suppress("DEPRECATION") intArrayOf(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            root.setPadding(b[0], b[1], b[2], 0)
            nav.setPadding(0, 0, 0, b[3])
            insets
        }

        setContentView(root)
        showTab(tab)
        refresh(null)
        if (tab == 0) Coach.auto(this, "main", coachSteps())
    }

    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putInt("tab", tab) }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (tab != 0) showTab(0) else @Suppress("DEPRECATION") super.onBackPressed() }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        SettingsPage.onResult(this, requestCode, resultCode, data)
    }

    private fun showTab(i: Int) {
        tab = i; lastTab = i
        pages.forEachIndexed { k, v -> v.visibility = if (k == i) View.VISIBLE else View.GONE }
        navItems.forEachIndexed { k, it ->
            val on = k == i
            (it.getChildAt(0) as ImageView).apply {
                imageTintList = android.content.res.ColorStateList.valueOf(if (on) Ui.ACCENT_TEXT else Ui.MUTED)
                background = if (on) Ui.bg(Ui.ACCENT_SOFT, 15f, null, context) else null
            }
            (it.getChildAt(1) as TextView).setTextColor(if (on) Ui.ACCENT_TEXT else Ui.MUTED)
        }
    }

    /** Trang chủ: trạng thái + nút chính, trò chơi nhanh, gợi ý. */
    private fun homePage(): LinearLayout {
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val card = Ui.card(this).apply {
            val p = Ui.dp(context, 18f); setPadding(p, p, p, p)
            background = Ui.bg(Ui.CARD, 20f, Ui.LINE, context)
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        face = ImageView(this).apply { setImageDrawable(Mascot(Mascot.Mood.SLEEP)) }
        row.addView(face, LinearLayout.LayoutParams(Ui.dp(this, 60f), Ui.dp(this, 60f)))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dp(context, 14f), 0, 0, 0) }
        stateTitle = Ui.text(this, "", 20f, Ui.TEXT, true)
        col.addView(stateTitle)
        stateText = Ui.text(this, "", 13.5f, Ui.MUTED).apply { setPadding(0, Ui.dp(context, 2f), 0, 0) }
        col.addView(stateText)
        row.addView(col, Ui.lp(w = 0, weight = 1f))
        card.addView(row)
        // Hai dòng trạng thái: kích hoạt, tay cầm
        val lines = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = Ui.dp(context, 12f); setPadding(p, Ui.dp(context, 4f), p, Ui.dp(context, 4f))
            background = Ui.bg(Ui.BG, 14f, null, context)
        }
        fun statusLine(icon: Int, onClick: () -> Unit) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(context, 8f), 0, Ui.dp(context, 8f))
            addView(ImageView(context).apply { setImageResource(icon); imageTintList = android.content.res.ColorStateList.valueOf(Ui.MUTED) },
                LinearLayout.LayoutParams(Ui.dp(context, 18f), Ui.dp(context, 18f)))
            isClickable = true; foreground = Ui.ripple(context, 8f); setOnClickListener { onClick() }
        }
        actLine = Ui.text(this, "", 14f, Ui.TEXT).apply { setPadding(Ui.dp(context, 10f), 0, 0, 0) }
        padLineView = Ui.text(this, "", 14f, Ui.TEXT).apply { setPadding(Ui.dp(context, 10f), 0, 0, 0) }
        lines.addView(statusLine(R.drawable.ic_bolt) { startActivity(Intent(this, SetupActivity::class.java)) }.apply { addView(actLine, Ui.lp(w = 0, weight = 1f)) })
        lines.addView(statusLine(R.drawable.ic_pad) { startActivity(Intent(this, PadTestActivity::class.java)) }.apply { addView(padLineView, Ui.lp(w = 0, weight = 1f)) })
        card.addView(lines, Ui.lp(top = Ui.dp(this, 14f)))
        diagBtn = Ui.text(this, "Chi tiết lỗi ›", 13f, Ui.ACCENT_TEXT, true).apply {
            setPadding(0, Ui.dp(context, 12f), 0, 0); visibility = View.GONE
            setOnClickListener { SetupActivity.showDiag(this@MainActivity) }
        }
        card.addView(diagBtn)
        wifiBtn = Ui.text(this, "Mở Gỡ lỗi qua Wi‑Fi ›", 14f, Ui.ACCENT_TEXT, true).apply {
            setPadding(0, Ui.dp(context, 12f), 0, 0); visibility = View.GONE
            setOnClickListener { SetupActivity.openWireless(this@MainActivity) }
        }
        card.addView(wifiBtn)
        mainBtn = Ui.button(this, "", primary = true) { onMain() }.apply {
            minHeight = Ui.dp(context, 54f); textSize = 17f; typeface = Typeface.DEFAULT_BOLD
            background = Ui.bg(Ui.ACCENT, 16f, null, context)
        }
        card.addView(mainBtn, Ui.lp(top = Ui.dp(this, 14f)))
        card.tag = "c:status"; mainBtn.tag = "c:mainbtn"
        body.addView(card, Ui.lp(top = Ui.dp(this, 8f)))

        updateBox = Ui.card(this).apply { visibility = View.GONE }
        body.addView(updateBox, Ui.lp(top = Ui.dp(this, 12f)))

        // Trò chơi nhanh: chạm = chơi luôn
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(Ui.text(this, "Trò chơi", 18f, Ui.TEXT, true), Ui.lp(w = 0, weight = 1f))
        head.addView(Ui.text(this, "Tất cả ›", 14f, Ui.ACCENT_TEXT, true).apply {
            val p = Ui.dp(context, 8f); setPadding(p, p, p, p); setOnClickListener { showTab(1) }
        })
        body.addView(head, Ui.lp(top = Ui.dp(this, 20f)))
        quickBox = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; tag = "c:quick" }
        body.addView(android.widget.HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(quickBox) },
            Ui.lp(top = Ui.dp(this, 6f)))

        // Gợi ý cho người mới
        val tip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            val p = Ui.dp(context, 16f); setPadding(p, p, p, p)
            background = Ui.bg(Ui.ACCENT_SOFT, 18f, null, context)
            addView(ImageView(context).apply { setImageResource(R.drawable.ic_book); imageTintList = android.content.res.ColorStateList.valueOf(Ui.ACCENT_TEXT) },
                LinearLayout.LayoutParams(Ui.dp(context, 26f), Ui.dp(context, 26f)))
            val c2 = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dp(context, 14f), 0, 0, 0) }
            c2.addView(Ui.text(context, "Mới dùng PadMap?", 15f, Ui.TEXT, true))
            c2.addView(Ui.text(context, "Xem cách kích hoạt và đặt nút trong 1 phút", 13f, Ui.MUTED))
            addView(c2, Ui.lp(w = 0, weight = 1f))
            addView(ImageView(context).apply { setImageResource(R.drawable.ic_chev); imageTintList = android.content.res.ColorStateList.valueOf(Ui.ACCENT_TEXT) },
                LinearLayout.LayoutParams(Ui.dp(context, 20f), Ui.dp(context, 20f)))
            isClickable = true; foreground = Ui.ripple(context, 18f)
            setOnClickListener { startActivity(Intent(this@MainActivity, IntroActivity::class.java)) }
        }
        body.addView(tip, Ui.lp(top = Ui.dp(this, 20f)))

        logView = TextView(this).apply {
            typeface = Typeface.MONOSPACE; textSize = 12f; setTextColor(Ui.MUTED)
            setPadding(0, Ui.dp(context, 12f), 0, 0); visibility = View.GONE
        }
        body.addView(logView)
        return body
    }

    /** Trang Trò chơi: lưới thẻ, kéo để đổi chỗ, + Thêm. */
    private fun gamesPage(): LinearLayout {
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(Ui.text(this, "Trò chơi", 22f, Ui.TEXT, true), Ui.lp(w = 0, weight = 1f))
        head.addView(Ui.text(this, "+ Thêm", 15f, Ui.ACCENT_TEXT, true).apply {
            val p = Ui.dp(context, 8f); setPadding(p, p, p, p); setOnClickListener { createGame() }
        })
        body.addView(head, Ui.lp(top = Ui.dp(this, 8f)))
        body.addView(Ui.text(this, "Chạm để thiết lập · ▶ Chơi để mở game · giữ rồi kéo để đổi chỗ", 13f, Ui.MUTED)
            .apply { setPadding(0, 0, 0, Ui.dp(context, 14f)) })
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
        return body
    }

    /** Hàng trò chơi ở Trang chủ: biểu tượng lớn, chạm = chơi (bật map + mở game), giữ = thiết lập. */
    private fun renderQuick() {
        if (!::quickBox.isInitialized) return
        quickBox.removeAllViews()
        val active = ConfigStore.activeId(this)
        for (g in ConfigStore.games(this)) {
            val pkg = GameApps.pkgOf(this, g.id)
            val canPlay = pkg != null && GameApps.installed(this, pkg)
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                setPadding(Ui.dp(context, 6f), Ui.dp(context, 8f), Ui.dp(context, 6f), Ui.dp(context, 8f))
                val icon = android.widget.FrameLayout(context).apply {
                    val p = Ui.dp(context, 3f); setPadding(p, p, p, p)
                    background = Ui.bg(Ui.CARD, 20f, if (g.id == active) Ui.ACCENT else Ui.LINE, context)
                    addView(gameBadge(context, g.name, 56f, pkg, g.id))
                }
                addView(icon)
                addView(Ui.text(context, g.name, 12.5f, if (g.id == active) Ui.ACCENT_TEXT else Ui.TEXT, g.id == active).apply {
                    gravity = Gravity.CENTER; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
                    setPadding(0, Ui.dp(context, 6f), 0, 0)
                }, LinearLayout.LayoutParams(Ui.dp(context, 72f), LinearLayout.LayoutParams.WRAP_CONTENT))
                isClickable = true; foreground = Ui.ripple(context, 14f)
                setOnClickListener {
                    if (canPlay) play(g.id, pkg!!)
                    else startActivity(Intent(this@MainActivity, GameActivity::class.java).putExtra("id", g.id))
                }
                setOnLongClickListener { startActivity(Intent(this@MainActivity, GameActivity::class.java).putExtra("id", g.id)); true }
            }
            quickBox.addView(cell)
        }
        quickBox.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(Ui.dp(context, 6f), Ui.dp(context, 8f), Ui.dp(context, 6f), Ui.dp(context, 8f))
            addView(Ui.text(context, "+", 28f, Ui.ACCENT_TEXT, true).apply {
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    cornerRadius = Ui.dp(context, 20f).toFloat(); setColor(Color.TRANSPARENT)
                    setStroke(Ui.dp(context, 1.5f), Ui.LINE, Ui.dp(context, 6f).toFloat(), Ui.dp(context, 4f).toFloat())
                }
            }, LinearLayout.LayoutParams(Ui.dp(context, 62f), Ui.dp(context, 62f)))
            addView(Ui.text(context, "Thêm", 12.5f, Ui.MUTED).apply { gravity = Gravity.CENTER; setPadding(0, Ui.dp(context, 6f), 0, 0) },
                LinearLayout.LayoutParams(Ui.dp(context, 72f), LinearLayout.LayoutParams.WRAP_CONTENT))
            isClickable = true; foreground = Ui.ripple(context, 14f)
            setOnClickListener { createGame() }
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
        Coach.Step("c:status", "Thẻ trạng thái", "Cho biết PadMap đã kích hoạt chưa và tay cầm đã kết nối chưa.\n• Tay cầm cười: đang chạy.\n• Buồn: chưa thấy tay cầm.\n• Ngủ: đang tắt.\nChạm dòng Kích hoạt / Tay cầm để xem chi tiết."),
        Coach.Step("c:mainbtn", "Nút chính", "Lần đầu: bấm để kích hoạt (PadMap dẫn bạn bật Gỡ lỗi qua Wi‑Fi và ghép nối, làm 1 lần).\nTừ lần sau: bấm để bật / tắt map phím."),
        Coach.Step("c:quick", "Chơi nhanh", "Chạm biểu tượng game: bật map phím và mở game luôn.\nGiữ: mở trang thiết lập của game đó."),
        Coach.Step("c:navgames", "Trò chơi", "Danh sách đầy đủ: đặt nút, độ nhạy, Đá AI, thêm game mới, kéo để đổi chỗ."),
        Coach.Step("c:navset", "Cài đặt", "Kích hoạt lại, bấm thử tay cầm, giao diện, sao lưu, hướng dẫn, hỗ trợ."),
    )

    private fun gamesSteps() = listOf(
        Coach.Step("c:games", "Trò chơi", "Mỗi ô là một game, có bộ phím riêng.\n• Chạm vào ô: đặt nút, độ nhạy, đá AI…\n• ▶ Chơi: bật map phím và mở game luôn.\n• Giữ rồi kéo một ô: đổi chỗ. Giữ yên rồi thả: đổi tên, xóa.\n• + Thêm: thêm game khác (chọn từ app đã cài, có bố cục mẫu)."),
    )

    private fun tile(icon: Int, title: String, sub: String, divider: Boolean, onClick: () -> Unit) =
        tile(this, icon, title, sub, divider, onClick)

    /** Danh sách trò chơi dạng lưới 2 cột + ô "Tạo trò mới". */
    private fun renderGames(lifted: String? = null) {
        if (lifted == null) renderQuick()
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
        /** Tab đang mở (giữ khi đổi giao diện / quay lại). */
        var lastTab = 0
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
        val game = ConfigStore.activeGame(this).name
        val (color, title, def, btn) = when {
            busy -> Quad(Ui.ACCENT, "Đang kích hoạt…", "Chờ vài giây", "Đang kích hoạt…")
            s == null -> Quad(Color.rgb(120, 128, 140), "Chưa kích hoạt", "Kích hoạt một lần là dùng được", "Kích hoạt")
            Bridge.running -> Quad(Color.rgb(76, 214, 120), "Đang chạy", "Bộ phím: $game · mở game và chơi", "■  Dừng")
            else -> Quad(Color.rgb(255, 196, 70), "Sẵn sàng", "Bộ phím: $game", "▶  Bắt đầu")
        }
        val pads = android.view.InputDevice.getDeviceIds().toList().mapNotNull { android.view.InputDevice.getDevice(it) }
            .filter { it.sources and android.view.InputDevice.SOURCE_GAMEPAD == android.view.InputDevice.SOURCE_GAMEPAD && !it.isVirtual }
        val hasPad = pads.isNotEmpty()
        face.setImageDrawable(Mascot(when {
            s == null || busy -> Mascot.Mood.SLEEP
            !hasPad -> Mascot.Mood.SAD
            Bridge.running -> Mascot.Mood.HAPPY
            else -> Mascot.Mood.SLEEP
        }))
        fun dot(ok: Boolean?, t: String) = android.text.SpannableString("●  $t").apply {
            setSpan(android.text.style.ForegroundColorSpan(when (ok) { true -> Color.rgb(76, 200, 120); false -> Color.rgb(240, 96, 96); null -> Ui.ACCENT }),
                0, 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        actLine.text = dot(if (busy) null else s != null, if (busy) "Đang kích hoạt…" else if (s != null) "Đã kích hoạt" else "Chưa kích hoạt · bấm để làm")
        padLineView.text = dot(hasPad, if (hasPad) pads.first().name else "Chưa kết nối tay cầm")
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
        // Đã có dòng Kích hoạt / Tay cầm trong thẻ: không nhắc lại
        if (msg.startsWith("PadMap ") && msg.contains("đang chạy")) return null
        if (msg.trim() in setOf("Đã kích hoạt.", "Đã dừng.", "Đã kết nối qua Shizuku.")) return null
        if (msg.startsWith("Không tìm thấy tay cầm")) return "Bật tay cầm lên, PadMap sẽ tự nhận và chạy"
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

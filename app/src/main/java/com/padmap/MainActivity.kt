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
import rikka.shizuku.Shizuku
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private var svc: IMapperService?
        get() = Bridge.svc
        set(v) { Bridge.svc = v }
    private val ui = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("padmap", MODE_PRIVATE) }

    private lateinit var dot: View
    private lateinit var stateTitle: TextView
    private lateinit var stateText: TextView
    private lateinit var diagBtn: TextView
    private lateinit var mainBtn: Button
    private lateinit var logView: TextView
    private lateinit var gamesBox: LinearLayout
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
        super.onCreate(savedInstanceState)
        Shizuku.addRequestPermissionResultListener(permListener)

        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        Ui.fitInsets(body, Ui.dp(this, 20f))

        // ---- Đầu trang: logo + tên ----
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
        }, LinearLayout.LayoutParams(Ui.dp(this, 52f), Ui.dp(this, 52f)))
        val names = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dp(context, 12f), 0, 0, 0) }
        names.addView(Ui.text(this, "PadMap", 24f, Ui.TEXT, true))
        names.addView(Ui.text(this, "Tay cầm thành cảm ứng · bản ${BuildConfig.VERSION_NAME}", 13f, Ui.MUTED))
        head.addView(names)
        body.addView(head)

        // ---- Thẻ trạng thái + nút chính ----
        val card = Ui.card(this).apply {
            val p = Ui.dp(context, 18f); setPadding(p, p, p, p)
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(34, 28, 22), Ui.CARD)).apply {
                cornerRadius = Ui.dp(context, 18f).toFloat(); setStroke(Ui.dp(context, 1f), Color.rgb(70, 52, 34))
            }
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        dot = View(this)
        row.addView(dot, LinearLayout.LayoutParams(Ui.dp(this, 12f), Ui.dp(this, 12f)))
        stateTitle = Ui.text(this, "", 18f, Ui.TEXT, true).apply { setPadding(Ui.dp(context, 10f), 0, 0, 0) }
        row.addView(stateTitle)
        card.addView(row)
        stateText = Ui.text(this, "", 14f, Ui.MUTED).apply { setPadding(0, Ui.dp(context, 8f), 0, Ui.dp(context, 14f)) }
        card.addView(stateText)
        diagBtn = Ui.text(this, "Chi tiết lỗi ›", 13f, Ui.ACCENT, true).apply {
            setPadding(0, 0, 0, Ui.dp(context, 12f)); visibility = View.GONE
            setOnClickListener { SetupActivity.showDiag(this@MainActivity) }
        }
        card.addView(diagBtn)
        mainBtn = Ui.button(this, "", primary = true) { onMain() }.apply { minHeight = Ui.dp(context, 54f); textSize = 17f }
        card.addView(mainBtn)
        body.addView(card, Ui.lp(top = Ui.dp(this, 18f)))

        // ---- Trò chơi ----
        body.addView(Ui.header(this, "Trò chơi"))
        gamesBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(gamesBox)

        // ---- Công cụ ----
        body.addView(Ui.header(this, "Công cụ"))
        val tools = Ui.card(this)
        tools.addView(tile(R.drawable.ic_bolt, "Hướng dẫn kích hoạt", "Gỡ lỗi không dây · ghép nối lần đầu", true) {
            startActivity(Intent(this, SetupActivity::class.java))
        })
        tools.addView(tile(R.drawable.ic_tool, "Xem mã nút", "Hiện tín hiệu tay cầm để kiểm tra", true) { toggleLog() })
        tools.addView(tile(R.drawable.ic_tool, "Thiết bị", "Danh sách tay cầm / thiết bị nhập", true) {
            call { it.listDevices() }
        })
        tools.addView(tile(R.drawable.ic_tool, "Dùng Shizuku", "Nếu đã có Shizuku hoặc máy Android 10 trở xuống", true) { connectShizuku() })
        tools.addView(tile(R.drawable.ic_tool, "Tắt hẳn PadMap", "Dừng tiến trình nền", false) { killService() })
        body.addView(tools)

        logView = TextView(this).apply {
            typeface = Typeface.MONOSPACE; textSize = 12f; setTextColor(Ui.MUTED)
            setPadding(0, Ui.dp(context, 12f), 0, 0); visibility = View.GONE
        }
        body.addView(logView)

        setContentView(ScrollView(this).apply { setBackgroundColor(Ui.BG); addView(body) })
        refresh(null)
    }

    private fun tile(icon: Int, title: String, sub: String, divider: Boolean, onClick: () -> Unit) =
        tile(this, icon, title, sub, divider, onClick)

    /** Danh sách trò chơi dạng lưới 2 cột + ô "Tạo trò mới". */
    private fun renderGames() {
        gamesBox.removeAllViews()
        val active = ConfigStore.activeId(this)
        val cells = ConfigStore.games(this).map { g -> gameCell(g.name, if (g.id == active) "Đang dùng" else "Bấm để thiết lập",
            g.id == active) { startActivity(Intent(this, GameActivity::class.java).putExtra("id", g.id)) } } +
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

    private fun gameCell(name: String, sub: String, active: Boolean, onClick: () -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        val p = Ui.dp(context, 14f); setPadding(p, p, p, p)
        background = Ui.bg(Ui.CARD, 16f, if (active) Ui.ACCENT else Ui.LINE, context)
        addView(gameBadge(context, name, 44f))
        addView(View(context), LinearLayout.LayoutParams(1, 0, 1f))
        addView(Ui.text(context, name, 16f, Ui.TEXT, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        addView(Ui.text(context, sub, 12f, if (active) Ui.ACCENT else Ui.MUTED))
        isClickable = true
        foreground = context.getDrawable(android.R.drawable.list_selector_background)
        setOnClickListener { onClick() }
    }

    private fun newCell() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
        background = GradientDrawable().apply {
            cornerRadius = Ui.dp(context, 16f).toFloat(); setColor(Color.TRANSPARENT)
            setStroke(Ui.dp(context, 2f), Ui.LINE, Ui.dp(context, 8f).toFloat(), Ui.dp(context, 6f).toFloat())
        }
        addView(Ui.text(context, "+", 34f, Ui.ACCENT, true).apply { gravity = Gravity.CENTER })
        addView(Ui.text(context, "Tạo trò mới", 14f, Ui.TEXT, true).apply { gravity = Gravity.CENTER })
        isClickable = true
        setOnClickListener { createGame() }
    }

    private fun createGame() {
        val f = android.widget.EditText(this).apply { hint = "Tên trò chơi (vd: FC Mobile, PUBG…)" }
        android.app.AlertDialog.Builder(this).setTitle("Tạo trò mới").setView(f)
            .setMessage("Trò mới bắt đầu trống. Bạn tự thêm nút chạm / vuốt / giữ và đặt vị trí cho nó.")
            .setPositiveButton("Tạo") { _, _ ->
                val g = ConfigStore.addGame(this, f.text.toString())
                startActivity(Intent(this, GameActivity::class.java).putExtra("id", g.id))
            }.setNegativeButton("Hủy", null).show()
    }

    companion object {
        fun tile(ctx: android.content.Context, icon: Int, title: String, sub: String, divider: Boolean, onClick: () -> Unit) =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            val p = Ui.dp(ctx, 14f); setPadding(p, Ui.dp(ctx, 12f), p, Ui.dp(ctx, 12f))
            if (divider) background = android.graphics.drawable.LayerDrawable(arrayOf(
                android.graphics.drawable.ColorDrawable(Ui.LINE),
                android.graphics.drawable.ColorDrawable(Ui.CARD))).apply { setLayerInset(1, 0, 0, 0, 1) }
            val ic = ImageView(ctx).apply {
                setImageResource(icon)
                val ip = Ui.dp(ctx, 9f); setPadding(ip, ip, ip, ip)
                background = Ui.bg(Ui.ACCENT_SOFT, 12f, null, ctx)
            }
            addView(ic, LinearLayout.LayoutParams(Ui.dp(ctx, 42f), Ui.dp(ctx, 42f)))
            val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dp(ctx, 14f), 0, 0, 0) }
            col.addView(Ui.text(ctx, title, 16f, Ui.TEXT, true))
            col.addView(Ui.text(ctx, sub, 13f, Ui.MUTED))
            addView(col, Ui.lp(w = 0, weight = 1f))
            addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_chev) },
                LinearLayout.LayoutParams(Ui.dp(ctx, 22f), Ui.dp(ctx, 22f)))
            isClickable = true
            foreground = ctx.getDrawable(android.R.drawable.list_selector_background)
            setOnClickListener { onClick() }
        }


        /** Ô tròn có chữ cái đầu của trò chơi, màu theo tên. */
        fun gameBadge(ctx: android.content.Context, name: String, sizeDp: Float): TextView {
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
        val (color, title, def, btn) = when {
            busy -> Quad(Ui.ACCENT, "Đang kích hoạt…", "Chờ vài giây.", "Đang kích hoạt…")
            s == null -> Quad(Color.rgb(120, 128, 140), "Chưa kích hoạt",
                "Bấm Kích hoạt. Lần đầu cần bật Gỡ lỗi không dây và ghép nối (làm một lần).", "Kích hoạt")
            Bridge.running -> Quad(Color.rgb(76, 214, 120), "Đang chạy · ${ConfigStore.activeGame(this).name}",
                "Mở game và chơi bằng tay cầm.", "■  Dừng")
            else -> Quad(Color.rgb(255, 196, 70), "Sẵn sàng", "Bộ phím: ${ConfigStore.activeGame(this).name}. Kết nối tay cầm rồi bấm Bắt đầu.", "▶  Bắt đầu")
        }
        dot.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) }
        stateTitle.text = title
        stateText.text = msg ?: def
        diagBtn.visibility = if (s == null && Starter.lastDiag != null) View.VISIBLE else View.GONE
        mainBtn.text = btn
        mainBtn.isEnabled = !busy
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
        renderGames()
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

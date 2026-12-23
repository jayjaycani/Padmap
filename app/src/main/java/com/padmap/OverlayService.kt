package com.padmap

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager

/** Dịch vụ nền giữ app sống và vẽ con trỏ ảo đè lên game. */
class OverlayService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel("padmap", "PadMap", NotificationManager.IMPORTANCE_LOW))
        }
        val close = android.app.PendingIntent.getService(this, 3,
            Intent(this, OverlayService::class.java).setAction(ACTION_CLOSE_EDITOR), android.app.PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, "padmap")
            .setContentTitle("PadMap đang chạy")
            .setSmallIcon(R.drawable.ic_stat)
            .addAction(Notification.Action.Builder(null, "Đóng màn chỉnh", close).build())
            .build()
        Ui.light = Ui.isLight(this); PadLabel.refresh(this) // dịch vụ có thể chạy trước khi mở app (lúc khởi động máy)
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)
        instance = this
        if (Settings.canDrawOverlays(this)) addCursorView()
        if (Cloud.on) heartbeat()
        // Tắt màn hình khi đang chỉnh: tự đóng màn chỉnh để mở máy lên không bị kẹt
        val f = android.content.IntentFilter(Intent.ACTION_SCREEN_OFF)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenOff, f, Context.RECEIVER_NOT_EXPORTED) else registerReceiver(screenOff, f)
    }

    /** Đang chơi thì vài phút báo máy chủ một lần: giữ chỗ, nhận tin trả lời, biết khi tài khoản chuyển sang máy khác. */
    private fun heartbeat() = kotlin.concurrent.thread(name = "padmap-beat", isDaemon = true) {
        while (instance === this) {
            try {
                Thread.sleep(30_000)
                if (instance !== this || Cloud.age(this) < 300) continue
                val on = Bridge.running || try { Bridge.svc?.auto("status")?.startsWith("Đang tự") == true } catch (_: Throwable) { false }
                if (!on) continue
                // Vừa mở bán trong lúc khách đang chơi miễn phí: bắt đầu tính dùng thử luôn, không ngắt ngang trận
                if (Cloud.ping(this, playing = true).plan == "new") Cloud.start(this)
                Gate.after(this)
            } catch (_: InterruptedException) { return@thread } catch (_: Throwable) { try { Thread.sleep(30_000) } catch (_: InterruptedException) { return@thread } }
        }
    }.let {}

    private val screenOff = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { layoutEditor.autoClose() }
    }

    private val layoutEditor by lazy { LayoutEditor(android.view.ContextThemeWrapper(this, R.style.PadMap)).also { it.onCapture = { armCapture() } } }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CLOSE_EDITOR) { layoutEditor.autoClose(); return START_STICKY }
        if (intent?.action == ACTION_AUTO_BUBBLE) {
            if (Settings.canDrawOverlays(this)) autoBubble.show()
            return START_STICKY
        }
        if (intent?.action == ACTION_CAPTURE) { armCapture(); return START_STICKY }
        if (intent?.action == ACTION_QUICK) { if (Settings.canDrawOverlays(this)) layoutEditor.armQuick(); return START_STICKY }
        if (intent?.action == ACTION_AUTO_MAP) { startMapWatch(); return START_STICKY }
        if (intent?.action == ACTION_PICK_POINT) {
            val act = intent.getStringExtra("act") ?: "tap"
            val name = intent.getStringExtra("name") ?: "Bước tự bấm"
            layoutEditor.armPicker { fx, fy, fw, fh ->
                Thread {
                    Thread.sleep(400) // chờ lớp khoanh vùng biến mất rồi mới chụp màn
                    val g = try { Bridge.svc?.auto("grab $fx $fy $fw $fh") } catch (_: Throwable) { null }
                    val msg = if (g == null || !g.startsWith("{")) "Không đọc được màn hình. Kiểm tra PadMap đã kích hoạt chưa." else {
                        val rule = org.json.JSONObject(g).put("x", fx.toDouble()).put("y", fy.toDouble())
                            .put("w", fw.toDouble()).put("h", fh.toDouble())
                            .put("id", "u${System.currentTimeMillis()}").put("name", name).put("act", if (act.startsWith("swipe")) "swipe" else act)
                            .put("on", true).put("thr", 22).put("counts", false)
                        when (act) { // vuốt từ giữa màn hình
                            "swipeL" -> rule.put("sw", org.json.JSONArray(listOf(0.7, 0.5, 0.25, 0.5)))
                            "swipeR" -> rule.put("sw", org.json.JSONArray(listOf(0.3, 0.5, 0.75, 0.5)))
                            "swipeU" -> rule.put("sw", org.json.JSONArray(listOf(0.5, 0.7, 0.5, 0.3)))
                            "swipeD" -> rule.put("sw", org.json.JSONArray(listOf(0.5, 0.3, 0.5, 0.7)))
                            "repeat" -> { rule.put("tx", 0.5); rule.put("ty", 0.6) }
                        }
                        val cfg = ConfigStore.load(this)
                        val arr = cfg.optJSONArray("autoRules") ?: org.json.JSONArray().also { cfg.put("autoRules", it) }
                        arr.put(rule)
                        ConfigStore.save(this, cfg)
                        "Đã thêm bước \"$name\""
                    }
                    android.os.Handler(mainLooper).post { android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_LONG).show() }
                }.start()
            }
            return START_STICKY
        }
        if (cursorView == null && Settings.canDrawOverlays(this)) addCursorView()
        // Bút chỉnh nổi luôn trên game (trừ khi người dùng đã kéo vào X để ẩn); "Chỉnh vị trí" thì hiện lại
        if (Settings.canDrawOverlays(this)) layoutEditor.showFloater(force = intent?.action == ACTION_EDIT)
        return START_STICKY
    }

    @Volatile private var mapWatch = false
    /** Trò vừa mở mà không được bật map (hết dùng thử…): nhắc một lần, thoát ra vào lại mới nhắc nữa. */
    private var refused: String? = null

    /** Tự bật map khi mở game đã bật tùy chọn, thoát game thì tự tắt. */
    private fun startMapWatch() {
        if (mapWatch) return
        mapWatch = true
        Thread {
            val ui = android.os.Handler(mainLooper)
            while (mapWatch) {
                try {
                    val t = AutoMap.targets(this)
                    val s = Bridge.svc
                    if (t.isEmpty()) {
                        if (AutoMap.activeId != null && s != null) { AutoMap.activeId = null; Bridge.running = false; s.stop() }
                        mapWatch = false; break
                    }
                    val fg = try { s?.auto("fg") } catch (_: Throwable) { null }.orEmpty()
                    val ignore = fg.isEmpty() || fg == "off" || fg == "shade" || fg.startsWith("Lỗi") || Bridge.ours(fg) ||
                        fg == "com.android.systemui" || fg.contains(' ')
                    if (s != null && !ignore) {
                        val id = t[fg]
                        if (id == null) refused = null
                        val no = if (id != null && AutoMap.activeId != id && refused != id) Gate.quiet(this) else null
                        if (no != null) { refused = id; ui.post { android.widget.Toast.makeText(this, no, android.widget.Toast.LENGTH_LONG).show() } }
                        else if (id != null && AutoMap.activeId != id && refused != id) {
                            ConfigStore.setActive(this, id)
                            Bridge.running = true
                            try { s.setCallback(callback) } catch (_: Throwable) {}
                            s.start(ConfigStore.prepared(this))
                            AutoMap.activeId = id
                            val name = ConfigStore.games(this).firstOrNull { it.id == id }?.name ?: ""
                            ui.post {
                                if (Settings.canDrawOverlays(this)) { if (cursorView == null) addCursorView(); layoutEditor.showFloater(false) }
                                android.widget.Toast.makeText(this, "PadMap: đã bật map phím cho $name", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        } else if (id == null && AutoMap.activeId != null) {
                            AutoMap.activeId = null; Bridge.running = false
                            try { s.stop() } catch (_: Throwable) {}
                        }
                    }
                } catch (_: Throwable) {}
                Thread.sleep(1500)
            }
        }.start()
    }

    /** Chụp bố cục: bấm nút nổi → chụp màn → nhận nút → xem lại → lưu. */
    private fun armCapture() {
        layoutEditor.armCapture {
            Thread {
                Thread.sleep(450) // chờ nút nổi biến mất rồi mới chụp
                val b64 = try { Bridge.svc?.auto("shot") } catch (_: Throwable) { null }
                val bmp = b64?.takeIf { it.length > 100 }?.let { val by = android.util.Base64.decode(it, android.util.Base64.DEFAULT); android.graphics.BitmapFactory.decodeByteArray(by, 0, by.size) }
                val main = android.os.Handler(mainLooper)
                if (bmp == null) { main.post { android.widget.Toast.makeText(this, "Không chụp được màn hình. Kiểm tra PadMap đã kích hoạt chưa.", android.widget.Toast.LENGTH_LONG).show() }; return@Thread }
                val (found, err) = LayoutCapture.analyze(bmp)
                val w = bmp.width; val h = bmp.height; bmp.recycle()
                main.post {
                    layoutEditor.showCapture(w, h, found, err) { choice ->
                        when (choice) {
                            1, 2 -> {
                                val msg = LayoutCapture.apply(this, found, w, h, newGame = choice == 2)
                                Thread { Bridge.reload(this) }.start()
                                android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_LONG).show()
                            }
                            3 -> armCapture()
                        }
                    }
                }
            }.start()
        }
    }

    override fun onDestroy() {
        mapWatch = false
        autoBubble.hide()
        runCatching { unregisterReceiver(screenOff) }
        layoutEditor.hideAll(); hud.hideAll()
        instance = null
        cursorView?.let { runCatching { wm.removeView(it) } }
        cursorView = null
        super.onDestroy()
    }

    private val wm by lazy { getSystemService(Context.WINDOW_SERVICE) as WindowManager }
    private val autoBubble by lazy { AutoBubble(this) }
    /** Nhãn nút và tên layout trên game. */
    val hud by lazy { Hud(android.view.ContextThemeWrapper(this, R.style.PadMap)) }
    private var cursorView: View? = null
    private val size = 56
    private val lp by lazy {
        WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            // Android 12+ chặn chạm xuyên qua lớp phủ đặc (độ đục > 0.8) -> để 0.7 cho chạm đi qua
            alpha = 0.7f
            if (Build.VERSION.SDK_INT >= 30) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        }
    }

    private fun addCursorView() {
        // Con trỏ hình mũi tên, đầu mũi tên ở góc trên-trái cửa sổ. Cửa sổ đặt lệch 2px so với
        // điểm chạm nên không bao giờ nằm đè lên chỗ ngón ảo chạm (Android chặn chạm xuyên lớp phủ).
        val v = object : View(this) {
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 220, 0) }
            val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = 3f; strokeJoin = Paint.Join.ROUND
            }
            val arrow = Path().apply {
                moveTo(2f, 2f); lineTo(2f, 44f); lineTo(13f, 33f); lineTo(21f, 52f)
                lineTo(29f, 48f); lineTo(21f, 30f); lineTo(36f, 30f); close()
            }
            override fun onDraw(c: Canvas) {
                c.drawPath(arrow, fill); c.drawPath(arrow, ring)
            }
        }
        v.visibility = View.GONE
        lp.x = -10000; lp.y = -10000
        runCatching { wm.addView(v, lp) }.onSuccess { cursorView = v }
    }

    fun show(visible: Boolean, x: Float, y: Float) {
        val v = cursorView ?: return
        v.visibility = if (visible) View.VISIBLE else View.GONE
        if (visible) { lp.x = x.toInt() + 2; lp.y = y.toInt() + 2 }
        else { lp.x = -10000; lp.y = -10000 }
        runCatching { wm.updateViewLayout(v, lp) }
    }

    companion object {
        const val ACTION_CAPTURE = "com.padmap.CAPTURE"
        const val ACTION_QUICK = "com.padmap.QUICK_PLACE"
        const val ACTION_AUTO_MAP = "com.padmap.AUTO_MAP"
        const val ACTION_AUTO_BUBBLE = "com.padmap.AUTO_BUBBLE"
        const val ACTION_PICK_POINT = "com.padmap.PICK_POINT"
        const val ACTION_CLOSE_EDITOR = "com.padmap.CLOSE_EDITOR"
        const val ACTION_EDIT = "com.padmap.EDIT_LAYOUT"
        @Volatile var instance: OverlayService? = null
        private val main = Handler(Looper.getMainLooper())

        /** Binder mà service (quyền shell) gọi về để cập nhật con trỏ. */
        val callback = object : ICursorCallback.Stub() {
            override fun onCursor(visible: Boolean, x: Float, y: Float) {
                main.post { instance?.show(visible, x, y) }
            }
            override fun onLayout(id: String, name: String) { main.post { instance?.let { if (Settings.canDrawOverlays(it)) it.hud.onLayout(id, name) } } }
        }
    }
}

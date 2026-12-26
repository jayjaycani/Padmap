package com.padmap

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.Toast
import org.json.JSONObject
import kotlin.math.abs

/**
 * Nút tròn khi đang tự đá: xanh = đang chạy, cam = tạm dừng, kèm số trận.
 * Bấm để hiện menu Tạm dừng / Tiếp tục, Dừng hẳn, Đóng.
 * Rời game hoặc tắt màn thì ẩn ngay; chỉ hiện lại khi phần chạy nền xác nhận đang ở trong game.
 */
class AutoBubble(private val ctx: Context) {
    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val main = Handler(Looper.getMainLooper())
    private val prefs = ctx.getSharedPreferences("padmap", Context.MODE_PRIVATE)
    private var bubble: Round? = null
    private var lp: WindowManager.LayoutParams? = null
    private var menu: View? = null
    @Volatile private var polling = false
    private var st = "off"
    private var lastWarn = ""
    private var lastStuck = 0
    private var lastNet = 0
    private var lastJ: JSONObject? = null
    private var screenRx: BroadcastReceiver? = null

    private fun dp(v: Float) = Ui.dp(ctx, v)

    private fun params(w: Int, h: Int, outside: Boolean = false) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            (if (outside) WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH else 0),
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }

    /** Nút tròn vẽ tay: dòng trên "AI" (hoặc 2 vạch khi tạm dừng), dòng dưới số trận. Xanh cỏ = đang chạy, cam = tạm dừng. */
    private class Round(c: Context) : View(c) {
        var paused = false
        var count = ""
        private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.WHITE }
        private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER }
        private val f1 = Ui.font(c, 800); private val f2 = Ui.font(c, 700)
        init {
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(v: View, o: android.graphics.Outline) { val m = v.width / 24; o.setOval(m, m, v.width - m, v.height - m) }
            }
        }
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val r = w / 2
            ring.strokeWidth = w * 0.042f
            val (a, b) = if (paused) Color.rgb(255, 154, 58) to Color.rgb(226, 88, 12) else Color.rgb(38, 158, 100) to Color.rgb(12, 92, 56)
            bg.shader = android.graphics.LinearGradient(0f, 0f, 0f, w, a, b, android.graphics.Shader.TileMode.CLAMP)
            c.drawCircle(r, r, r - ring.strokeWidth, bg)
            c.drawCircle(r, r, r - ring.strokeWidth, ring)
            if (paused) {
                val bh = w * 0.2f; val bw = w * 0.07f; val gap = w * 0.055f; val top = w * 0.21f
                txt.alpha = 255
                c.drawRoundRect(r - gap - bw, top, r - gap, top + bh, bw / 2, bw / 2, txt)
                c.drawRoundRect(r + gap, top, r + gap + bw, top + bh, bw / 2, bw / 2, txt)
            } else { txt.typeface = f1; txt.textSize = w * 0.25f; c.drawText("AI", r, w * 0.43f, txt) }
            txt.typeface = f2; txt.textSize = w * if (count.length > 3) 0.2f else 0.24f
            c.drawText(count, r, w * 0.72f, txt)
        }
    }

    fun show() {
        if (bubble == null) {
            val size = dp(58f)
            val v = Round(ctx).apply { elevation = dp(6f).toFloat(); count = "0" }
            val p = params(size, size).apply {
                x = prefs.getInt("aiBubbleX", dp(8f)); y = prefs.getInt("aiBubbleY", dp(120f))
            }
            var dx = 0f; var dy = 0f; var sx = 0; var sy = 0; var moved = false
            v.setOnTouchListener { _, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { dx = e.rawX; dy = e.rawY; sx = p.x; sy = p.y; moved = false }
                    MotionEvent.ACTION_MOVE -> {
                        if (abs(e.rawX - dx) + abs(e.rawY - dy) > dp(8f)) { moved = true; closeMenu() }
                        if (moved) { p.x = sx + (e.rawX - dx).toInt(); p.y = sy + (e.rawY - dy).toInt(); runCatching { wm.updateViewLayout(v, p) } }
                    }
                    MotionEvent.ACTION_UP -> if (moved) prefs.edit().putInt("aiBubbleX", p.x).putInt("aiBubbleY", p.y).apply() else toggleMenu()
                }
                true
            }
            v.visibility = View.GONE // chỉ hiện khi đã xác nhận đang ở trong game
            runCatching { wm.addView(v, p) }.onSuccess { bubble = v; lp = p }
        }
        if (screenRx == null) {
            screenRx = object : BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) {
                    if (i.action == Intent.ACTION_SCREEN_OFF) { closeMenu(); bubble?.visibility = View.GONE }
                }
            }
            runCatching { ctx.registerReceiver(screenRx, IntentFilter(Intent.ACTION_SCREEN_OFF)) }
        }
        if (!polling) { polling = true; Thread { poll() }.start(); Thread { ocrLoop() }.start() }
    }

    /** Đọc chữ trên màn khi đang chạy (song song với nhận hình ở phần chạy nền). */
    private fun ocrLoop() {
        while (polling) {
            if (st == "run") {
                val id = try { OcrWatch.cycle() } catch (_: Throwable) { null }
                Thread.sleep(if (id != null) 2600 else 1300)
            } else Thread.sleep(800)
        }
    }

    private fun poll() {
        var offCount = 0
        while (polling) {
            val j = try { Bridge.svc?.auto("state")?.let { JSONObject(it) } } catch (_: Throwable) { null }
            val s = j?.optString("st") ?: "off"
            if (s == "off") offCount++ else offCount = 0
            if (j != null) lastJ = j
            main.post { update(s, j) }
            if (offCount >= 3) {
                polling = false
                val end = j?.optString("end").orEmpty()
                val sum = summary(j ?: lastJ)
                main.post {
                    if (end.isNotEmpty()) { Toast.makeText(ctx, "PadMap: $end", Toast.LENGTH_LONG).show(); alert(end, sum) }
                    hide()
                }
                break
            }
            Thread.sleep(700)
        }
    }

    private fun update(s: String, j: JSONObject?) {
        st = s
        val v = bubble ?: return
        val visible = s == "run" || s == "pause"
        v.visibility = if (visible) View.VISIBLE else View.GONE
        if (!visible) closeMenu()
        val n = j?.optInt("done") ?: 0; val t = j?.optInt("target") ?: 0
        v.paused = s == "pause"; v.count = if (t > 0) "$n/$t" else "$n"
        // Đang tự đá: giữ màn hình luôn sáng (tắt màn là game dừng, PadMap tự tạm dừng)
        lp?.let { p ->
            val want = s == "run"
            val has = p.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0
            if (want != has) {
                p.flags = if (want) p.flags or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON else p.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON.inv()
                runCatching { wm.updateViewLayout(v, p) }
            }
        }
        val stk = j?.optInt("stuck") ?: 0
        if (stk == 3 && lastStuck != 3) alert("Đá AI có vẻ bị kẹt", "Đứng ở một màn lạ quá lâu. Vào xem giúp, PadMap vẫn đang chờ.")
        lastStuck = stk
        val nets = j?.optInt("net") ?: 0
        if (nets > lastNet) Toast.makeText(ctx, "PadMap: game xoay mãi, đang tắt bật lại mạng", Toast.LENGTH_LONG).show()
        lastNet = nets
        val w = j?.optString("warn").orEmpty()
        if (w.isNotEmpty() && w != lastWarn) Toast.makeText(ctx, "PadMap: $w", Toast.LENGTH_LONG).show()
        lastWarn = w
        v.invalidate()
    }

    /** "Đã đá 5 trận · 1 giờ 12 phút" — lưu lại để xem ở trang trò chơi. */
    private fun summary(j: JSONObject?): String {
        if (j == null) return ""
        val n = j.optInt("done"); val secs = j.optLong("secs")
        val t = if (secs >= 3600) "${secs / 3600} giờ ${secs % 3600 / 60} phút" else "${maxOf(1, secs / 60)} phút"
        val end = j.optString("end").ifEmpty { "Đã dừng" }
        val rl = j.optInt("relaunch")
        val txt = "$end · $n trận · $t" + (if (rl > 0) " · mở lại game $rl lần" else "") +
            (j.optInt("net").let { if (it > 0) " · nối lại mạng $it lần" else "" }) + (j.optInt("skipped").let { if (it > 0) " · bỏ qua $it sự kiện" else "" })
        val at = java.text.SimpleDateFormat("HH:mm dd/MM", java.util.Locale.US).format(java.util.Date())
        prefs.edit().putString("aiLast", "$txt (lúc $at)").apply()
        return txt
    }

    /** Báo rung + chuông (tắt được ở Đá AI nâng cao). */
    private fun alert(title: String, text: String) {
        if (!prefs.getBoolean("aiAlert", true)) return
        try {
            val nm = ctx.getSystemService(android.app.NotificationManager::class.java)
            nm.createNotificationChannel(android.app.NotificationChannel("aialert", "Đá AI: xong / bị kẹt", android.app.NotificationManager.IMPORTANCE_HIGH).apply {
                enableVibration(true); vibrationPattern = longArrayOf(0, 400, 200, 400, 200, 600)
            })
            val n = android.app.Notification.Builder(ctx, "aialert").setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(title).setContentText(text).setStyle(android.app.Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(android.app.PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), android.app.PendingIntent.FLAG_IMMUTABLE))
                .build()
            nm.notify(21, n)
        } catch (_: Throwable) {}
        try {
            val vib = if (Build.VERSION.SDK_INT >= 31) (ctx.getSystemService(android.os.VibratorManager::class.java)).defaultVibrator
            else @Suppress("DEPRECATION") ctx.getSystemService(android.os.Vibrator::class.java)
            vib?.vibrate(android.os.VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 400, 200, 600), -1))
        } catch (_: Throwable) {}
    }

    private fun send(cmd: String) = Thread { try { Bridge.svc?.auto(cmd) } catch (_: Throwable) {} }.start()

    private fun closeMenu() { menu?.let { runCatching { wm.removeView(it) } }; menu = null }

    private fun toggleMenu() {
        if (menu != null) { closeMenu(); return }
        val b = lp ?: return
        val w = dp(196f)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; clipToOutline = true
            setPadding(0, dp(6f), 0, dp(6f))
            background = Ui.bg(Ui.CARD, 24f, null, ctx); elevation = dp(8f).toFloat()
        }
        fun item(icon: Int, t: String, tint: Int, color: Int, act: () -> Unit) = box.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(48f)
            setPadding(dp(18f), 0, dp(18f), 0)
            addView(android.widget.ImageView(ctx).apply { setImageResource(icon); imageTintList = android.content.res.ColorStateList.valueOf(tint) },
                LinearLayout.LayoutParams(dp(20f), dp(20f)).apply { marginEnd = dp(14f) })
            addView(Ui.text(ctx, t, 15f, color, true)); foreground = Ui.ripple(ctx)
            setOnClickListener { closeMenu(); act() }
        }, LinearLayout.LayoutParams(-1, -2))
        if (st == "pause") item(R.drawable.ic_play, "Tiếp tục", Ui.ACCENT_TEXT, Ui.TEXT) { send("resume") }
        else item(R.drawable.ic_pause, "Tạm dừng", Ui.ACCENT_TEXT, Ui.TEXT) { send("pause") }
        item(R.drawable.ic_stop, "Dừng hẳn", Ui.DANGER, Ui.DANGER) { send("stop") }
        item(R.drawable.ic_x, "Đóng menu", Ui.MUTED, Ui.MUTED) {}
        box.setOnTouchListener { _, e -> if (e.actionMasked == MotionEvent.ACTION_OUTSIDE) closeMenu(); false }
        // Nút nổi sát mép phải thì menu mở sang trái; nằm thấp thì nhích lên cho vừa màn
        val pt = android.graphics.Point()
        @Suppress("DEPRECATION") (ctx.getSystemService(Context.DISPLAY_SERVICE) as android.hardware.display.DisplayManager).getDisplay(android.view.Display.DEFAULT_DISPLAY).getRealSize(pt)
        box.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        val p = params(w, WindowManager.LayoutParams.WRAP_CONTENT, outside = true).apply {
            x = if (b.x + dp(29f) > pt.x / 2) b.x - w - dp(8f) else b.x + dp(66f)
            y = b.y.coerceIn(dp(8f), (pt.y - box.measuredHeight - dp(8f)).coerceAtLeast(dp(8f)))
        }
        runCatching { wm.addView(box, p) }.onSuccess { menu = box }
    }

    fun hide() {
        polling = false
        closeMenu()
        screenRx?.let { runCatching { ctx.unregisterReceiver(it) } }; screenRx = null
        bubble?.let { runCatching { wm.removeView(it) } }; bubble = null
    }
}

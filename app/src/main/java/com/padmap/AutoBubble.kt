package com.padmap

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject
import kotlin.math.abs

/**
 * Nút nổi khi đang tự đá: hiện "AI 2/5"; bấm để Tạm dừng / Tiếp tục / Dừng hẳn.
 * Rời game thì phần chạy nền tự tạm dừng và nút này ẩn; vào lại game thì hiện lại.
 */
class AutoBubble(private val ctx: Context) {
    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val main = Handler(Looper.getMainLooper())
    private val prefs = ctx.getSharedPreferences("padmap", Context.MODE_PRIVATE)
    private var bubble: TextView? = null
    private var lp: WindowManager.LayoutParams? = null
    private var menu: View? = null
    @Volatile private var polling = false
    private var st = "off"

    private fun params(w: Int, h: Int) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }

    private fun circle(color: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL; setColor(color); setStroke(Ui.dp(ctx, 2f), Color.WHITE)
    }

    fun show() {
        if (bubble == null) {
            val size = Ui.dp(ctx, 56f)
            val v = TextView(ctx).apply {
                gravity = Gravity.CENTER; textSize = 12f; setTextColor(Color.WHITE)
                typeface = android.graphics.Typeface.DEFAULT_BOLD; text = "AI"
                background = circle(Color.rgb(30, 160, 90)); elevation = Ui.dp(ctx, 6f).toFloat()
            }
            val p = params(size, size).apply {
                x = prefs.getInt("aiBubbleX", Ui.dp(ctx, 8f)); y = prefs.getInt("aiBubbleY", Ui.dp(ctx, 120f))
            }
            var dx = 0f; var dy = 0f; var sx = 0; var sy = 0; var moved = false
            v.setOnTouchListener { _, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { dx = e.rawX; dy = e.rawY; sx = p.x; sy = p.y; moved = false }
                    MotionEvent.ACTION_MOVE -> {
                        if (abs(e.rawX - dx) + abs(e.rawY - dy) > Ui.dp(ctx, 8f)) moved = true
                        if (moved) { p.x = sx + (e.rawX - dx).toInt(); p.y = sy + (e.rawY - dy).toInt(); runCatching { wm.updateViewLayout(v, p) } }
                    }
                    MotionEvent.ACTION_UP -> if (moved) prefs.edit().putInt("aiBubbleX", p.x).putInt("aiBubbleY", p.y).apply() else toggleMenu()
                }
                true
            }
            runCatching { wm.addView(v, p) }.onSuccess { bubble = v; lp = p }
        }
        if (!polling) { polling = true; Thread { poll() }.start() }
    }

    private fun poll() {
        var offCount = 0
        while (polling) {
            val j = try { Bridge.svc?.auto("state")?.let { JSONObject(it) } } catch (_: Throwable) { null }
            val s = j?.optString("st") ?: "off"
            if (s == "off") offCount++ else offCount = 0
            main.post { update(s, j) }
            if (offCount >= 3) { polling = false; main.post { hide() }; break }
            Thread.sleep(1000)
        }
    }

    private fun update(s: String, j: JSONObject?) {
        st = s
        val v = bubble ?: return
        v.visibility = if (s == "away") View.GONE else View.VISIBLE
        if (s == "away") { closeMenu() }
        val n = j?.optInt("done") ?: 0; val t = j?.optInt("target") ?: 0
        v.text = if (s == "pause") "⏸\n$n/$t" else "AI\n$n/$t"
        v.background = circle(if (s == "pause") Color.rgb(220, 150, 30) else Color.rgb(30, 160, 90))
    }

    private fun send(cmd: String) = Thread { try { Bridge.svc?.auto(cmd) } catch (_: Throwable) {} }.start()

    private fun closeMenu() { menu?.let { runCatching { wm.removeView(it) } }; menu = null }

    private fun toggleMenu() {
        if (menu != null) { closeMenu(); return }
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val pad = Ui.dp(ctx, 6f); setPadding(pad, pad, pad, pad)
            background = Ui.bg(Color.argb(235, 25, 27, 34), 16f, null, ctx)
        }
        fun item(t: String, color: Int, act: () -> Unit) = box.addView(TextView(ctx).apply {
            text = t; textSize = 15f; setTextColor(color); typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(Ui.dp(ctx, 16f), Ui.dp(ctx, 12f), Ui.dp(ctx, 16f), Ui.dp(ctx, 12f))
            setOnClickListener { closeMenu(); act() }
        })
        if (st == "pause") item("▶  Tiếp tục", Color.WHITE) { send("resume") }
        else item("⏸  Tạm dừng", Color.WHITE) { send("pause") }
        item("■  Dừng hẳn", Color.rgb(255, 110, 110)) { send("stop") }
        item("Đóng", Color.rgb(170, 170, 180)) {}
        val b = lp ?: return
        val p = params(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT).apply {
            x = b.x + Ui.dp(ctx, 62f); y = b.y
        }
        runCatching { wm.addView(box, p) }.onSuccess { menu = box }
    }

    fun hide() {
        polling = false
        closeMenu()
        bubble?.let { runCatching { wm.removeView(it) } }; bubble = null
    }
}

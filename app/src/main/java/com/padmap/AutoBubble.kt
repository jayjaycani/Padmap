package com.padmap

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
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
import android.widget.Toast
import org.json.JSONObject
import kotlin.math.abs

/**
 * Viên điều khiển tự đá: chấm trạng thái + số trận, tự thu vào mép khi để yên.
 * Bấm để hiện 2 nút Tạm dừng/Tiếp tục và Dừng. Rời game thì ẩn (phần chạy nền tự tạm dừng).
 */
class AutoBubble(private val ctx: Context) {
    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val main = Handler(Looper.getMainLooper())
    private val prefs = ctx.getSharedPreferences("padmap", Context.MODE_PRIVATE)
    private var pill: LinearLayout? = null
    private var dot: View? = null
    private var label: TextView? = null
    private var lp: WindowManager.LayoutParams? = null
    private var menu: View? = null
    private var menuPause: Glyph? = null
    @Volatile private var polling = false
    private var st = "off"
    private val tuckRun = Runnable { tuck() }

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

    private fun glass(radius: Float) = GradientDrawable().apply {
        cornerRadius = dp(radius).toFloat(); setColor(Color.argb(225, 22, 24, 30))
        setStroke(dp(1f), Color.argb(50, 255, 255, 255))
    }

    /** Biểu tượng vẽ tay: tạm dừng / chạy / dừng. */
    private class Glyph(c: Context, var kind: Int) : View(c) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat(); val s = minOf(w, h) * 0.36f
            val cx = w / 2; val cy = h / 2
            when (kind) {
                0 -> { // tạm dừng
                    val bw = s * 0.42f
                    c.drawRoundRect(cx - s * 0.75f, cy - s, cx - s * 0.75f + bw, cy + s, 3f, 3f, p)
                    c.drawRoundRect(cx + s * 0.75f - bw, cy - s, cx + s * 0.75f, cy + s, 3f, 3f, p)
                }
                1 -> c.drawPath(Path().apply { moveTo(cx - s * 0.7f, cy - s); lineTo(cx + s, cy); lineTo(cx - s * 0.7f, cy + s); close() }, p)
                else -> c.drawRoundRect(cx - s * 0.8f, cy - s * 0.8f, cx + s * 0.8f, cy + s * 0.8f, 5f, 5f, p)
            }
        }
    }

    fun show() {
        if (pill == null) {
            val v = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12f), 0, dp(14f), 0); background = glass(18f); elevation = dp(4f).toFloat()
            }
            val d = View(ctx).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.rgb(52, 199, 89)) } }
            v.addView(d, LinearLayout.LayoutParams(dp(8f), dp(8f)))
            val t = TextView(ctx).apply {
                textSize = 13f; setTextColor(Color.WHITE); typeface = android.graphics.Typeface.DEFAULT_BOLD
                setPadding(dp(8f), 0, 0, 0); text = "Tự đá"
            }
            v.addView(t)
            val p = params(WindowManager.LayoutParams.WRAP_CONTENT, dp(36f)).apply {
                x = prefs.getInt("aiBubbleX", 0); y = prefs.getInt("aiBubbleY", dp(110f))
            }
            var dx = 0f; var dy = 0f; var sx = 0; var sy = 0; var moved = false
            v.setOnTouchListener { _, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { untuck(); dx = e.rawX; dy = e.rawY; sx = p.x; sy = p.y; moved = false }
                    MotionEvent.ACTION_MOVE -> {
                        if (abs(e.rawX - dx) + abs(e.rawY - dy) > dp(8f)) { moved = true; closeMenu() }
                        if (moved) { p.x = sx + (e.rawX - dx).toInt(); p.y = sy + (e.rawY - dy).toInt(); runCatching { wm.updateViewLayout(v, p) } }
                    }
                    MotionEvent.ACTION_UP -> {
                        if (moved) snap() else toggleMenu()
                        scheduleTuck()
                    }
                }
                true
            }
            runCatching { wm.addView(v, p) }.onSuccess { pill = v; dot = d; label = t; lp = p; v.post { snap() }; scheduleTuck() }
        }
        if (!polling) { polling = true; Thread { poll() }.start() }
    }

    private fun screenW(): Int = ctx.resources.displayMetrics.widthPixels.let { w ->
        if (Build.VERSION.SDK_INT >= 30) wm.currentWindowMetrics.bounds.width() else w
    }

    /** Dính vào mép gần nhất. */
    private fun snap() {
        val v = pill ?: return; val p = lp ?: return
        val target = if (p.x + v.width / 2 < screenW() / 2) 0 else screenW() - v.width
        ValueAnimator.ofInt(p.x, target).apply {
            duration = 220
            addUpdateListener { p.x = it.animatedValue as Int; runCatching { wm.updateViewLayout(v, p) } }
            start()
        }
        prefs.edit().putInt("aiBubbleX", target).putInt("aiBubbleY", p.y).apply()
    }

    private fun scheduleTuck() { main.removeCallbacks(tuckRun); main.postDelayed(tuckRun, 3000) }
    private fun tuck() { if (menu == null) pill?.animate()?.alpha(0.55f)?.setDuration(250)?.start() }
    private fun untuck() { main.removeCallbacks(tuckRun); pill?.animate()?.alpha(1f)?.setDuration(120)?.start() }

    private fun poll() {
        var offCount = 0
        while (polling) {
            val j = try { Bridge.svc?.auto("state")?.let { JSONObject(it) } } catch (_: Throwable) { null }
            val s = j?.optString("st") ?: "off"
            if (s == "off") offCount++ else offCount = 0
            main.post { update(s, j) }
            if (offCount >= 3) {
                polling = false
                val end = j?.optString("end").orEmpty()
                main.post { if (end.isNotEmpty()) Toast.makeText(ctx, "PadMap: $end", Toast.LENGTH_LONG).show(); hide() }
                break
            }
            Thread.sleep(1000)
        }
    }

    private fun update(s: String, j: JSONObject?) {
        st = s
        val v = pill ?: return
        v.visibility = if (s == "away") View.GONE else View.VISIBLE
        if (s == "away") closeMenu()
        val n = j?.optInt("done") ?: 0; val t = j?.optInt("target") ?: 0
        label?.text = (if (s == "pause") "Tạm dừng" else "Tự đá") + " · " + (if (t > 0) "$n/$t" else "trận $n")
        (dot?.background as? GradientDrawable)?.setColor(if (s == "pause") Color.rgb(255, 159, 10) else Color.rgb(52, 199, 89))
        menuPause?.let { it.kind = if (s == "pause") 1 else 0; it.invalidate() }
    }

    private fun send(cmd: String) = Thread { try { Bridge.svc?.auto(cmd) } catch (_: Throwable) {} }.start()

    private fun closeMenu() { menu?.let { runCatching { wm.removeView(it) } }; menu = null; menuPause = null }

    private fun toggleMenu() {
        if (menu != null) { closeMenu(); return }
        val b = lp ?: return; val v = pill ?: return
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4f), dp(4f), dp(4f), dp(4f)); background = glass(22f)
        }
        fun btn(kind: Int, tint: Int, act: () -> Unit): Glyph = Glyph(ctx, kind).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(tint) }
            setOnClickListener { act(); closeMenu(); scheduleTuck() }
        }.also { box.addView(it, LinearLayout.LayoutParams(dp(40f), dp(40f)).apply { setMargins(dp(2f), 0, dp(2f), 0) }) }
        menuPause = btn(if (st == "pause") 1 else 0, Color.argb(40, 255, 255, 255)) { send(if (st == "pause") "resume" else "pause") }
        btn(2, Color.argb(200, 255, 69, 58)) { send("stop") }
        box.setOnTouchListener { _, e -> if (e.actionMasked == MotionEvent.ACTION_OUTSIDE) { closeMenu(); scheduleTuck() }; false }
        val left = b.x < screenW() / 2
        val p = params(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, outside = true).apply {
            x = if (left) b.x + v.width + dp(8f) else b.x - dp(108f); y = b.y - dp(6f)
        }
        runCatching { wm.addView(box, p) }.onSuccess { menu = box }
    }

    fun hide() {
        polling = false
        main.removeCallbacks(tuckRun)
        closeMenu()
        pill?.let { runCatching { wm.removeView(it) } }; pill = null
    }
}

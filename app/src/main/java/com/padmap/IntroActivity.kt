package com.padmap

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Bundle
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/** Giới thiệu cho người mới: 5 trang tranh + một câu, vuốt hoặc bấm Tiếp. */
class IntroActivity : Activity() {
    private class Page(val look: Stage.Look, val mood: Mascot.Mood, val title: String, val text: String, val art: Int = 0)

    private val pages = listOf(
        Page(Stage.Look.DAY, Mascot.Mood.HAPPY, "Chơi game cảm\u00A0ứng bằng tay\u00A0cầm", "PadMap biến nút tay cầm thành thao tác chạm trên màn hình. Không cần root, không cần máy tính."),
        Page(Stage.Look.NIGHT, Mascot.Mood.SLEEP, "Đánh thức một lần", "Lần đầu cần bật Gỡ lỗi không dây và ghép mã 6 số, app chỉ từng bước. Những lần sau PadMap tự kích hoạt."),
        Page(Stage.Look.DAWN, Mascot.Mood.READY, "Có sẵn bộ nút eFootball", "eFootball và FC Mobile có sẵn bộ nút. Máy khác cỡ thì vào màn cài nút của game, chụp một ảnh là PadMap tự đặt.", 1),
        Page(Stage.Look.DAWN, Mascot.Mood.READY, "Một nút làm nhiều việc", "Giữ nút phụ rồi bấm nút chính để ra tổ hợp. Bấm D‑pad để đổi cả bộ nút ngay trong trận.", 2),
        Page(Stage.Look.DAY, Mascot.Mood.HAPPY, "Xong rồi, vào chơi thôi", "Bấm Bắt đầu ở Trang chủ, hoặc nút tròn trên thẻ game: PadMap tự bật map phím và mở game cho bạn."),
    )
    private var i = 0
    private lateinit var scene: SceneView
    private lateinit var over: FrameLayout
    private lateinit var title: TextView
    private lateinit var text: TextView
    private lateinit var dots: LinearLayout
    private lateinit var next: Button
    private lateinit var skip: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        Ui.applyTheme(this)
        super.onCreate(savedInstanceState)
        val side = Ui.sidePad(this, Ui.dp(this, 24f))
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Ui.BG) }
        val top = FrameLayout(this)
        scene = SceneView(this); over = FrameLayout(this)
        top.addView(scene, FrameLayout.LayoutParams(-1, -1)); top.addView(over, FrameLayout.LayoutParams(-1, -1))
        root.addView(top, LinearLayout.LayoutParams(-1, 0, 1.55f))
        val low = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        title = Ui.even(Ui.text(this, "", 26f, Ui.TEXT, true)).apply { gravity = Gravity.CENTER }
        text = Ui.even(Ui.text(this, "", 16f, Ui.MUTED)).apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.2f); setPadding(0, Ui.dp(context, 10f), 0, 0) }
        low.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f)); low.addView(title); low.addView(text); low.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        root.addView(low, LinearLayout.LayoutParams(-1, 0, 1f))
        dots = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        for (k in pages.indices) dots.addView(View(this))
        root.addView(dots, LinearLayout.LayoutParams(-1, Ui.dp(this, 10f)).apply { bottomMargin = Ui.dp(this@IntroActivity, 18f) })
        skip = Ui.button(this, "Bỏ qua") { done() }
        next = Ui.button(this, "Tiếp", primary = true) { step(1) }
        val foot = Ui.footer(this, skip, next)
        root.addView(foot)
        root.setOnApplyWindowInsetsListener { _, ins ->
            val b = Ui.bars(ins)
            low.setPadding(side + b[0], 0, side + b[2], 0)
            over.setPadding(0, b[1], 0, 0)
            foot.setPadding(side + b[0], 0, side + b[2], b[3] + Ui.dp(this, 16f)); ins
        }
        setContentView(root)
        Ui.drawBehindBars(this)
        show()
    }

    private fun step(d: Int) {
        if (i + d >= pages.size) { done(); return }
        if (i + d < 0) return
        i += d; show()
    }

    private fun show() {
        val p = pages[i]
        scene.mascot = p.art == 0
        scene.show(p.look, p.mood)
        Ui.barIcons(this, dark = p.look == Stage.Look.DAY || Ui.light)
        over.removeAllViews()
        when (p.art) {
            1 -> over.addView(LayoutPreview(this, Templates.build("football"), Templates.COLORS["football"], keys = true).apply { elevation = Ui.dp(context, 10f).toFloat(); outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(v: View, o: android.graphics.Outline) { o.setRoundRect(0, 0, v.width, v.height, Ui.dp(context, 13f).toFloat()) } } },
                FrameLayout.LayoutParams(Ui.dp(this, 324f), Ui.dp(this, 152f), Gravity.CENTER).apply { topMargin = Ui.dp(this@IntroActivity, 14f) })
            2 -> over.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
                addView(key("RB", 96f)); addView(Ui.text(context, "+", 34f, scene.textColor, true).apply { setPadding(Ui.dp(context, 16f), 0, Ui.dp(context, 16f), Ui.dp(context, 6f)) }); addView(key("A", 78f))
            }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER).apply { topMargin = Ui.dp(this@IntroActivity, 14f) })
        }
        for (v in listOf(title, text, over)) { v.alpha = 0f; v.translationY = Ui.dp(this, 10f).toFloat(); v.animate().alpha(1f).translationY(0f).setDuration(240).start() }
        title.text = p.title; text.text = p.text
        for (k in pages.indices) dots.getChildAt(k).apply {
            val on = k == i
            layoutParams = LinearLayout.LayoutParams(Ui.dp(context, if (on) 26f else 8f), Ui.dp(context, 8f)).apply { marginStart = Ui.dp(context, 4f); marginEnd = Ui.dp(context, 4f) }
            background = Ui.bg(if (on) Ui.ACCENT else if (Ui.light) Color.rgb(222, 212, 205) else Color.rgb(66, 60, 58), 4f, null, context)
        }
        val lastPage = i == pages.size - 1
        next.text = if (lastPage) "Bắt đầu" else "Tiếp"
        skip.visibility = if (lastPage) View.GONE else View.VISIBLE
        (next.layoutParams as? LinearLayout.LayoutParams)?.let { it.marginStart = if (lastPage) 0 else Ui.dp(this, 10f); next.layoutParams = it }
    }

    /** Phím nổi khối kiểu nút tay cầm. */
    private fun key(s: String, w: Float) = Ui.text(this, s, 30f, Color.rgb(43, 26, 14), true).apply {
        gravity = Gravity.CENTER
        val r = Ui.dp(context, 24f).toFloat(); val d = Ui.dp(context, 8f)
        background = LayerDrawable(arrayOf(
            GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.rgb(240, 101, 26), Color.rgb(168, 58, 6))).apply { cornerRadius = r },
            GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.WHITE, Color.rgb(255, 226, 206))).apply { cornerRadius = r })).apply { setLayerInset(0, 0, d, 0, 0); setLayerInset(1, 0, 0, 0, d) }
        setPadding(0, 0, 0, d)
        layoutParams = LinearLayout.LayoutParams(Ui.dp(context, w), Ui.dp(context, 86f))
    }

    private val swipe by lazy {
        GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(a: MotionEvent?, b: MotionEvent, vx: Float, vy: Float): Boolean {
                if (abs(vx) < abs(vy) * 1.3f || abs(vx) < 700) return false
                if (vx < 0) { if (i < pages.size - 1) step(1) } else step(-1)
                return true
            }
        })
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean { swipe.onTouchEvent(e); return super.dispatchTouchEvent(e) }

    private fun done() {
        getSharedPreferences("padmap", MODE_PRIVATE).edit().putBoolean("introSeen", true).putBoolean("tipDone", true).apply()
        News.mark(this)
        finish()
    }
}

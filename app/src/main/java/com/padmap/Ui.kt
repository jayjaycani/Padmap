package com.padmap

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import kotlin.math.max

/**
 * Bộ màu, chữ và các mảnh giao diện dùng chung.
 * Nguyên tắc: tách khối bằng khoảng trống và độ đậm nền, không kẻ viền quanh thẻ;
 * mỗi màn chỉ một nút cam; ít cỡ chữ (28 / 20 / 16 / 13).
 */
object Ui {
    /** true = nền sáng. Đặt bởi applyTheme() ở đầu mỗi màn. */
    @Volatile var light = false
    val BG get() = if (light) Color.rgb(248, 245, 243) else Color.rgb(18, 16, 17)
    val CARD get() = if (light) Color.WHITE else Color.rgb(30, 27, 27)
    /** Nền đậm hơn thẻ một bậc: nút phụ, ô nhập, nút tròn trong thẻ. */
    val CARD2 get() = if (light) Color.rgb(239, 234, 230) else Color.rgb(45, 41, 40)
    val LINE get() = if (light) Color.rgb(233, 227, 222) else Color.rgb(46, 42, 41)
    val TEXT get() = if (light) Color.rgb(29, 23, 20) else Color.rgb(247, 243, 240)
    val MUTED get() = if (light) Color.rgb(117, 107, 101) else Color.rgb(168, 159, 153)
    /** Cam nhấn: nền nút. Chữ cam dùng ACCENT_TEXT cho dễ đọc. */
    val ACCENT get() = Color.rgb(255, 122, 26)
    val ACCENT_TEXT get() = if (light) Color.rgb(188, 71, 3) else Color.rgb(255, 145, 72)
    val ACCENT_SOFT get() = if (light) Color.rgb(255, 230, 213) else Color.rgb(51, 33, 26)
    val ON_ACCENT get() = Color.rgb(30, 14, 2)
    val DANGER get() = if (light) Color.rgb(206, 44, 49) else Color.rgb(255, 112, 107)
    val OK get() = if (light) Color.rgb(24, 140, 80) else Color.rgb(61, 220, 132)

    /** 0 = tối, 1 = sáng, 2 = theo máy. */
    fun themeMode(c: Context) = c.getSharedPreferences("padmap", Context.MODE_PRIVATE).getInt("theme", 0)

    fun isLight(c: Context) = when (themeMode(c)) {
        1 -> true
        2 -> (c.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) != android.content.res.Configuration.UI_MODE_NIGHT_YES
        else -> false
    }

    /** Gọi đầu onCreate (trước super) của mỗi màn. */
    fun applyTheme(a: Activity) {
        light = isLight(a)
        PadLabel.refresh(a)
        a.setTheme(if (light) R.style.PadMapLight else R.style.PadMap)
        barIcons(a, dark = light, nav = light)
    }

    /** Màu biểu tượng thanh trạng thái / thanh điều hướng: dark = biểu tượng tối (trên nền sáng). */
    @Suppress("DEPRECATION")
    fun barIcons(a: Activity, dark: Boolean, nav: Boolean = light) {
        val v = a.window.decorView
        var f = v.systemUiVisibility and (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR).inv()
        if (dark) f = f or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        if (nav) f = f or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        v.systemUiVisibility = f
    }

    /** Cho nội dung tràn lên dưới thanh trạng thái (màn có tranh nền ở đầu). Gọi sau setContentView. */
    @Suppress("DEPRECATION")
    fun drawBehindBars(a: Activity) {
        a.window.statusBarColor = Color.TRANSPARENT
        val v = a.window.decorView
        v.systemUiVisibility = v.systemUiVisibility or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        a.window.navigationBarColor = if (Build.VERSION.SDK_INT >= 29) Color.TRANSPARENT else BG
    }

    /** Lề hệ thống (trái, trên, phải, dưới), gồm cả tai thỏ. */
    @Suppress("DEPRECATION")
    fun bars(i: WindowInsets): IntArray = if (Build.VERSION.SDK_INT >= 30)
        i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()).let { intArrayOf(it.left, it.top, it.right, it.bottom) }
    else intArrayOf(i.systemWindowInsetLeft, i.systemWindowInsetTop, i.systemWindowInsetRight, i.systemWindowInsetBottom)

    fun dp(c: Context, v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.resources.displayMetrics).toInt()

    /** Điện thoại đang nằm ngang (gắn trên tay cầm hay để vậy): bề cao rất ít, phải xếp hai cột hoặc bỏ bớt hình. */
    fun flat(c: Context) = c.resources.configuration.let { it.screenWidthDp > it.screenHeightDp && it.screenHeightDp < 520 }

    /** Máy nằm ngang thì bàn phím không được thay cả màn bằng ô gõ trắng của riêng nó. */
    const val IME_KEEP = android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI or android.view.inputmethod.EditorInfo.IME_FLAG_NO_FULLSCREEN

    /** Bề ngang nội dung tối đa trên tablet / màn ngang: phần thừa chia đều hai bên. */
    fun sidePad(c: Context, pad: Int, used: Int = 0): Int = max(pad, (c.resources.displayMetrics.widthPixels - used - dp(c, 640f)) / 2)

    // ---------- Chữ ----------

    private val fonts = HashMap<Int, Typeface>()

    /** Phông Be Vietnam Pro theo độ đậm (400 / 600 / 700 / 800). */
    fun font(c: Context, w: Int): Typeface = synchronized(fonts) {
        fonts.getOrPut(w) {
            try {
                c.resources.getFont(when { w >= 800 -> R.font.bvp_extrabold; w >= 700 -> R.font.bvp_bold; w >= 600 -> R.font.bvp_semibold; else -> R.font.bvp_regular })
            } catch (_: Throwable) { if (w >= 600) Typeface.DEFAULT_BOLD else Typeface.DEFAULT }
        }
    }

    /** Chữ hoa hai tầng dấu (Ẩ, Ế, Ộ…) cao hơn khung chữ: cần chừa chỗ để không bị cắt đầu. */
    private const val TALL = "ẤẦẨẪẮẰẲẴẾỀỂỄỐỒỔỖỚỜỞỠỨỪỬỮ"

    fun text(c: Context, s: String, size: Float = 15f, color: Int = TEXT, bold: Boolean = false) = TextView(c).apply {
        text = s; textSize = size; setTextColor(color)
        includeFontPadding = s.any { it in TALL }
        typeface = font(c, if (!bold) 400 else when { size >= 24f -> 800; size >= 17f -> 700; else -> 600 })
        if (size >= 24f) letterSpacing = -0.02f else if (size >= 17f) letterSpacing = -0.012f
        if (size <= 16f && !bold) setLineSpacing(0f, 1.06f)
    }

    /** Chia dòng đều nhau, không để một chữ lẻ rơi xuống dòng cuối. */
    fun even(v: TextView) = v.apply { breakStrategy = android.text.Layout.BREAK_STRATEGY_BALANCED }

    /** Chữ có biểu tượng nhỏ đi trước, bấm được. */
    fun link(c: Context, icon: Int, s: String, size: Float = 13.5f, color: Int = ACCENT_TEXT, onClick: () -> Unit) = text(c, s, size, color, true).apply {
        val d = c.getDrawable(icon)!!.mutate(); val w = dp(c, size + 3.5f); d.setBounds(0, 0, w, w); d.setTint(color)
        setCompoundDrawables(d, null, null, null); compoundDrawablePadding = dp(c, 7f); gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(c, 8f), dp(c, 12f), dp(c, 8f)); setOnClickListener { onClick() }
    }

    /** Tên nhóm phía trên một danh sách. */
    fun header(c: Context, s: String) = text(c, s, 14f, MUTED, true).apply { setPadding(dp(c, 4f), dp(c, 24f), 0, dp(c, 10f)) }
    fun section(c: Context, s: String) = header(c, s)

    // ---------- Nền, thẻ, hiệu ứng chạm ----------

    fun bg(color: Int, radius: Float, stroke: Int? = null, c: Context): GradientDrawable =
        GradientDrawable().apply {
            setColor(color); cornerRadius = dp(c, radius).toFloat()
            if (stroke != null) setStroke(max(1, dp(c, 1f)), stroke)
        }

    fun card(c: Context) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        background = bg(CARD, 24f, null, c)
        clipToOutline = true // dòng bên trong không lòi góc vuông ra ngoài thẻ bo góc
    }

    /** Hiệu ứng chạm mềm, bo góc. onDark = đặt trên tranh / nền đậm màu. */
    fun ripple(c: Context, radius: Float = 0f, onDark: Boolean = !light, ring: Int = if (onDark) Color.WHITE else Color.rgb(29, 23, 20)): RippleDrawable =
        PadRipple(ColorStateList.valueOf(if (onDark) Color.argb(38, 255, 255, 255) else Color.argb(24, 40, 20, 10)),
            if (radius > 0f) bg(Color.WHITE, radius, null, c) else ColorDrawable(Color.WHITE),
            dp(c, if (radius > 0f) radius else 14f).toFloat(), if (radius > 0f) 0f else dp(c, 4f).toFloat(), dp(c, 2.5f).toFloat(), ring)

    /** Hiệu ứng chạm, kèm viền rõ khi đang chọn bằng tay cầm (D‑pad để di chuyển, A để bấm, B để quay lại). */
    private class PadRipple(col: ColorStateList, mask: Drawable, private val rad: Float, private val gap: Float, private val w: Float, ring: Int) : RippleDrawable(col, null, mask) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = w; color = ring }
        private var on = false
        override fun onStateChange(s: IntArray): Boolean {
            val f = android.R.attr.state_focused in s && android.R.attr.state_enabled in s
            val ch = f != on; on = f
            if (ch) invalidateSelf()
            return super.onStateChange(s) || ch
        }
        override fun draw(cv: Canvas) {
            super.draw(cv)
            if (!on) return
            val i = gap + w / 2; val b = bounds; val r = minOf(rad, b.height() / 2f, b.width() / 2f) - if (gap > 0f) 0f else w / 2
            cv.drawRoundRect(b.left + i, b.top + i, b.right - i, b.bottom - i, r, r, p)
        }
    }

    /** Lún nhẹ khi chạm, để nút và thẻ có cảm giác thật. */
    @SuppressLint("ClickableViewAccessibility")
    fun <T : View> press(v: T, to: Float = 0.97f): T {
        v.setOnTouchListener { x, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> x.animate().scaleX(to).scaleY(to).setDuration(90).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> x.animate().scaleX(1f).scaleY(1f).setDuration(160).start()
            }
            false
        }
        return v
    }

    // ---------- Nút ----------

    fun button(c: Context, s: String, primary: Boolean = false, onClick: () -> Unit) = Button(c).apply {
        text = s; isAllCaps = false; textSize = 15.5f; includeFontPadding = false
        typeface = font(c, 700); letterSpacing = 0f
        setTextColor(if (primary) ON_ACCENT else TEXT)
        background = bg(if (primary) ACCENT else CARD2, 100f, null, c)
        foreground = ripple(c, 100f, onDark = !primary && !light, ring = TEXT)
        stateListAnimator = null; elevation = 0f
        minHeight = dp(c, 52f); minimumHeight = 0; minWidth = 0; minimumWidth = 0
        setPadding(dp(c, 18f), 0, dp(c, 18f), 0)
        setOnClickListener { onClick() }
        press(this)
    }

    /** Nút viên thuốc có biểu tượng. Đổi chữ / biểu tượng / màu bằng [setPill]. */
    fun pill(c: Context, icon: Int, s: String, bgColor: Int, fg: Int, heightDp: Float = 56f, size: Float = 17f, iconDp: Float = 20f, onClick: () -> Unit) =
        LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            minimumHeight = dp(c, heightDp)
            setPadding(dp(c, 16f), 0, dp(c, 18f), 0)
            addView(ImageView(c), LinearLayout.LayoutParams(dp(c, iconDp), dp(c, iconDp)).apply { marginEnd = dp(c, 8f) })
            addView(text(c, "", size, fg, true).apply { typeface = font(c, 700); letterSpacing = 0f; maxLines = 1; includeFontPadding = false })
            setPill(this, icon, s, bgColor, fg)
            isClickable = true; isFocusable = true
            setOnClickListener { onClick() }
            press(this)
        }

    fun setPill(v: LinearLayout, icon: Int, s: String, bgColor: Int, fg: Int) {
        val c = v.context
        (v.getChildAt(0) as ImageView).apply {
            visibility = if (icon == 0) View.GONE else View.VISIBLE
            if (icon != 0) setImageResource(icon); imageTintList = ColorStateList.valueOf(fg)
        }
        (v.getChildAt(1) as TextView).apply { text = s; setTextColor(fg) }
        v.background = bg(bgColor, 100f, null, c)
        v.foreground = ripple(c, 100f, onDark = Color.luminance(bgColor) < 0.25f)
        v.contentDescription = s
    }

    /** Nút tròn chỉ có biểu tượng (vùng chạm 44dp). */
    fun iconButton(c: Context, icon: Int, desc: String, tint: Int = TEXT, bgColor: Int = Color.TRANSPARENT, sizeDp: Float = 44f, pad: Float = 10.5f, onClick: () -> Unit) =
        ImageView(c).apply {
            setImageResource(icon); imageTintList = ColorStateList.valueOf(tint)
            val p = dp(c, pad); setPadding(p, p, p, p); contentDescription = desc
            if (bgColor != Color.TRANSPARENT) background = bg(bgColor, sizeDp / 2, null, c)
            foreground = ripple(c, sizeDp / 2, onDark = Color.luminance(tint) > 0.4f)
            isClickable = true; isFocusable = true
            layoutParams = LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp))
            setOnClickListener { onClick() }
            press(this, 0.9f)
        }

    fun chip(c: Context, s: String, dashed: Boolean = false) = TextView(c).apply {
        text = s; textSize = 12.5f; typeface = font(c, 600); includeFontPadding = false
        setTextColor(if (dashed) MUTED else ACCENT_TEXT)
        gravity = Gravity.CENTER
        setPadding(dp(c, 11f), dp(c, 6f), dp(c, 11f), dp(c, 6f))
        background = GradientDrawable().apply {
            setColor(if (dashed) Color.TRANSPARENT else ACCENT_SOFT)
            cornerRadius = dp(c, 100f).toFloat()
            if (dashed) setStroke(dp(c, 1f), if (light) Color.rgb(205, 196, 190) else Color.rgb(86, 79, 76), dp(c, 4f).toFloat(), dp(c, 3f).toFloat())
        }
    }

    // ---------- Ô nhập, công tắc ----------

    fun field(c: Context, hint: String, value: String = "") = EditText(c).also { styleField(it) }.apply { this.hint = hint; setText(value) }

    fun styleField(e: EditText) {
        val c = e.context
        e.setTextColor(TEXT); e.setHintTextColor(MUTED); e.textSize = 16f; e.typeface = font(c, 400)
        e.background = bg(CARD2, 16f, null, c)
        val p = dp(c, 16f); e.setPadding(p, dp(c, 14f), p, dp(c, 14f)); e.imeOptions = e.imeOptions or IME_KEEP
    }

    fun toggle(c: Context, on: Boolean) = Switch(c).also { styleSwitch(it) }.apply { isChecked = on }

    /** Núm công tắc: hình tròn thụt vào trong rãnh (InsetDrawable làm rãnh bị co theo nên phải tự vẽ). */
    private class Knob(col: Int, private val size: Int, private val inset: Float) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col }
        private val sh = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(34, 0, 0, 0) }
        override fun draw(cv: Canvas) {
            val b = bounds; val r = b.height() / 2f - inset; val x = b.exactCenterX(); val y = b.exactCenterY()
            cv.drawCircle(x, y + inset * .35f, r, sh); cv.drawCircle(x, y, r, p)
        }
        override fun getIntrinsicWidth() = size
        override fun getIntrinsicHeight() = size
        override fun setAlpha(a: Int) { p.alpha = a }
        override fun setColorFilter(f: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    /** Công tắc cam 52×32 (giữ widget gốc để trình đọc màn hình vẫn đọc đúng bật / tắt). */
    fun styleSwitch(s: Switch) {
        val c = s.context
        fun track(col: Int) = GradientDrawable().apply { setColor(col); cornerRadius = dp(c, 16f).toFloat(); setSize(dp(c, 52f), dp(c, 32f)) }
        fun thumb(col: Int) = Knob(col, dp(c, 32f), dp(c, 4f).toFloat())
        s.trackDrawable = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_checked), track(ACCENT))
            addState(intArrayOf(), track(if (light) Color.rgb(221, 213, 208) else Color.rgb(66, 60, 58)))
        }
        s.thumbDrawable = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_checked), thumb(Color.WHITE))
            addState(intArrayOf(), thumb(if (light) Color.WHITE else Color.rgb(190, 181, 176)))
        }
        s.trackTintList = null; s.thumbTintList = null
        s.showText = false; s.thumbTextPadding = 0; s.switchMinWidth = dp(c, 52f); s.switchPadding = 0
        s.minHeight = 0; s.minimumHeight = 0
        s.background = null
    }

    // ---------- Dòng danh sách ----------

    /** Kẻ mảnh dưới dòng, thụt vào thẳng hàng với chữ. */
    private class Hair(private val left: Float) : Drawable() {
        private val p = Paint().apply { color = LINE }
        override fun draw(cv: Canvas) { val b = bounds; cv.drawRect(b.left + left, b.bottom - 2f, b.right.toFloat(), b.bottom.toFloat(), p) }
        override fun setAlpha(a: Int) {}
        override fun setColorFilter(f: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    /** Kẻ mảnh dưới một dòng tự dựng, thụt [leftDp]. */
    fun hair(c: Context, leftDp: Float): Drawable = Hair(dp(c, leftDp).toFloat())

    /** Một dòng: biểu tượng, tên, mô tả, bên phải là giá trị / nút riêng / mũi tên. */
    fun row(c: Context, icon: Int, title: String, sub: String? = null, value: String? = null, divider: Boolean = true,
            chevron: Boolean = value == null, trailing: View? = null, danger: Boolean = false, onClick: () -> Unit): LinearLayout = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(c, 58f)
        setPadding(dp(c, 18f), dp(c, 13f), dp(c, 16f), dp(c, 13f))
        val fg = if (danger) DANGER else TEXT
        if (icon != 0) addView(ImageView(c).apply {
            setImageResource(icon); imageTintList = ColorStateList.valueOf(if (danger) DANGER else MUTED)
        }, LinearLayout.LayoutParams(dp(c, 23f), dp(c, 23f)).apply { marginEnd = dp(c, 16f) })
        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        col.addView(text(c, title, 15.5f, fg, true))
        if (!sub.isNullOrEmpty()) col.addView(even(text(c, sub, 13f, MUTED)).apply { setPadding(0, dp(c, 3f), 0, 0) })
        addView(col, lp(w = 0, weight = 1f))
        if (value != null) addView(text(c, value, 14f, ACCENT_TEXT, true), LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(c, 12f) })
        if (trailing != null) addView(trailing, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(c, 12f) })
        else if (chevron) addView(ImageView(c).apply {
            setImageResource(R.drawable.ic_chev); imageTintList = ColorStateList.valueOf(MUTED); alpha = 0.75f
        }, LinearLayout.LayoutParams(dp(c, 20f), dp(c, 20f)).apply { marginStart = dp(c, 8f) })
        if (divider) background = Hair(dp(c, if (icon != 0) 57f else 18f).toFloat())
        isClickable = true; isFocusable = true; foreground = ripple(c)
        setOnClickListener { onClick() }
    }

    /** Dòng có công tắc: chạm cả dòng để bật / tắt. [onChange] trả false = từ chối, công tắc bật lại chỗ cũ. */
    fun switchRow(c: Context, icon: Int, title: String, sub: String?, on: Boolean, divider: Boolean = true, onChange: (Boolean) -> Boolean): LinearLayout {
        val sw = toggle(c, on).apply { isClickable = false; isFocusable = false }
        return row(c, icon, title, sub, divider = divider, trailing = sw) {
            val want = !sw.isChecked
            if (onChange(want)) sw.isChecked = want
        }
    }

    // ---------- Bố trí ----------

    fun lp(w: Int = ViewGroup.LayoutParams.MATCH_PARENT, h: Int = ViewGroup.LayoutParams.WRAP_CONTENT, weight: Float = 0f, top: Int = 0) =
        LinearLayout.LayoutParams(w, h, weight).apply { topMargin = top }

    /**
     * Khung chung của màn phụ: thanh đầu đứng yên (quay lại, tên màn, ?), nội dung cuộn bên dưới,
     * [footer] dính đáy nếu có, [more] là nút riêng ở góc phải. Tự chừa thanh hệ thống và bàn phím, gom vào giữa trên màn rộng.
     */
    fun screen(a: Activity, name: String, body: View, footer: View? = null, more: View? = null, help: (() -> Unit)? = null): android.widget.ScrollView {
        val root = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(BG) }
        val bar = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(a, 60f) }
        bar.addView(iconButton(a, R.drawable.ic_back, "Quay lại") { @Suppress("DEPRECATION") a.onBackPressed() })
        bar.addView(text(a, name, 21f, TEXT, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(dp(a, 6f), 0, dp(a, 6f), 0) }, lp(w = 0, weight = 1f))
        if (help != null) bar.addView(iconButton(a, R.drawable.ic_help, "Xem hướng dẫn màn này") { help() })
        if (more != null) bar.addView(more)
        root.addView(bar)
        val hair = View(a).apply { setBackgroundColor(LINE); alpha = 0f }
        root.addView(hair, LinearLayout.LayoutParams(-1, max(1, dp(a, .75f))))
        fun sides(used: Int) {
            val side = sidePad(a, dp(a, 20f), used)
            bar.setPadding(side - dp(a, 11f), 0, side - dp(a, 11f), 0)
            body.setPadding(side, dp(a, 4f), side, dp(a, 26f))
            footer?.setPadding(side, dp(a, 10f), side, dp(a, 12f))
        }
        sides(0)
        val scroll = android.widget.ScrollView(a).apply { isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; addView(body) }
        scroll.setOnScrollChangeListener { _, _, y, _, _ -> hair.alpha = (y / dp(a, 16f).toFloat()).coerceIn(0f, 1f) }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        if (footer != null) root.addView(footer, LinearLayout.LayoutParams(-1, -2))
        root.setOnApplyWindowInsetsListener { v, ins ->
            val b = bars(ins); val ime = if (Build.VERSION.SDK_INT >= 30) ins.getInsets(WindowInsets.Type.ime()).bottom else 0
            sides(b[0] + b[2]); v.setPadding(b[0], b[1], b[2], max(b[3], ime)); ins
        }
        a.setContentView(root)
        return scroll
    }

    /** Nút khung cố định: chữ dài hoặc cỡ chữ máy to thì tự thu nhỏ cho vừa một dòng. */
    fun shrink(v: TextView, max: Int = 16) = v.apply { maxLines = 1; setAutoSizeTextTypeUniformWithConfiguration(11, max, 1, TypedValue.COMPLEX_UNIT_SP) }

    /** Hai nút dưới đáy màn: phụ bên trái, chính bên phải. */
    fun footer(c: Context, left: View, right: View) = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false // chữ tự co khác cỡ thì hai nút vẫn ngang nhau
        for (b in listOf(left, right)) if (b is Button) { b.setPadding(dp(c, 12f), 0, dp(c, 12f), 0); shrink(b) }
        addView(left, LinearLayout.LayoutParams(0, dp(c, 52f), 1f))
        addView(right, LinearLayout.LayoutParams(0, dp(c, 52f), 1f).apply { marginStart = dp(c, 10f) })
    }

    /** Thanh kéo: rãnh dày bo tròn, núm cam. */
    fun styleSeek(s: android.widget.SeekBar) {
        val c = s.context; val h = dp(c, 6f)
        fun bar(col: Int) = GradientDrawable().apply { setColor(col); cornerRadius = h / 2f }
        val track = if (light) Color.rgb(226, 218, 212) else Color.rgb(66, 60, 58)
        s.progressDrawable = android.graphics.drawable.LayerDrawable(arrayOf(bar(track),
            android.graphics.drawable.ClipDrawable(bar(ACCENT), Gravity.START, android.graphics.drawable.ClipDrawable.HORIZONTAL))).apply {
            setId(0, android.R.id.background); setId(1, android.R.id.progress)
            for (i in 0..1) { setLayerHeight(i, h); setLayerGravity(i, Gravity.CENTER_VERTICAL or Gravity.FILL_HORIZONTAL) }
        }
        s.thumb = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(ACCENT); setStroke(dp(c, 4f), if (light) Color.WHITE else Color.rgb(255, 214, 184)); setSize(dp(c, 22f), dp(c, 22f)) }
        s.thumbTintList = null; s.progressTintList = null; s.splitTrack = false
        s.background = null
        val p = dp(c, 12f); s.setPadding(p, dp(c, 9f), p, dp(c, 9f)); s.thumbOffset = dp(c, 11f)
    }

    /** Dòng tích chọn (đồng ý điều khoản, gửi kèm…). */
    fun check(c: Context, s: String, on: Boolean = false) = android.widget.CheckBox(c).apply {
        text = s; isChecked = on; setTextColor(TEXT); textSize = 15f; typeface = font(c, 400)
        setPadding(dp(c, 8f), dp(c, 8f), 0, dp(c, 8f)); setLineSpacing(0f, 1.1f)
        buttonTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(ACCENT, MUTED))
    }

    /** Khóa / mở nút, có mờ đi để thấy rõ. */
    fun enable(v: View, on: Boolean) { v.isEnabled = on; v.alpha = if (on) 1f else .4f }

    /** Nhóm lựa chọn một trong nhiều dạng viên thuốc. */
    fun choices(c: Context, items: List<String>, cur: Int, onPick: (Int) -> Unit): View = Flow(c, dp(c, 8f), center = false).apply {
        val vs = ArrayList<TextView>()
        fun paint(sel: Int) = vs.forEachIndexed { i, v ->
            val on = i == sel
            v.background = bg(if (on) ACCENT else CARD2, 100f, null, c); v.setTextColor(if (on) ON_ACCENT else TEXT); v.isSelected = on
        }
        items.forEachIndexed { i, t ->
            val v = text(c, t, 14.5f, TEXT, true).apply {
                includeFontPadding = false; gravity = Gravity.CENTER; minHeight = dp(c, 42f); setPadding(dp(c, 18f), 0, dp(c, 18f), 0)
                foreground = ripple(c, 100f); isClickable = true; isFocusable = true
            }
            v.setOnClickListener { paint(i); onPick(i) }
            vs.add(v); addView(v)
        }
        paint(cur)
    }
}

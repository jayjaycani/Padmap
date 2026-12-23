package com.padmap

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Màu và vài hàm dựng giao diện dùng chung. Nền tối hoặc sáng (Cài đặt › Giao diện), nhấn cam. */
object Ui {
    /** true = nền sáng. Đặt bởi applyTheme() ở đầu mỗi màn. */
    @Volatile var light = false
    val BG get() = if (light) Color.rgb(244, 245, 247) else Color.rgb(16, 19, 23)
    val CARD get() = if (light) Color.WHITE else Color.rgb(23, 27, 33)
    val LINE get() = if (light) Color.rgb(226, 229, 234) else Color.rgb(37, 42, 50)
    val TEXT get() = if (light) Color.rgb(21, 24, 29) else Color.rgb(242, 243, 245)
    val MUTED get() = if (light) Color.rgb(95, 103, 115) else Color.rgb(154, 161, 172)
    /** Cam nhấn: nền nút. Chữ cam trên nền sáng dùng ACCENT_TEXT cho dễ đọc. */
    val ACCENT get() = Color.rgb(255, 122, 26)
    val ACCENT_TEXT get() = if (light) Color.rgb(201, 82, 8) else Color.rgb(255, 138, 61)
    val ACCENT_SOFT get() = if (light) Color.rgb(255, 235, 220) else Color.rgb(42, 30, 20)
    val ON_ACCENT get() = Color.rgb(26, 18, 6)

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
        a.setTheme(if (light) R.style.PadMapLight else R.style.PadMap)
        @Suppress("DEPRECATION")
        a.window.decorView.systemUiVisibility = if (light) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0
    }

    fun dp(c: Context, v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.resources.displayMetrics).toInt()

    fun bg(color: Int, radius: Float, stroke: Int? = null, c: Context): GradientDrawable =
        GradientDrawable().apply {
            setColor(color); cornerRadius = dp(c, radius).toFloat()
            if (stroke != null) setStroke(dp(c, 1f), stroke)
        }

    fun text(c: Context, s: String, size: Float = 15f, color: Int = TEXT, bold: Boolean = false) = TextView(c).apply {
        text = s; textSize = size; setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    fun header(c: Context, s: String) = text(c, s.uppercase(), 12f, MUTED, true).apply {
        letterSpacing = 0.06f
        setPadding(dp(c, 4f), dp(c, 18f), 0, dp(c, 8f))
    }

    fun button(c: Context, s: String, primary: Boolean = false, onClick: () -> Unit) = Button(c).apply {
        text = s; isAllCaps = false; textSize = 15f
        setTextColor(if (primary) ON_ACCENT else TEXT)
        background = bg(if (primary) ACCENT else CARD, 12f, if (primary) null else LINE, c)
        minHeight = dp(c, 48f)
        setOnClickListener { onClick() }
    }

    fun chip(c: Context, s: String, dashed: Boolean = false) = TextView(c).apply {
        text = s; textSize = 12f; typeface = Typeface.DEFAULT_BOLD
        setTextColor(if (dashed) MUTED else ACCENT_TEXT)
        gravity = Gravity.CENTER
        setPadding(dp(c, 9f), dp(c, 4f), dp(c, 9f), dp(c, 4f))
        background = GradientDrawable().apply {
            setColor(if (dashed) Color.TRANSPARENT else ACCENT_SOFT)
            cornerRadius = dp(c, 8f).toFloat()
            if (dashed) setStroke(dp(c, 1f), LINE, dp(c, 4f).toFloat(), dp(c, 3f).toFloat())
            else setStroke(dp(c, 1f), LINE)
        }
    }

    fun card(c: Context) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        background = bg(CARD, 16f, LINE, c)
        clipToOutline = true // dòng bên trong không lòi góc vuông ra ngoài thẻ bo góc
    }

    /** Hiệu ứng chạm mềm, bo góc (thay cho ô vuông vàng mặc định). */
    fun ripple(c: Context, radius: Float = 0f): android.graphics.drawable.RippleDrawable =
        android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(if (light) Color.argb(26, 0, 0, 0) else Color.argb(36, 255, 255, 255)),
            null, if (radius > 0f) bg(Color.WHITE, radius, null, c) else android.graphics.drawable.ColorDrawable(Color.WHITE))

    fun lp(w: Int = ViewGroup.LayoutParams.MATCH_PARENT, h: Int = ViewGroup.LayoutParams.WRAP_CONTENT, weight: Float = 0f, top: Int = 0) =
        LinearLayout.LayoutParams(w, h, weight).apply { topMargin = top }

    /** Chừa chỗ cho thanh trạng thái / điều hướng (Android 15 vẽ tràn viền). */
    fun fitInsets(v: View, pad: Int) {
        v.setOnApplyWindowInsetsListener { view, insets ->
            val b = if (Build.VERSION.SDK_INT >= 30)
                insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                    .let { intArrayOf(it.left, it.top, it.right, it.bottom) }
            else @Suppress("DEPRECATION") intArrayOf(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            view.setPadding(pad + b[0], pad + b[1], pad + b[2], pad + b[3])
            insets
        }
    }

    /** Dòng cài đặt kiểu danh sách phẳng: biểu tượng xám, tên, mô tả, giá trị bên phải + ›. */
    fun row(c: Context, icon: Int, title: String, sub: String? = null, value: String? = null, divider: Boolean = true,
            chevron: Boolean = true, onClick: () -> Unit): LinearLayout = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(c, 16f), dp(c, 13f), dp(c, 14f), dp(c, 13f))
        addView(android.widget.ImageView(c).apply {
            setImageResource(icon); imageTintList = android.content.res.ColorStateList.valueOf(MUTED)
        }, LinearLayout.LayoutParams(dp(c, 22f), dp(c, 22f)))
        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(c, 16f), 0, dp(c, 8f), 0) }
        col.addView(text(c, title, 15.5f, TEXT))
        if (!sub.isNullOrEmpty()) col.addView(text(c, sub, 12.5f, MUTED).apply { setPadding(0, dp(c, 2f), 0, 0) })
        addView(col, lp(w = 0, weight = 1f))
        if (value != null) addView(text(c, value, 13.5f, MUTED))
        if (chevron) addView(android.widget.ImageView(c).apply {
            setImageResource(R.drawable.ic_chev); imageTintList = android.content.res.ColorStateList.valueOf(MUTED); alpha = 0.7f
        }, LinearLayout.LayoutParams(dp(c, 20f), dp(c, 20f)).apply { marginStart = dp(c, 4f) })
        if (divider) background = object : android.graphics.drawable.Drawable() {
            val p = android.graphics.Paint().apply { color = LINE }
            override fun draw(cv: android.graphics.Canvas) {
                val b = bounds; cv.drawRect(b.left + dp(c, 54f).toFloat(), b.bottom - 1f, b.right.toFloat(), b.bottom.toFloat(), p)
            }
            override fun setAlpha(a: Int) {}
            override fun setColorFilter(f: android.graphics.ColorFilter?) {}
            @Deprecated("") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
        }
        isClickable = true; foreground = ripple(c)
        setOnClickListener { onClick() }
    }

    /** Tiêu đề nhóm nhỏ phía trên một thẻ danh sách. */
    fun section(c: Context, s: String) = text(c, s, 13f, ACCENT_TEXT, true).apply {
        setPadding(dp(c, 6f), dp(c, 20f), 0, dp(c, 8f))
    }

    fun title(a: Activity, s: String) = text(a, s, 24f, TEXT, true).apply { setPadding(0, 0, 0, dp(a, 4f)) }
}

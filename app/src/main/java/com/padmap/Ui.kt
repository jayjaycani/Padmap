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

/** Màu và vài hàm dựng giao diện dùng chung (tông tối, nhấn cam). */
object Ui {
    val BG = Color.rgb(14, 17, 22)
    val CARD = Color.rgb(22, 27, 34)
    val LINE = Color.rgb(42, 49, 60)
    val TEXT = Color.rgb(232, 236, 242)
    val MUTED = Color.rgb(154, 164, 178)
    val ACCENT = Color.rgb(255, 154, 60)
    val ACCENT_SOFT = Color.rgb(42, 30, 16)
    val ON_ACCENT = Color.rgb(26, 18, 6)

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
        setTextColor(if (dashed) MUTED else Color.rgb(255, 180, 106))
        gravity = Gravity.CENTER
        setPadding(dp(c, 9f), dp(c, 4f), dp(c, 9f), dp(c, 4f))
        background = GradientDrawable().apply {
            setColor(if (dashed) Color.TRANSPARENT else Color.rgb(35, 42, 53))
            cornerRadius = dp(c, 8f).toFloat()
            if (dashed) setStroke(dp(c, 1f), Color.rgb(74, 83, 99), dp(c, 4f).toFloat(), dp(c, 3f).toFloat())
            else setStroke(dp(c, 1f), Color.rgb(58, 67, 82))
        }
    }

    fun card(c: Context) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        background = bg(CARD, 14f, LINE, c)
    }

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

    fun title(a: Activity, s: String) = text(a, s, 24f, TEXT, true).apply { setPadding(0, 0, 0, dp(a, 4f)) }
}

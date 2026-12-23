package com.padmap

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.content.DialogInterface
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.max

/**
 * Hộp thoại của PadMap: tờ trượt từ dưới lên, cùng phông và màu với app trên mọi hãng máy.
 * Cách gọi giống AlertDialog.Builder nên thay thế được trực tiếp. Bấm ra ngoài, vuốt xuống hoặc Back để đóng.
 */
class Dlg(private val c: Context) : DialogInterface {
    private var title: CharSequence? = null
    private var message: CharSequence? = null
    private var custom: View? = null
    private var items: List<CharSequence> = emptyList()
    private var itemIcons: IntArray? = null
    private var checked = -2
    private var onItem: ((DialogInterface, Int) -> Unit)? = null
    private class Btn(val text: String, val f: ((DialogInterface, Int) -> Unit)?)
    private var pos: Btn? = null; private var neg: Btn? = null; private var neu: Btn? = null
    private var cancelable = true
    private var dismissF: (() -> Unit)? = null
    private var showF: (() -> Unit)? = null
    private val views = HashMap<Int, View>()

    fun setTitle(s: CharSequence) = apply { title = s }
    fun setMessage(s: CharSequence) = apply { message = s }
    fun setView(v: View) = apply { custom = v }
    fun setItems(a: Array<out CharSequence>, f: (DialogInterface, Int) -> Unit) = apply { items = a.toList(); onItem = f }
    fun setItems(a: List<CharSequence>, icons: IntArray, f: (DialogInterface, Int) -> Unit) = apply { items = a; itemIcons = icons; onItem = f }
    fun setSingleChoiceItems(a: Array<out CharSequence>, cur: Int, f: (DialogInterface, Int) -> Unit) = apply { items = a.toList(); checked = cur; onItem = f }
    fun setPositiveButton(s: String, f: ((DialogInterface, Int) -> Unit)?) = apply { pos = Btn(s, f) }
    fun setNegativeButton(s: String, f: ((DialogInterface, Int) -> Unit)?) = apply { neg = Btn(s, f) }
    fun setNeutralButton(s: String, f: ((DialogInterface, Int) -> Unit)?) = apply { neu = Btn(s, f) }
    fun setCancelable(b: Boolean) = apply { cancelable = b }
    fun setOnDismissListener(f: () -> Unit) = apply { dismissF = f }
    fun setOnShowListener(f: () -> Unit) = apply { showF = f }
    fun create() = this

    /** Nút theo mã của AlertDialog (BUTTON_POSITIVE…), để khóa / mở nút. */
    fun getButton(which: Int): View = views.getValue(which)

    private lateinit var d: Dialog
    private lateinit var root: FrameLayout
    private lateinit var sheet: LinearLayout
    private var closing = false
    private val animOn get() = ValueAnimator.areAnimatorsEnabled()

    private fun dp(v: Float) = Ui.dp(c, v)

    /** Cột cao tối đa [cap] px: phần giữa (có weight) tự co lại và cuộn. */
    private class Capped(c: Context) : LinearLayout(c) {
        var cap = Int.MAX_VALUE
        override fun onMeasure(w: Int, h: Int) {
            val room = MeasureSpec.getSize(h).let { if (MeasureSpec.getMode(h) == MeasureSpec.UNSPECIFIED) cap else minOf(it, cap) }
            super.onMeasure(w, MeasureSpec.makeMeasureSpec(room, MeasureSpec.AT_MOST))
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun show(): Dlg {
        // Màn đã đóng (bấm rồi thoát ngay): không còn chỗ để hiện, bỏ qua thay vì văng app
        (c as? android.app.Activity)?.let { if (it.isFinishing || it.isDestroyed) { closing = true; return this } }
        d = object : Dialog(c, if (Ui.light) R.style.PadSheetLight else R.style.PadSheet) {
            @Deprecated("Deprecated in Java")
            override fun onBackPressed() { if (cancelable) close(null) }
        }
        root = FrameLayout(c).apply { setBackgroundColor(Color.argb(150, 0, 0, 0)); setOnClickListener { if (cancelable) close(null) } }
        sheet = Capped(c).apply {
            orientation = LinearLayout.VERTICAL; isClickable = true
            val r = dp(28f).toFloat()
            background = GradientDrawable().apply { setColor(Ui.CARD); cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f) }
            clipToOutline = false
        }
        val side = dp(22f)

        // Đầu tờ: tay nắm + tên; vuốt xuống ở đây để đóng
        val head = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        head.addView(View(c).apply { background = Ui.bg(if (Ui.light) Color.rgb(214, 206, 200) else Color.rgb(78, 71, 69), 3f, null, c) },
            LinearLayout.LayoutParams(dp(38f), dp(4.5f)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(10f); bottomMargin = dp(12f) })
        title?.let { head.addView(Ui.text(c, it.toString(), 21f, Ui.TEXT, true).apply { setPadding(side, dp(4f), side, dp(6f)) }) }
        sheet.addView(head, Ui.lp())

        val mid = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        message?.let { mid.addView(Ui.text(c, it.toString(), 15f, Ui.MUTED).apply { setPadding(side, dp(2f), side, dp(10f)); setLineSpacing(0f, 1.18f) }) }
        val own = custom
        val scrolls = own is ListView || own is ScrollView
        (own?.parent as? ViewGroup)?.removeView(own)
        if (own is EditText) { Ui.styleField(own); mid.addView(own, Ui.lp(top = dp(6f)).apply { marginStart = side; marginEnd = side; bottomMargin = dp(6f) }) }
        else if (own != null && !scrolls) mid.addView(own, Ui.lp())
        items.forEachIndexed { i, t -> mid.addView(itemRow(i, t)) }
        if (scrolls && own != null) {
            if (mid.childCount > 0) sheet.addView(mid, Ui.lp())
            if (own is ListView) { own.divider = null; own.selector = Ui.ripple(c); own.isVerticalScrollBarEnabled = false }
            sheet.addView(own, LinearLayout.LayoutParams(-1, -2, 1f))
        } else if (mid.childCount > 0) sheet.addView(ScrollView(c).apply { isVerticalScrollBarEnabled = false; addView(mid) }, LinearLayout.LayoutParams(-1, -2, 1f))

        buttons()?.let { sheet.addView(it, Ui.lp(top = dp(10f))) }

        val maxW = minOf(c.resources.displayMetrics.widthPixels, dp(560f))
        root.addView(sheet, FrameLayout.LayoutParams(maxW, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        dragToClose(head)

        // Chừa thanh điều hướng và bàn phím
        root.setOnApplyWindowInsetsListener { _, ins ->
            val b = Ui.bars(ins)
            val ime = if (Build.VERSION.SDK_INT >= 30) ins.getInsets(WindowInsets.Type.ime()).bottom else 0
            sheet.setPadding(0, 0, 0, max(b[3], ime) + dp(if (pos == null && neg == null && neu == null) 12f else 14f))
            (sheet as Capped).cap = (c.resources.displayMetrics.heightPixels * 0.9f).toInt() + b[3]
            sheet.requestLayout()
            ins
        }

        d.setContentView(root, ViewGroup.LayoutParams(-1, -1))
        d.setOnDismissListener { dismissF?.invoke() }
        d.window?.let { w ->
            w.setLayout(-1, -1)
            @Suppress("DEPRECATION")
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                if (own is EditText) WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE else WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED)
            if (Build.VERSION.SDK_INT >= 30) w.setDecorFitsSystemWindows(false)
            @Suppress("DEPRECATION")
            w.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or (if (Ui.light) View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0)
        }
        shows++
        val carry = carryDim
        onNext?.let { f -> root.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean { root.viewTreeObserver.removeOnPreDrawListener(this); root.post { f() }; return true }
        }) }
        onNext = null
        d.show()
        if (own is EditText) { own.requestFocus(); own.setSelection(own.text.length); if (own.text.isNotEmpty()) own.selectAll() }
        showF?.invoke()
        if (animOn) {
            root.background.alpha = if (carry) 150 else 0; sheet.visibility = View.INVISIBLE
            sheet.post {
                sheet.translationY = sheet.height.toFloat(); sheet.visibility = View.VISIBLE
                sheet.animate().translationY(0f).setDuration(260).setInterpolator(DecelerateInterpolator(2f)).start()
                if (!carry) ValueAnimator.ofInt(0, 150).apply { duration = 220; addUpdateListener { root.background.alpha = it.animatedValue as Int }; start() }
            }
        }
        return this
    }

    private fun itemRow(i: Int, t: CharSequence): View = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(56f); setPadding(dp(22f), dp(8f), dp(22f), dp(8f))
        val del = t.startsWith("Xóa")
        val col = if (del) Ui.DANGER else Ui.TEXT
        itemIcons?.getOrNull(i)?.takeIf { it != 0 }?.let { ic ->
            addView(ImageView(c).apply { setImageResource(ic); imageTintList = android.content.res.ColorStateList.valueOf(if (del) Ui.DANGER else Ui.MUTED) },
                LinearLayout.LayoutParams(dp(23f), dp(23f)).apply { marginEnd = dp(16f) })
        }
        addView(Ui.text(c, t.toString(), 16f, if (i == checked) Ui.ACCENT_TEXT else col, true), Ui.lp(w = 0, weight = 1f))
        if (i == checked) addView(ImageView(c).apply { setImageResource(R.drawable.ic_check); imageTintList = android.content.res.ColorStateList.valueOf(Ui.ACCENT_TEXT) },
            LinearLayout.LayoutParams(dp(24f), dp(24f)))
        isClickable = true; isFocusable = true; foreground = Ui.ripple(c)
        setOnClickListener { close { onItem?.invoke(this@Dlg, i) } }
    }

    private fun buttons(): View? {
        val list = listOfNotNull(neg?.let { it to DialogInterface.BUTTON_NEGATIVE }, neu?.let { it to DialogInterface.BUTTON_NEUTRAL }, pos?.let { it to DialogInterface.BUTTON_POSITIVE })
        // Danh sách chọn: bấm ra ngoài là thoát, không cần nút Hủy
        if (list.isEmpty() || (items.isNotEmpty() && pos == null && neu == null)) { neg = null; return null }
        // Chữ dài hoặc ba nút: xếp dọc, nút chính trên cùng
        val stack = list.size > 2 || list.any { it.first.text.length > 15 } && list.size > 1
        val box = LinearLayout(c).apply {
            orientation = if (stack) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            setPadding(dp(20f), dp(4f), dp(20f), 0)
        }
        (if (stack) list.asReversed() else list).forEachIndexed { i, (b, which) ->
            val main = which == DialogInterface.BUTTON_POSITIVE && (list.size > 1 || b.f != null)
            val del = main && b.text.startsWith("Xóa")
            val v = Ui.button(c, b.text, main) { close { b.f?.invoke(this, which) } }
            if (del) { v.background = Ui.bg(Color.rgb(214, 48, 49), 100f, null, c); v.setTextColor(Color.WHITE) }
            views[which] = v
            v.setPadding(dp(12f), 0, dp(12f), 0); Ui.shrink(v)
            box.addView(v, if (stack) Ui.lp(h = dp(52f), top = if (i == 0) 0 else dp(8f))
                else LinearLayout.LayoutParams(0, dp(52f), 1f).apply { if (i > 0) marginStart = dp(10f) })
        }
        return box
    }

    /** Đóng tờ rồi mới chạy [then], để màn mới / hộp mới không chồng lên hiệu ứng đóng. */
    private fun close(then: (() -> Unit)?) {
        if (closing) return
        closing = true
        if (!::d.isInitialized) { then?.invoke(); return }
        val gone = { try { d.dismiss() } catch (_: Throwable) {} }
        if (!animOn || !sheet.isAttachedToWindow) { gone(); then?.invoke(); return }
        if (then != null) {
            // Có việc tiếp theo: trượt tờ xuống, giữ nền tối. Việc đó mở tờ mới thì giao nền cho nó (không nháy sáng), không thì mờ dần đi
            sheet.animate().translationY(sheet.height.toFloat()).setDuration(150).withEndAction {
                val n = shows; carryDim = true; onNext = { gone() }
                try { then() } finally { carryDim = false; onNext = null }
                val act = c as? android.app.Activity
                if (shows == n) { if (act != null && (act.isFinishing || act.isDestroyed)) gone() else ValueAnimator.ofInt(root.background.alpha, 0).apply { duration = 110
                    addUpdateListener { root.background.alpha = it.animatedValue as Int }
                    addListener(object : android.animation.AnimatorListenerAdapter() { override fun onAnimationEnd(a: android.animation.Animator) { gone() } }); start() } }
                else root.postDelayed({ gone() }, 250) // phòng khi tờ mới không vẽ được
            }.start()
            return
        }
        val end = gone
        ValueAnimator.ofInt(root.background.alpha, 0).apply { duration = 150; addUpdateListener { root.background.alpha = it.animatedValue as Int }; start() }
        sheet.animate().translationY(sheet.height.toFloat()).setDuration(170).withEndAction { end() }.start()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun dragToClose(h: View) {
        var y0 = 0f
        h.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> y0 = e.rawY
                MotionEvent.ACTION_MOVE -> sheet.translationY = max(0f, e.rawY - y0)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    if (cancelable && sheet.translationY > minOf(sheet.height * 0.25f, dp(120f).toFloat())) close(null)
                    else sheet.animate().translationY(0f).setDuration(160).start()
            }
            true
        }
    }

    /** Đóng rồi chạy tiếp (dùng khi nội dung tự vẽ có dòng bấm được). */
    fun closeThen(f: () -> Unit) = close(f)
    override fun cancel() = close(null)
    override fun dismiss() = close(null)

    companion object {
        /** Đếm số tờ đã mở, để biết một việc có mở tờ mới không. */
        private var shows = 0
        private var carryDim = false
        private var onNext: (() -> Unit)? = null
        const val BUTTON_POSITIVE = AlertDialog.BUTTON_POSITIVE
        /** Đoạn chữ trong tờ, đúng lề. */
        fun note(c: Context, s: String): TextView = Ui.text(c, s, 14f, Ui.MUTED).apply { setPadding(Ui.dp(c, 22f), 0, Ui.dp(c, 22f), Ui.dp(c, 10f)) }
    }
}

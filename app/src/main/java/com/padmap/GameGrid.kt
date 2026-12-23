package com.padmap

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import kotlin.math.hypot

/**
 * Lưới thẻ trò chơi kiểu màn hình chính điện thoại:
 * - Chạm: mở trò.
 * - Giữ một chút rồi kéo luôn: nhấc thẻ lên, kéo tới chỗ nào thì thẻ khác dạt ra, thả là xong.
 * - Giữ yên thêm chút: menu (đổi tên, xóa…) tự hiện, không cần nhả tay. Đang có menu mà kéo thì menu đóng, thẻ đi theo tay.
 * Thẻ trò chơi phải gắn tag "game:<id>".
 */
class GameGrid(c: Context) : LinearLayout(c) {
    var onDragOver: ((id: String, toIndex: Int) -> Unit)? = null
    var onDrop: ((id: String) -> Unit)? = null
    /** Mở menu của thẻ, trả về hàm đóng menu. */
    var onHold: ((id: String) -> (() -> Unit)?)? = null
    var onDragEnd: (() -> Unit)? = null

    private val holdMs = 230L
    private val menuMs = 300L
    private var menuOn = false
    private var closeMenu: (() -> Unit)? = null
    private val slop = ViewConfiguration.get(c).scaledTouchSlop
    private var downX = 0f; private var downY = 0f
    private var armed: View? = null
    private var dragId: String? = null
    private var moved = false
    private var curIndex = -1
    private var slots: List<Rect> = emptyList()
    private var ghost: ImageView? = null
    private var offX = 0f; private var offY = 0f

    init { orientation = VERTICAL }

    private val openMenu = Runnable {
        val id = dragId ?: return@Runnable
        if (moved || menuOn) return@Runnable
        menuOn = true
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        closeMenu = onHold?.invoke(id)
    }

    private val startDrag = Runnable {
        val cell = armed ?: return@Runnable
        val id = (cell.tag as? String)?.removePrefix("game:") ?: return@Runnable
        dragId = id; moved = false
        parent?.requestDisallowInterceptTouchEvent(true)
        cell.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        val cells = gameCells()
        slots = cells.map { v -> Rect().also { v.getGlobalVisibleRect(it) } }
        curIndex = cells.indexOf(cell)
        // Bóng thẻ đi theo ngón tay
        // Bỏ hiệu ứng chạm đang loang dở, vẽ thẻ sạch rồi phủ xám đều cả thẻ (như lúc ấn) và bo đúng góc
        cell.isPressed = false; cell.animate().cancel(); cell.scaleX = 1f; cell.scaleY = 1f
        val fg = cell.foreground; cell.foreground = null
        val bmp = Bitmap.createBitmap(cell.width, cell.height, Bitmap.Config.ARGB_8888)
        Canvas(bmp).let { cv ->
            cell.draw(cv)
            val r = Ui.dp(context, 24f).toFloat()
            cv.drawRoundRect(0f, 0f, cell.width.toFloat(), cell.height.toFloat(), r, r,
                android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.argb(58, 255, 255, 255) })
        }
        cell.foreground = fg
        val decor = (context as Activity).window.decorView as FrameLayout
        val loc = IntArray(2); cell.getLocationOnScreen(loc)
        val dl = IntArray(2); decor.getLocationOnScreen(dl)
        offX = downX - loc[0]; offY = downY - loc[1]
        ghost = ImageView(context).apply {
            setImageBitmap(bmp)
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(v: View, o: android.graphics.Outline) { o.setRoundRect(0, 0, v.width, v.height, Ui.dp(context, 24f).toFloat()) }
            }
            elevation = Ui.dp(context, 14f).toFloat()
            x = (loc[0] - dl[0]).toFloat(); y = (loc[1] - dl[1]).toFloat()
            animate().scaleX(1.05f).scaleY(1.05f).setDuration(120).start()
        }
        decor.addView(ghost, FrameLayout.LayoutParams(cell.width, cell.height))
        cell.alpha = 0.22f
        postDelayed(openMenu, menuMs)
    }

    private fun gameCells(): List<View> {
        val out = ArrayList<View>()
        for (i in 0 until childCount) {
            val row = getChildAt(i) as? ViewGroup ?: continue
            for (j in 0 until row.childCount) { val v = row.getChildAt(j); if ((v.tag as? String)?.startsWith("game:") == true) out += v }
        }
        return out
    }

    private fun cellAt(x: Float, y: Float): View? {
        val r = Rect()
        return gameCells().firstOrNull { it.getGlobalVisibleRect(r) && r.contains(x.toInt(), y.toInt()) }
    }

    private fun move(e: MotionEvent) {
        val g = ghost ?: return
        if (menuOn) {
            // Tay chỉ rung nhẹ thì menu vẫn mở; kéo hẳn đi thì đóng menu, chuyển sang đổi chỗ
            if (hypot(e.rawX - downX, e.rawY - downY) < slop * 2.5f) return
            menuOn = false; closeMenu?.invoke(); closeMenu = null; moved = true
        }
        val dl = IntArray(2); ((context as Activity).window.decorView).getLocationOnScreen(dl)
        g.x = e.rawX - offX - dl[0]; g.y = e.rawY - offY - dl[1]
        if (!moved && hypot(e.rawX - downX, e.rawY - downY) > slop) { moved = true; removeCallbacks(openMenu) }
        if (!moved) return
        // Ô gần ngón tay nhất
        var best = curIndex; var bd = Float.MAX_VALUE
        slots.forEachIndexed { i, r -> val d = hypot(r.exactCenterX() - e.rawX, r.exactCenterY() - e.rawY); if (d < bd) { bd = d; best = i } }
        if (best != curIndex) { curIndex = best; dragId?.let { onDragOver?.invoke(it, best) } }
    }

    private fun finish(cancel: Boolean) {
        removeCallbacks(startDrag); removeCallbacks(openMenu)
        val id = dragId; val menu = menuOn
        menuOn = false; closeMenu = null
        ghost?.let { g -> (g.parent as? ViewGroup)?.removeView(g) }
        ghost = null; dragId = null; armed = null
        parent?.requestDisallowInterceptTouchEvent(false)
        if (id != null) {
            if (moved && !cancel) onDrop?.invoke(id) else onDragEnd?.invoke()
            if (!moved && !cancel && !menu) onHold?.invoke(id) // nhả sớm hơn một chút cũng ra menu
        }
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.rawX; downY = e.rawY; dragId = null
                armed = cellAt(e.rawX, e.rawY)
                if (armed != null) postDelayed(startDrag, holdMs)
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragId != null) { move(e); return true }
                if (hypot(e.rawX - downX, e.rawY - downY) > slop) { removeCallbacks(startDrag); armed = null }
            }
            MotionEvent.ACTION_UP -> { if (dragId != null) { finish(false); return true }; removeCallbacks(startDrag); armed = null }
            MotionEvent.ACTION_CANCEL -> { if (dragId != null) finish(true); removeCallbacks(startDrag); armed = null }
        }
        return false
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (dragId == null) return super.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> move(e)
            MotionEvent.ACTION_UP -> finish(false)
            MotionEvent.ACTION_CANCEL -> finish(true)
        }
        return true
    }
}

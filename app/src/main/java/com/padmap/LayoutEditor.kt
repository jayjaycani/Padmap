package com.padmap

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Build
import android.text.InputType
import android.view.Display
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import kotlin.concurrent.thread
import kotlin.math.hypot

/**
 * Bút nổi ✎ trên game. Kéo đi đâu cũng được; kéo xuống dấu X đỏ ở cuối màn hình để ẩn.
 * Bấm vào thì mở trình chỉnh ngay trên game: kéo điểm chạm, thêm nút (một nút nhiều hướng vuốt),
 * gán tổ hợp bằng tay cầm, đổi tên, chia nút theo layout (đá thường, phạt góc, penalty…).
 */
class LayoutEditor(private val ctx: Context) {
    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val prefs = ctx.getSharedPreferences("padmap", Context.MODE_PRIVATE)
    private var floater: View? = null
    private var trash: View? = null
    private var editor: View? = null

    internal fun overlayParams(w: Int, h: Int, touchable: Boolean, focusable: Boolean = false) = WindowManager.LayoutParams(
        w, h,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        (if (focusable) 0 else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            (if (touchable) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE),
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        if (Build.VERSION.SDK_INT >= 28) {
            layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30)
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        if (focusable) softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
        // Lớp phủ cả màn thì phủ luôn sau thanh điều hướng
        if (Build.VERSION.SDK_INT >= 30 && w == WindowManager.LayoutParams.MATCH_PARENT && h == WindowManager.LayoutParams.MATCH_PARENT) fitInsetsTypes = 0
    }

    internal fun realSize(): Pair<Int, Int> {
        val d = (ctx.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager).getDisplay(Display.DEFAULT_DISPLAY)
        val p = android.graphics.Point()
        @Suppress("DEPRECATION") d.getRealSize(p)
        return p.x to p.y
    }

    internal fun toast(s: String) = Toast.makeText(ctx, s, Toast.LENGTH_LONG).show()

    // =====================================================================
    // Bút nổi
    // =====================================================================

    /** Hiện bút nổi. force = người dùng chủ động mở (hiện lại cả khi đã kéo vào X trước đó). */
    @SuppressLint("ClickableViewAccessibility")
    fun showFloater(force: Boolean = false) {
        if (force) prefs.edit().putBoolean("floaterOn", true).apply()
        if (!prefs.getBoolean("floaterOn", true)) return
        if (floater != null || editor != null) return
        val size = Ui.dp(ctx, 52f)
        val v = TextView(ctx).apply {
            text = ""; gravity = Gravity.CENTER
            background = Mascot(Mascot.Mood.SLEEP)
            contentDescription = "Menu PadMap"
        }
        val lp = overlayParams(size, size, true)
        floaterHome(lp, size)
        val slop = ViewConfiguration.get(ctx).scaledTouchSlop
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var dragging = false; var magnet = false
        fun place(x: Int, y: Int) { lp.x = x; lp.y = y; runCatching { wm.updateViewLayout(v, lp) } }
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    floaterTouch = true
                    ui.removeCallbacks(tuck); untuck(v, lp)
                    downX = e.rawX; downY = e.rawY; startX = lp.x; startY = lp.y; dragging = false; magnet = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!dragging && hypot(e.rawX - downX, e.rawY - downY) > slop) { dragging = true; showTrash() }
                    if (dragging) {
                        val fx = startX + (e.rawX - downX).toInt(); val fy = startY + (e.rawY - downY).toInt()
                        val t = trashCenter()
                        // Nam châm: tới gần vòng ✕ thì nút bị hút vào giữa, kéo ra xa thì nhả
                        val near = t != null && hypot(fx + size / 2f - t.first, fy + size / 2f - t.second) < Ui.dp(ctx, 90f)
                        if (near && t != null) {
                            if (!magnet) { magnet = true; v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY) }
                            place((t.first - size / 2f).toInt(), (t.second - size / 2f).toInt())
                        } else { magnet = false; place(fx, fy) }
                        trashHot(magnet)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    floaterTouch = false
                    if (dragging) {
                        if (magnet) {
                            // Thu nhỏ rồi biến mất
                            v.animate().scaleX(0f).scaleY(0f).alpha(0f).setDuration(180).withEndAction {
                                runCatching { wm.removeView(v) }; if (floater === v) floater = null
                                hideTrash()
                            }.start()
                            prefs.edit().putBoolean("floaterOn", false).apply()
                            toast("Đã ẩn nút. Hiện lại: trang trò chơi › Đặt nút.")
                        } else {
                            hideTrash()
                            snapToEdge(v, lp, size)
                        }
                    } else if (e.actionMasked == MotionEvent.ACTION_UP) showMenu(lp, size)
                }
            }
            true
        }
        if (prefs.getBoolean("floaterEdge", false)) ui.postDelayed(tuck, 3000)
        tucked = false
        runCatching { wm.addView(v, lp) }.onSuccess { floater = v; pollStatus(v) }
    }

    /** Chụp bố cục từ menu nút nổi (OverlayService gắn vào). */
    var onCapture: (() -> Unit)? = null
    private var menu: View? = null

    /** Menu của nút nổi: Sửa vị trí nút / Chụp bố cục / Đá AI / Bật-tắt map / Ẩn nút. */
    private fun showMenu(flp: WindowManager.LayoutParams, size: Int) {
        if (menu != null) { closeMenu(); return }
        val s = Bridge.svc
        thread {
            val aiOn = try { s?.auto("status")?.startsWith("Đang tự") == true } catch (_: Throwable) { false }
            ui.post { buildMenu(flp, size, aiOn) }
        }
    }

    private var menuWatch: (() -> Unit)? = null
    private fun closeMenu() { menuWatch?.invoke(); menuWatch = null; menu?.let { runCatching { wm.removeView(it) } }; menu = null }

    private fun buildMenu(flp: WindowManager.LayoutParams, size: Int, aiOn: Boolean) {
        val (sw, sh) = realSize()
        val root = FrameLayout(ctx).apply { setBackgroundColor(Color.argb(90, 0, 0, 0)); setOnClickListener { closeMenu() } }
        val cardW = Ui.dp(ctx, 230f)
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.bg(Ui.CARD, 24f, null, ctx) // không đổ bóng: khung cuộn cắt mất bóng, chỉ còn vệt tối ở bốn góc
            clipToOutline = true
            val p = Ui.dp(ctx, 6f); setPadding(0, p, 0, p); isClickable = true
        }
        fun item(icon: Int, t: String, danger: Boolean = false, act: () -> Unit) = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = Ui.dp(ctx, 48f)
            setPadding(Ui.dp(ctx, 18f), 0, Ui.dp(ctx, 18f), 0)
            addView(android.widget.ImageView(ctx).apply { setImageResource(icon); imageTintList = android.content.res.ColorStateList.valueOf(if (danger) Ui.DANGER else Ui.ACCENT_TEXT) },
                LinearLayout.LayoutParams(Ui.dp(ctx, 21f), Ui.dp(ctx, 21f)).apply { marginEnd = Ui.dp(ctx, 14f) })
            addView(Ui.text(ctx, t, 15f, if (danger) Ui.DANGER else Ui.TEXT, true))
            foreground = Ui.ripple(ctx)
            setOnClickListener { closeMenu(); act() }
        }
        // Đầu menu: trò và layout đang dùng, hai nút xem nhanh
        val hud = OverlayService.instance?.hud; val now = hud?.layout.orEmpty()
        val cfg0 = ConfigStore.load(ctx)
        card.addView(Ui.text(ctx, ConfigStore.activeGame(ctx).name + if (Bridge.running && now.isNotEmpty() && ConfigStore.layoutList(cfg0).size > 1) " · " + ConfigStore.layoutName(cfg0, now) else "", 13f, Ui.MUTED, true).apply {
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(Ui.dp(ctx, 18f), Ui.dp(ctx, 8f), Ui.dp(ctx, 18f), Ui.dp(ctx, 8f)) })
        val quick = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; val p = Ui.dp(ctx, 12f); setPadding(p, 0, p, Ui.dp(ctx, 6f)) }
        fun tile(icon: Int, t: String, on: Boolean, act: () -> Unit) = quick.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; background = Ui.bg(if (on) Ui.ACCENT_SOFT else Ui.CARD2, 16f, null, ctx); foreground = Ui.ripple(ctx, 16f)
            val fg = if (on) Ui.ACCENT_TEXT else Ui.TEXT
            addView(android.widget.ImageView(ctx).apply { setImageResource(icon); imageTintList = android.content.res.ColorStateList.valueOf(fg) }, LinearLayout.LayoutParams(Ui.dp(ctx, 21f), Ui.dp(ctx, 21f)))
            addView(Ui.text(ctx, t, 12.5f, fg, true).apply { includeFontPadding = false; gravity = Gravity.CENTER; setPadding(0, Ui.dp(ctx, 6f), 0, 0) })
            setOnClickListener { closeMenu(); act() }
        }, LinearLayout.LayoutParams(0, Ui.dp(ctx, 60f), 1f).apply { if (quick.childCount > 0) marginStart = Ui.dp(ctx, 8f) })
        val named = hud?.labelsOn() == true
        tile(R.drawable.ic_text, if (named) "Ẩn tên nút" else "Hiện tên nút", named) {
            hud?.setLabels(!named)
            if (!named) toast(if (Bridge.running) "Tên nút hiện cạnh từng nút của game. Chỉnh độ đậm: trang trò chơi › Hiển thị khi chơi." else "Bật map phím thì tên nút mới hiện")
        }
        tile(R.drawable.ic_card, "Bảng phím", false) { showChart(now) }
        card.addView(quick)
        val efb = ConfigStore.isEfootball(ctx) || ConfigStore.activeGame(ctx).name.startsWith("eFootball") // cả bản sao "eFootball 2"
        // eFootball thì chụp ảnh màn cài nút là tự đặt; game khác thì chỉ tay vào từng nút
        if (!efb) card.addView(item(R.drawable.ic_target, "Đặt nút nhanh") { openQuick() })
        card.addView(item(R.drawable.ic_move, "Sửa vị trí nút") { openEditor() })
        if (efb) card.addView(item(R.drawable.ic_camera, "Chụp bố cục") { onCapture?.invoke() ?: toast("Mở từ trang trò chơi › Tự đặt nút") })
        card.addView(item(if (aiOn) R.drawable.ic_stop else if (efb) R.drawable.ic_ball else R.drawable.ic_touch,
            (if (aiOn) "Dừng " else "Bật ") + if (efb) "Đá AI" else "tự bấm") {
            val sv = Bridge.svc ?: run { toast("PadMap chưa kích hoạt"); return@item }
            if (aiOn) thread { val r = try { sv.auto("stop") } catch (e: Throwable) { "Lỗi: $e" }; ui.post { toast(r) } }
            else AutoStart.start(ctx, manual = false, launch = false) { _, r -> toast(r) }
        })
        card.addView(View(ctx).apply { setBackgroundColor(Ui.LINE) }, LinearLayout.LayoutParams(MATCH_PARENT, Ui.dp(ctx, 1f)).apply {
            val m = Ui.dp(ctx, 18f); setMargins(m, Ui.dp(ctx, 4f), m, Ui.dp(ctx, 4f)) })
        card.addView(item(R.drawable.ic_power, if (Bridge.running) "Tắt map phím" else "Bật map phím", danger = Bridge.running) {
            val sv = Bridge.svc ?: run { toast("PadMap chưa kích hoạt"); return@item }
            if (Bridge.running) {
                Bridge.running = false; AutoMap.activeId = null; hud?.reset()
                thread { try { sv.stop() } catch (_: Throwable) {} }; toast("Đã tắt map phím")
            } else {
                Bridge.running = true
                thread { try { sv.setCallback(OverlayService.callback); sv.start(ConfigStore.prepared(ctx)) } catch (_: Throwable) {} }
                toast("Đã bật map phím: ${ConfigStore.activeGame(ctx).name}")
            }
        })
        card.addView(item(R.drawable.ic_eye_off, "Ẩn nút này") {
            floater?.let { runCatching { wm.removeView(it) } }; floater = null
            prefs.edit().putBoolean("floaterOn", false).apply()
            toast("Đã ẩn nút. Hiện lại: trang trò chơi › Đặt nút.")
        })
        val right = flp.x + size / 2 > sw / 2
        val x = if (right) flp.x - cardW - Ui.dp(ctx, 8f) else flp.x + size + Ui.dp(ctx, 8f)
        // Nút nổi nằm thấp thì menu tự nhích lên cho vừa màn
        card.measure(View.MeasureSpec.makeMeasureSpec(cardW, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        val top = flp.y.coerceIn(Ui.dp(ctx, 8f), (sh - card.measuredHeight - Ui.dp(ctx, 8f)).coerceAtLeast(Ui.dp(ctx, 8f)))
        val scroll = ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(card) }
        root.addView(scroll, FrameLayout.LayoutParams(cardW, WRAP_CONTENT).apply { leftMargin = x.coerceAtLeast(0); topMargin = top })
        if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
            card.pivotX = if (right) cardW.toFloat() else 0f; card.pivotY = (flp.y + size / 2 - top).toFloat()
            card.scaleX = .82f; card.scaleY = .82f; card.alpha = 0f
            card.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(150).start()
        }
        val lp = overlayParams(MATCH_PARENT, MATCH_PARENT, true)
        runCatching { wm.addView(root, lp) }.onSuccess { menu = root; menuWatch = watchLeave { closeMenu() } }
    }

    // ----- Xem nhanh bảng phím ngay trong game -----
    private var chart: View? = null
    private var chartWatch: (() -> Unit)? = null
    private fun closeChart() { chartWatch?.invoke(); chartWatch = null; chart?.let { runCatching { wm.removeView(it) } }; chart = null }

    private fun showChart(layoutId: String) {
        closeChart()
        val (sw, sh) = realSize(); val cfg = ConfigStore.load(ctx); val lays = ConfigStore.layoutList(cfg)
        var cur: String? = lays.firstOrNull { it.getString("id") == layoutId }?.getString("id") ?: lays.firstOrNull()?.getString("id")
        val root = FrameLayout(ctx).apply { setBackgroundColor(Color.argb(130, 0, 0, 0)); setOnClickListener { closeChart() } }
        val card = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; background = Ui.bg(Ui.CARD, 24f, null, ctx); isClickable = true; val p = Ui.dp(ctx, 16f); setPadding(p, Ui.dp(ctx, 10f), p, p) }
        val w = minOf(sw - Ui.dp(ctx, 48f), Ui.dp(ctx, 780f)); val wide = w / ctx.resources.displayMetrics.density
        fun fill() {
            card.removeAllViews()
            card.addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                val head: View = if (lays.size > 1) HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(Ui.choices(ctx, lays.map { it.optString("name") }, lays.indexOfFirst { it.getString("id") == cur }.coerceAtLeast(0)) { cur = lays[it].getString("id"); fill() }) }
                    else Ui.text(ctx, "Bảng phím", 17f, Ui.TEXT, true)
                addView(head, Ui.lp(w = 0, weight = 1f))
                addView(Ui.iconButton(ctx, R.drawable.ic_x, "Đóng bảng phím", Ui.MUTED, pad = 12f) { closeChart() })
            }, Ui.lp().apply { bottomMargin = Ui.dp(ctx, 6f) })
            card.addView(KeyChart.view(ctx, cfg, cur, (wide / 175f).toInt().coerceIn(2, 4), small = true))
        }
        fill()
        root.addView(object : ScrollView(ctx) {
            override fun onMeasure(a: Int, b: Int) = super.onMeasure(a, View.MeasureSpec.makeMeasureSpec(sh - Ui.dp(ctx, 28f), View.MeasureSpec.AT_MOST))
        }.apply { isVerticalScrollBarEnabled = false; addView(card) }, FrameLayout.LayoutParams(w, WRAP_CONTENT, Gravity.CENTER))
        runCatching { wm.addView(root, overlayParams(MATCH_PARENT, MATCH_PARENT, true)) }.onSuccess { chart = root; chartWatch = watchLeave { closeChart() } }
    }

    // ----- Chọn một điểm trên game (cho tự đá AI) -----
    private var pickChip: View? = null

    // ----- Chụp bố cục (Button Configuration) -----
    private var capView: View? = null
    private var capWatch: (() -> Unit)? = null

    /** Nút nổi "Chụp bố cục": người dùng mở màn Button Configuration rồi bấm. */
    fun armCapture(onTap: () -> Unit) {
        armChip(R.drawable.ic_camera, "Chụp bố cục") { onTap() }
        toast("Vào Cài đặt nút (Button Configuration) của game, tab Attacking, rồi bấm \"Chụp bố cục\". Không dùng nữa: bấm ✕ hoặc kéo nút xuống vòng ✕.")
    }

    private var chipWatch: (() -> Unit)? = null

    private fun dismissChip(msg: String? = null) {
        chipWatch?.invoke(); chipWatch = null
        pickChip?.let { runCatching { wm.removeView(it) } }; pickChip = null
        hideTrash()
        msg?.let { toast(it) }
    }

    /**
     * Nút nổi tạm (Chụp bố cục, Khoanh vùng): chạm để dùng, ✕ để tắt, kéo được, kéo xuống vòng ✕ để tắt.
     * Tự tắt khi rời game (về PadMap, màn chính, app khác) hoặc sau 10 phút.
     */
    @SuppressLint("ClickableViewAccessibility")
    private fun armChip(icon: Int, name: String, onTap: () -> Unit) {
        dismissChip()
        val chip = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = Ui.bg(Ui.ACCENT, 24f, null, ctx); elevation = Ui.dp(ctx, 6f).toFloat()
        }
        val main = Ui.link(ctx, icon, name, 15.5f, Ui.ON_ACCENT) {}.apply {
            minHeight = Ui.dp(ctx, 48f); setPadding(Ui.dp(ctx, 18f), 0, Ui.dp(ctx, 12f), 0)
        }
        val close = Ui.iconButton(ctx, R.drawable.ic_x, "Tắt nút $name", Ui.ON_ACCENT, Color.argb(38, 0, 0, 0), 32f, 9f) { dismissChip("Đã tắt nút $name") }
        chip.addView(main)
        chip.addView(close, LinearLayout.LayoutParams(Ui.dp(ctx, 32f), Ui.dp(ctx, 32f)).apply { marginEnd = Ui.dp(ctx, 8f) })
        val (sw, _) = realSize()
        val lp = overlayParams(WRAP_CONTENT, WRAP_CONTENT, true).apply { x = sw / 2 - Ui.dp(ctx, 100f); y = Ui.dp(ctx, 64f) }
        val slop = ViewConfiguration.get(ctx).scaledTouchSlop
        var dx = 0f; var dy = 0f; var sx = 0; var sy = 0; var drag = false; var magnet = false
        main.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { dx = e.rawX; dy = e.rawY; sx = lp.x; sy = lp.y; drag = false; magnet = false }
                MotionEvent.ACTION_MOVE -> {
                    if (!drag && hypot(e.rawX - dx, e.rawY - dy) > slop) { drag = true; showTrash() }
                    if (drag) {
                        lp.x = sx + (e.rawX - dx).toInt(); lp.y = sy + (e.rawY - dy).toInt()
                        val t = trashCenter()
                        val near = t != null && hypot(lp.x + chip.width / 2f - t.first, lp.y + chip.height / 2f - t.second) < Ui.dp(ctx, 100f)
                        if (near != magnet) { magnet = near; if (near) chip.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY) }
                        trashHot(magnet); runCatching { wm.updateViewLayout(chip, lp) }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (drag) { if (magnet) dismissChip("Đã tắt nút $name") else hideTrash() }
                    else if (e.actionMasked == MotionEvent.ACTION_UP) { dismissChip(); onTap() }
                }
            }
            true
        }
        runCatching { wm.addView(chip, lp) }.onSuccess { pickChip = chip; chipWatch = watchLeave { dismissChip("Đã tắt nút $name vì bạn đã rời game") } }
    }

    /**
     * Theo dõi app đang mở: app game đầu tiên thấy được coi là "game"; khi người dùng rời sang PadMap,
     * màn hình chính hay app khác thì gọi onLeave (1 lần). Cũng gọi sau 10 phút. Trả về hàm hủy theo dõi.
     */
    fun watchLeave(onLeave: () -> Unit): () -> Unit {
        var alive = true
        val start = System.currentTimeMillis()
        thread {
            var game: String? = null
            while (alive) {
                Thread.sleep(1500)
                if (!alive) break
                val fg = try { Bridge.svc?.auto("fg") } catch (_: Throwable) { null } ?: continue
                if (fg.isEmpty() || fg == "off" || fg == "shade" || fg == "com.android.systemui" || fg.contains(' ')) continue
                val left = if (fg.startsWith(ctx.packageName)) game != null || System.currentTimeMillis() - start > 8000
                    else if (game == null) { game = fg; false } else fg != game
                if (left || System.currentTimeMillis() - start > 10 * 60_000) { alive = false; ui.post { onLeave() } }
            }
        }
        return { alive = false }
    }

    /** Hiện kết quả: vẽ vòng lên đúng chỗ đã nhận, hỏi lưu vào đâu. */
    fun showCapture(shotW: Int, shotH: Int, found: List<LayoutCapture.Found>, err: String?, onChoice: (Int) -> Unit) {
        capView?.let { runCatching { wm.removeView(it) } }
        val (sw, sh) = realSize()
        val kx = sw.toFloat() / shotW; val ky = sh.toFloat() / shotH
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = Ui.dp(ctx, 3f).toFloat(); color = Ui.ACCENT }
        val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = Ui.dp(ctx, 14f).toFloat(); textAlign = Paint.Align.CENTER
            typeface = Ui.font(ctx, 700); setShadowLayer(6f, 0f, 1f, Color.BLACK) }
        val root = object : FrameLayout(ctx) {
            init { setWillNotDraw(false); setBackgroundColor(Color.argb(120, 0, 0, 0)) }
            override fun onDraw(c: Canvas) {
                super.onDraw(c)
                for (f in found) {
                    val x = f.x * kx; val y = f.y * ky; val r = maxOf(f.r * ky, Ui.dp(ctx, 18f).toFloat())
                    c.drawCircle(x, y, r, ring)
                    c.drawText(when (f.key) { "pass" -> "Chuyền"; "through" -> "Chọc khe"; "shoot" -> "Sút"; "dash" -> "Dash"; else -> "Joystick" }, x, y - r - Ui.dp(ctx, 6f), txt)
                }
            }
        }
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val p = Ui.dp(ctx, 16f); setPadding(p, p, p, p)
            background = Ui.bg(Ui.CARD, 26f, null, ctx)
        }
        card.addView(Ui.text(ctx, if (err == null) "Đã nhận ${found.size} nút" else "Chưa nhận đủ", 17f, Ui.TEXT, true))
        card.addView(Ui.text(ctx, err ?: "Vòng cam là chỗ PadMap sẽ chạm. Đúng rồi thì chọn nơi lưu:", 14f, Ui.TEXT)
            .apply { setPadding(0, Ui.dp(ctx, 6f), 0, Ui.dp(ctx, 10f)) })
        fun btn(t: String, primary: Boolean, code: Int) = card.addView(Ui.button(ctx, t, primary) {
            capWatch?.invoke(); capWatch = null
            runCatching { wm.removeView(root) }; capView = null; onChoice(code)
        }, Ui.lp(top = Ui.dp(ctx, 6f)))
        if (err == null) {
            btn("Ghi vào bộ \"${ConfigStore.activeGame(ctx).name}\"", true, 1)
            btn("Lưu thành trò mới", false, 2)
        }
        btn("Chụp lại", err != null, 3)
        btn("Hủy", false, 0)
        root.addView(card, FrameLayout.LayoutParams(minOf(Ui.dp(ctx, 380f), (sw * 0.9f).toInt()), WRAP_CONTENT, Gravity.CENTER))
        runCatching { wm.addView(root, overlayParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, true)) }
            .onSuccess { capView = root; capWatch = watchLeave { capView?.let { runCatching { wm.removeView(it) } }; capView = null } }
    }

    /** Hiện nút nổi "Khoanh vùng": người dùng mở tới đúng màn rồi bấm nó, sau đó kéo khung quanh thứ cần nhận ra. */
    fun armPicker(onPick: (Float, Float, Float, Float) -> Unit) {
        armChip(R.drawable.ic_crop, "Khoanh vùng") {
            val rect = android.graphics.RectF()
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = Ui.dp(ctx, 2f).toFloat(); color = Ui.ACCENT }
            var sx = 0f; var sy = 0f
            val catcher = object : FrameLayout(ctx) {
                init { setWillNotDraw(false) }
                override fun onDraw(c: Canvas) { super.onDraw(c); if (!rect.isEmpty) c.drawRect(rect, paint) }
            }
            catcher.setBackgroundColor(Color.argb(30, 0, 0, 0))
            catcher.addView(Ui.text(ctx, "Kéo một khung ôm sát thứ cần nhận ra (nút, dấu tích, chữ…)", 16f, Color.WHITE, true).apply {
                setShadowLayer(6f, 0f, 1f, Color.BLACK)
            }, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = Ui.dp(ctx, 40f) })
            var stopCatch: (() -> Unit)? = null
            catcher.setOnTouchListener { v, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { sx = e.x; sy = e.y; rect.setEmpty() }
                    MotionEvent.ACTION_MOVE -> { rect.set(minOf(sx, e.x), minOf(sy, e.y), maxOf(sx, e.x), maxOf(sy, e.y)); v.invalidate() }
                    MotionEvent.ACTION_UP -> {
                        val (sw, sh) = realSize()
                        val off = IntArray(2).also { v.getLocationOnScreen(it) }
                        var l = minOf(sx, e.x) + off[0]; var t = minOf(sy, e.y) + off[1]
                        var r = maxOf(sx, e.x) + off[0]; var b = maxOf(sy, e.y) + off[1]
                        val min = Ui.dp(ctx, 24f)
                        if (r - l < min) { val c = (l + r) / 2; l = c - min; r = c + min } // chỉ chạm: lấy ô nhỏ quanh chỗ chạm
                        if (b - t < min) { val c = (t + b) / 2; t = c - min; b = c + min }
                        stopCatch?.invoke(); runCatching { wm.removeView(catcher) }
                        onPick(l / sw, t / sh, (r - l) / sw, (b - t) / sh)
                    }
                }
                true
            }
            runCatching { wm.addView(catcher, overlayParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, true)) }
                .onSuccess { stopCatch = watchLeave { runCatching { wm.removeView(catcher) } } }
        }
        toast("Mở game tới màn cần nhận ra, rồi bấm \"Khoanh vùng\". Không dùng nữa: bấm ✕.")
    }

    private val ui = android.os.Handler(android.os.Looper.getMainLooper())

    private var batAt = 0L; private var batWarned = 101
    /** Pin tay cầm yếu thì nhắc trong game: một lần ở 15%, một lần ở 5%. */
    private fun lowBattery() {
        val now = System.currentTimeMillis(); if (now - batAt < 60_000 || !Bridge.running) return
        batAt = now
        val b = PadLabel.device()?.let { PadLabel.battery(it) } ?: return
        if (b > 20) { batWarned = 101; return }
        val step = if (b <= 5) 5 else if (b <= 15) 15 else return
        if (step < batWarned) { batWarned = step; ui.post { toast("Pin tay cầm còn $b%") } }
    }

    private fun pollStatus(v: TextView) {
        val r = object : Runnable {
            override fun run() {
                if (floater !== v) return
                keepFloaterOnScreen(v)
                val s = Bridge.svc
                thread {
                    val st = if (s == null || !Bridge.running) "stopped" else try { s.status() } catch (_: Throwable) { "stopped" }
                    // Chỉ hiện nút nổi trong game của bộ phím đang dùng (ẩn ở màn chính, trong PadMap, app khác)
                    val away = GameApps.away(ctx)
                    lowBattery()
                    ui.post {
                        if (menu == null) v.visibility = if (away) View.GONE else View.VISIBLE
                        if (menu == null && chart == null && editor == null) (v.layoutParams as? WindowManager.LayoutParams)?.let { quick.nudge(it.x, it.y, v.width, away) }
                        val mood = when (st) { "running" -> Mascot.Mood.HAPPY; "waiting" -> Mascot.Mood.SAD; else -> Mascot.Mood.SLEEP }
                        val cur = v.background as? Mascot
                        if (cur == null || cur.mood != mood) v.background = Mascot(mood)
                    }
                }
                ui.postDelayed(this, 2000)
            }
        }
        ui.post(r)
    }

    fun hideAll() {
        closeMenu(); closeChart(); dismissChip(); quick.hideNudge(); if (quick.open) quick.close(false)
        floater?.let { runCatching { wm.removeView(it) } }; floater = null
        hideTrash()
        editor?.let { runCatching { wm.removeView(it) } }; editor = null
    }

    // ----- Dấu X đỏ ở cuối màn hình: thả bút vào đây để ẩn -----

    private var trashLp: WindowManager.LayoutParams? = null
    private var trashIsHot = false

    private var trashHotK = 0f
    private var trashAnim: android.animation.ValueAnimator? = null

    /** Vòng ✕ mảnh kiểu bong bóng chat: hiện khi kéo nút ✎, phóng to khi nút tới gần. */
    private fun showTrash() {
        if (trash != null) return
        val (sw, sh) = realSize()
        val win = Ui.dp(ctx, 120f)
        val v = object : View(ctx) {
            val fill = Paint(Paint.ANTI_ALIAS_FLAG)
            val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = Ui.dp(ctx, 1.5f).toFloat() }
            val cross = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; strokeWidth = Ui.dp(ctx, 2f).toFloat(); strokeCap = Paint.Cap.ROUND }
            override fun onDraw(c: Canvas) {
                val cx = width / 2f; val cy = height / 2f
                val r = Ui.dp(ctx, 26f) * (1f + 0.35f * trashHotK)
                fill.color = Color.argb((60 + 90 * trashHotK).toInt(), 20, 20, 24)
                c.drawCircle(cx, cy, r, fill)
                ring.alpha = (170 + 85 * trashHotK).toInt()
                c.drawCircle(cx, cy, r, ring)
                val k = r * 0.30f
                c.drawLine(cx - k, cy - k, cx + k, cy + k, cross); c.drawLine(cx + k, cy - k, cx - k, cy + k, cross)
            }
        }
        v.alpha = 0f; v.translationY = Ui.dp(ctx, 30f).toFloat()
        val lp = overlayParams(win, win, false).apply { x = (sw - win) / 2; y = sh - win - Ui.dp(ctx, 24f) }
        trashLp = lp; trashIsHot = false; trashHotK = 0f
        runCatching { wm.addView(v, lp) }.onSuccess { trash = v; v.animate().alpha(1f).translationY(0f).setDuration(160).start() }
    }

    private fun trashCenter(): Pair<Float, Float>? {
        val t = trashLp ?: return null
        val win = Ui.dp(ctx, 120f)
        return (t.x + win / 2f) to (t.y + win / 2f)
    }

    private fun trashHot(hot: Boolean) {
        if (hot == trashIsHot) return
        trashIsHot = hot
        trashAnim?.cancel()
        trashAnim = android.animation.ValueAnimator.ofFloat(trashHotK, if (hot) 1f else 0f).apply {
            duration = 140; addUpdateListener { trashHotK = it.animatedValue as Float; trash?.invalidate() }; start()
        }
    }

    private fun overTrash(lp: WindowManager.LayoutParams, size: Int): Boolean = trashIsHot

    private fun hideTrash() {
        val v = trash ?: return
        trash = null; trashLp = null
        v.animate().alpha(0f).translationY(Ui.dp(ctx, 30f).toFloat()).setDuration(140)
            .withEndAction { runCatching { wm.removeView(v) } }.start()
    }

    /** Thả nút ở chỗ khác: tự trượt dính vào mép trái/phải, vài giây không dùng thì thụt vào một nửa và mờ đi. */
    /** Vị trí nút ✎ theo cạnh (trái/phải) + tỉ lệ chiều cao: xoay màn vẫn nằm trong màn. */
    private fun floaterHome(lp: WindowManager.LayoutParams, size: Int) {
        val (sw, sh) = realSize()
        val right = prefs.getBoolean("floaterRight", false)
        val fy = prefs.getFloat("floaterYF", 0.3f)
        lp.x = if (right) sw - size else 0
        lp.y = (fy * sh).toInt().coerceIn(Ui.dp(ctx, 24f), maxOf(Ui.dp(ctx, 24f), sh - size - Ui.dp(ctx, 24f)))
    }

    /** Nút ✎ lọt ra ngoài màn (vd sau khi xoay) thì đưa về mép. */
    private var floaterTouch = false
    private fun keepFloaterOnScreen(v: View) {
        if (floaterTouch) return
        val lp = v.layoutParams as? WindowManager.LayoutParams ?: return
        val (sw, sh) = realSize()
        val size = v.width.takeIf { it > 0 } ?: Ui.dp(ctx, 52f)
        val out = lp.x < -size / 2 - 2 || lp.x > sw - size / 2 + 2 || lp.y < 0 || lp.y > sh - size ||
            (lp.x > size && lp.x < sw - size * 2) // nằm lửng giữa màn do toạ độ của chiều cũ
        if (out) { tucked = false; v.alpha = 1f; floaterHome(lp, size); runCatching { wm.updateViewLayout(v, lp) }; ui.removeCallbacks(tuck); ui.postDelayed(tuck, 3000) }
    }

    private fun snapToEdge(v: View, lp: WindowManager.LayoutParams, size: Int) {
        val (sw, sh) = realSize()
        val toX = if (lp.x + size / 2 < sw / 2) 0 else sw - size
        val y = lp.y.coerceIn(Ui.dp(ctx, 24f), sh - size - Ui.dp(ctx, 24f))
        prefs.edit().putBoolean("floaterRight", toX > 0).putFloat("floaterYF", y.toFloat() / sh).apply()
        android.animation.ValueAnimator.ofInt(lp.x, toX).apply {
            duration = 220; interpolator = android.view.animation.OvershootInterpolator(1.2f)
            addUpdateListener { lp.x = it.animatedValue as Int; lp.y = y; runCatching { wm.updateViewLayout(v, lp) } }
            start()
        }
        prefs.edit().putInt("floaterX", toX).putInt("floaterY", y).putBoolean("floaterEdge", true).apply()
        ui.removeCallbacks(tuck); ui.postDelayed(tuck, 3000)
    }

    private var tucked = false
    private val tuck = Runnable {
        val v = floater ?: return@Runnable
        val lp = v.layoutParams as? WindowManager.LayoutParams ?: return@Runnable
        if (editor != null || tucked) return@Runnable
        val (sw, _) = realSize()
        val size = v.width.takeIf { it > 0 } ?: Ui.dp(ctx, 52f)
        val toX = if (lp.x + size / 2 < sw / 2) -size / 2 else sw - size / 2
        tucked = true
        android.animation.ValueAnimator.ofInt(lp.x, toX).apply {
            duration = 250; addUpdateListener { lp.x = it.animatedValue as Int; runCatching { wm.updateViewLayout(v, lp) } }; start()
        }
        v.animate().alpha(0.45f).setDuration(250).start()
    }

    /** Chạm vào nút đang thụt: trồi ra lại. */
    private fun untuck(v: View, lp: WindowManager.LayoutParams) {
        if (!tucked) return
        tucked = false
        val (sw, _) = realSize()
        val size = v.width.takeIf { it > 0 } ?: Ui.dp(ctx, 52f)
        lp.x = if (lp.x < sw / 2) 0 else sw - size
        runCatching { wm.updateViewLayout(v, lp) }
        v.alpha = 1f
    }

    // =====================================================================
    // Trình chỉnh trên game
    // =====================================================================

    private class Pt(val key: String, val label: String, val linkTo: String?) {
        /** Các thao tác bắt đầu ở điểm này (trỏ thẳng vào cấu hình, chỉnh là đổi luôn). */
        val acts = ArrayList<JSONObject>()
        /** Số thứ tự nếu là chỗ chạm 2, 3… của kiểu bấm lần lượt. */
        var no = 0
    }

    /** Thông số chỉnh được của một điểm đặc biệt. */
    private class Param(val key: String, val name: String, val min: Double, val max: Double, val step: Double,
                        val unit: String, val def: Double)

    private val params = mapOf(
        "joystick" to listOf(
            Param("joystickRadius", "Biên độ", 0.05, 0.30, 0.01, "%", 0.16),
            Param("joySmoothMs", "Độ mượt", 0.0, 200.0, 10.0, "ms", 60.0),
            Param("deadzone", "Vùng chết", 0.05, 0.40, 0.01, "%", 0.15),
            Param("joyReleaseMag", "Dừng gọn khi buông (0 = tắt)", 0.0, 0.8, 0.05, "%", 0.5),
            Param("joyCurve", "Độ nhạy khi đẩy nhẹ (cao = bớt nhạy)", 1.0, 2.0, 0.05, "x", 1.3),
        ),
        "dash" to listOf(
            Param("flickDist", "Độ dài flick (cần phải)", 0.05, 0.40, 0.01, "%", 0.20),
            Param("flickTimeMs", "Thời gian flick", 20.0, 300.0, 10.0, "ms", 120.0),
            Param("rDragRadius", "Cần phải giữ: độ dài kéo từ nút Dash", 0.05, 0.35, 0.01, "%", 0.15),
            Param("rDragDelayMs", "Cần phải: đẩy chậm hơn mức này = kéo giữ", 30.0, 200.0, 10.0, "ms", 70.0),
        ),
        "aim" to listOf(
            Param("aimRadiusX", "Biên độ ngang", 0.05, 0.50, 0.01, "%", 0.30),
            Param("aimRadiusY", "Biên độ dọc", 0.10, 0.70, 0.01, "%", 0.45),
            Param("cursorSpeed", "Tốc độ con trỏ", 0.3, 4.0, 0.1, "x", 1.5),
        ),
        "pen" to listOf(
            Param("penRadiusX", "Biên độ ngang", 0.10, 0.70, 0.01, "%", 0.30),
            Param("penRadiusY", "Biên độ dọc", 0.10, 0.80, 0.01, "%", 0.50),
            Param("penFlickExtra", "Đoạn lướt khi thả", 0.0, 0.40, 0.01, "%", 0.15),
            Param("penReleaseRatio", "Độ nhạy buông cần", 0.2, 0.9, 0.05, "x", 0.6),
        ),
    )

    /** Điểm cố định: không đổi tên / thêm hướng / xóa. */
    private val fixedKeys = setOf("joystick", "dash", "aim", "pen")

    private val dirs = listOf("tap" to "Chạm / giữ", "up" to "Vuốt lên ↑", "down" to "Vuốt xuống ↓",
        "left" to "Vuốt trái ←", "right" to "Vuốt phải →", "to" to "Vuốt A → B", "path" to "Vẽ đường vuốt",
        "aim" to "Giữ + gạt cần phải để ngắm", "look" to "Xoay camera bằng cần phải")
    private fun dirName(d: String) = dirs.firstOrNull { it.first == d }?.second ?: d

    private lateinit var cfg: JSONObject
    /** Layout đang xem: null = tất cả. */
    private var tab: String? = null
    private var selected: String? = null
    private var pts: List<Pt> = emptyList()
    private var pausedMapping = false
    /** Bản đang chỉnh dở khi màn chỉnh bị đóng tự động (xoay dọc, tắt màn hình). */
    private var draft: JSONObject? = null
    private val pad = PadCapture()

    private lateinit var canvasView: View
    private lateinit var panel: ScrollView
    private lateinit var panelBox: LinearLayout
    private lateinit var tabsBox: LinearLayout
    private lateinit var modal: FrameLayout

    private fun pos(): JSONObject = cfg.optJSONObject("pos") ?: JSONObject().also { cfg.put("pos", it) }
    private fun fx(k: String) = pos().optJSONArray(k)?.optDouble(0, 0.5)?.toFloat() ?: 0.5f
    private fun fy(k: String) = pos().optJSONArray(k)?.optDouble(1, 0.5)?.toFloat() ?: 0.5f
    private fun setPos(k: String, x: Float, y: Float) =
        pos().put(k, JSONArray(listOf(Math.round(x * 1000) / 1000.0, Math.round(y * 1000) / 1000.0)))

    private fun sizes(): JSONObject = cfg.optJSONObject("sizes") ?: JSONObject().also { cfg.put("sizes", it) }
    private fun sizeOf(k: String) = (cfg.optJSONObject("sizes")?.optDouble(k, 1.0) ?: 1.0).toFloat()
    /** Giá trị mặc định của một thông số (theo bộ mặc định của trò). */
    private fun defOf(key: String, fallback: Double) = JSONObject(ConfigStore.defaultText(ctx)).optDouble(key, fallback)

    private fun allActs(): List<JSONObject> = ConfigStore.actions(cfg).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }

    /** Layout mở sẵn: layout đầu tiên (↑), hoặc "Tất cả" khi trò chưa có layout. */
    private fun defaultTab(): String? = ConfigStore.layoutList(cfg).firstOrNull()?.getString("id")

    // ----- Áp dụng thay đổi cho các bản anh em ở layout khác -----
    private val applyTo = HashSet<String>()
    private var applyFor: String? = null
    private fun sibs(a: JSONObject) = ConfigStore.siblings(cfg, a).filter { it.optString("mode") in applyTo }
    private fun propagate(a: JSONObject, f: (JSONObject) -> Unit) { for (x in sibs(a)) f(x) }
    /** Điểm của các bản anh em (để kéo vị trí theo). */
    private fun sibPoints(k: String): Set<String> =
        pts.firstOrNull { it.key == k }?.acts?.flatMap { sibs(it) }?.mapNotNull { it.optString("at").ifEmpty { null } }?.toSet() ?: emptySet()

    private fun visible(a: JSONObject): Boolean {
        val t = tab ?: return true
        val m = a.optString("mode", "all")
        return m == "all" || m == t
    }

    /** Các điểm hiện ở layout đang xem. */
    private fun buildPoints(): List<Pt> {
        val p = pos()
        val order = LinkedHashMap<String, Pt>()
        fun add(k: String, link: String? = null): Pt? {
            if (!p.has(k)) return null
            return order.getOrPut(k) { Pt(k, ConfigStore.pointName(cfg, k), link) }
        }
        add("joystick")
        for (a in allActs()) {
            if (!visible(a)) continue
            val at = a.optString("at"); if (at.isEmpty()) continue
            val to = a.optString("to").takeIf { a.optString("dir") == "to" && it.isNotEmpty() }
            val pt = order[at] ?: add(at, to) ?: continue
            pt.acts.add(a)
            if (to != null) add(to)
            if (a.optString("press") == "seq") a.optJSONArray("seq")?.let { q -> for (i in 0 until q.length()) if (p.has(q.getString(i)))
                order[q.getString(i)] = Pt(q.getString(i), "${ConfigStore.pointName(cfg, at)} chỗ ${i + 2}", null).also { it.no = i + 2 } }
        }
        // Mũi tên A -> B: điểm A có thể đã được thêm trước khi biết điểm B
        val links = allActs().filter { visible(it) && it.optString("dir") == "to" }.associate { it.optString("at") to it.optString("to") }
        val out = order.values.map { pt -> if (pt.linkTo == null && links[pt.key] != null) Pt(pt.key, pt.label, links[pt.key]).also { it.acts.addAll(pt.acts) } else pt }
            .toMutableList()
        if (tab == null || tab == "corner") add("aim")?.let { if (out.none { o -> o.key == "aim" }) out.add(it) }
        if (tab == null || tab == "penalty") add("pen")?.let { if (out.none { o -> o.key == "pen" }) out.add(it) }
        return out
    }

    /** Nút tay cầm chính của một chấm (ưu tiên thao tác chạm). null = chưa gán gì. */
    private fun keyOf(p: Pt): String? {
        when (p.key) { "joystick" -> return "L"; "aim", "pen" -> return "R" }
        if (p.no > 0) return p.no.toString()
        if (p.acts.isEmpty()) return if (pts.any { it.linkTo == p.key }) "B" else null
        if (p.acts.any { it.optString("dir") == "look" }) return "R"
        val a = p.acts.firstOrNull { it.optString("dir", "tap") in setOf("tap", "aim") && ConfigStore.combos(it).isNotEmpty() }
            ?: p.acts.firstOrNull { ConfigStore.combos(it).isNotEmpty() } ?: return null
        return shortKey(ConfigStore.combos(a).first())
    }
    /** Tên ngắn để ghi trong chấm: D-pad chỉ còn mũi tên. */
    private fun shortKey(combo: String) = ConfigStore.pretty(combo).replace("D-pad ", "").replace(" + ", "+")

    /** Thứ co giãn được bằng 2 ngón ở điểm [k]: (đối tượng, khóa, giá trị gốc) + khoảng cho phép. */
    private fun pinchTargets(k: String): Pair<List<Triple<JSONObject, String, Double>>, Pair<Double, Double>> {
        fun c(key: String, def: Double) = Triple(cfg, key, cfg.optDouble(key, def))
        return when (k) {
            "joystick" -> listOf(c("joystickRadius", 0.16)) to (0.05 to 0.30)
            "aim" -> listOf(c("aimRadiusX", 0.3), c("aimRadiusY", 0.45)) to (0.05 to 0.70)
            "pen" -> listOf(c("penRadiusX", 0.3), c("penRadiusY", 0.5)) to (0.10 to 0.80)
            "dash" -> (if (ConfigStore.hasFlick(cfg)) listOf(c("flickDist", 0.2)) else emptyList()) to (0.05 to 0.40)
            else -> {
                val g = cfg.optDouble("swipeDist", 0.12)
                // Cả cụm hướng vuốt của điểm này cùng co giãn
                val swipes = (pts.firstOrNull { it.key == k }?.acts ?: emptyList<JSONObject>())
                    .filter { it.optString("dir", "tap") in setOf("up", "down", "left", "right", "aim", "look") }
                    .map { Triple(it, "dist", it.optDouble("dist", when (it.optString("dir")) { "look" -> 0.22; "aim" -> 0.14; else -> g })) }
                // Nút chỉ chạm (không có mũi tên): 2 ngón co giãn vòng tròn
                if (swipes.isEmpty()) listOf(Triple(sizes(), k, sizeOf(k).toDouble())) to (0.5 to 3.0)
                else swipes to (0.03 to 0.40)
            }
        }
    }

    private fun refresh() {
        pts = buildPoints()
        if (selected != null && pts.none { it.key == selected }) hidePanel()
        renderTabs()
        selected?.let { k -> pts.firstOrNull { it.key == k }?.let { showPanel(it) } }
        canvasView.invalidate()
    }

    // ----- Mở / đóng -----

    @SuppressLint("ClickableViewAccessibility")
    internal fun openEditor() {
        if (editor != null) return
        realSize().let { (w, h) ->
            if (w < h) { toast("Mở game (màn hình ngang) rồi bấm nút tay cầm nổi để chỉnh"); return }
        }
        floater?.let { runCatching { wm.removeView(it) } }; floater = null
        withShot("Đang mở màn chỉnh…") { shot = it; openCanvas() }
    }

    /** Chụp màn game trước khi phủ lớp chỉnh, để kính lúp phóng to đúng nút của game. Chụp chậm quá thì đi tiếp, không có lúp. */
    private fun withShot(msg: String, then: (android.graphics.Bitmap?) -> Unit) {
        OverlayService.instance?.hud?.hideAll(); quick.hideNudge()
        val sv = Bridge.svc
        if (sv == null) { then(null); return }
        // Báo ngay là đang mở; dòng này nằm dưới thanh công cụ nên không lẫn vào ảnh kính lúp
        val wait = Ui.text(ctx, msg, 14.5f, Ui.TEXT, true).apply { background = Ui.bg(Ui.CARD, 100f, null, ctx); includeFontPadding = false; setPadding(Ui.dp(ctx, 18f), Ui.dp(ctx, 11f), Ui.dp(ctx, 18f), Ui.dp(ctx, 11f)) }
        runCatching { wm.addView(wait, overlayParams(WRAP_CONTENT, WRAP_CONTENT, false).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = Ui.dp(ctx, 22f) }) }
        var gone = false
        fun go(b: android.graphics.Bitmap?) { if (!gone) { gone = true; runCatching { wm.removeView(wait) }; then(b) } }
        ui.postDelayed({ go(null) }, 1200)
        thread {
            Thread.sleep(90)
            val b = try { sv.auto("shot").takeIf { it.length > 100 }?.let { val by = android.util.Base64.decode(it, android.util.Base64.DEFAULT); android.graphics.BitmapFactory.decodeByteArray(by, 0, by.size) } } catch (_: Throwable) { null }
            ui.post { go(b) }
        }
    }

    // ----- Đặt nút nhanh -----
    internal val quick by lazy { QuickPlace(ctx, this) }

    /** Mở ngay (đang ở trong trận). */
    internal fun openQuick() {
        if (editor != null || quick.open) return
        val (w, h) = realSize()
        if (w < h) { toast("Vào trận (màn hình ngang) rồi bấm Đặt nút nhanh"); return }
        floater?.let { runCatching { wm.removeView(it) } }; floater = null
        withShot("Đang mở…") { quick.start(it) }
    }

    /** Từ trang trò chơi: hiện nút nổi, vào trận rồi bấm. */
    fun armQuick() {
        armChip(R.drawable.ic_target, "Đặt nút nhanh") { openQuick() }
        toast("Vào trận rồi bấm \"Đặt nút nhanh\". Không dùng nữa: bấm ✕.")
    }

    /** Ảnh màn game lúc mở màn chỉnh (cho kính lúp), null nếu không chụp được. */
    private var shot: android.graphics.Bitmap? = null

    // ----- Hoàn tác: mỗi lần chạm xuống thì ghi lại bản trước nếu có thay đổi -----
    private val undos = ArrayList<String>()
    private var snap = ""
    private var undoBtn: View? = null
    private fun checkpoint() {
        val now = cfg.toString()
        if (now != snap) { undos.add(snap); if (undos.size > 40) undos.removeAt(0); snap = now }
    }
    private fun showUndo() { undoBtn?.alpha = if (undos.isNotEmpty() || cfg.toString() != snap) 1f else .35f }
    private fun undoLast() {
        checkpoint()
        if (undos.isEmpty()) { toast("Chưa có gì để hoàn tác"); return }
        snap = undos.removeAt(undos.size - 1); cfg = JSONObject(snap)
        val k = selected; hidePanel(); if (tab != null && ConfigStore.layoutList(cfg).none { it.getString("id") == tab }) tab = defaultTab()
        refresh(); pts.firstOrNull { it.key == k }?.let { showPanel(it); canvasView.invalidate() }
        showUndo()
    }

    // ----- Tay cầm trong màn chỉnh: bấm nút nào nhảy tới chấm nút đó, D-pad nhích từng chút -----
    private var nudgeDir: String? = null
    private val nudgeTick = object : Runnable { override fun run() { nudge(); if (nudgeDir != null) ui.postDelayed(this, 45) } }
    private fun nudge() {
        val k = selected ?: return; val d = nudgeDir ?: return; val (sw, sh) = realSize()
        val dx = when (d) { "dleft" -> -2f; "dright" -> 2f; else -> 0f }; val dy = when (d) { "dup" -> -2f; "ddown" -> 2f; else -> 0f }
        val nx = (Math.round(fx(k) * sw) + dx) / sw; val ny = (Math.round(fy(k) * sh) + dy) / sh
        pos().put(k, JSONArray(listOf(Math.round(nx.coerceIn(0f, 1f) * 10000) / 10000.0, Math.round(ny.coerceIn(0f, 1f) * 10000) / 10000.0)))
        if (k == applyFor) for (sk in sibPoints(k)) pos().put(sk, JSONArray(pos().getJSONArray(k).toString()))
        canvasView.invalidate(); showUndo()
    }
    private fun padPressed(n: String) {
        if (pad.onCombo != null || modal.visibility == View.VISIBLE) return
        if (n in dpadKeys) {
            if (selected != null) { nudgeDir = n; nudge(); ui.removeCallbacks(nudgeTick); ui.postDelayed(nudgeTick, 350) }
            else ConfigStore.layoutList(cfg).firstOrNull { it.optString("key") == n }?.let { tab = it.getString("id"); refresh() }
            return
        }
        val combo = pad.heldWith(n)?.let { "$it+$n" }
        fun find(c: String) = pts.firstOrNull { p -> p.acts.any { c in ConfigStore.combos(it) } }
        (combo?.let { find(it) } ?: find(n))?.let { selected = it.key; showPanel(it); canvasView.invalidate() }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun openCanvas() {
        if (editor != null) return
        // Tạm dừng map phím: để tay cầm gửi nút cho trình chỉnh (gán tổ hợp) và không chạm nhầm vào game
        val s = Bridge.svc
        if (Bridge.running && s != null) {
            pausedMapping = true; Bridge.running = false
            thread { try { s.stop() } catch (_: Throwable) {} }
        }
        val d = draft; draft = null
        if (d != null) { cfg = d; toast("Đã mở lại bản đang chỉnh dở") }
        else { cfg = ConfigStore.load(ctx); cfg.put("pos", ConfigStore.fitPos(ctx, cfg)) }
        tab = defaultTab(); selected = null; applyTo.clear(); applyFor = null
        snap = cfg.toString(); undos.clear(); nudgeDir = null
        pad.onPress = { padPressed(it) }
        pad.onRelease = { if (it == nudgeDir) { nudgeDir = null; ui.removeCallbacks(nudgeTick) } }
        val (sw, sh) = realSize()
        val portrait = sw < sh
        // Màn to (tablet) thì vòng tròn to theo, cho khớp cỡ nút trong game
        val shortDp = minOf(sw, sh) / ctx.resources.displayMetrics.density
        val dot = Ui.dp(ctx, 26f) * (shortDp / 400f).coerceIn(1f, 1.8f)

        canvasView = object : View(ctx) {
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(178, 255, 122, 26) }
            val fillSel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(225, 58, 142, 255) }
            val fillNone = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(96, 20, 16, 14) }
            val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = Ui.dp(ctx, 2f).toFloat() }
            val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE; textSize = Ui.dp(ctx, 12.5f).toFloat(); textAlign = Paint.Align.CENTER; typeface = Ui.font(ctx, 600)
                setShadowLayer(5f, 0f, 1f, Color.BLACK)
            }
            /** Tên nút tay cầm ghi trong chấm. */
            val key = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Ui.font(ctx, 800); setShadowLayer(4f, 0f, 1f, Color.argb(150, 0, 0, 0)) }
            fun drawKey(c: Canvas, s: String, x: Float, y: Float, room: Float, size: Float) {
                key.textSize = size
                val w = key.measureText(s); if (w > room) key.textSize = (size * room / w).coerceAtLeast(Ui.dp(ctx, 8.5f).toFloat())
                c.drawText(s, x, y - (key.ascent() + key.descent()) / 2, key)
            }
            val arrow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(230, 255, 214, 150); strokeWidth = Ui.dp(ctx, 3f).toFloat(); strokeCap = Paint.Cap.ROUND
            }
            val range = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(200, 120, 200, 255); style = Paint.Style.STROKE; strokeWidth = Ui.dp(ctx, 2f).toFloat()
                pathEffect = android.graphics.DashPathEffect(floatArrayOf(18f, 12f), 0f)
            }
            val loc = IntArray(2)
            var dragging: String? = null
            var downX = 0f; var downY = 0f; var moved = false
            var ambiguous: List<Pt> = emptyList()

            fun sx(k: String): Float { getLocationOnScreen(loc); return fx(k) * sw - loc[0] }
            fun sy(k: String): Float { getLocationOnScreen(loc); return fy(k) * sh - loc[1] }

            fun drawArrow(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float) {
                c.drawLine(x0, y0, x1, y1, arrow)
                val ang = Math.atan2((y1 - y0).toDouble(), (x1 - x0).toDouble())
                val hl = Ui.dp(ctx, 12f).toFloat()
                for (d in listOf(2.6, -2.6)) {
                    c.drawLine(x1, y1, (x1 + hl * Math.cos(ang + d)).toFloat(), (y1 + hl * Math.sin(ang + d)).toFloat(), arrow)
                }
            }

            override fun onDraw(c: Canvas) {
                c.drawColor(Color.argb(60, 0, 0, 0))
                if (portrait) return
                for (p in pts) p.linkTo?.let { k -> if (pos().has(k)) drawArrow(c, sx(p.key), sy(p.key), sx(k), sy(k)) }
                // Đường vuốt vẽ tay
                for (p in pts) for (a in p.acts) if (a.optString("dir") == "path") a.optJSONArray("path")?.let { q ->
                    val n = q.length(); if (n < 2) return@let
                    fun px(i: Int) = sx(p.key) + q.getJSONArray(i).getDouble(0).toFloat() * sw
                    fun py(i: Int) = sy(p.key) + q.getJSONArray(i).getDouble(1).toFloat() * sh
                    for (i in 1 until n - 1) c.drawLine(px(i - 1), py(i - 1), px(i), py(i), arrow)
                    drawArrow(c, px(n - 2), py(n - 2), px(n - 1), py(n - 1))
                }
                // Kiểu lần lượt: nối các chỗ theo thứ tự
                for (p in pts) for (a in p.acts) if (a.optString("press") == "seq") a.optJSONArray("seq")?.let { q -> var from = p.key
                    for (i in 0 until q.length()) { val k = q.getString(i); if (pos().has(k)) { c.drawLine(sx(from), sy(from), sx(k), sy(k), range); from = k } } }
                val gSwipe = cfg.optDouble("swipeDist", 0.12)
                for (p in pts) for (a in p.acts) {
                    val v = dirOf(a.optString("dir", "tap")); if (v[0] == 0f && v[1] == 0f) continue
                    val len = (a.optDouble("dist", gSwipe) * minOf(sw, sh)).toFloat()
                    drawArrow(c, sx(p.key) + v[0] * dot, sy(p.key) + v[1] * dot, sx(p.key) + v[0] * len, sy(p.key) + v[1] * len)
                    // Đang chọn chấm này: ghi nút của từng hướng ở đầu mũi tên
                    val k = ConfigStore.combos(a).firstOrNull()
                    if (p.key == selected && k != null) {
                        val s = shortKey(k); val sz = Ui.dp(ctx, 13f).toFloat(); key.textSize = sz
                        val o = len + if (v[0] != 0f) key.measureText(s) / 2 + Ui.dp(ctx, 6f) else Ui.dp(ctx, 12f).toFloat()
                        drawKey(c, s, sx(p.key) + v[0] * o, sy(p.key) + v[1] * o, Ui.dp(ctx, 80f).toFloat(), sz)
                    }
                }
                selected?.let { k ->
                    val (rx, ry) = when (k) {
                        "joystick" -> cfg.optDouble("joystickRadius", 0.16) * sh to cfg.optDouble("joystickRadius", 0.16) * sh
                        "aim" -> cfg.optDouble("aimRadiusX", 0.3) * sw to cfg.optDouble("aimRadiusY", 0.45) * sh
                        "pen" -> cfg.optDouble("penRadiusX", 0.3) * sw to cfg.optDouble("penRadiusY", 0.5) * sh
                        "dash" -> if (ConfigStore.hasFlick(cfg)) cfg.optDouble("flickDist", 0.2) * sh to cfg.optDouble("flickDist", 0.2) * sh else 0.0 to 0.0
                        else -> pts.firstOrNull { it.key == k }?.acts?.firstOrNull { it.optString("dir") in setOf("aim", "look") }?.let {
                            val r = it.optDouble("dist", if (it.optString("dir") == "look") 0.22 else 0.14) * sh; r to r } ?: (0.0 to 0.0)
                    }
                    if (rx > 0) c.drawOval(sx(k) - rx.toFloat(), sy(k) - ry.toFloat(), sx(k) + rx.toFloat(), sy(k) + ry.toFloat(), range)
                }
                // Nút đang chọn vẽ sau cùng (nằm trên) và khác màu
                for (p in pts.sortedBy { it.key == selected }) {
                    val x = sx(p.key); val y = sy(p.key)
                    val rr = dot * sizeOf(p.key)
                    val k = keyOf(p)
                    c.drawCircle(x, y, rr, if (p.key == selected) fillSel else if (k == null) fillNone else fill); c.drawCircle(x, y, rr, ring)
                    if (k != null) drawKey(c, k, x, y, rr * 1.62f, minOf(rr * .78f, Ui.dp(ctx, 22f).toFloat()))
                    c.drawText(p.label, x, y + rr + label.textSize + 4, label)
                }
                dragging?.takeIf { moved }?.let { loupe(c, sx(it), sy(it)) }
            }

            val lensClip = android.graphics.Path(); val lensSrc = android.graphics.Rect(); val lensDst = android.graphics.RectF()
            val lensBmp = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
            val hairline = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.ACCENT; strokeWidth = Ui.dp(ctx, 1.5f).toFloat(); style = Paint.Style.STROKE }

            /** Kính lúp: phóng to chỗ đang đặt để ngón tay không che mất nút của game. */
            fun loupe(c: Canvas, x: Float, y: Float) {
                val b = shot ?: return
                val r = Ui.dp(ctx, 58f).toFloat(); val gap = r + Ui.dp(ctx, 62f)
                val up = y - gap - r > 0; val cx = (if (up) x else if (x > width / 2) x - gap else x + gap).coerceIn(r + 6, width - r - 6); val cy = (if (up) y - gap else y).coerceIn(r + 6, height - r - 6)
                val kx = b.width.toFloat() / sw; val ky = b.height.toFloat() / sh; val half = r / 1.9f
                val gx = x + loc[0]; val gy = y + loc[1]
                lensSrc.set(((gx - half) * kx).toInt(), ((gy - half) * ky).toInt(), ((gx + half) * kx).toInt(), ((gy + half) * ky).toInt()); lensDst.set(cx - r, cy - r, cx + r, cy + r)
                c.save(); lensClip.reset(); lensClip.addCircle(cx, cy, r, android.graphics.Path.Direction.CW); c.clipPath(lensClip)
                c.drawColor(Color.BLACK); c.drawBitmap(b, lensSrc, lensDst, lensBmp)
                c.drawLine(cx - r, cy, cx + r, cy, hairline); c.drawLine(cx, cy - r, cx, cy + r, hairline); c.restore()
                c.drawCircle(cx, cy, r, ring)
            }

            // Chụm / kéo 2 ngón: co giãn biên độ của điểm đang chọn
            var pinch0 = 0f
            var pinchBase: List<Triple<JSONObject, String, Double>> = emptyList()
            var pinchRange = 0.0 to 1.0
            fun span(e: MotionEvent) = hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1))

            fun pinchEvent(e: MotionEvent): Boolean {
                when (e.actionMasked) {
                    MotionEvent.ACTION_POINTER_DOWN -> {
                        dragging = null; moved = true; ambiguous = emptyList()
                        val k = selected
                        if (k == null) { if (pinch0 == 0f) toast("Chạm chọn một điểm trước, rồi dùng 2 ngón để co giãn"); pinch0 = -1f; return true }
                        val t = pinchTargets(k)
                        pinchBase = t.first; pinchRange = t.second
                        pinch0 = if (pinchBase.isEmpty()) -1f else span(e)
                    }
                    MotionEvent.ACTION_MOVE -> if (pinch0 > 0f && e.pointerCount >= 2) {
                        val f = span(e) / pinch0
                        for ((o, key, base) in pinchBase)
                            o.put(key, Math.round((base * f).coerceIn(pinchRange.first, pinchRange.second) * 1000) / 1000.0)
                        invalidate()
                    }
                    MotionEvent.ACTION_POINTER_UP -> if (pinch0 > 0f) {
                        pinch0 = 0f
                        pts.firstOrNull { it.key == selected }?.let { if (panel.visibility == View.VISIBLE) showPanel(it) }
                    }
                }
                return true
            }

            override fun onTouchEvent(e: MotionEvent): Boolean {
                if (portrait) return true
                if (e.pointerCount >= 2 || e.actionMasked == MotionEvent.ACTION_POINTER_UP) return pinchEvent(e)
                if (e.actionMasked == MotionEvent.ACTION_DOWN) pinch0 = 0f
                if (pinch0 != 0f) { if (e.actionMasked == MotionEvent.ACTION_UP) { pinch0 = 0f; dragging = null }; return true }
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        val cands = pts.map { it to hypot(fx(it.key) * sw - e.rawX, fy(it.key) * sh - e.rawY) }
                            .filter { it.second < dot * 1.8f * maxOf(1f, sizeOf(it.first.key)) }.sortedBy { it.second }.map { it.first }
                        ambiguous = emptyList()
                        dragging = when {
                            cands.isEmpty() -> null
                            cands.any { it.key == selected } -> selected
                            cands.size == 1 -> cands[0].key
                            else -> { ambiguous = cands; null }
                        }
                        downX = e.rawX; downY = e.rawY; moved = false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (hypot(e.rawX - downX, e.rawY - downY) > dot / 2) moved = true
                        val k = dragging
                        if (k == null && moved && ambiguous.isNotEmpty()) {
                            // Kéo luôn ở chỗ hai nút đè nhau: hỏi muốn kéo nút nào
                            val list = ambiguous; ambiguous = emptyList()
                            chooser(list, e.rawX, e.rawY)
                        }
                        if (k != null && moved) {
                            // Đang kéo: bảng mờ hẳn để thấy chấm (chạm vẫn đi theo chấm đang kéo, không bị bảng chặn)
                            if (panel.visibility == View.VISIBLE && panel.alpha > 0.2f) panel.animate().alpha(0.12f).setDuration(120).start()
                            val nx = (e.rawX / sw).coerceIn(0f, 1f); val ny = (e.rawY / sh).coerceIn(0f, 1f)
                            setPos(k, nx, ny)
                            if (k == applyFor) for (sk in sibPoints(k)) setPos(sk, nx, ny)
                            invalidate()
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        val k = dragging
                        if (k != null && moved && panel.visibility == View.VISIBLE) {
                            // Thả tay: bảng hiện lại ở phía không che chấm
                            if (k == selected && !panelMoved) {
                                val lpP = panel.layoutParams as FrameLayout.LayoutParams
                                val onLeft = lpP.gravity and Gravity.HORIZONTAL_GRAVITY_MASK == Gravity.START
                                val ptLeft = fx(k) < 0.5f
                                if (onLeft == ptLeft) showPanelAt(!ptLeft, keepScroll = true)
                            }
                            panel.animate().alpha(1f).setDuration(150).start()
                        }
                        when {
                            k != null && !moved -> pts.firstOrNull { it.key == k }?.let { selected = k; showPanel(it) }
                            k == null && ambiguous.isNotEmpty() -> chooser(ambiguous, e.rawX, e.rawY)
                            k == null && !moved -> hidePanel()
                        }
                        ambiguous = emptyList()
                        dragging = null
                        invalidate()
                    }
                }
                return true
            }
        }

        // Gốc cửa sổ: nhận nút tay cầm để gán tổ hợp (và nuốt nút B để không thành nút Back)
        val root = object : FrameLayout(ctx) {
            override fun dispatchKeyEvent(e: KeyEvent): Boolean {
                if (pad.handleKey(e)) return true
                // Nút Back luôn thoát được: đóng hộp / bảng trước, rồi tới màn chỉnh
                if (e.keyCode == KeyEvent.KEYCODE_BACK) {
                    if (e.action == KeyEvent.ACTION_UP) when {
                        modal.visibility == View.VISIBLE -> hideModal()
                        panel.visibility == View.VISIBLE -> { hidePanel(); canvasView.invalidate() }
                        else -> askExit()
                    }
                    return true
                }
                return super.dispatchKeyEvent(e)
            }
            override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
                super.onSizeChanged(w, h, ow, oh)
                // Thoát game / màn hình về dọc: tự đóng để không kẹt, giữ bản đang chỉnh
                if (w in 1 until h) post { autoClose() }
            }
            override fun dispatchTouchEvent(e: MotionEvent): Boolean {
                if (e.actionMasked == MotionEvent.ACTION_DOWN) checkpoint()
                val r = super.dispatchTouchEvent(e)
                if (e.actionMasked == MotionEvent.ACTION_UP) post { showUndo() }
                return r
            }
            override fun dispatchGenericMotionEvent(e: MotionEvent): Boolean =
                if (pad.handleMotion(e)) true else super.dispatchGenericMotionEvent(e)
        }
        root.isFocusable = true; root.isFocusableInTouchMode = true
        root.addView(canvasView)

        panel = ScrollView(ctx).apply {
            visibility = View.GONE
            background = Ui.bg(alpha(Ui.CARD, 246), 24f, null, ctx); clipToOutline = true; isVerticalScrollBarEnabled = false
            panelBox = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                val p = Ui.dp(ctx, 14f); setPadding(p, p, p, p)
            }
            addView(panelBox)
        }
        root.addView(panel, FrameLayout.LayoutParams(Ui.dp(ctx, 320f), minOf(minOf(sw, sh) * 0.74f, minOf(sw, sh) - Ui.dp(ctx, 126f).toFloat()).toInt(),
            Gravity.START or Gravity.BOTTOM).apply { leftMargin = Ui.dp(ctx, 16f); rightMargin = Ui.dp(ctx, 16f); bottomMargin = Ui.dp(ctx, 12f) })

        val top = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            val p = Ui.dp(ctx, 8f); setPadding(p, p, p, p)
            background = Ui.bg(alpha(Ui.CARD, 240), 24f, null, ctx)
        }
        val bar = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        bar.addView(Ui.text(ctx, if (portrait) "Hãy mở game (màn hình ngang) rồi bấm lại nút tay cầm nổi."
            else "${ConfigStore.activeGame(ctx).name}: kéo để đặt · chạm để chỉnh", 13f).apply {
                maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END },
            Ui.lp(w = 0, weight = 1f).apply { marginEnd = Ui.dp(ctx, 10f) })
        fun barBtn(t: String, primary: Boolean = false, tagName: String? = null, f: () -> Unit) =
            bar.addView(Ui.button(ctx, t, primary, f).apply { minHeight = Ui.dp(ctx, 40f); textSize = 14f; tag = tagName },
                Ui.lp(w = WRAP_CONTENT).apply { marginEnd = Ui.dp(ctx, 6f) })
        if (!portrait) {
            barBtn("?") { Coach.show(root, "editor", editorCoach(sw, sh, dot)) }
            undoBtn = Ui.iconButton(ctx, R.drawable.ic_undo, "Hoàn tác", Ui.TEXT, Ui.CARD2, 40f, 10f) { undoLast() }.apply { alpha = .35f }
            bar.addView(undoBtn, LinearLayout.LayoutParams(Ui.dp(ctx, 40f), Ui.dp(ctx, 40f)).apply { marginEnd = Ui.dp(ctx, 6f) })
            barBtn("+ Nút", tagName = "c:addpt") { addChooser() }
            barBtn("Mặc định", tagName = "c:ereset") { askResetAll() }
        }
        barBtn("Hủy") { draft = null; close(false) }
        if (!portrait) barBtn("Lưu", true, "c:save") { close(true) }
        top.addView(bar)
        if (!portrait) {
            tabsBox = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; tag = "c:tabs" }
            top.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(tabsBox) },
                Ui.lp(w = FrameLayout.LayoutParams.MATCH_PARENT, top = Ui.dp(ctx, 6f)))
        } else tabsBox = LinearLayout(ctx)
        // Thanh trên rộng hết màn (trừ lề): nút Lưu luôn hiện, hàng layout dài thì cuộn ngang
        root.addView(top, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, WRAP_CONTENT, Gravity.TOP)
            .apply { topMargin = Ui.dp(ctx, 10f); leftMargin = Ui.dp(ctx, 48f); rightMargin = Ui.dp(ctx, 48f) })

        modal = FrameLayout(ctx).apply {
            visibility = View.GONE
            setBackgroundColor(Color.argb(120, 0, 0, 0))
            isClickable = true
            setOnClickListener { hideModal() }
        }
        root.addView(modal, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        val lp = overlayParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, true, focusable = true)
        runCatching { wm.addView(root, lp) }.onSuccess { editor = root; root.requestFocus() }
        refresh()
        if (!portrait) Coach.autoIn(root, "editor", editorCoach(sw, sh, dot))
    }

    /** Hướng dẫn từng bước của màn chỉnh nổi. */
    private fun editorCoach(sw: Int, sh: Int, dot: Float): List<Coach.Step> {
        val k = pts.firstOrNull { it.key == "pass" }?.key ?: pts.firstOrNull()?.key
        val ptRect: (() -> android.graphics.RectF?)? = k?.let { key -> {
            val r = dot * 1.9f
            android.graphics.RectF(fx(key) * sw - r, fy(key) * sh - r, fx(key) * sw + r, fy(key) * sh + r)
        } }
        return listOf(
            Coach.Step(null, "Màn chỉnh nút trên game", "Mỗi chấm cam là một chỗ PadMap sẽ chạm thay bạn, chữ trong chấm là nút trên tay cầm. Đặt chấm đúng lên nút của game là xong."),
            Coach.Step(null, "Kéo để đặt", "Giữ một chấm và kéo tới đúng nút trên màn game (vd chấm Chuyền lên nút Pass). Mũi tên quanh chấm là hướng vuốt.", ptRect),
            Coach.Step(null, "Chạm để chỉnh", "Chạm vào chấm để mở bảng chỉnh:\n• Gán nút / tổ hợp, thêm hướng vuốt cho cùng chấm.\n• Độ nhạy riêng, cỡ vòng tròn, về mặc định.\n• Sửa luôn cho layout khác.\n• Giữ dòng tiêu đề để kéo bảng đi chỗ khác. Đang kéo chấm thì bảng tự mờ.\n• 2 ngón chụm / kéo ra: co giãn biên độ của chấm đang chọn.\n• Dùng tay cầm: bấm nút nào là nhảy tới chấm của nút đó, D‑pad nhích từng chút.", ptRect),
            Coach.Step("c:tabs", "Layout (D‑pad)", "Mỗi hướng D‑pad là một bộ nút riêng (vd Đá thường, Phạt góc, Penalty). Chạm để chuyển, chạm lại layout đang chọn để đổi tên / đổi nút D‑pad / xóa. \"+ Layout\" để tạo mới (sao chép hoặc mới tinh)."),
            Coach.Step("c:addpt", "+ Nút", "Thêm một điểm chạm mới, rồi gán nút cho nó."),
            Coach.Step("c:ereset", "Mặc định", "Đưa vị trí và thông số về mặc định, hoặc toàn bộ như mới cài. Chưa lưu cho tới khi bấm Lưu."),
            Coach.Step("c:save", "Lưu", "Lưu và quay lại chơi. Bấm Hủy hoặc phím Back thì PadMap hỏi lưu hay bỏ thay đổi."),
            Coach.Step(null, "Nút tay cầm nổi", "Khi đang chơi, bấm nút tay cầm nổi rồi chọn Sửa vị trí nút để mở lại màn này. Kéo nút vào vòng ✕ ở dưới để ẩn.\nMặt cười: đang chạy. Buồn: chờ tay cầm. Ngủ: đang tắt."),
        )
    }

    /** Đóng màn chỉnh mà không mất gì: giữ bản đang chỉnh để mở lại. Gọi từ Back, xoay dọc, tắt màn hình, thông báo. */
    fun autoClose() {
        if (editor == null) return
        if (::cfg.isInitialized) draft = cfg
        close(false)
        if (draft != null) toast("Đã đóng màn chỉnh, chưa lưu. Bấm nút tay cầm nổi để chỉnh tiếp.")
    }

    fun editorOpen() = editor != null

    /** Nút Back ở màn chỉnh: hỏi rõ lưu hay bỏ, không tự giữ bản dở. */
    private fun askExit() {
        val b = box()
        b.addView(Ui.text(ctx, "Thoát màn chỉnh?", 16f, Ui.TEXT, true))
        b.addView(Ui.button(ctx, "Lưu và thoát", true) { hideModal(); close(true) }, Ui.lp(top = Ui.dp(ctx, 12f)))
        b.addView(Ui.button(ctx, "Bỏ thay đổi") { hideModal(); draft = null; close(false) }, Ui.lp(top = Ui.dp(ctx, 6f)))
        b.addView(cancelLink("Ở lại chỉnh tiếp"))
        showModal(b)
    }

    private fun close(save: Boolean) {
        pad.onCombo = null; pad.onPress = null; nudgeDir = null; ui.removeCallbacks(nudgeTick); shot = null; undoBtn = null
        editor?.let { runCatching { wm.removeView(it) } }; editor = null
        if (save) {
            draft = null
            ConfigStore.syncModes(cfg)
            cfg.optJSONObject("pos")?.let { ConfigStore.storePos(ctx, cfg, it) }
            ConfigStore.save(ctx, cfg)
            QuickPlace.markDone(ctx) // đã tự kéo cho khớp thì khỏi nhắc đặt nhanh
            toast("Đã lưu")
        }
        if (pausedMapping) {
            pausedMapping = false
            Bridge.running = true
            thread { Bridge.reload(ctx) }
        }
        showFloater()
    }

    /** Mặc định tổng: hỏi về mức nào. */
    private fun askResetAll() {
        val b = box()
        b.addView(Ui.text(ctx, "Đưa về mặc định", 16f, Ui.TEXT, true))
        b.addView(Ui.text(ctx, "Chọn mức. Chưa lưu cho tới khi bấm Lưu; bấm Hủy là bỏ.", 14f, Ui.MUTED)
            .apply { setPadding(0, Ui.dp(ctx, 8f), 0, Ui.dp(ctx, 14f)) })
        b.addView(Ui.button(ctx, "Vị trí và thông số", true) { hideModal(); resetPositions() }, Ui.lp())
        b.addView(Ui.text(ctx, "Vị trí, biên độ, cỡ vòng, độ nhạy từng hướng về gốc. Giữ nút đã gán và nút tự tạo.", 12f, Ui.MUTED)
            .apply { setPadding(0, Ui.dp(ctx, 4f), 0, Ui.dp(ctx, 12f)) })
        b.addView(Ui.button(ctx, "Toàn bộ như mới cài") { hideModal(); resetEverything() }, Ui.lp())
        b.addView(Ui.text(ctx, "Xóa cả nút tự tạo, layout thêm và nút đã gán lại; trò về đúng bộ gốc.", 12f, Ui.MUTED)
            .apply { setPadding(0, Ui.dp(ctx, 4f), 0, Ui.dp(ctx, 10f)) })
        b.addView(cancelLink())
        showModal(b)
    }

    /** Toàn bộ về bộ gốc của trò (eFootball: bộ có sẵn; trò tự tạo: trống). */
    private fun resetEverything() {
        val def = JSONObject(ConfigStore.defaultText(ctx))
        def.put("pos", ConfigStore.fitPos(ctx, def))
        // Giữ nhận dạng tay cầm / thiết bị, còn lại thay hết
        for (k in listOf("deviceName", "axes", "buttons")) cfg.opt(k)?.let { def.put(k, it) }
        cfg = def
        ConfigStore.splitLayouts(cfg)
        hidePanel(); tab = defaultTab()
        renderTabs()
        toast("Đã đưa toàn bộ về như mới cài (bấm Lưu để giữ, Hủy để bỏ)")
        refresh()
    }

    /** Mặc định riêng một điểm: vị trí, thông số, cỡ vòng, độ nhạy các hướng của nó. */
    private fun resetPoint(p: Pt) {
        ConfigStore.fitPos(ctx, JSONObject(ConfigStore.defaultText(ctx))).let { d -> d.optJSONArray(p.key) ?: d.optJSONArray(p.key.substringBefore("@")) }
            ?.let { setPos(p.key, it.getDouble(0).toFloat(), it.getDouble(1).toFloat()) }
        params[p.key]?.forEach { pr -> cfg.put(pr.key, defOf(pr.key, pr.def)) }
        cfg.optJSONObject("sizes")?.remove(p.key)
        for (a in p.acts) { a.remove("dist"); a.remove("timeMs") }
        toast("Đã đưa \"${p.label}\" về mặc định")
        refresh()
        pts.firstOrNull { it.key == p.key }?.let { showPanel(it) }
    }

    private fun resetPositions() {
        val def = ConfigStore.fitPos(ctx, JSONObject(ConfigStore.defaultText(ctx)))
        for (k in pos().keys().asSequence().toList()) (def.optJSONArray(k) ?: def.optJSONArray(k.substringBefore("@")))
            ?.let { setPos(k, it.getDouble(0).toFloat(), it.getDouble(1).toFloat()) }
        // Biên độ joystick / phạt góc / pen / flick và cỡ vòng tròn cũng về mặc định
        for (list in params.values) for (pr in list) cfg.put(pr.key, defOf(pr.key, pr.def))
        cfg.remove("sizes")
        for (a in allActs()) { a.remove("dist"); a.remove("timeMs") }
        toast("Đã đưa vị trí, biên độ và cỡ vòng tròn về mặc định (bấm Hủy nếu muốn bỏ)")
        refresh()
    }

    // ----- Hộp nổi (gán tổ hợp, hỏi xác nhận, chọn nút bị đè) -----

    private fun box(): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        val p = Ui.dp(ctx, 20f); setPadding(p, p, p, p)
        background = Ui.bg(Ui.CARD, 26f, null, ctx)
        isClickable = true // chạm trong hộp không đóng hộp
    }

    private fun showModal(content: View, x: Float? = null, y: Float? = null) {
        modal.removeAllViews()
        val lp = if (x == null || y == null) FrameLayout.LayoutParams(Ui.dp(ctx, 360f), WRAP_CONTENT, Gravity.CENTER)
        else FrameLayout.LayoutParams(Ui.dp(ctx, 240f), WRAP_CONTENT, Gravity.TOP or Gravity.START).apply {
            val (sw, sh) = realSize()
            leftMargin = (x.toInt() + Ui.dp(ctx, 20f)).coerceAtMost(sw - Ui.dp(ctx, 250f)).coerceAtLeast(0)
            topMargin = (y.toInt() - Ui.dp(ctx, 60f)).coerceIn(0, (sh - Ui.dp(ctx, 220f)).coerceAtLeast(0))
        }
        // Màn ngang thấp: hộp dài thì cuộn được, không mất nút ở dưới
        modal.addView(ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(content) }, lp)
        modal.visibility = View.VISIBLE
    }

    private fun alpha(c: Int, a: Int) = Color.argb(a, Color.red(c), Color.green(c), Color.blue(c))

    private fun hideModal() {
        pad.onCombo = null
        modal.visibility = View.GONE; modal.removeAllViews()
    }

    private fun confirm(title: String, msg: String, yes: String, onYes: () -> Unit) {
        val b = box()
        b.addView(Ui.text(ctx, title, 16f, Ui.TEXT, true))
        b.addView(Ui.text(ctx, msg, 14f, Ui.MUTED).apply { setPadding(0, Ui.dp(ctx, 8f), 0, Ui.dp(ctx, 14f)) })
        b.addView(Ui.button(ctx, yes, true) { hideModal(); onYes() }, Ui.lp())
        b.addView(cancelLink())
        showModal(b)
    }

    /** Hai nút đè lên nhau: hiện tên từng nút để chọn đúng nút muốn kéo / chỉnh. */
    private fun chooser(cands: List<Pt>, x: Float, y: Float) {
        val b = box()
        b.addView(Ui.text(ctx, "Bạn muốn chọn nút nào?", 15f, Ui.TEXT, true))
        b.addView(Ui.text(ctx, "Nút được chọn sẽ nằm trên cùng, kéo ở chỗ chồng nhau sẽ di chuyển nút đó.", 12f, Ui.MUTED)
            .apply { setPadding(0, Ui.dp(ctx, 4f), 0, Ui.dp(ctx, 8f)) })
        for (p in cands) b.addView(Ui.button(ctx, p.label) {
            hideModal(); selected = p.key; showPanel(p); canvasView.invalidate()
        }, Ui.lp(top = Ui.dp(ctx, 6f)))
        showModal(b, x, y)
    }

    // ----- Thanh layout -----

    private fun renderTabs() {
        tabsBox.removeAllViews()
        fun chip(t: String, on: Boolean, f: () -> Unit) {
            val v = TextView(ctx).apply {
                text = t; textSize = 13f; gravity = Gravity.CENTER
                setTextColor(if (on) Ui.ON_ACCENT else Ui.TEXT)
                background = Ui.bg(if (on) Ui.ACCENT else Ui.CARD2, 100f, null, ctx)
                setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 6f), Ui.dp(ctx, 12f), Ui.dp(ctx, 6f))
                setOnClickListener { f() }
            }
            tabsBox.addView(v, Ui.lp(w = WRAP_CONTENT).apply { marginEnd = Ui.dp(ctx, 6f) })
        }
        if (ConfigStore.layoutList(cfg).isEmpty()) chip("Tất cả", tab == null) { tab = null; refresh() }
        for (l in ConfigStore.layoutList(cfg)) {
            val id = l.getString("id")
            val key = l.optString("key").takeIf { it.isNotEmpty() }?.let { " · " + ConfigStore.prettyKey(it) } ?: ""
            chip(l.optString("name", id) + key + if (tab == id) "  ›" else "", tab == id) {
                if (tab == id) layoutPanel(l) else { tab = id; refresh() }
            }
        }
        chip("+ Layout", false) { addLayout() }
    }

    private val dpadKeys = listOf("dup", "dright", "ddown", "dleft")

    private fun keyUsedBy(key: String): JSONObject? =
        allActs().firstOrNull { a -> ConfigStore.combos(a).any { c -> key in c.split("+") } }

    /** Tạo layout: chọn hướng D-pad còn trống, rồi "Mới tinh" hoặc "Sao chép từ" một layout đã có. */
    private fun addLayout() {
        val lays = ConfigStore.layoutList(cfg)
        if (lays.size >= 4) { toast("Tối đa 4 layout (4 hướng D-pad)"); return }
        val used = lays.map { it.optString("key") }.toSet()
        val b = box()
        b.addView(Ui.text(ctx, "Layout mới", 16f, Ui.TEXT, true))
        b.addView(Ui.text(ctx, "1. Chọn nút D-pad để chuyển sang layout này", 13f, Ui.MUTED).apply { setPadding(0, Ui.dp(ctx, 10f), 0, Ui.dp(ctx, 6f)) })
        var key = dpadKeys.firstOrNull { it !in used && keyUsedBy(it) == null } ?: ""
        val keyRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        fun drawKeys() {
            keyRow.removeAllViews()
            for (k in dpadKeys) {
                val owner = lays.firstOrNull { it.optString("key") == k }
                val on = k == key
                keyRow.addView(TextView(ctx).apply {
                    text = ConfigStore.prettyKey(k).removePrefix("D-pad ") + (owner?.let { "\n" + it.optString("name") } ?: "\ntrống")
                    textSize = 13f; gravity = Gravity.CENTER
                    setTextColor(if (on) Ui.ON_ACCENT else if (owner != null) Ui.MUTED else Ui.TEXT)
                    background = Ui.bg(if (on) Ui.ACCENT else Ui.CARD2, 100f, null, ctx)
                    setPadding(Ui.dp(ctx, 10f), Ui.dp(ctx, 6f), Ui.dp(ctx, 10f), Ui.dp(ctx, 6f))
                    setOnClickListener {
                        when {
                            owner != null -> toast("${ConfigStore.prettyKey(k)} đang dùng cho layout \"${owner.optString("name")}\"")
                            keyUsedBy(k) != null -> toast("${ConfigStore.prettyKey(k)} đang gán cho \"${keyUsedBy(k)!!.optString("name")}\". Bỏ gán ở đó trước.")
                            else -> { key = k; drawKeys() }
                        }
                    }
                }, Ui.lp(w = 0, weight = 1f).apply { marginEnd = Ui.dp(ctx, 6f) })
            }
        }
        drawKeys()
        b.addView(keyRow)
        b.addView(Ui.text(ctx, "2. Bắt đầu từ", 13f, Ui.MUTED).apply { setPadding(0, Ui.dp(ctx, 14f), 0, Ui.dp(ctx, 6f)) })
        fun create(copyFrom: String?) {
            if (key.isEmpty()) { toast("Chọn một nút D-pad còn trống"); return }
            val id = "l" + System.currentTimeMillis().toString(36)
            val l = JSONObject().put("id", id).put("name", "Layout ${lays.size + 1}").put("key", key)
            ConfigStore.layouts(cfg).put(l)
            when {
                copyFrom == "*" -> for (a in allActs()) if (a.optString("mode", "all") == "all" && a.optString("id") != "dash") a.put("mode", id)
                copyFrom != null -> ConfigStore.copyLayout(cfg, copyFrom, id)
            }
            ConfigStore.syncModes(cfg)
            hideModal(); tab = id; refresh(); layoutPanel(l)
        }
        if (lays.isEmpty() && allActs().any { it.optString("mode", "all") == "all" && it.optString("id") != "dash" })
            b.addView(Ui.button(ctx, "Dùng các nút đang có", true) { create("*") }, Ui.lp())
        for (l in lays) b.addView(Ui.button(ctx, "Sao chép \"${l.optString("name")}\"" +
            (l.optString("key").takeIf { it.isNotEmpty() }?.let { " (" + ConfigStore.prettyKey(it).removePrefix("D-pad ") + ")" } ?: "")) {
            create(l.getString("id"))
        }, Ui.lp(top = Ui.dp(ctx, 6f)))
        b.addView(Ui.button(ctx, "Mới tinh (trống)") { create(null) }, Ui.lp(top = Ui.dp(ctx, 6f)))
        b.addView(Ui.text(ctx, "Bản sao là bản riêng: sửa gì ở layout mới cũng không đổi layout cũ.", 12f, Ui.MUTED)
            .apply { setPadding(0, Ui.dp(ctx, 8f), 0, 0) })
        b.addView(cancelLink())
        showModal(b)
    }

    /** Chữ đỏ nhỏ, gạch chân ở góc dưới: thoát hộp mà không đổi gì. */
    private fun cancelLink(text: String = "Không đổi gì, quay lại") = TextView(ctx).apply {
        this.text = text; textSize = 14f; setTextColor(Ui.DANGER)
        paintFlags = paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG
        setPadding(Ui.dp(ctx, 4f), Ui.dp(ctx, 14f), Ui.dp(ctx, 4f), Ui.dp(ctx, 4f))
        layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { gravity = Gravity.END }
        setOnClickListener { hideModal() }
    }

    /** Bảng chỉnh layout: đổi tên, nút chuyển sang, xóa. */
    private fun layoutPanel(l: JSONObject) {
        selected = null; canvasView.invalidate()
        val bx = panelBox
        bx.removeAllViews()
        header(bx, "Layout: " + l.optString("name"))
        bx.addView(Ui.text(ctx, "Tên layout", 13f, Ui.MUTED).apply { setPadding(0, Ui.dp(ctx, 8f), 0, 0) })
        val f = EditText(ctx).apply {
            setText(l.optString("name")); inputType = InputType.TYPE_CLASS_TEXT; setSelectAllOnFocus(true); Ui.styleField(this)
        }
        bx.addView(f)
        bx.addView(Ui.button(ctx, "Lưu tên") {
            f.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { l.put("name", it) }
            hideKeyboard(f); refresh(); layoutPanel(l)
        }, Ui.lp(top = Ui.dp(ctx, 4f)))

        bx.addView(Ui.text(ctx, "Nút chuyển sang layout này", 13f, Ui.MUTED).apply { setPadding(0, Ui.dp(ctx, 14f), 0, Ui.dp(ctx, 4f)) })
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        for (k in dpadKeys + "") {
            val on = l.optString("key") == k
            row.addView(TextView(ctx).apply {
                text = if (k.isEmpty()) "Không" else ConfigStore.prettyKey(k).removePrefix("D-pad ")
                textSize = 14f; gravity = Gravity.CENTER
                setTextColor(if (on) Ui.ON_ACCENT else Ui.TEXT)
                background = Ui.bg(if (on) Ui.ACCENT else Ui.CARD2, 100f, null, ctx)
                setPadding(Ui.dp(ctx, 10f), Ui.dp(ctx, 8f), Ui.dp(ctx, 10f), Ui.dp(ctx, 8f))
                setOnClickListener {
                    if (k.isNotEmpty()) keyUsedBy(k)?.let {
                        toast("${ConfigStore.prettyKey(k)} đang gán cho \"${it.optString("name")}\". Bỏ gán ở đó trước.")
                        return@setOnClickListener
                    }
                    // Layout khác đang dùng nút này thì đổi chỗ cho nhau
                    ConfigStore.layoutList(cfg).firstOrNull { it !== l && it.optString("key") == k && k.isNotEmpty() }
                        ?.put("key", l.optString("key"))
                    l.put("key", k); ConfigStore.syncModes(cfg); refresh(); layoutPanel(l)
                }
            }, Ui.lp(w = WRAP_CONTENT).apply { marginEnd = Ui.dp(ctx, 6f) })
        }
        bx.addView(HorizontalScrollView(ctx).apply { addView(row) })
        bx.addView(Ui.text(ctx, "Trong trận bấm nút này để dùng bộ nút của layout này.",
            12f, Ui.MUTED).apply { setPadding(0, Ui.dp(ctx, 6f), 0, 0) })

        val n = allActs().count { it.optString("mode") == l.getString("id") }
        bx.addView(Ui.text(ctx, "Xóa layout này", 14f, Ui.DANGER, true).apply {
            setPadding(0, Ui.dp(ctx, 18f), 0, Ui.dp(ctx, 4f))
            setOnClickListener {
                confirm("Xóa layout \"${l.optString("name")}\"?",
                    if (n == 0) "Layout này chưa có thao tác riêng nào." else "$n thao tác chỉ dùng ở layout này sẽ bị xóa theo.", "Xóa") {
                    val id = l.getString("id")
                    val ls = ConfigStore.layouts(cfg)
                    for (i in ls.length() - 1 downTo 0) if (ls.getJSONObject(i).getString("id") == id) ls.remove(i)
                    for (a in allActs().filter { it.optString("mode") == id }) removeAction(a)
                    ConfigStore.syncModes(cfg)
                    tab = defaultTab(); hidePanel(); refresh()
                }
            }
        })
        showPanelAt(false)
    }

    // ----- Bảng chỉnh của một nút -----

    private fun header(bx: LinearLayout, title: String, onRename: (() -> Unit)? = null) {
        val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        // Giữ tiêu đề (có vạch chấm) để kéo bảng đi chỗ khác
        val grip = Ui.text(ctx, title, 17f, Ui.TEXT, true).apply {
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; gravity = Gravity.CENTER_VERTICAL; minHeight = Ui.dp(ctx, 42f)
            val d = ctx.getDrawable(R.drawable.ic_grip)!!.mutate(); val w = Ui.dp(ctx, 20f); d.setBounds(0, 0, w, w); d.setTint(Ui.MUTED)
            setCompoundDrawables(d, null, null, null); compoundDrawablePadding = Ui.dp(ctx, 7f)
        }
        var gx = 0f; var gy = 0f; var tx0 = 0f; var ty0 = 0f
        grip.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { gx = e.rawX; gy = e.rawY; tx0 = panel.translationX; ty0 = panel.translationY }
                MotionEvent.ACTION_MOVE -> {
                    if (hypot(e.rawX - gx, e.rawY - gy) > Ui.dp(ctx, 6f)) panelMoved = true
                    panel.translationX = tx0 + e.rawX - gx; panel.translationY = ty0 + e.rawY - gy
                }
            }
            true
        }
        head.addView(grip, Ui.lp(w = 0, weight = 1f))
        if (onRename != null) head.addView(Ui.text(ctx, "Đổi tên", 13f, Ui.ACCENT_TEXT, true).apply {
            setPadding(Ui.dp(ctx, 10f), Ui.dp(ctx, 6f), Ui.dp(ctx, 6f), Ui.dp(ctx, 6f)); setOnClickListener { onRename() }
        })
        head.addView(Ui.iconButton(ctx, R.drawable.ic_x, "Đóng bảng", Ui.MUTED, sizeDp = 42f, pad = 11.5f) { hidePanel(); canvasView.invalidate() })
        bx.addView(head)
    }

    private fun fmt(v: Double, unit: String) = when (unit) {
        "%" -> "${Math.round(v * 100)}%"; "ms" -> "${Math.round(v)} ms"; else -> String.format("%.2fx", v)
    }

    /** Một thanh kéo. own=false nghĩa là đang theo giá trị chung (ghi "(chung)"). */
    private fun slider(name: String, value: Double, own: Boolean, min: Double, max: Double, step: Double, unit: String,
                       onReset: (() -> Unit)? = null, onChange: (Double) -> Unit) = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, Ui.dp(ctx, 6f), 0, 0)
        val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        // Nút tròn bên phải: đưa riêng thông số này về mặc định
        top.addView(Ui.text(ctx, name, 13.5f), Ui.lp(w = 0, weight = 1f))
        val v = Ui.text(ctx, fmt(value, unit) + if (own) "" else " (chung)", 13.5f, Ui.ACCENT_TEXT, true)
        top.addView(v, Ui.lp(w = WRAP_CONTENT))
        if (onReset != null) top.addView(Ui.iconButton(ctx, R.drawable.ic_reset, "$name về mặc định", Ui.MUTED, sizeDp = 32f, pad = 8f) { onReset() },
            LinearLayout.LayoutParams(Ui.dp(ctx, 32f), Ui.dp(ctx, 32f)).apply { marginEnd = -Ui.dp(ctx, 6f) })
        addView(top)
        addView(SeekBar(ctx).apply {
            Ui.styleSeek(this)
            this.max = Math.round((max - min) / step).toInt()
            progress = Math.round((value.coerceIn(min, max) - min) / step).toInt()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val x = Math.round((min + p * step) * 1000) / 1000.0
                    v.text = fmt(x, unit); onChange(x)
                }
                override fun onStartTrackingTouch(sb: SeekBar) {}
                override fun onStopTrackingTouch(sb: SeekBar) {}
            })
        }, Ui.lp().apply { val m = -Ui.dp(ctx, 12f); marginStart = m; marginEnd = m })
    }

    private fun smallBtn(t: String, color: Int = Ui.ACCENT_TEXT, f: () -> Unit) = Ui.text(ctx, t, 13f, color, true).apply {
        setPadding(0, Ui.dp(ctx, 6f), Ui.dp(ctx, 16f), Ui.dp(ctx, 6f)); setOnClickListener { f() }
    }

    private fun showPanel(p: Pt) {
        selected = p.key
        val bx = panelBox
        bx.removeAllViews()
        val editable = p.key !in fixedKeys && p.acts.isNotEmpty()
        header(bx, p.label, if (editable) ({ renamePoint(p) }) else null)
        // Áp dụng thay đổi cho cả các layout khác có nút này (bản sao từ cùng một nút)
        if (applyFor != p.key) { applyTo.clear(); applyFor = p.key }
        val sibLayouts = LinkedHashMap<String, Boolean>() // layout -> nút ở đó đang khác
        for (a in p.acts) for (x in ConfigStore.siblings(cfg, a)) {
            val m = x.optString("mode")
            val xa = x.optString("at")
            val differs = kotlin.math.abs(fx(xa) - fx(p.key)) > 0.01f || kotlin.math.abs(fy(xa) - fy(p.key)) > 0.01f ||
                ConfigStore.combos(x) != ConfigStore.combos(a) || x.optString("dir") != a.optString("dir") ||
                x.opt("dist") != a.opt("dist") || x.opt("timeMs") != a.opt("timeMs")
            sibLayouts[m] = (sibLayouts[m] ?: false) || differs
        }
        if (sibLayouts.isNotEmpty()) {
            bx.addView(Ui.text(ctx, "Sửa luôn cho layout khác", 13f, Ui.MUTED, true).apply { setPadding(0, Ui.dp(ctx, 4f), 0, Ui.dp(ctx, 7f)) })
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            for ((m, diff) in sibLayouts) {
                val on = m in applyTo
                val name = ConfigStore.layoutName(cfg, m)
                row.addView(Ui.text(ctx, name + if (diff) " (đang khác)" else "", 13.5f, if (on) Ui.ON_ACCENT else Ui.TEXT, true).apply {
                    includeFontPadding = false; gravity = Gravity.CENTER; minHeight = Ui.dp(ctx, 36f)
                    background = Ui.bg(if (on) Ui.ACCENT else Ui.CARD2, 100f, null, ctx)
                    if (on) { val d = ctx.getDrawable(R.drawable.ic_check)!!.mutate(); val w = Ui.dp(ctx, 15f); d.setBounds(0, 0, w, w); d.setTint(Ui.ON_ACCENT); setCompoundDrawables(d, null, null, null); compoundDrawablePadding = Ui.dp(ctx, 6f) }
                    setPadding(Ui.dp(ctx, 14f), 0, Ui.dp(ctx, 14f), 0)
                    setOnClickListener { if (on) applyTo.remove(m) else applyTo.add(m); showPanel(p) }
                }, Ui.lp(w = WRAP_CONTENT).apply { marginEnd = Ui.dp(ctx, 6f) })
            }
            bx.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(row) })
            if (applyTo.isNotEmpty()) bx.addView(Ui.text(ctx, "Từ giờ sửa gì ở nút này thì layout đã chọn đổi theo, phần khác giữ nguyên.",
                12.5f, Ui.MUTED).apply { setPadding(0, Ui.dp(ctx, 7f), 0, 0) })
        }

        // Thông số riêng của điểm (joystick, phạt góc, pen, flick)
        params[p.key]?.let { list ->
            for (pr in list) {
                if (pr.key.startsWith("rDrag") && !cfg.optBoolean("rDrag", true)) continue
                val cur = cfg.optDouble(pr.key, pr.def)
                bx.addView(slider(pr.name, cur, true, pr.min, pr.max, pr.step, pr.unit,
                    onReset = { cfg.put(pr.key, defOf(pr.key, pr.def)); canvasView.invalidate(); showPanel(p) }) { x ->
                    if (pr.unit == "ms") cfg.put(pr.key, x.toLong()) else cfg.put(pr.key, x); canvasView.invalidate()
                })
            }
        }
        // Cỡ vòng tròn (chỉ để khớp mắt với nút trong game; điểm chạm vẫn ở tâm)
        bx.addView(slider("Cỡ vòng tròn", sizeOf(p.key).toDouble(), true, 0.5, 3.0, 0.1, "x",
            onReset = { sizes().remove(p.key); canvasView.invalidate(); showPanel(p) }) { x ->
            sizes().put(p.key, x); if (p.key == applyFor) for (sk in sibPoints(p.key)) sizes().put(sk, x); canvasView.invalidate()
        })

        // Từng hướng của nút: tổ hợp đang gán + độ nhạy
        val gDist = cfg.optDouble("swipeDist", 0.12)
        val gTime = cfg.optDouble("swipeTimeMs", 300.0)
        for (a in p.acts) {
            val dir = a.optString("dir", "tap")
            val isDash = a.optString("id") == "dash"
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(Ui.dp(ctx, 10f), Ui.dp(ctx, 8f), Ui.dp(ctx, 10f), Ui.dp(ctx, 8f))
                background = Ui.bg(Ui.CARD2, 16f, null, ctx)
            }
            card.addView(Ui.text(ctx, if (isDash) "Giữ nút = giữ tay ở nút chạy" else dirName(dir), 14f, Ui.TEXT, true))
            val chips = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val combos = ConfigStore.combos(a)
            val isLook = dir == "look"
            if (isLook) chips.addView(Ui.chip(ctx, "Cần phải"))
            else if (combos.isEmpty()) chips.addView(Ui.chip(ctx, "Chưa gán", dashed = true))
            combos.forEach { c -> chips.addView(ComboView(ctx, c, 30f), Ui.lp(w = WRAP_CONTENT).apply { marginEnd = Ui.dp(ctx, 12f) }) }
            card.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(chips) },
                Ui.lp(top = Ui.dp(ctx, 6f)))
            val btns = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            if (!isLook) btns.addView(smallBtn("+ Gán nút") { capture(a) })
            if (combos.isNotEmpty() && !isLook) btns.addView(smallBtn("Bỏ tổ hợp", Ui.MUTED) { ConfigStore.setCombos(a, emptyList()); propagate(a) { x -> ConfigStore.setCombos(x, emptyList()) }; showPanel(p) })
            if (!isDash && p.key !in fixedKeys && (p.acts.size > 1 || a.optBoolean("custom", false)))
                btns.addView(smallBtn("Xóa hướng", Ui.DANGER) {
                    removeAction(a); refresh()
                })
            card.addView(btns)
            val lays = ConfigStore.layoutList(cfg)
            if (!isLook && !isDash && lays.size >= 2) {
                val cur = a.optString("switch", "")
                val sw = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                sw.addView(Ui.text(ctx, "Bấm xong chuyển sang:", 12f, Ui.MUTED), Ui.lp(w = WRAP_CONTENT).apply { marginEnd = Ui.dp(ctx, 6f) })
                for ((id, nm) in listOf("" to "Không") + lays.map { it.getString("id") to it.optString("name", it.getString("id")) }) {
                    if (id == a.optString("mode")) continue
                    sw.addView(Ui.chip(ctx, if (id == cur) "✓ $nm" else nm, dashed = id != cur).apply {
                        setOnClickListener { if (id.isEmpty()) a.remove("switch") else a.put("switch", id); showPanel(p) }
                    }, Ui.lp(w = WRAP_CONTENT).apply { marginEnd = Ui.dp(ctx, 6f) })
                }
                card.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(sw) }, Ui.lp(top = Ui.dp(ctx, 6f)))
            }
            if (isLook) {
                card.addView(Ui.text(ctx, "Gạt cần phải là ngón ảo kéo từ đây để xoay góc nhìn / ngắm. Đặt ở chỗ trống bên phải màn game (không đè lên nút nào).", 12f, Ui.MUTED)
                    .apply { setPadding(0, Ui.dp(ctx, 6f), 0, 0) })
                card.addView(slider("Tốc độ ngang", a.optDouble("speed", 1.0), true, 0.2, 4.0, 0.1, "x") { x ->
                    if (!a.has("speedY")) a.put("speedY", a.optDouble("speed", 1.0)) // giữ nguyên chiều dọc
                    a.put("speed", x); propagate(a) { o -> o.put("speed", x); o.put("speedY", a.getDouble("speedY")) } })
                card.addView(slider("Tốc độ dọc", a.optDouble("speedY", a.optDouble("speed", 1.0)), true, 0.2, 4.0, 0.1, "x") { x -> a.put("speedY", x); propagate(a) { o -> o.put("speedY", x) } })
                card.addView(slider("Tầm kéo (hết thì đặt lại tay)", a.optDouble("dist", 0.22), true, 0.08, 0.45, 0.01, "%") { x ->
                    a.put("dist", x); propagate(a) { o -> o.put("dist", x) }; canvasView.invalidate() })
            } else if (dir == "aim") {
                card.addView(Ui.text(ctx, "Giữ nút: ngón ảo đặt lên chiêu, gạt cần phải để ngắm hướng, nhả nút là tung chiêu. Không gạt = bấm thường.", 12f, Ui.MUTED)
                    .apply { setPadding(0, Ui.dp(ctx, 6f), 0, 0) })
                card.addView(slider("Bán kính ngắm", a.optDouble("dist", 0.14), true, 0.04, 0.35, 0.01, "%") { x ->
                    a.put("dist", x); propagate(a) { o -> o.put("dist", x) }; canvasView.invalidate() })
            } else if (dir == "path") {
                val q = a.optJSONArray("path"); val end = q?.optJSONArray(q.length() - 1)?.optDouble(2, 0.0) ?: 0.0
                card.addView(smallBtn(if (q == null) "Vẽ đường vuốt" else "Vẽ lại") { drawPath(a) })
                if (q != null) card.addView(slider("Thời gian vuốt", a.optDouble("pathMs", end), true, 50.0, 2000.0, 10.0, "ms") { x -> a.put("pathMs", x.toLong()); propagate(a) { o -> o.put("pathMs", x.toLong()) } })
            } else if (dir != "tap" && !isDash) {
                if (dir != "to") card.addView(slider("Độ dài vuốt", a.optDouble("dist", gDist), a.has("dist"),
                    0.03, 0.40, 0.01, "%") { x -> a.put("dist", x); propagate(a) { o -> o.put("dist", x) }; canvasView.invalidate() })
                card.addView(slider("Thời gian vuốt hết", a.optDouble("timeMs", gTime), a.has("timeMs"),
                    30.0, 800.0, 10.0, "ms") { x -> a.put("timeMs", x.toLong()); propagate(a) { o -> o.put("timeMs", x.toLong()) } })
                if (a.has("dist") || a.has("timeMs")) card.addView(smallBtn("Về độ nhạy chung") {
                    a.remove("dist"); a.remove("timeMs"); propagate(a) { o -> o.remove("dist"); o.remove("timeMs") }; showPanel(p); canvasView.invalidate()
                })
            }
            // Kiểu bấm: gọn một dòng, bấm vào mới bung ra
            if (Press.can(a)) {
                val open = a.optString("id") == pressOpen
                card.addView(LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = Ui.dp(ctx, 38f)
                    addView(Ui.text(ctx, "Kiểu bấm", 13.5f, Ui.MUTED), Ui.lp(w = 0, weight = 1f))
                    addView(Ui.text(ctx, Press.summary(a).ifEmpty { "Thường" }, 13.5f, Ui.ACCENT_TEXT, true))
                    addView(android.widget.ImageView(ctx).apply { setImageResource(R.drawable.ic_chev); imageTintList = android.content.res.ColorStateList.valueOf(Ui.MUTED); rotation = if (open) -90f else 90f },
                        LinearLayout.LayoutParams(Ui.dp(ctx, 18f), Ui.dp(ctx, 18f)).apply { marginStart = Ui.dp(ctx, 6f) })
                    setOnClickListener { pressOpen = if (open) null else a.optString("id"); val y = panel.scrollY; showPanel(p); panel.post { panel.scrollTo(0, y) } }
                }, Ui.lp(top = Ui.dp(ctx, 4f)))
                if (open) card.addView(Press.section(ctx, cfg, a, inGame = true) {
                    propagate(a) { x -> for (k in Press.KEYS) if (a.has(k)) x.put(k, a.get(k)) else x.remove(k)
                        if (a.optString("press") == "seq") Press.setSpots(cfg, x, (a.optJSONArray("seq")?.length() ?: 1) + 1) else Press.set(cfg, x, a.optString("press", "")) }
                    pts = buildPoints(); canvasView.invalidate()
                })
            }
            bx.addView(card, Ui.lp(top = Ui.dp(ctx, 10f)))
        }

        // Thêm hướng cho nút (một nút kéo được nhiều hướng)
        if (p.key !in fixedKeys && p.acts.isNotEmpty()) {
            val have = p.acts.map { it.optString("dir", "tap") }.toSet()
            val free = dirs.filter { (it.first !in have || it.first == "to") && it.first != "look" && "look" !in have }
            if (free.isNotEmpty()) {
                bx.addView(Ui.text(ctx, "+ Thêm hướng cho nút này", 13f, Ui.MUTED).apply { setPadding(0, Ui.dp(ctx, 14f), 0, Ui.dp(ctx, 4f)) })
                val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
                for ((d, n) in free) row.addView(Ui.chip(ctx, n).apply {
                    setOnClickListener {
                        val a = newAction(p.key, d, p.acts.first().optString("mode", tab ?: "all"))
                        ConfigStore.actions(cfg).put(a)
                        refresh(); if (d == "path") drawPath(a) else capture(a)
                    }
                }, Ui.lp(w = WRAP_CONTENT).apply { marginEnd = Ui.dp(ctx, 6f) })
                bx.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(row) })
            }
        }

        if (p.key.startsWith("c") && p.acts.isNotEmpty()) bx.addView(Ui.text(ctx, "Xóa nút này", 14f, Ui.DANGER, true).apply {
            setPadding(0, Ui.dp(ctx, 18f), 0, Ui.dp(ctx, 4f))
            setOnClickListener {
                confirm("Xóa nút \"${p.label}\"?", "Xóa nút cùng ${p.acts.size} hướng đã gán.", "Xóa") {
                    for (a in p.acts.toList()) removeAction(a)
                    hidePanel(); refresh()
                }
            }
        })
        bx.addView(Ui.link(ctx, R.drawable.ic_reset, "Đưa nút này về mặc định", color = Ui.MUTED) { resetPoint(p) }, Ui.lp(w = WRAP_CONTENT, top = Ui.dp(ctx, 10f)))
        if (params[p.key] == null && p.acts.isEmpty())
            bx.addView(Ui.text(ctx, if (p.no > 0) "Chỗ chạm thứ ${p.no} của kiểu bấm lần lượt: chỉ cần kéo đặt vị trí." else "Điểm B của một thao tác vuốt A → B: chỉ cần kéo đặt vị trí.", 13f, Ui.MUTED)
                .apply { setPadding(0, Ui.dp(ctx, 8f), 0, 0) })

        showPanelAt(fx(p.key) > 0.5f)
    }

    /** Thao tác đang bung phần kiểu bấm. */
    private var pressOpen: String? = null

    /** Đặt bảng ở phía đối diện với điểm để không che nó. */
    private var panelMoved = false
    private fun showPanelAt(left: Boolean, keepScroll: Boolean = false) {
        if (!panelMoved) {
            (panel.layoutParams as FrameLayout.LayoutParams).gravity = (if (left) Gravity.START else Gravity.END) or Gravity.BOTTOM
            panel.translationX = 0f; panel.translationY = 0f
            panel.requestLayout()
        }
        panel.alpha = 1f
        panel.visibility = View.VISIBLE
        if (!keepScroll) panel.scrollTo(0, 0)
    }

    private fun hidePanel() { panel.visibility = View.GONE; selected = null; panelMoved = false }

    private fun hideKeyboard(v: View) {
        (ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
            .hideSoftInputFromWindow(v.windowToken, 0)
    }

    private fun renamePoint(p: Pt) {
        val b = box()
        b.addView(Ui.text(ctx, "Đổi tên nút", 16f, Ui.TEXT, true))
        val f = EditText(ctx).apply {
            setText(p.label); inputType = InputType.TYPE_CLASS_TEXT; setSelectAllOnFocus(true); Ui.styleField(this)
        }
        b.addView(f, Ui.lp(top = Ui.dp(ctx, 8f)))
        b.addView(Ui.button(ctx, "Lưu", true) {
            val name = f.text?.toString()?.trim().orEmpty()
            if (name.isNotEmpty()) {
                ConfigStore.setPointName(cfg, p.key, name)
                for (a in p.acts) {
                    a.put("group", name)
                    if (a.optString("id") != "dash") a.put("name", "$name · " + dirName(a.optString("dir", "tap")).substringBefore(" ↑")
                        .substringBefore(" ↓").substringBefore(" ←").substringBefore(" →"))
                }
            }
            hideKeyboard(f); hideModal(); refresh()
        }, Ui.lp(top = Ui.dp(ctx, 10f)))
        showModal(b)
        f.requestFocus()
    }

    // ----- Thêm / xóa -----

    private var seq = 0
    private fun newId() = "c" + System.currentTimeMillis().toString(36) + (seq++)

    private fun newAction(point: String, dir: String, mode: String): JSONObject {
        val name = ConfigStore.pointName(cfg, point)
        val short = dirName(dir).substringBefore(" ↑").substringBefore(" ↓").substringBefore(" ←").substringBefore(" →")
        val a = JSONObject().put("id", newId()).put("name", "$name · $short").put("group", name).put("custom", true)
            .put("mode", mode).put("at", point).put("dir", dir).put("combos", JSONArray())
        if (dir == "to") {
            val to = newId()
            setPos(to, (fx(point) + 0.08f).coerceAtMost(0.97f), fy(point))
            a.put("to", to)
        }
        return a
    }

    /** Chọn loại nút mới: nút thường, nút chiêu (ngắm bằng cần phải), vùng xoay camera. */
    private fun addChooser() {
        val b = box()
        b.addView(Ui.text(ctx, "Thêm gì?", 17f, Ui.TEXT, true))
        fun opt(t: String, s: String, f: () -> Unit) = b.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 10f), Ui.dp(ctx, 12f), Ui.dp(ctx, 10f))
            background = Ui.bg(Ui.CARD2, 16f, null, ctx)
            addView(Ui.text(ctx, t, 15f, Ui.TEXT, true)); addView(Ui.text(ctx, s, 12f, Ui.MUTED))
            setOnClickListener { hideModal(); f() }
        }, Ui.lp(top = Ui.dp(ctx, 8f)))
        opt("Nút bấm", "Chạm, giữ, vuốt. Dùng cho hầu hết nút trong game") { addPoint() }
        opt("Nút chiêu (ngắm)", "Giữ nút + gạt cần phải để chọn hướng, nhả là tung. Cho game MOBA, ném lựu đạn") { addPoint("aim") }
        val haveLook = allActs().any { visible(it) && it.optString("dir") == "look" }
        opt(if (haveLook) "Vùng xoay camera (đã có)" else "Vùng xoay camera", "Cần phải xoay góc nhìn / ngắm. Cho game bắn súng, nhập vai") {
            if (haveLook) { selected = allActs().first { visible(it) && it.optString("dir") == "look" }.optString("at"); refresh() }
            else addPoint("look")
        }
        b.addView(Ui.button(ctx, "Hủy") { hideModal() }, Ui.lp(top = Ui.dp(ctx, 10f)))
        showModal(b)
    }

    private fun addPoint(kind: String = "tap") {
        val custom = allActs().map { it.optString("at") }.filter { it.startsWith("c") }.toSet().size
        val key = newId()
        val name = when (kind) { "look" -> "Xoay camera"; "aim" -> "Chiêu ${custom + 1}"; else -> "Nút ${custom + 1}" }
        // Đặt giữa màn hình, lệch dần để nút mới không đè lên nút mới tạo trước đó
        val off = (custom % 5) * 0.04f
        if (kind == "look") setPos(key, 0.66f, 0.38f) else setPos(key, 0.45f + off, 0.40f + off)
        ConfigStore.setPointName(cfg, key, name)
        val na = newAction(key, kind, tab ?: "all")
        if (kind == "look") na.put("name", "Xoay camera")
        ConfigStore.actions(cfg).put(na)
        selected = key
        refresh()
        toast(when (kind) {
            "look" -> "Đã thêm vùng xoay camera. Kéo tới chỗ trống bên phải màn game. Gạt cần phải để xoay."
            "aim" -> "Đã thêm \"$name\". Kéo lên đúng nút chiêu trong game, rồi gán nút ở bảng bên cạnh."
            else -> "Đã thêm \"$name\". Kéo tới đúng chỗ, rồi gán nút và thêm hướng vuốt ở bảng bên cạnh."
        })
        if (kind == "aim") capture(na)
    }

    private fun removeAction(a: JSONObject) {
        Press.set(cfg, a, "") // bỏ luôn các chỗ chạm lần lượt
        val acts = ConfigStore.actions(cfg)
        for (i in acts.length() - 1 downTo 0) if (acts.getJSONObject(i) === a) acts.remove(i)
        // Chỉ xóa điểm khi không còn thao tác nào khác dùng nó
        val used = allActs().flatMap { listOf(it.optString("at"), it.optString("to")) }.toSet()
        for (k in listOf(a.optString("at"), a.optString("to"))) if (k.startsWith("c") && k !in used) {
            pos().remove(k); cfg.optJSONObject("names")?.remove(k)
        }
    }

    // ----- Vẽ đường vuốt bằng ngón tay -----

    /** Phủ một lớp để vẽ: đường vẽ được nhớ cả hình lẫn nhịp nhanh chậm, tính từ chấm của nút. */
    @SuppressLint("ClickableViewAccessibility")
    private fun drawPath(a: JSONObject) {
        hidePanel(); canvasView.invalidate()
        val (sw, sh) = realSize(); val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.ACCENT; style = Paint.Style.STROKE; strokeWidth = Ui.dp(ctx, 5f).toFloat(); strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        val line = android.graphics.Path(); val got = ArrayList<FloatArray>(); var t0 = 0L
        val layer = object : FrameLayout(ctx) {
            init { setWillNotDraw(false); setBackgroundColor(Color.argb(140, 0, 0, 0)) }
            override fun onDraw(c: Canvas) { super.onDraw(c); c.drawPath(line, pen) }
            override fun onTouchEvent(e: MotionEvent): Boolean {
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { t0 = e.eventTime; got.clear(); line.reset(); line.moveTo(e.x, e.y); got.add(floatArrayOf(e.rawX, e.rawY, 0f)) }
                    MotionEvent.ACTION_MOVE -> { line.lineTo(e.x, e.y); val t = (e.eventTime - t0).toFloat(); if (got.isNotEmpty() && t - got.last()[2] >= 14 && got.size < 90) got.add(floatArrayOf(e.rawX, e.rawY, t)) }
                    MotionEvent.ACTION_UP -> {
                        got.add(floatArrayOf(e.rawX, e.rawY, (e.eventTime - t0).toFloat().coerceAtLeast(30f)))
                        val far = got.maxOf { hypot(it[0] - got[0][0], it[1] - got[0][1]) }
                        if (far < Ui.dp(ctx, 24f)) { got.clear(); line.reset(); invalidate(); toast("Đường vẽ ngắn quá, vẽ lại dài hơn"); return true }
                        fun r(v: Float) = Math.round(v * 10000) / 10000.0
                        val q = JSONArray(got.map { JSONArray(listOf(r((it[0] - got[0][0]) / sw), r((it[1] - got[0][1]) / sh), it[2].toInt())) })
                        a.put("path", q); a.remove("pathMs"); propagate(a) { o -> o.put("path", JSONArray(q.toString())); o.remove("pathMs") }
                        hideModal(); selected = a.optString("at"); refresh()
                        if (ConfigStore.combos(a).isEmpty()) capture(a)
                    }
                }
                invalidate(); return true
            }
        }
        layer.addView(Ui.text(ctx, "Vẽ đường vuốt bằng ngón tay, nhấc tay là xong", 16f, Ui.TEXT, true).apply { background = Ui.bg(Ui.CARD, 100f, null, ctx); setPadding(Ui.dp(ctx, 22f), Ui.dp(ctx, 13f), Ui.dp(ctx, 22f), Ui.dp(ctx, 13f)); includeFontPadding = false },
            FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = Ui.dp(ctx, 34f) })
        layer.addView(Ui.button(ctx, "Hủy") { hideModal() }, FrameLayout.LayoutParams(WRAP_CONTENT, Ui.dp(ctx, 44f), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = Ui.dp(ctx, 18f) })
        modal.removeAllViews(); modal.addView(layer, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)); modal.visibility = View.VISIBLE
    }

    // ----- Gán tổ hợp bằng tay cầm -----

    private fun capture(a: JSONObject) {
        val b = box()
        b.addView(Ui.text(ctx, "Bấm trên tay cầm", 17f, Ui.TEXT, true))
        b.addView(Ui.text(ctx, "Cho: ${a.optString("name")}", 14f, Ui.ACCENT_TEXT, true).apply { setPadding(0, Ui.dp(ctx, 4f), 0, 0) })
        b.addView(Ui.text(ctx, "Bấm một nút, hoặc giữ nút phụ (RB, LB, LT…) rồi bấm nút chính.", 13f, Ui.MUTED)
            .apply { setPadding(0, Ui.dp(ctx, 8f), 0, Ui.dp(ctx, 14f)) })
        b.addView(Ui.button(ctx, "Hủy") { hideModal() })
        showModal(b)
        editor?.requestFocus()
        pad.onCombo = { combo -> hideModal(); assign(a, combo) }
    }

    private fun assign(a: JSONObject, combo: String) {
        val reserved = ConfigStore.reservedKeys(cfg)
        combo.split("+").firstOrNull { it in reserved }?.let { toast(reserved[it]!!); return }
        if (a.optString("id") == "dash" && combo.contains("+")) { toast("Dash chỉ gán được 1 nút (giữ nút đó để chạy)"); return }
        if (combo in ConfigStore.combos(a)) return
        val owner = ConfigStore.comboOwner(cfg, a, combo)
        val doIt = {
            owner?.let { ConfigStore.setCombos(it, ConfigStore.combos(it) - combo) }
            ConfigStore.setCombos(a, ConfigStore.combos(a) + combo)
            propagate(a) { x -> if (combo !in ConfigStore.combos(x)) {
                ConfigStore.comboOwner(cfg, x, combo)?.let { o -> ConfigStore.setCombos(o, ConfigStore.combos(o) - combo) }
                ConfigStore.setCombos(x, ConfigStore.combos(x) + combo) } }
            refresh()
        }
        if (owner == null) doIt()
        else confirm("Tổ hợp đã được dùng",
            "${ConfigStore.pretty(combo)} đang dùng cho \"${owner.optString("name")}\". Chuyển sang \"${a.optString("name")}\"?",
            "Chuyển") { doIt() }
    }
}

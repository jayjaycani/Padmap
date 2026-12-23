package com.padmap

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/** Xếp các mảnh thành hàng, tự xuống dòng, canh giữa hoặc canh trái. */
class Flow(c: Context, private val gap: Int, private val center: Boolean = true) : ViewGroup(c) {
    private fun rows(w: Int): List<List<View>> {
        val out = ArrayList<ArrayList<View>>(); var x = 0
        for (i in 0 until childCount) {
            val v = getChildAt(i); if (v.visibility == GONE) continue
            if (out.isEmpty() || x + v.measuredWidth > w) { out.add(ArrayList()); x = 0 }
            out.last().add(v); x += v.measuredWidth + gap
        }
        return out
    }
    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws)
        for (i in 0 until childCount) getChildAt(i).measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        val r = rows(w)
        setMeasuredDimension(w, r.sumOf { l -> l.maxOf { it.measuredHeight } } + max(0, r.size - 1) * gap)
    }
    override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) {
        var y = 0
        for (row in rows(r - l)) {
            val tot = row.sumOf { it.measuredWidth } + gap * (row.size - 1)
            var x = if (center) ((r - l) - tot) / 2 else 0
            val h = row.maxOf { it.measuredHeight }
            for (v in row) { v.layout(x, y + (h - v.measuredHeight) / 2, x + v.measuredWidth, y + (h + v.measuredHeight) / 2); x += v.measuredWidth + gap }
            y += h + gap
        }
    }
}

/**
 * Sân khấu ở đầu Trang chủ. Màu cả vùng cho biết trạng thái từ xa:
 * đêm (chưa kích hoạt) → bình minh (sẵn sàng) → ban ngày cam (đang chạy).
 * Linh vật thở, chớp mắt; có tay cầm thì mắt nhìn theo cần analog thật.
 */
@SuppressLint("ViewConstructor")
class Stage(c: Context, private val onMain: () -> Unit, private val onAct: () -> Unit, private val onPad: () -> Unit, private val onPlan: () -> Unit) : FrameLayout(c) {
    class Scene(val top: Int, val bottom: Int, val disc1: Int, val disc2: Int, val text: Int, val chip: Int, val ok: Int, val bad: Int, val ctaBg: Int, val ctaFg: Int)
    enum class Look { NIGHT, DAWN, DAY }

    companion object {
        private fun hex(v: Long) = v.toInt()
        fun scene(l: Look): Scene = when (l) {
            Look.DAY -> Scene(hex(0xFFFF8526), hex(0xFFFA690F), hex(0xFFFFA460), hex(0xFFFF9549), hex(0xFF1E0E02), Color.argb(34, 30, 14, 2), hex(0xFF0B6B36), hex(0xFF8A1C00), hex(0xFF1E0E02), Color.WHITE)
            Look.DAWN -> if (Ui.light) Scene(hex(0xFFFFF0E2), hex(0xFFFFDDBF), hex(0xFFFFB06A), hex(0xFFFFE0C4), hex(0xFF2A1405), Color.argb(165, 255, 255, 255), hex(0xFF189450), hex(0xFFD9480F), Ui.ACCENT, Ui.ON_ACCENT)
                else Scene(hex(0xFF1D1411), hex(0xFF45230F), hex(0xFF8A4512), hex(0xFF4A260F), hex(0xFFFFF6EF), Color.argb(28, 255, 255, 255), hex(0xFF3DDC84), hex(0xFFFF8A5C), Ui.ACCENT, Ui.ON_ACCENT)
            Look.NIGHT -> if (Ui.light) Scene(hex(0xFFE9ECFA), hex(0xFFD3DAF3), hex(0xFFB9C3EC), hex(0xFFDEE3F6), hex(0xFF1B2145), Color.argb(165, 255, 255, 255), hex(0xFF189450), hex(0xFFD9480F), Ui.ACCENT, Ui.ON_ACCENT)
                else Scene(hex(0xFF14172A), hex(0xFF1C2140), hex(0xFF313866), hex(0xFF20254A), hex(0xFFEEF0FF), Color.argb(26, 255, 255, 255), hex(0xFF3DDC84), hex(0xFFFF8A5C), Ui.ACCENT, Ui.ON_ACCENT)
        }
    }

    private fun dp(v: Float) = Ui.dp(context, v).toFloat()

    val title: TextView = Ui.text(c, "", 29f, Ui.TEXT, true).apply { gravity = Gravity.CENTER; accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE }
    val note: TextView = Ui.even(Ui.text(c, "", 14f, Ui.TEXT)).apply { gravity = Gravity.CENTER; visibility = GONE; setPadding(Ui.dp(c, 8f), Ui.dp(c, 4f), Ui.dp(c, 8f), 0) }
    val links = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; isBaselineAligned = false }
    private val bar = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private val word = Ui.text(c, "PadMap", 20f, Ui.TEXT, true).apply { typeface = Ui.font(c, 800) }
    private val barBtns = ArrayList<ImageView>()
    private val slot = View(c)
    private val wide = Ui.flat(c)
    private val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
    private val chips = Flow(c, Ui.dp(c, 8f))
    private val actChip = chip { onAct() }
    private val padChip = chip { onPad() }
    private val planChip = chip { onPlan() }.apply { visibility = GONE; tag = "c:plan" }
    private val cta = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; minimumHeight = Ui.dp(c, 58f); isClickable = true; isFocusable = true }
    private val ctaIcon = ImageView(c)
    private val ctaSpin = ProgressBar(c, null, android.R.attr.progressBarStyleSmall).apply { visibility = GONE }
    private val ctaText = Ui.text(c, "", 17.5f, Ui.ON_ACCENT, true).apply { includeFontPadding = false }
    /** Nút chính (để hướng dẫn từng bước khoét sáng). */
    val mainButton: View get() = cta

    private var from = scene(Look.NIGHT)
    private var to = from
    private var look: Look? = null
    private var reveal = 1f
    private var ox = 0f; private var oy = 0f
    private var tapAt = 0L
    private var hasPad = false
    var onScene: ((Look) -> Unit)? = null

    init {
        setWillNotDraw(false)
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) { val r = dp(36f); o.setRoundRect(0, -r.toInt() * 2, v.width, v.height, r) }
        }
        bar.addView(word, Ui.lp(w = 0, weight = 1f))
        col.addView(bar, Ui.lp(h = Ui.dp(c, 52f)))
        val cf = resources.configuration; val hdp = cf.screenHeightDp
        slot.setOnClickListener { poke() }; slot.isFocusable = false
        slot.isSoundEffectsEnabled = false; slot.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        // Điện thoại xoay ngang: linh vật bên trái, chữ và nút bên phải, để nút chính luôn nằm trong màn
        val info = if (!wide) col else LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        if (wide) col.addView(LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(slot, LinearLayout.LayoutParams(0, Ui.dp(c, 164f), .72f))
            addView(info, LinearLayout.LayoutParams(0, -2, 1f))
        }) else col.addView(slot, Ui.lp(h = Ui.dp(c, if (hdp < 700) 142f else 172f)))
        info.addView(title, Ui.lp(top = Ui.dp(c, 6f)))
        info.addView(note)
        chips.addView(actChip); chips.addView(padChip); chips.addView(planChip)
        info.addView(chips, Ui.lp(top = Ui.dp(c, 11f)))
        info.addView(links, Ui.lp(top = Ui.dp(c, 6f)))
        cta.addView(ctaSpin, LinearLayout.LayoutParams(Ui.dp(c, 20f), Ui.dp(c, 20f)).apply { marginEnd = Ui.dp(c, 10f) })
        cta.addView(ctaIcon, LinearLayout.LayoutParams(Ui.dp(c, 20f), Ui.dp(c, 20f)).apply { marginEnd = Ui.dp(c, 9f) })
        cta.addView(ctaText)
        cta.isFocusedByDefault = true // cầm tay cầm bấm A là trúng ngay nút chính
        cta.setOnClickListener { tapAt = SystemClock.uptimeMillis(); performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY); onMain() }
        Ui.press(cta)
        info.addView(cta, Ui.lp(top = Ui.dp(c, 17f)))
        addView(col, LayoutParams(-1, -2))
        applyColors(to)
    }

    fun setInsets(top: Int, left: Int, right: Int) {
        val s = Ui.sidePad(context, Ui.dp(context, 20f), left + right)
        col.setPadding(s + left, top, s + right, Ui.dp(context, 20f))
    }

    fun addBarButton(icon: Int, desc: String, f: () -> Unit, long: (() -> Unit)? = null) {
        val b = Ui.iconButton(context, icon, desc, to.text) { f() }
        if (long != null) b.setOnLongClickListener { long(); true }
        barBtns.add(b); bar.addView(b)
        (b.layoutParams as LinearLayout.LayoutParams).marginEnd = if (barBtns.size == 2) -Ui.dp(context, 8f) else 0
    }

    private fun chip(f: () -> Unit) = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        minimumHeight = Ui.dp(context, 36f); setPadding(Ui.dp(context, 11f), 0, Ui.dp(context, 13f), 0)
        addView(View(context), LinearLayout.LayoutParams(Ui.dp(context, 8f), Ui.dp(context, 8f)).apply { marginEnd = Ui.dp(context, 7f) })
        addView(Ui.text(context, "", 13f, Ui.TEXT, true).apply { includeFontPadding = false; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        isClickable = true; isFocusable = true; setOnClickListener { f() }
        Ui.press(this, 0.95f)
    }

    private var actOk = false
    private var planOk = true
    /** Ô thứ ba: còn bao lâu dùng thử. null = ẩn. Gọi trước [update]. */
    fun plan(t: String?, ok: Boolean) { planOk = ok; planChip.visibility = if (t == null) GONE else VISIBLE; (planChip.getChildAt(1) as TextView).text = t ?: "" }
    private fun paintChip(v: LinearLayout, s: Scene, ok: Boolean) {
        v.background = Ui.bg(s.chip, 100f, null, context)
        v.foreground = Ui.ripple(context, 100f, onDark = Color.luminance(s.text) > .5f)
        v.getChildAt(0).background = Ui.bg(if (ok) s.ok else s.bad, 4f, null, context)
        (v.getChildAt(1) as TextView).setTextColor(s.text)
    }

    private fun applyColors(s: Scene) {
        title.setTextColor(s.text); note.setTextColor(s.text); word.setTextColor(s.text)
        for (b in barBtns) { b.imageTintList = ColorStateList.valueOf(s.text); b.foreground = Ui.ripple(context, 22f, onDark = Color.luminance(s.text) > .5f) }
        for (i in 0 until links.childCount) (links.getChildAt(i) as? TextView)?.let {
            it.setTextColor(s.text); it.compoundDrawableTintList = ColorStateList.valueOf(s.text)
            it.background = Ui.bg(s.chip, 100f, null, context); it.foreground = Ui.ripple(context, 100f, onDark = Color.luminance(s.text) > .5f)
        }
        paintChip(actChip, s, actOk); paintChip(padChip, s, hasPad); paintChip(planChip, s, planOk)
        cta.background = Ui.bg(s.ctaBg, 100f, null, context)
        cta.foreground = Ui.ripple(context, 100f, onDark = s.ctaFg == Color.WHITE, ring = if (s.ctaFg == Color.WHITE) Color.WHITE else s.text)
        ctaText.setTextColor(s.ctaFg); ctaIcon.imageTintList = ColorStateList.valueOf(s.ctaFg); ctaSpin.indeterminateTintList = ColorStateList.valueOf(s.ctaFg)
    }

    /** Cập nhật toàn bộ sân khấu theo trạng thái. */
    fun update(l: Look, m: Mascot.Mood, titleText: String, noteText: String?, actText: String, act: Boolean, padText: String, pad: Boolean,
               button: String, icon: Int, busy: Boolean) {
        title.text = titleText
        note.text = noteText ?: ""; note.visibility = if (noteText.isNullOrEmpty()) GONE else VISIBLE
        (actChip.getChildAt(1) as TextView).text = actText; (padChip.getChildAt(1) as TextView).text = padText
        actOk = act; hasPad = pad; actor.mood = m
        // Nằm ngang chỉ đủ chỗ cho một hàng: kích hoạt xong rồi thì nhường chỗ cho ô bản quyền
        actChip.visibility = if (wide && act && planChip.visibility == VISIBLE) GONE else VISIBLE
        links.visibility = if ((0 until links.childCount).any { links.getChildAt(it).visibility == VISIBLE }) VISIBLE else GONE
        ctaText.text = button; ctaIcon.setImageResource(icon)
        ctaIcon.visibility = if (busy) GONE else VISIBLE; ctaSpin.visibility = if (busy) VISIBLE else GONE
        cta.isEnabled = !busy; cta.contentDescription = button
        val s = scene(l)
        if (look == null || !isLaidOut || !ValueAnimator.areAnimatorsEnabled()) {
            from = s; to = s; reveal = 1f; applyColors(s)
        } else if (l != look) {
            from = to; to = s; reveal = 0f
            // Vừa bấm nút: màu mới tràn ra từ nút. Tự đổi: tràn ra từ sau lưng linh vật.
            val tapped = SystemClock.uptimeMillis() - tapAt < 2500
            val v: View = if (tapped) cta else slot
            center(v); ox = rc.exactCenterX(); oy = rc.exactCenterY()
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 560; interpolator = DecelerateInterpolator(1.4f)
                var done = false
                addUpdateListener { reveal = it.animatedValue as Float; if (!done && reveal > .22f) { done = true; applyColors(s) }; postInvalidateOnAnimation() }
                start()
            }
            if (l == Look.DAY) poke()
        } else applyColors(s)
        if (look != l) { look = l; onScene?.invoke(l) }
        invalidate()
    }

    private val actor = MascotActor(c)
    /** Cần analog thật: mắt linh vật nhìn theo. */
    fun stick(x: Float, y: Float) { actor.stick(x, y); postInvalidateOnAnimation() }
    /** Nhảy nhẹ một cái (chạm vào linh vật, bấm nút tay cầm, vừa bật map). */
    fun poke() { actor.poke(); postInvalidateOnAnimation() }

    // ---------- Vẽ ----------

    private val rc = android.graphics.Rect()
    /** Khung của một mảnh con tính theo sân khấu, để vào [rc]. */
    private fun center(v: View) { rc.set(0, 0, v.width, v.height); offsetDescendantRectToMyCoords(v, rc) }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clip = Path()
    private val stars = floatArrayOf(.10f, .24f, 1.6f, .22f, .13f, 1.1f, .81f, .20f, 1.7f, .92f, .33f, 1.1f, .14f, .43f, 1.2f, .87f, .47f, 1.5f, .72f, .12f, 1f, .05f, .36f, 1f, .29f, .30f, .9f)

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        val live = ValueAnimator.areAnimatorsEnabled()
        val w = width.toFloat(); val h = height.toFloat()
        center(slot); val cx = rc.exactCenterX(); val cy = rc.exactCenterY()
        val r = slot.height * .6f
        paint(c, from, w, h, cx, cy, r, now, live)
        if (reveal < 1f) {
            val m = max(hypot(ox, oy), max(hypot(w - ox, oy), max(hypot(ox, h - oy), hypot(w - ox, h - oy))))
            c.save(); clip.reset(); clip.addCircle(ox, oy, m * reveal, Path.Direction.CW); c.clipPath(clip)
            paint(c, to, w, h, cx, cy, r, now, live); c.restore()
        } else if (from !== to) { from = to; paint(c, to, w, h, cx, cy, r, now, live) }
        actor.seeking = ctaSpin.visibility == VISIBLE
        actor.draw(c, cx, cy, slot.height / dp(172f) * dp(214f) / 400f, now, live, to.text)
        if (live && isShown && hasWindowFocus()) { if (reveal < 1f || actor.quick(now)) postInvalidateOnAnimation() else postInvalidateDelayed(16) }
    }

    override fun onWindowFocusChanged(f: Boolean) { super.onWindowFocusChanged(f); if (f) invalidate() }

    private fun paint(c: Canvas, s: Scene, w: Float, h: Float, cx: Float, cy: Float, r: Float, now: Long, live: Boolean) {
        p.style = Paint.Style.FILL; p.alpha = 255
        p.shader = LinearGradient(0f, 0f, 0f, h, s.top, s.bottom, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w, h, p); p.shader = null
        val day = s.ctaFg == Color.WHITE
        if (s.top == 0xFF14172A.toInt()) {
            p.color = Color.WHITE
            for (i in stars.indices step 3) {
                val a = if (live) .45f + .4f * sin(now / 900.0 + i * 1.7).toFloat() else .7f
                p.alpha = (a * 200).toInt().coerceIn(20, 220)
                c.drawCircle(stars[i] * w, stars[i + 1] * h, dp(stars[i + 2]) * .8f, p)
            }
            p.alpha = 255
        }
        if (day) {
            // Vòng sóng lan ra: đang chạy
            p.style = Paint.Style.STROKE; p.strokeWidth = dp(1.5f); p.color = Color.WHITE
            for (i in 0..2) {
                val t = if (live) ((now % 3600L) / 3600f + i / 3f) % 1f else (i + 1) / 4f
                p.alpha = ((1f - t) * 120).toInt(); c.drawCircle(cx, cy, r * (1f + t * 1.05f), p)
            }
            p.alpha = 255; p.style = Paint.Style.FILL
        }
        p.shader = LinearGradient(0f, cy - r, 0f, cy + r, s.disc1, s.disc2, Shader.TileMode.CLAMP); c.drawCircle(cx, cy, r, p); p.shader = null
    }
}

/** Linh vật có hồn: thở, chớp mắt, nhìn quanh khi rảnh, nhìn theo cần analog thật, nhảy khi được chạm. */
class MascotActor(private val ctx: Context) {
    var mood = Mascot.Mood.SLEEP
    /** Đang kích hoạt: đèn trên trán nháy nhanh. */
    var seeking = false
    private val art = MascotArt()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadow = RadialGradient(0f, 0f, 150f, Color.argb(70, 0, 0, 0), Color.TRANSPARENT, Shader.TileMode.CLAMP)
    private var sx = 0f; private var sy = 0f; private var stickAt = 0L; private var pokeAt = 0L
    private var gx = 0f; private var gy = 0f; private var tx = 0f; private var ty = 0f
    private var nextLook = 0L; private var blinkAt = 0L; private var last = 0L

    private fun dp(v: Float) = Ui.dp(ctx, v).toFloat()
    fun stick(x: Float, y: Float) { sx = x; sy = y; stickAt = SystemClock.uptimeMillis() }
    fun poke() { pokeAt = SystemClock.uptimeMillis() }
    /** Đang có chuyển động nhanh, cần vẽ theo nhịp màn hình. */
    fun quick(now: Long) = now - stickAt < 400 || now - pokeAt < 600

    /** Vẽ quanh tâm (cx, cy); s = px cho mỗi đơn vị của nét vẽ (rộng 400). live = false: đứng yên. */
    fun draw(c: Canvas, cx: Float, cy: Float, s: Float, now: Long, live: Boolean, zColor: Int) {
        val dt = (now - last).coerceIn(1, 64) / 16f; last = now
        if (now - stickAt < 700 && hypot(sx, sy) > .08f) { tx = sx; ty = sy }
        else if (now > nextLook) {
            nextLook = now + Random.nextLong(1500, 3800)
            if (mood == Mascot.Mood.SAD) { tx = if (Random.nextBoolean()) -.9f else .9f; ty = .55f }
            else if (Random.nextInt(5) < 2) { tx = 0f; ty = 0f } else { tx = Random.nextFloat() * 1.6f - .8f; ty = Random.nextFloat() * .9f - .5f }
        }
        val k = 1f - Math.pow(.80, dt.toDouble()).toFloat()
        gx += (tx - gx) * k; gy += (ty - gy) * k
        if (blinkAt == 0L) blinkAt = now + 1800 else if (now > blinkAt + 600) blinkAt = now + Random.nextLong(2000, 5400)
        val b = now - blinkAt
        val lid = if (live && b in 0..170) 1f - Math.abs(b / 85f - 1f) else 0f

        val period = if (mood == Mascot.Mood.SLEEP) 4200.0 else 3000.0
        val bob = if (live) sin(now / period * 2 * PI).toFloat() else 0f
        var squash = 1f + bob * .008f
        var lift = bob * dp(3.5f)
        val pk = (now - pokeAt) / 520f
        if (live && pk in 0f..1f) { lift -= sin(pk * PI).toFloat() * dp(15f); squash += sin(pk * 2 * PI).toFloat() * .05f }

        // Bóng dưới chân: nhảy cao thì bóng nhỏ lại
        val sh = 1f - (dp(4f) - lift).coerceIn(0f, dp(20f)) / dp(60f)
        c.save(); c.translate(cx, cy + 118f * s); c.scale(s * sh, s * .13f * sh)
        p.shader = shadow; c.drawCircle(0f, 0f, 150f, p); p.shader = null; c.restore()

        c.save(); c.translate(cx, cy + lift); c.scale(s / squash, s * squash); c.translate(-200f, -152f)
        val led = when (mood) {
            Mascot.Mood.HAPPY, Mascot.Mood.READY -> Mascot.LED_ON
            Mascot.Mood.SAD -> if (!live || (now / 550) % 2 == 0L) Mascot.LED_SEEK else 0
            else -> if (seeking && (now / 300) % 2 == 0L) Mascot.LED_SEEK else 0
        }
        val cheer = mood == Mascot.Mood.READY && live && pk in 0f..1.3f
        art.draw(c, if (cheer) Mascot.Mood.HAPPY else mood, if (live) gx else 0f, if (live) gy else if (mood == Mascot.Mood.SAD) .6f else 0f, lid, led)
        c.restore()

        if (mood == Mascot.Mood.SLEEP) {
            p.typeface = Ui.font(ctx, 800); p.textSkewX = -.18f
            for (i in 0..2) {
                val t = if (live) ((now % 3900L) / 3900f + i / 3f) % 1f else (i + 1) / 4f
                p.color = zColor; p.alpha = (sin(t * PI) * 220).toInt().coerceIn(0, 255)
                p.textSize = s * (46f - 23f * t)
                c.drawText("z", cx + s * (128f + 62f * t), cy - s * (62f + 105f * t), p)
            }
            p.alpha = 255; p.textSkewX = 0f
        }
    }
}

/** Khung cảnh nhỏ có linh vật, dùng ở màn giới thiệu. */
class SceneView(c: Context) : View(c) {
    private val actor = MascotActor(c)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var s = Stage.scene(Stage.Look.DAY)
    private var day = true
    var mascot = true
    /** Chỉ có nền màu, để đặt thứ khác lên (mã QR). */
    var plain = false
    /** Nằm ở nửa trái màn ngang: bo hai góc bên phải thay cho hai góc dưới. */
    var side = false; set(v) { field = v; invalidateOutline() }
    fun show(l: Stage.Look, m: Mascot.Mood) { s = Stage.scene(l); day = l == Stage.Look.DAY; actor.mood = m; actor.poke(); invalidate() }
    val textColor get() = s.text

    init {
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) { val r = Ui.dp(context, 36f); if (side) o.setRoundRect(-r * 2, 0, v.width, v.height, r.toFloat()) else o.setRoundRect(0, -r * 2, v.width, v.height, r.toFloat()) }
        }
        setOnClickListener { actor.poke(); invalidate() }; isSoundEffectsEnabled = false; isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis(); val live = ValueAnimator.areAnimatorsEnabled()
        val w = width.toFloat(); val h = height.toFloat(); val cx = w / 2; val cy = h * .54f; val r = minOf(w, h) * .33f
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(0f, 0f, 0f, h, s.top, s.bottom, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w, h, p); p.shader = null
        if (plain) return
        if (day) {
            p.style = Paint.Style.STROKE; p.strokeWidth = Ui.dp(context, 1.5f).toFloat(); p.color = Color.WHITE
            for (i in 0..2) { val t = if (live) ((now % 3600L) / 3600f + i / 3f) % 1f else (i + 1) / 4f; p.alpha = ((1f - t) * 120).toInt(); c.drawCircle(cx, cy, r * (1f + t * 1.05f), p) }
            p.alpha = 255; p.style = Paint.Style.FILL
        }
        p.shader = LinearGradient(0f, cy - r, 0f, cy + r, s.disc1, s.disc2, Shader.TileMode.CLAMP); c.drawCircle(cx, cy, r, p); p.shader = null
        if (mascot) actor.draw(c, cx, cy, r * 2.05f / 400f, now, live, s.text)
        if (live && isShown && hasWindowFocus()) { if (actor.quick(now)) postInvalidateOnAnimation() else postInvalidateDelayed(16) }
    }
    override fun onWindowFocusChanged(f: Boolean) { super.onWindowFocusChanged(f); if (f) invalidate() }
}

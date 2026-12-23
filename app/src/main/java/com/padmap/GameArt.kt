package com.padmap

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.max

/**
 * Tranh cho thẻ trò chơi. Lấy icon gốc trong game (không qua khung của hãng máy) vẽ tràn viền,
 * rồi pha chính icon đó thành nền mờ, nên game nào cũng có thẻ mang màu riêng của nó.
 */
object GameArt {
    /** icon: vuông tràn viền · cover: nền mờ nhỏ (phóng to khi vẽ). */
    class Art(val icon: Bitmap, val cover: Bitmap)

    private const val N = 256
    private const val S = 48
    private val cache = ConcurrentHashMap<String, Art>()
    private val pool = Executors.newFixedThreadPool(2)
    private val ui = Handler(Looper.getMainLooper())

    private fun key(c: Context, id: String, pkg: String?, name: String) =
        "$id|$pkg|${GameApps.customIconStamp(c, id)}|${if (pkg == null) name else ""}"

    fun cached(c: Context, id: String, pkg: String?, name: String): Art? = cache[key(c, id, pkg, name)]

    /** Tranh của trò; chưa có trong bộ nhớ thì làm ở luồng nền rồi trả sau. */
    fun load(c: Context, id: String, pkg: String?, name: String, into: (Art) -> Unit) {
        val k = key(c, id, pkg, name)
        cache[k]?.let { into(it); return }
        val app = c.applicationContext
        pool.execute {
            val a = cache[k] ?: make(app, id, pkg, name).also { cache[k] = it }
            ui.post { into(a) }
        }
    }

    private fun make(c: Context, id: String, pkg: String?, name: String): Art {
        val raw = try { raw(c, id, pkg) } catch (_: Throwable) { null } ?: return letter(c, name, ConfigStore.templateId(c, id).takeIf { t -> Ready.LIST.any { it.template == t } })
        val cover = cover(raw)
        return Art(square(raw, cover), cover)
    }

    private fun raw(c: Context, id: String, pkg: String?): Bitmap? {
        (GameApps.customIcon(c, id) as? BitmapDrawable)?.bitmap?.let { return Bitmap.createScaledBitmap(it, N, N, true) }
        pkg ?: return null
        val pm = c.packageManager
        val d: Drawable = try {
            val ai = pm.getApplicationInfo(pkg, 0)
            pm.getResourcesForApplication(ai).getDrawableForDensity(ai.icon, DisplayMetrics.DENSITY_XXXHIGH, null)
        } catch (_: Throwable) { null } ?: GameApps.icon(c, pkg) ?: return null
        return flat(d)
    }

    /** Vẽ icon ra bitmap vuông. Icon thích ứng: lấy đúng phần nhìn thấy, tràn viền. */
    fun flat(d: Drawable): Bitmap {
        val b = Bitmap.createBitmap(N, N, Bitmap.Config.ARGB_8888); val cv = Canvas(b)
        if (d is AdaptiveIconDrawable) {
            val o = N / 4
            for (l in listOf(d.background, d.foreground)) { l ?: continue; l.setBounds(-o, -o, N + o, N + o); l.draw(cv) }
        } else { d.setBounds(0, 0, N, N); d.draw(cv) }
        return b
    }

    /** Icon tròn / bo góc sẵn: phóng nhẹ, góc trống được đắp bằng nền mờ cho thành hình vuông đầy. */
    private fun square(raw: Bitmap, cover: Bitmap): Bitmap {
        fun a(x: Float, y: Float) = Color.alpha(raw.getPixel((x * (N - 1)).toInt(), (y * (N - 1)).toInt()))
        val corners = listOf(a(.04f, .04f), a(.96f, .04f), a(.04f, .96f), a(.96f, .96f)).count { it < 128 }
        if (corners == 0) return raw
        val edges = listOf(a(.5f, .05f), a(.5f, .95f), a(.05f, .5f), a(.95f, .5f)).count { it > 200 }
        val out = Bitmap.createBitmap(N, N, Bitmap.Config.ARGB_8888); val cv = Canvas(out)
        val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        cv.drawBitmap(cover, null, Rect(0, 0, N, N), p)
        val z = if (edges >= 3) 1.13f else 0.94f
        val m = N * (1 - z) / 2
        cv.drawBitmap(raw, null, RectF(m, m, N - m, N - m), p)
        return out
    }

    /** Nền mờ: thu nhỏ, làm nhòe mạnh (bỏ qua phần trong suốt), tăng màu, ghìm sáng để chữ trắng luôn đọc được. */
    private fun cover(raw: Bitmap): Bitmap {
        var b = raw
        while (b.width > S * 2) b = Bitmap.createScaledBitmap(b, b.width / 2, b.height / 2, true)
        b = Bitmap.createScaledBitmap(b, S, S, true)
        val px = IntArray(S * S); b.getPixels(px, 0, S, 0, 0, S, S)
        val ch = Array(4) { FloatArray(S * S) }
        // Điểm ảnh nhiều màu nặng hơn điểm trắng / xám / đen, nên chữ trắng trong icon không làm nền bị đục
        val w = FloatArray(S * S); val main = FloatArray(3); var sum = 0f; var alphas = 0f
        for (i in px.indices) {
            val a = Color.alpha(px[i]) / 255f; val r = Color.red(px[i]); val g = Color.green(px[i]); val bl = Color.blue(px[i])
            val sat = (maxOf(r, g, bl) - minOf(r, g, bl)) / 255f * a
            w[i] = a * .07f + sat * 1.6f + .0005f
            main[0] += r * sat; main[1] += g * sat; main[2] += bl * sat; sum += sat; alphas += a
        }
        // Màu chủ đạo ngấm vào chỗ không có màu
        for (k in 0..2) main[k] = if (sum > .5f) main[k] / sum else 40f
        val tint = .13f * minOf(1f, sum / maxOf(alphas, 1f) * 4f) + .0005f
        for (i in px.indices) {
            ch[0][i] = Color.red(px[i]) * w[i] + main[0] * tint; ch[1][i] = Color.green(px[i]) * w[i] + main[1] * tint
            ch[2][i] = Color.blue(px[i]) * w[i] + main[2] * tint; ch[3][i] = w[i] + tint
        }
        val tmp = FloatArray(S * S)
        for (c in ch) repeat(3) { box(c, tmp, 5, true); box(tmp, c, 5, false) }
        var lum = 0f
        val rgb = Array(3) { FloatArray(S * S) }
        for (i in px.indices) {
            val a = ch[3][i]
            var r = ch[0][i] / a; var g = ch[1][i] / a; var bl = ch[2][i] / a
            val m = (r + g + bl) / 3
            r = m + (r - m) * 1.18f; g = m + (g - m) * 1.18f; bl = m + (bl - m) * 1.18f
            rgb[0][i] = r; rgb[1][i] = g; rgb[2][i] = bl
            lum += (.3f * r + .59f * g + .11f * bl) / (S * S)
        }
        val all = if (lum > 112f) 112f / lum else 1f
        for (i in px.indices) {
            // Chỗ nào sáng quá thì ghìm riêng chỗ đó
            val l = (.3f * rgb[0][i] + .59f * rgb[1][i] + .11f * rgb[2][i]) * all
            val k = if (l > 135f) all * (135f + (l - 135f) * .35f) / l else all
            px[i] = Color.rgb((rgb[0][i] * k).toInt().coerceIn(0, 255), (rgb[1][i] * k).toInt().coerceIn(0, 255), (rgb[2][i] * k).toInt().coerceIn(0, 255))
        }
        return Bitmap.createBitmap(px, S, S, Bitmap.Config.ARGB_8888)
    }

    private fun box(s: FloatArray, d: FloatArray, r: Int, horiz: Boolean) {
        for (y in 0 until S) for (x in 0 until S) {
            var t = 0f; var n = 0
            for (k in -r..r) {
                val xx = if (horiz) (x + k).coerceIn(0, S - 1) else x; val yy = if (horiz) y else (y + k).coerceIn(0, S - 1)
                t += s[yy * S + xx]; n++
            }
            d[y * S + x] = t / n
        }
    }

    private val pairs = listOf(0xFF7A2BE0 to 0xFF2F6BFF, 0xFF0E7C5A to 0xFF36C98B, 0xFFB3361E to 0xFFFF9A3A, 0xFF1C4FB8 to 0xFF35C4E8,
        0xFFA62A63 to 0xFFFF7F9E, 0xFF5A4BC9 to 0xFFC08BFF, 0xFF7A6A12 to 0xFFE8B931)

    /** Trò chưa gắn game: chữ cái đầu trên nền hai màu cố định theo tên. Bộ phím dựng sẵn [ready] thì mang màu của mẫu đó và hình quả bóng. */
    private fun letter(c: Context, name: String, ready: String? = null): Art {
        val (c1, c2) = Templates.COLORS[ready]?.let { it.first.toLong() to it.second.toLong() } ?: pairs[Math.floorMod(name.hashCode(), pairs.size)]
        val base = Bitmap.createBitmap(N, N, Bitmap.Config.ARGB_8888); val cv = Canvas(base); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, N.toFloat(), N.toFloat(), c1.toInt(), c2.toInt(), Shader.TileMode.CLAMP)
        cv.drawRect(0f, 0f, N.toFloat(), N.toFloat(), p); p.shader = null
        val cov = cover(base)
        // Icon đảo chiều màu để tách khỏi nền cùng tông
        p.shader = LinearGradient(0f, 0f, N.toFloat(), N.toFloat(), c2.toInt(), c1.toInt(), Shader.TileMode.CLAMP)
        cv.drawRect(0f, 0f, N.toFloat(), N.toFloat(), p); p.shader = null
        if (ready != null) { c.getDrawable(R.drawable.ic_ball)!!.mutate().apply { val m = (N * .23f).toInt(); setBounds(m, m, N - m, N - m); setTint(Color.WHITE) }.draw(cv); return Art(base, cov) }
        p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.typeface = Ui.font(c, 800); p.textSize = N * .5f
        cv.drawText(name.trim().take(1).uppercase().ifEmpty { "?" }, N / 2f, N / 2f - (p.ascent() + p.descent()) / 2 - N * .01f, p)
        return Art(base, cov)
    }
}

/** Ảnh bo góc, tự cắt giữa cho đầy khung. scrim = phủ tối dần xuống đáy để đặt chữ trắng. */
class RoundArt(private val bmp: Bitmap, private val radius: Float, private val scrim: Boolean = false) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val sp = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    override fun onBoundsChange(b: Rect) {
        r.set(b)
        val s = max(r.width() / bmp.width, r.height() / bmp.height)
        p.shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply { setScale(s, s); postTranslate(r.left + (r.width() - bmp.width * s) / 2, r.top + (r.height() - bmp.height * s) / 2) })
        }
        if (scrim) sp.shader = LinearGradient(0f, r.top, 0f, r.bottom, intArrayOf(Color.argb(20, 0, 0, 0), Color.argb(30, 0, 0, 0), Color.argb(150, 0, 0, 0)), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP)
    }
    override fun draw(c: Canvas) { c.drawRoundRect(r, radius, radius, p); if (scrim) c.drawRoundRect(r, radius, radius, sp) }
    override fun getOutline(o: Outline) { o.setRoundRect(bounds, radius) }
    override fun setAlpha(a: Int) { p.alpha = a; invalidateSelf() }
    override fun setColorFilter(f: ColorFilter?) { p.colorFilter = f }
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Icon game bo góc đều, luôn vuông. */
@SuppressLint("ViewConstructor")
class GameIcon(c: Context, id: String, pkg: String?, name: String, private val sizeDp: Float, shadow: Boolean = false) : View(c) {
    init {
        val s = Ui.dp(c, sizeDp); layoutParams = LinearLayout.LayoutParams(s, s)
        val rad = s * .26f
        background = Ui.bg(Ui.CARD2, sizeDp * .26f, null, c)
        if (shadow) elevation = Ui.dp(c, 7f).toFloat()
        GameArt.load(c, id, pkg, name) { background = RoundArt(it.icon, rad) }
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
}

/** Thẻ trò chơi kiểu bìa đĩa: nền pha từ icon, tên ở đáy, nút chơi tròn. */
@SuppressLint("ViewConstructor")
class GameCover(c: Context, val id: String, name: String, sub: String, active: Boolean, iconDp: Float,
                onOpen: () -> Unit, onPlay: (() -> Unit)?, onWarn: (() -> Unit)?) : FrameLayout(c) {
    private val icon: View
    private val col: LinearLayout

    init {
        val rad = Ui.dp(c, 24f).toFloat()
        val pkg = GameApps.pkgOf(c, id)
        background = Ui.bg(Ui.CARD, 24f, null, c)
        val hit = GameArt.cached(c, id, pkg, name) != null
        GameArt.load(c, id, pkg, name) { a ->
            background = RoundArt(a.cover, rad, scrim = true)
            if (!hit) { alpha = .35f; animate().alpha(1f).setDuration(180).start() }
        }
        val m = Ui.dp(c, 14f)
        icon = GameIcon(c, id, pkg, name, iconDp, shadow = true)
        addView(icon, LayoutParams(Ui.dp(c, iconDp), Ui.dp(c, iconDp)).apply { setMargins(m, m, m, m) })
        if (onWarn != null) addView(ImageView(c).apply {
            setImageResource(R.drawable.ic_warn); imageTintList = android.content.res.ColorStateList.valueOf(Color.rgb(255, 205, 92))
            val p = Ui.dp(c, 7f); setPadding(p, p, p, p); background = Ui.bg(Color.argb(105, 0, 0, 0), 17f, null, c)
            contentDescription = "Game có chống gian lận"; setOnClickListener { onWarn() }
        }, LayoutParams(Ui.dp(c, 34f), Ui.dp(c, 34f), Gravity.TOP or Gravity.END).apply { topMargin = Ui.dp(c, 12f); marginEnd = Ui.dp(c, 12f) })
        col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        col.addView(Ui.even(Ui.text(c, name, 16f, Color.WHITE, true)).apply { typeface = Ui.font(c, 700); maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END; setLineSpacing(0f, 1.02f) })
        col.addView(Ui.text(c, "", 12.5f, Color.argb(225, 255, 255, 255)).apply {
            text = if (active) dot("Đang dùng") else sub; typeface = Ui.font(c, 600); one(); setPadding(0, Ui.dp(c, 2f), 0, 0)
        })
        addView(col, LayoutParams(-1, -2, Gravity.BOTTOM).apply { marginStart = m; marginEnd = Ui.dp(c, if (onPlay != null) 60f else 14f); bottomMargin = Ui.dp(c, 13f) })
        if (onPlay != null) addView(Ui.iconButton(c, R.drawable.ic_play, "Chơi $name", Color.rgb(30, 14, 2), Color.WHITE, 44f, 12.5f) { onPlay() },
            LayoutParams(Ui.dp(c, 44f), Ui.dp(c, 44f), Gravity.BOTTOM or Gravity.END).apply { bottomMargin = Ui.dp(c, 12f); marginEnd = Ui.dp(c, 12f) })
        isClickable = true; isFocusable = true
        foreground = Ui.ripple(c, 24f, onDark = true)
        contentDescription = "$name, ${if (active) "đang dùng" else sub}. Chạm để thiết lập"
        setOnClickListener { onOpen() }
        Ui.press(this)
    }

    /** Tên dài hai dòng hoặc cỡ chữ máy to: thu icon lại, không để đè lên chữ. */
    override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(ch, l, t, r, b)
        val room = col.top - icon.top - Ui.dp(context, 8f)
        val k = (room / icon.height.toFloat()).coerceIn(.45f, 1f)
        icon.pivotX = 0f; icon.pivotY = 0f; icon.scaleX = k; icon.scaleY = k
    }

    private fun TextView.one() { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }

    private fun dot(s: String) = android.text.SpannableString("●  $s").apply {
        setSpan(android.text.style.ForegroundColorSpan(Color.rgb(84, 230, 148)), 0, 1, 0)
        setSpan(android.text.style.RelativeSizeSpan(.75f), 0, 1, 0)
    }
}

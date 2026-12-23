package com.padmap

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.InputDevice
import android.view.KeyEvent
import android.view.View
import org.json.JSONObject

/** Ký hiệu nút theo hãng tay cầm: Xbox (A B X Y), PlayStation (✕ ○ □ △), Nintendo (A và B, X và Y đổi chỗ). */
object PadLabel {
    const val XBOX = 0; const val PS = 1; const val NINTENDO = 2
    val NAMES = listOf("Xbox, GameSir, đa số tay cầm", "PlayStation", "Nintendo")
    @Volatile var style = XBOX; private set
    /** Mã nút người dùng tự dạy lại cho tay cầm đang cắm: mã quét -> tên. */
    @Volatile private var scan: Map<Int, String> = emptyMap()
    @Volatile private var axes: Map<String, Pair<Int, Boolean>> = emptyMap()

    private fun prefs(c: Context) = c.getSharedPreferences("padmap", Context.MODE_PRIVATE)
    /** -1 = tự nhận theo tay cầm. */
    fun pref(c: Context) = prefs(c).getInt("padStyle", -1)
    fun setPref(c: Context, v: Int) { prefs(c).edit().putInt("padStyle", v).apply(); refresh(c) }

    fun device(): InputDevice? = InputDevice.getDeviceIds().toList().mapNotNull { InputDevice.getDevice(it) }
        .firstOrNull { it.sources and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD && !it.isVirtual }

    /** Phần trăm pin tay cầm, null nếu máy hoặc tay cầm không báo. */
    fun battery(d: InputDevice): Int? = if (android.os.Build.VERSION.SDK_INT < 31) null else try {
        d.batteryState.takeIf { it.isPresent }?.capacity?.takeIf { !it.isNaN() && it > 0f }?.let { Math.round(it * 100) }
    } catch (_: Throwable) { null }

    fun detect(vendor: Int): Int = when (vendor) { 0x054c -> PS; 0x057e -> NINTENDO; else -> XBOX }

    /** Gọi khi mở màn hoặc khi tay cầm cắm / rút. */
    fun refresh(c: Context) {
        val d = try { device() } catch (_: Throwable) { null }
        val p = prefs(c)
        if (d != null) p.edit().putInt("padStyleLast", detect(d.vendorId)).apply()
        style = pref(c).takeIf { it >= 0 } ?: p.getInt("padStyleLast", XBOX)
        val cal = if (d == null) null else PadCal.all(c).optJSONObject(PadProfile.key(d.vendorId, d.productId))
        scan = cal?.optJSONObject("buttons")?.let { o -> o.keys().asSequence().associateBy({ o.optInt(it) }, { it }) } ?: emptyMap()
        axes = cal?.optJSONObject("axes")?.let { o -> o.keys().asSequence().associateWith { (cal.optJSONObject("android")?.optInt(it, -1) ?: -1) to (cal.optJSONObject("flip")?.optBoolean(it) ?: false) } } ?: emptyMap()
    }

    /** Tên nút PadMap của một phím Android (đã tính phần dạy lại). null = không phải nút tay cầm. */
    fun nameOf(e: KeyEvent): String? = scan[e.scanCode] ?: when (e.keyCode) {
        KeyEvent.KEYCODE_BUTTON_A -> "a"; KeyEvent.KEYCODE_BUTTON_B -> "b"
        KeyEvent.KEYCODE_BUTTON_X -> "x"; KeyEvent.KEYCODE_BUTTON_Y -> "y"
        KeyEvent.KEYCODE_BUTTON_C -> "c"; KeyEvent.KEYCODE_BUTTON_Z -> "z"
        KeyEvent.KEYCODE_BUTTON_L1 -> "lb"; KeyEvent.KEYCODE_BUTTON_R1 -> "rb"
        KeyEvent.KEYCODE_BUTTON_L2 -> "lt"; KeyEvent.KEYCODE_BUTTON_R2 -> "rt"
        KeyEvent.KEYCODE_BUTTON_THUMBL -> "l3"; KeyEvent.KEYCODE_BUTTON_THUMBR -> "r3"
        KeyEvent.KEYCODE_BUTTON_SELECT -> "select"; KeyEvent.KEYCODE_BUTTON_START -> "start"
        KeyEvent.KEYCODE_DPAD_UP -> "dup"; KeyEvent.KEYCODE_DPAD_DOWN -> "ddown"
        KeyEvent.KEYCODE_DPAD_LEFT -> "dleft"; KeyEvent.KEYCODE_DPAD_RIGHT -> "dright"
        else -> null
    }.takeIf { n -> n == null || n !in scan.values } // nút này đã dạy sang mã khác

    /** Trục Android đã dạy lại cho một cần / cò, null = dùng trục thường. */
    fun axisOf(n: String): Pair<Int, Boolean>? = axes[n]?.takeIf { it.first >= 0 }

    fun of(k: String): String = when (style) {
        PS -> when (k) { "a" -> "✕"; "b" -> "○"; "x" -> "□"; "y" -> "△"; "lb" -> "L1"; "rb" -> "R1"; "lt" -> "L2"; "rt" -> "R2"; "select" -> "Share"; "start" -> "Options"; else -> common(k) }
        NINTENDO -> when (k) { "a" -> "B"; "b" -> "A"; "x" -> "Y"; "y" -> "X"; "lb" -> "L"; "rb" -> "R"; "lt" -> "ZL"; "rt" -> "ZR"; "select" -> "−"; "start" -> "+"; else -> common(k) }
        else -> common(k)
    }

    private fun common(k: String) = when (k) {
        "dup" -> "D-pad ↑"; "ddown" -> "D-pad ↓"; "dleft" -> "D-pad ←"; "dright" -> "D-pad →"
        "select" -> "Select"; "start" -> "Start"
        else -> if (k.startsWith("ls:") || k.startsWith("rs:")) (if (k[0] == 'l') "Cần trái " else "Cần phải ") + arrow(k.substring(3)) else k.uppercase()
    }

    fun arrow(d: String) = when (d) { "up" -> "↑"; "down" -> "↓"; "left" -> "←"; "right" -> "→"; "up-left" -> "↖"; "up-right" -> "↗"; "down-left" -> "↙"; "down-right" -> "↘"; else -> "" }
}

/** Phần người dùng tự dạy lại cho từng tay cầm (nút sáng sai chỗ ở màn Bấm thử). Dùng chung cho mọi trò. */
object PadCal {
    private fun prefs(c: Context) = c.getSharedPreferences("padmap", Context.MODE_PRIVATE)
    fun all(c: Context): JSONObject = try { JSONObject(prefs(c).getString("padCal", null) ?: "{}") } catch (_: Exception) { JSONObject() }
    fun has(c: Context, key: String) = all(c).has(key)
    fun clear(c: Context, key: String) { val a = all(c); a.remove(key); prefs(c).edit().putString("padCal", a.toString()).apply(); PadLabel.refresh(c) }

    /** Gán lại nút / trục [name] theo kết quả "key 304" hoặc "abs 9 +". [info]: hồ sơ tay cầm từ phần chạy nền. */
    fun teach(c: Context, info: JSONObject, name: String, got: String) {
        val key = info.optString("key"); val a = all(c)
        val cal = a.optJSONObject(key) ?: JSONObject().also { a.put(key, it) }
        fun box(k: String) = cal.optJSONObject(k) ?: JSONObject().also { cal.put(k, it) }
        val p = got.split(" "); val code = p[1].toInt()
        // Lần đầu dạy: chép cả bảng đang dùng, để nút không dạy vẫn đúng như cũ
        if (!cal.has("buttons")) info.optJSONObject("buttons")?.let { cal.put("buttons", JSONObject(it.toString())) }
        fun drop(o: JSONObject) { for (n in o.keys().asSequence().toList()) if (n != name && o.optInt(n, -1) == code) o.remove(n) }
        if (p[0] == "key") { val b = box("buttons"); drop(b); b.put(name, code); cal.optJSONObject("axes")?.remove(name) }
        else {
            val b = box("axes"); drop(b); b.put(name, code)
            // Cần: người dùng được nhắc đẩy sang phải / xuống, trục đi ngược thì đảo lại
            box("flip").put(name, p.getOrNull(2) == "-")
            val an = info.optJSONObject("axisNames")?.optString(code.toString()).orEmpty()
            box("android").put(name, if (an.isEmpty()) -1 else android.view.MotionEvent.axisFromString("AXIS_$an"))
            if (name == "lt" || name == "rt") cal.optJSONObject("buttons")?.remove(name)
        }
        prefs(c).edit().putString("padCal", a.toString()).apply()
        PadLabel.refresh(c)
    }
}

/** Vẽ biểu tượng nút tay cầm: tròn cho A B X Y, viên cho vai và cò, dấu cộng cho D-pad. */
object KeyArt {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private fun face(k: String) = k.length == 1

    private fun tint(k: String): Int = when (PadLabel.style) {
        PadLabel.PS -> when (k) { "a" -> Color.rgb(139, 176, 255); "b" -> Color.rgb(255, 128, 128); "x" -> Color.rgb(247, 158, 211); "y" -> Color.rgb(110, 226, 184); else -> LIGHT }
        PadLabel.NINTENDO -> LIGHT
        else -> when (k) { "a" -> Color.rgb(126, 220, 122); "b" -> Color.rgb(255, 126, 116); "x" -> Color.rgb(112, 184, 255); "y" -> Color.rgb(250, 208, 92); else -> LIGHT }
    }
    private val LIGHT = Color.rgb(246, 238, 232)
    private val disc get() = if (Ui.light) Color.rgb(47, 39, 35) else Color.rgb(66, 58, 54)

    private fun short(k: String) = when (k) { "select" -> if (PadLabel.style == PadLabel.NINTENDO) "−" else "SE"; "start" -> if (PadLabel.style == PadLabel.NINTENDO) "+" else "ST"; else -> PadLabel.of(k) }

    fun width(c: Context, k: String, h: Float): Float {
        if (face(k) || k in DP || k.contains(":") || k == "l3" || k == "r3") return h
        p.typeface = Ui.font(c, 700); p.textSize = h * .46f
        return maxOf(h * 1.28f, p.measureText(short(k)) + h * .62f)
    }
    private val DP = setOf("dup", "ddown", "dleft", "dright")

    /** Vẽ nút [k] cao [h], mép trái [x], tâm dọc [cy]. */
    fun draw(cv: Canvas, c: Context, k: String, x: Float, cy: Float, h: Float) {
        val w = width(c, k, h); val cx = x + w / 2; val rad = h / 2
        p.shader = null; p.style = Paint.Style.FILL; p.color = disc
        if (w > h) { r.set(x, cy - rad * .88f, x + w, cy + rad * .88f); cv.drawRoundRect(r, h * .32f, h * .32f, p) } else cv.drawCircle(cx, cy, rad, p)
        when {
            k in DP -> {
                val a = h * .115f; val l = h * .31f
                p.color = Color.rgb(150, 138, 130)
                r.set(cx - a, cy - l, cx + a, cy + l); cv.drawRoundRect(r, a * .5f, a * .5f, p); r.set(cx - l, cy - a, cx + l, cy + a); cv.drawRoundRect(r, a * .5f, a * .5f, p)
                p.color = Ui.ACCENT
                when (k) { "dup" -> r.set(cx - a, cy - l, cx + a, cy); "ddown" -> r.set(cx - a, cy, cx + a, cy + l); "dleft" -> r.set(cx - l, cy - a, cx, cy + a); else -> r.set(cx, cy - a, cx + l, cy + a) }
                cv.drawRoundRect(r, a * .5f, a * .5f, p)
            }
            k.contains(":") -> { // hướng cần
                val d = k.substring(3); val vx = (if ("right" in d) 1 else 0) - (if ("left" in d) 1 else 0); val vy = (if ("down" in d) 1 else 0) - (if ("up" in d) 1 else 0)
                val m = if (vx != 0 && vy != 0) .707f else 1f
                p.color = Color.rgb(98, 87, 81); cv.drawCircle(cx + vx * m * h * .12f, cy + vy * m * h * .12f, h * .27f, p)
                text(cv, c, if (k[0] == 'l') "L" else "R", cx + vx * m * h * .12f, cy + vy * m * h * .12f, h * .32f, LIGHT)
                if (d.isEmpty()) return // chỉ cần, không hướng
                p.color = Ui.ACCENT; val tx = cx + vx * m * h * .46f; val ty = cy + vy * m * h * .46f
                val path = Path(); val s = h * .13f; val nx = vx * m; val ny = vy * m
                path.moveTo(tx + nx * s * .3f, ty + ny * s * .3f); path.lineTo(tx - nx * s - ny * s, ty - ny * s + nx * s); path.lineTo(tx - nx * s + ny * s, ty - ny * s - nx * s); path.close()
                cv.drawPath(path, p)
            }
            k == "l3" || k == "r3" -> {
                p.style = Paint.Style.STROKE; p.strokeWidth = h * .07f; p.color = Color.rgb(150, 138, 130); cv.drawCircle(cx, cy, rad * .74f, p); p.style = Paint.Style.FILL
                text(cv, c, short(k), cx, cy, h * .36f, LIGHT)
            }
            PadLabel.style == PadLabel.PS && k in setOf("a", "b", "x", "y") -> shape(cv, k, cx, cy, h * .21f, h * .085f, tint(k))
            else -> text(cv, c, short(k), cx, cy, if (face(k)) h * .56f else h * .46f, tint(k))
        }
    }

    /** ✕ ○ □ △ vẽ tay để máy nào cũng giống nhau. */
    fun shape(cv: Canvas, k: String, cx: Float, cy: Float, s: Float, stroke: Float, col: Int) {
        p.style = Paint.Style.STROKE; p.strokeWidth = stroke; p.strokeJoin = Paint.Join.ROUND; p.strokeCap = Paint.Cap.ROUND; p.color = col
        when (k) {
            "a" -> { cv.drawLine(cx - s, cy - s, cx + s, cy + s, p); cv.drawLine(cx + s, cy - s, cx - s, cy + s, p) }
            "b" -> cv.drawCircle(cx, cy, s * 1.18f, p)
            "x" -> cv.drawRect(cx - s, cy - s, cx + s, cy + s, p)
            else -> { val t = Path(); t.moveTo(cx, cy - s * 1.25f); t.lineTo(cx + s * 1.2f, cy + s * .85f); t.lineTo(cx - s * 1.2f, cy + s * .85f); t.close(); cv.drawPath(t, p) }
        }
        p.style = Paint.Style.FILL
    }

    private fun text(cv: Canvas, c: Context, s: String, x: Float, y: Float, size: Float, col: Int) {
        p.typeface = Ui.font(c, 800); p.textSize = size; p.textAlign = Paint.Align.CENTER; p.color = col
        cv.drawText(s, x, y - (p.ascent() + p.descent()) / 2, p); p.textAlign = Paint.Align.LEFT
    }

    fun comboWidth(c: Context, combo: String, h: Float): Float { val ks = combo.split("+").map { it.trim() }; return ks.sumOf { width(c, it, h).toDouble() }.toFloat() + (ks.size - 1) * h * .52f }

    fun drawCombo(cv: Canvas, c: Context, combo: String, x0: Float, cy: Float, h: Float, plus: Int) {
        var x = x0
        combo.split("+").map { it.trim() }.forEachIndexed { i, k ->
            if (i > 0) {
                p.color = plus; p.style = Paint.Style.STROKE; p.strokeWidth = h * .065f; p.strokeCap = Paint.Cap.ROUND
                val mx = x + h * .26f; val s = h * .1f; cv.drawLine(mx - s, cy, mx + s, cy, p); cv.drawLine(mx, cy - s, mx, cy + s, p); p.style = Paint.Style.FILL
                x += h * .52f
            }
            draw(cv, c, k, x, cy, h); x += width(c, k, h)
        }
    }
}

/** Một tổ hợp nút, vẽ bằng biểu tượng nút tay cầm. */
class ComboView(c: Context, private val combo: String, hDp: Float = 30f) : View(c) {
    private val hh = Ui.dp(c, hDp).toFloat()
    init { contentDescription = ConfigStore.pretty(combo) }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(Math.ceil(KeyArt.comboWidth(context, combo, hh).toDouble()).toInt() + 2, Math.ceil(hh.toDouble()).toInt() + 2)
    override fun onDraw(c: Canvas) = KeyArt.drawCombo(c, context, combo, 1f, height / 2f, hh, Ui.MUTED)
}

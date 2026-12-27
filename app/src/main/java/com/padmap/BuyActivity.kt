package com.padmap

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import org.json.JSONObject
import java.io.File
import kotlin.concurrent.thread

/** Vẽ mã QR và ảnh chuyển khoản để lưu vào thư viện. */
object Qr {
    fun draw(cv: Canvas, text: String, x: Float, y: Float, size: Float, color: Int = Color.BLACK) {
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 0))
        val u = size / m.width; val p = Paint().apply { this.color = color }
        // Vẽ theo dải ngang và chồng nhẹ nửa điểm ảnh để không hở kẽ khi phóng
        for (r in 0 until m.height) { var c = 0; while (c < m.width) { if (!m.get(c, r)) { c++; continue }; var e = c; while (e < m.width && m.get(e, r)) e++; cv.drawRect(x + c * u, y + r * u, x + e * u + .4f, y + (r + 1) * u + .4f, p); c = e } }
    }

    fun bitmap(text: String, px: Int): Bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).also { b -> val c = Canvas(b); c.drawColor(Color.WHITE); val pad = px * .05f; draw(c, text, pad, pad, px - pad * 2) }

    /** Ảnh đủ thông tin để mở bằng app ngân hàng: quét từ thư viện hoặc nhìn chép tay đều được. */
    fun poster(c: Context, o: JSONObject): Bitmap {
        val w = 1080; val h = 1500; val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val cv = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        cv.drawColor(Color.rgb(255, 122, 26)); p.color = Color.WHITE; cv.drawRoundRect(RectF(60f, 190f, w - 60f, h - 60f), 56f, 56f, p)
        fun t(s: String, y: Float, size: Float, weight: Int, col: Int) { p.color = col; p.typeface = Ui.font(c, weight); p.textSize = size; p.textAlign = Paint.Align.CENTER; while (p.measureText(s) > w - 200f) p.textSize -= 2f; cv.drawText(s, w / 2f, y, p) }
        t("PadMap", 128f, 72f, 800, Color.rgb(30, 14, 2))
        draw(cv, o.getString("qr"), 200f, 260f, 680f)
        val ink = Color.rgb(29, 23, 20); val mute = Color.rgb(117, 107, 101)
        t(Money.vnd(o.getInt("amount")), 1062f, 84f, 800, ink)
        t("${o.optString("bank")}  ${o.optString("no")}", 1150f, 48f, 700, ink); t(o.optString("owner"), 1214f, 42f, 400, mute)
        t("Nội dung: ${o.optString("content")}", 1308f, 52f, 700, Color.rgb(188, 71, 3)); t("Giữ đúng nội dung để được mở khóa tự động", 1372f, 34f, 400, mute)
        return b
    }
}

object Money { fun vnd(n: Int): String = "%,d".format(java.util.Locale.US, n).replace(',', '.') + "đ" }

/** Mua PadMap: xem giá, đăng nhập nếu chưa, đồng ý điều khoản, chuyển khoản bằng QR, tiền về là mở khóa. */
class BuyActivity : Activity() {
    private val ui = Handler(Looper.getMainLooper())
    private var order: JSONObject? = null
    private var plan = "life"
    private var busy = false
    private var alive = false
    private var doneShown = false
    private val watch = { if (alive && order == null && !busy) render() }

    override fun onCreate(b: Bundle?) {
        Ui.applyTheme(this)
        super.onCreate(b)
        b?.getString("order")?.let { order = JSONObject(it) }; plan = b?.getString("plan") ?: "life"
        render()
    }
    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); order?.let { o.putString("order", it.toString()) }; o.putString("plan", plan) }
    override fun onResume() {
        super.onResume(); alive = true; Cloud.watchers.add(watch)
        thread { try { Cloud.ping(applicationContext) } catch (_: Throwable) {} }
        if (order != null) check()
    }
    override fun onPause() { alive = false; Cloud.watchers.remove(watch); ui.removeCallbacksAndMessages(null); super.onPause() }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (order != null && !doneShown) { order = null; render() } else @Suppress("DEPRECATION") super.onBackPressed() }

    private fun render() {
        if (isDestroyed) return
        val s = Cloud.state(this)
        when { doneShown || s?.plan == "full" && s.account?.optString("plan") == "life" -> success(); order != null -> pay(order!!); else -> offer(s) }
    }

    /** Phần đầu có linh vật, cùng kiểu Trang chủ. */
    private fun page(l: Stage.Look, m: Mascot.Mood, title: String, text: String, tall: Float = 190f, body: LinearLayout, foot: View?, side: View? = null) {
        val in_ = words(title, text, body)
        if (Ui.flat(this)) { flat(l, m, in_, foot, side); return }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Ui.BG) }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val top = android.widget.FrameLayout(this); val scene = SceneView(this).apply { show(l, m) }
        top.addView(scene, android.widget.FrameLayout.LayoutParams(-1, -1))
        val back = Ui.iconButton(this, R.drawable.ic_back, "Quay lại", scene.textColor) { @Suppress("DEPRECATION") onBackPressed() }
        top.addView(back, android.widget.FrameLayout.LayoutParams(Ui.dp(this, 48f), Ui.dp(this, 48f)))
        col.addView(top, Ui.lp(h = Ui.dp(this, tall)))
        col.addView(in_)
        root.addView(android.widget.ScrollView(this).apply { isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; addView(col) }, LinearLayout.LayoutParams(-1, 0, 1f))
        foot?.let { root.addView(it) }
        root.setOnApplyWindowInsetsListener { _, ins ->
            val i = Ui.bars(ins); val side = Ui.sidePad(this, Ui.dp(this, 22f), i[0] + i[2])
            top.layoutParams = top.layoutParams.apply { height = Ui.dp(this@BuyActivity, tall) + i[1] }
            (back.layoutParams as android.widget.FrameLayout.LayoutParams).setMargins(i[0] + Ui.dp(this, 8f), i[1] + Ui.dp(this, 4f), 0, 0); back.requestLayout()
            in_.setPadding(side + i[0], 0, side + i[2], if (foot == null) i[3] + Ui.dp(this, 24f) else Ui.dp(this, 12f))
            foot?.setPadding(side + i[0], Ui.dp(this, 8f), side + i[2], i[3] + Ui.dp(this, 14f)); ins
        }
        setContentView(root); Ui.drawBehindBars(this); Ui.barIcons(this, dark = l == Stage.Look.DAY || Ui.light)
    }

    private fun words(title: String, text: String, body: LinearLayout) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(Ui.even(Ui.text(context, title, 26f, Ui.TEXT, true)).apply { gravity = Gravity.CENTER; setPadding(0, Ui.dp(context, 20f), 0, 0) })
        if (text.isNotEmpty()) addView(Ui.even(Ui.text(context, text, 15.5f, Ui.MUTED)).apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.14f); setPadding(Ui.dp(context, 8f), Ui.dp(context, 8f), Ui.dp(context, 8f), 0) })
        addView(body)
    }

    /** Điện thoại nằm ngang: linh vật (hoặc mã QR) nửa trái, chữ và nút nửa phải, để giá và mã QR luôn hiện trọn. */
    private fun flat(l: Stage.Look, m: Mascot.Mood, in_: LinearLayout, foot: View?, side: View?) {
        val root = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(Ui.BG) }
        val scene = SceneView(this).apply { this.side = true; plain = side != null; show(l, m) }
        val left = android.widget.FrameLayout(this).apply { addView(scene, android.widget.FrameLayout.LayoutParams(-1, -1)) }
        side?.let { left.addView(it, android.widget.FrameLayout.LayoutParams(-2, -2, Gravity.CENTER)) }
        val back = Ui.iconButton(this, R.drawable.ic_back, "Quay lại", scene.textColor) { @Suppress("DEPRECATION") onBackPressed() }
        left.addView(back, android.widget.FrameLayout.LayoutParams(Ui.dp(this, 48f), Ui.dp(this, 48f)))
        val right = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        right.addView(android.widget.ScrollView(this).apply { isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; addView(in_) }, LinearLayout.LayoutParams(-1, 0, 1f))
        foot?.let { right.addView(it) }
        root.addView(left, LinearLayout.LayoutParams(0, -1, .8f)); root.addView(right, LinearLayout.LayoutParams(0, -1, 1f))
        root.setOnApplyWindowInsetsListener { _, ins ->
            val i = Ui.bars(ins); val pad = Ui.dp(this, 22f)
            side?.let { it.translationX = i[0] / 2f; it.translationY = (i[1] - i[3]) / 2f }
            (back.layoutParams as android.widget.FrameLayout.LayoutParams).setMargins(i[0] + Ui.dp(this, 8f), i[1] + Ui.dp(this, 4f), 0, 0); back.requestLayout()
            in_.setPadding(pad, i[1], pad + i[2], if (foot == null) i[3] + Ui.dp(this, 24f) else Ui.dp(this, 12f))
            foot?.setPadding(pad, Ui.dp(this, 8f), pad + i[2], i[3] + Ui.dp(this, 14f)); ins
        }
        setContentView(root); Ui.drawBehindBars(this); Ui.barIcons(this, dark = Ui.light)
    }

    // ---------- Giá ----------

    private fun offer(s: Cloud.State?) {
        val pr = s?.price; val life = pr?.optInt("life") ?: 0; val full = pr?.optInt("full") ?: 0; val left = pr?.optInt("left") ?: 0; val week = pr?.optInt("week") ?: 0
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val (title, text) = when {
            s == null || life == 0 && s.plan != "over" -> "PadMap đang miễn phí" to "Cứ dùng đủ mọi tính năng. Khi nào mở bán PadMap sẽ báo trong app."
            s.plan == "over" -> "Hết ${s.trialDays} ngày dùng thử rồi" to "Bạn đang ở bản miễn phí: chạm, cần trái, giữ chạy, Đá AI ${s.freeAi} trận mỗi tuần. Mở khóa để có lại vuốt nhiều hướng, tổ hợp nút, pen, phạt góc, turbo, macro và Đá AI không giới hạn."
            s.plan == "trial" -> "Còn ${Gate.left(s.end - Cloud.now(this))} dùng thử" to "Ưng rồi thì mở khóa luôn cũng được, dữ liệu giữ nguyên."
            s.plan == "full" -> "Mua trọn đời" to "Gói hiện tại vẫn dùng tới hết hạn. Mua trọn đời thì khỏi phải nhớ gia hạn."
            else -> "Dùng thử ${s.trialDays} ngày trước đã" to "Ba ngày đủ mọi tính năng, tính từ lần chơi đầu tiên. Ưng thì mua sau.".replace("Ba ngày", "${s.trialDays} ngày")
        }
        if (life == 0) {
            page(Stage.Look.DAWN, Mascot.Mood.READY, title, text, body = body, foot = LinearLayout(this).apply { addView(Ui.button(context, "Đã hiểu", primary = true) { finish() }, LinearLayout.LayoutParams(-1, Ui.dp(context, 54f))) }); return
        }
        if (week > 0) body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(option("Trọn đời", life, if (left > 0) full else 0, plan == "life") { plan = "life"; render() }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(option("7 ngày", week, 0, plan == "week") { plan = "week"; render() }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = Ui.dp(context, 10f) })
        }, Ui.lp(top = Ui.dp(this, 20f))) else body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, Ui.dp(context, 18f), 0, 0)
            addView(Ui.text(context, Money.vnd(life), 46f, Ui.TEXT, true).apply { typeface = Ui.font(context, 800); letterSpacing = -.035f; includeFontPadding = false; gravity = Gravity.CENTER })
            addView(Ui.text(context, "Trả một lần, dùng mãi", 15f, Ui.MUTED).apply { setPadding(0, Ui.dp(context, 4f), 0, 0); gravity = Gravity.CENTER })
        })
        if (left > 0 && plan == "life") body.addView(Ui.text(this, "Giá mở bán, còn $left suất. Hết suất về ${Money.vnd(full)}", 14f, Ui.ACCENT_TEXT, true).apply {
            gravity = Gravity.CENTER; background = Ui.bg(Ui.ACCENT_SOFT, 100f, null, context); setPadding(Ui.dp(context, 16f), Ui.dp(context, 9f), Ui.dp(context, 16f), Ui.dp(context, 10f))
        }, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = Ui.dp(this@BuyActivity, 14f) })
        body.addView(Ui.card(this).apply { addView(Ui.row(context, R.drawable.ic_ticket, "Nhập mã", "Có mã shop tặng thì khỏi trả tiền", divider = false) { signIn(2) }.apply { tag = "buy:code" }) }, Ui.lp(top = Ui.dp(this, 18f)))
        fun line(icon: Int, t: String, sub: String, last: Boolean = false) = Ui.row(this, icon, t, sub, divider = !last, chevron = false) {}.apply { isClickable = false; isFocusable = false; foreground = null }
        body.addView(Ui.card(this).apply {
            addView(line(R.drawable.ic_games, "Mọi trò, mọi tính năng", "Bộ phím có sẵn, macro, turbo, layout, Đá AI"))
            addView(line(R.drawable.ic_swap, "Đổi điện thoại vẫn giữ", "Bản quyền nằm trong email của bạn, đăng nhập là dùng tiếp"))
            addView(line(R.drawable.ic_shield, "Không chạy được thì hoàn tiền", "Trong 7 ngày đầu, nếu PadMap lỗi trên máy bạn mà chưa sửa được", last = true))
        }, Ui.lp(top = Ui.dp(this, 18f)))
        val foot = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(Ui.button(context, "Mở khóa " + Money.vnd(if (plan == "week") week else life), primary = true) { signIn(1) }.apply { tag = "buy:go" }, LinearLayout.LayoutParams(-1, Ui.dp(context, 56f)))
            if (s?.email == null) addView(Ui.text(context, "Đã mua rồi? Đăng nhập", 14.5f, Ui.TEXT, true).apply { gravity = Gravity.CENTER; setPadding(0, Ui.dp(context, 14f), 0, Ui.dp(context, 4f)); setOnClickListener { signIn(3) } })
        }
        page(if (s?.plan == "over") Stage.Look.NIGHT else Stage.Look.DAWN, if (s?.plan == "over") Mascot.Mood.SLEEP else Mascot.Mood.READY, title, text, body = body, foot = foot)
    }

    private fun option(name: String, amount: Int, was: Int, on: Boolean, f: () -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; val p = Ui.dp(context, 14f); setPadding(p, p, p, p); minimumHeight = Ui.dp(context, 112f)
        background = Ui.bg(if (on) Ui.ACCENT_SOFT else Ui.CARD, 22f, if (on) Ui.ACCENT else null, context); isSelected = on
        addView(Ui.text(context, name, 14.5f, Ui.TEXT, true).apply { gravity = Gravity.CENTER })
        addView(Ui.text(context, Money.vnd(amount), 24f, Ui.TEXT, true).apply { setPadding(0, Ui.dp(context, 5f), 0, 0); gravity = Gravity.CENTER })
        if (was > amount) addView(Ui.text(context, Money.vnd(was), 13f, Ui.MUTED).apply { paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG; gravity = Gravity.CENTER })
        isClickable = true; isFocusable = true; foreground = Ui.ripple(context, 22f); setOnClickListener { f() }
    }

    /** 1 = mua, 2 = nhập mã, 3 = chỉ đăng nhập. Chưa đăng nhập thì mở màn đăng nhập trước. */
    private var after = 0
    private fun signIn(what: Int) {
        after = what
        // Nhập mã thì khỏi đăng nhập. Mua thì cần email để đổi máy vẫn giữ được
        if (what != 2 && Cloud.state(this)?.email == null) {
            @Suppress("DEPRECATION") startActivityForResult(Intent(this, AccountActivity::class.java).putExtra("need", true), 81)
        } else go()
    }
    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) { @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data); if (requestCode == 81 && resultCode == RESULT_OK) ui.post { render(); go() } }

    private fun go() {
        val s = Cloud.state(this)
        if (s?.plan == "full" && s.account?.optString("plan") == "life") { render(); return } // tài khoản vừa đăng nhập đã mua sẵn
        when (after) {
            2 -> AccountActivity.giftDialog(this) { doneShown = Cloud.state(this)?.plan == "full"; render() }
            1 -> Terms.show(this, needAgree = true) { create() }
        }
    }

    private fun create() {
        if (busy) return; busy = true
        window.decorView.findViewWithTag<Button>("buy:go")?.let { it.text = "Đang tạo đơn…"; Ui.enable(it, false) }
        thread {
            var o: JSONObject? = null; var m: String? = null
            try { o = Cloud.buy(applicationContext, plan) } catch (e: Throwable) { m = (e as? Cloud.Fail)?.message ?: "Có lỗi, thử lại nhé." }
            ui.post { busy = false; if (isDestroyed) return@post; if (o != null) { order = o; render(); check() } else { render(); Dlg(this).setTitle("Chưa tạo được đơn").setMessage(m ?: "").setPositiveButton("Thử lại") { _, _ -> create() }.setNegativeButton("Đóng", null).show() } }
        }
    }

    // ---------- Chuyển khoản ----------

    private fun pay(o: JSONObject) {
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val flat = Ui.flat(this); val how = "Lưu ảnh QR, mở app ngân hàng, chọn quét mã rồi lấy ảnh từ thư viện."
        val code = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; background = Ui.bg(Color.WHITE, 26f, null, context); val p = Ui.dp(context, 14f); setPadding(p, p, p, p)
            addView(ImageView(context).apply { setImageBitmap(Qr.bitmap(o.getString("qr"), Ui.dp(context, 226f))); contentDescription = "Mã QR chuyển khoản"; tag = "buy:qr" }, LinearLayout.LayoutParams(Ui.dp(context, 226f), Ui.dp(context, 226f)))
        }
        if (!flat) {
            body.addView(code, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = Ui.dp(this@BuyActivity, 10f) })
            body.addView(Ui.even(Ui.text(this, how, 14f, Ui.MUTED)).apply { gravity = Gravity.CENTER; setPadding(Ui.dp(context, 14f), Ui.dp(context, 12f), Ui.dp(context, 14f), Ui.dp(context, 14f)) })
        } else body.setPadding(0, Ui.dp(this, 14f), 0, 0)
        fun line(name: String, v: String, copy: String?, strong: Boolean = false, last: Boolean = false) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = Ui.dp(context, 56f); setPadding(Ui.dp(context, 18f), Ui.dp(context, 7f), Ui.dp(context, 8f), Ui.dp(context, 7f))
            addView(LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; addView(Ui.text(context, name, 12.5f, Ui.MUTED)); addView(Ui.text(context, v, 16.5f, if (strong) Ui.ACCENT_TEXT else Ui.TEXT, true).apply { setTextIsSelectable(true) }) }, Ui.lp(w = 0, weight = 1f))
            if (copy != null) addView(Ui.pill(context, R.drawable.ic_copy, "Chép", Ui.CARD2, Ui.TEXT, 38f, 13.5f, 16f) {
                getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(name, copy)); if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, "Đã chép", Toast.LENGTH_SHORT).show()
            }, LinearLayout.LayoutParams(-2, -2))
            if (!last) background = Ui.hair(context, 18f)
        }
        body.addView(Ui.card(this).apply {
            addView(line("Ngân hàng", o.optString("bank") + ", " + o.optString("owner"), null)); addView(line("Số tài khoản", o.optString("no"), o.optString("no")))
            addView(line("Số tiền", Money.vnd(o.getInt("amount")), o.getInt("amount").toString())); addView(line("Nội dung, giữ đúng để được mở khóa", o.optString("content"), o.optString("content"), strong = true, last = true))
        })
        val told = o.optBoolean("told"); val auto = o.optBoolean("auto")
        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, Ui.dp(context, 16f), 0, Ui.dp(context, 4f))
            addView(android.widget.ProgressBar(context, null, android.R.attr.progressBarStyleSmall).apply { indeterminateTintList = android.content.res.ColorStateList.valueOf(Ui.ACCENT_TEXT) }, LinearLayout.LayoutParams(Ui.dp(context, 18f), Ui.dp(context, 18f)).apply { marginEnd = Ui.dp(context, 10f) })
            addView(Ui.text(context, when { o.optString("status") == "short" -> "Mới nhận được một phần. Chuyển bù cho đủ, cùng nội dung trên."; auto -> "Đang chờ tiền về, thường dưới một phút"; told -> "Đã báo PadMap, kiểm tra xong là mở khóa"; else -> "Chuyển xong bấm nút Đã chuyển" }, 14f, Ui.TEXT, true).apply { tag = "buy:status" }, LinearLayout.LayoutParams(-2, -2))
        })
        val foot = Ui.footer(this, Ui.button(this, if (told) "Nhắn cho PadMap" else "Đã chuyển") { if (told) Chat.open(this) else tell(o) }, Ui.button(this, "Lưu ảnh QR", primary = true) { saveQr(o) })
        page(Stage.Look.DAWN, Mascot.Mood.READY, "Chuyển " + Money.vnd(o.getInt("amount")), if (flat) how else "", tall = 96f, body = body, foot = foot, side = if (flat) code else null)
    }

    private fun tell(o: JSONObject) = thread {
        try { Cloud.order(applicationContext, o.getString("id"), told = true) } catch (_: Throwable) {}
        ui.post { if (isDestroyed) return@post; o.put("told", true); render()
            Dlg(this).setTitle("PadMap đã nhận được báo").setMessage(if (o.optBoolean("auto")) "Tiền về là máy tự mở khóa. Quá năm phút chưa thấy thì gửi ảnh biên lai ở mục Nhắn cho PadMap." else "Kiểm tra tiền về xong là máy này tự mở khóa, thường trong ngày. Bạn cứ thoát ra, mở khóa rồi sẽ có thông báo qua email.").setPositiveButton("Đã hiểu", null).show(); check() }
    }.let {}

    private fun saveQr(o: JSONObject) = thread {
        val ok = try {
            val b = Qr.poster(this, o); val name = "PadMap-${o.getString("id")}.png"
            if (Build.VERSION.SDK_INT >= 29) {
                val v = ContentValues().apply { put(MediaStore.Images.Media.DISPLAY_NAME, name); put(MediaStore.Images.Media.MIME_TYPE, "image/png"); put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/PadMap") }
                val u = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)!!
                contentResolver.openOutputStream(u)!!.use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; true
            } else { // Android 9 trở xuống: đưa qua bảng chia sẻ, khỏi xin quyền bộ nhớ
                val f = File(File(cacheDir, "share").apply { mkdirs() }, name); f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
                ui.post { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, ShareProvider.uri(this, name)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Lưu hoặc gửi ảnh QR")) }; null
            }
        } catch (_: Throwable) { false }
        ui.post { if (!isDestroyed && ok != null) Toast.makeText(this, if (ok) "Đã lưu vào Ảnh. Mở app ngân hàng, quét mã từ thư viện." else "Không lưu được ảnh, chụp màn hình giúp mình nhé", Toast.LENGTH_LONG).show() }
    }.let {}

    /** Hỏi máy chủ tiền về chưa: vài giây một lần khi đang mở màn này. */
    private fun check() {
        val o = order ?: return
        thread {
            val r = try { Cloud.order(applicationContext, o.getString("id")) } catch (_: Throwable) { null }
            val st = r?.optString("status"); if (st == "paid") try { Cloud.ping(applicationContext) } catch (_: Throwable) {}
            ui.post {
                if (!alive || order == null) return@post
                if (st == "paid") { doneShown = true; render(); return@post }
                if (st != null && st != o.optString("status")) { o.put("status", st); render() }
                ui.removeCallbacksAndMessages("check"); ui.postAtTime({ check() }, "check", android.os.SystemClock.uptimeMillis() + 5000)
            }
        }
    }

    private fun success() {
        doneShown = true
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        body.addView(Ui.text(this, Cloud.state(this)?.email?.let { "Bản quyền nằm trong $it. Đổi máy thì cài PadMap rồi đăng nhập là dùng tiếp." } ?: "Mã đã gắn với máy này. Thêm email thì đổi máy hay cài lại app vẫn dùng tiếp.", 14.5f, Ui.MUTED).apply { gravity = Gravity.CENTER; setPadding(0, Ui.dp(context, 14f), 0, 0) })
        val s = Cloud.state(this)
        if (s?.anon == true && s.canLogin) body.addView(Ui.text(this, "Thêm email", 15f, Ui.ACCENT_TEXT, true).apply { gravity = Gravity.CENTER; setPadding(Ui.dp(context, 20f), Ui.dp(context, 14f), Ui.dp(context, 20f), Ui.dp(context, 14f)); setOnClickListener { signIn(3) } })
        page(Stage.Look.DAY, Mascot.Mood.HAPPY, "Mở khóa rồi, vào trận thôi", if (s?.plan == "full" && s.account?.optString("plan") != "life") AccountActivity.planText(this, s) else "Cảm ơn bạn đã ủng hộ PadMap.", tall = 280f, body = body,
            foot = LinearLayout(this).apply { addView(Ui.button(context, "Chơi ngay", primary = true) { startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)); finish() }, LinearLayout.LayoutParams(-1, Ui.dp(context, 56f))) })
    }
}

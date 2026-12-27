package com.padmap

import android.accounts.AccountManager
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

/**
 * Tài khoản: đăng nhập bằng mã gửi về email (không mật khẩu), các máy của mình, lượt chuyển máy, mã kích hoạt.
 * Mở với "need" = true thì đăng nhập xong tự đóng (đang mua dở).
 */
class AccountActivity : Activity() {
    private val ui = Handler(Looper.getMainLooper())
    private lateinit var body: LinearLayout
    private var email = ""
    private var sent = false
    private var resendAt = 0L
    private var busy = false
    /** Đang dùng bằng mã và muốn thêm email. */
    private var adding = false
    private fun guest(s: Cloud.State?) = s?.account == null || s.anon && adding
    private val watch = { if (!isDestroyed && !busy) render() }

    override fun onCreate(b: Bundle?) {
        Ui.applyTheme(this)
        super.onCreate(b)
        email = b?.getString("email") ?: getSharedPreferences("cloud", MODE_PRIVATE).getString("lastEmail", "") ?: ""
        sent = b?.getBoolean("sent") == true; resendAt = b?.getLong("resendAt") ?: 0L
        adding = b?.getBoolean("adding") ?: intent.getBooleanExtra("need", false)
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        Ui.screen(this, "Tài khoản", body)
        render()
    }
    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putString("email", email); o.putBoolean("sent", sent); o.putLong("resendAt", resendAt); o.putBoolean("adding", adding) }
    override fun onResume() { super.onResume(); Cloud.watchers.add(watch); thread { try { Cloud.ping(applicationContext) } catch (_: Throwable) {} } }
    override fun onPause() { Cloud.watchers.remove(watch); super.onPause() }
    override fun onDestroy() { ui.removeCallbacksAndMessages(null); super.onDestroy() }

    private fun render() {
        // Đang gõ dở thì không dựng lại màn, để không mất chữ và bàn phím
        if (currentFocus is EditText && guest(Cloud.state(this)) && body.childCount > 0 && body.tag == sent) return
        body.removeAllViews(); body.tag = null
        val s = Cloud.state(this)
        if (s != null && !guest(s)) signedIn(s) else { body.tag = sent; if (sent) codeStep() else mailStep() }
    }

    private fun head(title: String, text: String, mood: Mascot.Mood) {
        if (!Ui.flat(this)) body.addView(ImageView(this).apply { setImageDrawable(Mascot(mood, withBg = false)) }, LinearLayout.LayoutParams(Ui.dp(this, 128f), Ui.dp(this, 96f)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = Ui.dp(this@AccountActivity, 14f) })
        body.addView(Ui.even(Ui.text(this, title, 24f, Ui.TEXT, true)).apply { gravity = Gravity.CENTER; setPadding(0, Ui.dp(context, 14f), 0, 0) })
        body.addView(Ui.even(Ui.text(this, text, 15f, Ui.MUTED)).apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.14f); setPadding(Ui.dp(context, 14f), Ui.dp(context, 7f), Ui.dp(context, 14f), Ui.dp(context, 20f)) })
    }

    private fun err(v: TextView, m: String?) { v.text = m ?: ""; v.visibility = if (m.isNullOrEmpty()) View.GONE else View.VISIBLE }
    private fun errView() = Ui.text(this, "", 14f, Ui.DANGER).apply { visibility = View.GONE; setPadding(Ui.dp(context, 6f), Ui.dp(context, 10f), 0, 0); accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }

    /** Chạy việc hỏi máy chủ, khóa nút trong lúc chờ. */
    private fun ask(b: Button?, e: TextView?, doing: String, f: () -> Unit, ok: () -> Unit) {
        if (busy) return
        busy = true; val old = b?.text; b?.text = doing; b?.let { Ui.enable(it, false) }; e?.let { err(it, null) }
        thread {
            val m = try { f(); null } catch (x: Throwable) { (x as? Cloud.Fail)?.message ?: "Có lỗi, thử lại nhé." }
            ui.post {
                busy = false; if (isDestroyed) return@post
                b?.text = old; b?.let { Ui.enable(it, true) }
                if (m == null) ok() else if (e != null) err(e, m) else Toast.makeText(this, m, Toast.LENGTH_LONG).show()
            }
        }
    }

    // ---------- Chưa đăng nhập ----------

    private fun mailStep() {
        if (Cloud.state(this)?.canLogin == false) { head("Chưa mở đăng nhập", "Hiện PadMap dùng miễn phí, chưa cần tài khoản.", Mascot.Mood.READY); return }
        if (Cloud.state(this)?.anon == true && !intent.getBooleanExtra("need", false)) head("Thêm email", "Đổi điện thoại hay cài lại app thì đăng nhập là dùng tiếp. Không cần mật khẩu, PadMap gửi mã về email.", Mascot.Mood.HAPPY)
        else head(if (intent.getBooleanExtra("need", false)) "Đăng nhập trước đã" else "Đăng nhập", "Để đổi điện thoại vẫn giữ được bản quyền. Không cần mật khẩu, PadMap gửi mã về email.", Mascot.Mood.READY)
        val e = errView()
        val f = Ui.field(this, "Email của bạn", email).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS; typeface = Ui.font(context, 400); background = Ui.bg(Ui.CARD, 18f, null, context); tag = "acc:mail"
            imeOptions = EditorInfo.IME_ACTION_GO or Ui.IME_KEEP; isSingleLine = true; setAutofillHints(View.AUTOFILL_HINT_EMAIL_ADDRESS)
        }
        lateinit var go: Button
        fun send() {
            email = f.text.toString().trim().lowercase(Locale.US)
            if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) { err(e, "Email chưa đúng, xem lại giúp mình"); return }
            ask(go, e, "Đang gửi mã…", { Cloud.sendCode(applicationContext, email) }) { gotCode() }
        }
        go = Ui.button(this, "Gửi mã", primary = true) { send() }
        f.setOnEditorActionListener { _, _, _ -> send(); true }
        body.addView(f, Ui.lp()); body.addView(e); body.addView(go, Ui.lp(h = Ui.dp(this, 54f), top = Ui.dp(this, 14f)))
        body.addView(Ui.button(this, "Chọn tài khoản trên máy") {
            @Suppress("DEPRECATION")
            try { startActivityForResult(AccountManager.newChooseAccountIntent(null, null, arrayOf("com.google"), null, null, null, null), 71) } catch (_: Throwable) { Toast.makeText(this, "Máy này không có danh sách tài khoản, gõ email giúp mình nhé", Toast.LENGTH_LONG).show() }
        }, Ui.lp(h = Ui.dp(this, 52f), top = Ui.dp(this, 10f)))
        gift()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
        val m = data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME) ?: return
        if (requestCode != 71 || !m.contains('@')) return
        email = m; body.removeAllViews(); render()
        ask(null, null, "", { Cloud.sendCode(applicationContext, email) }) { gotCode() }
        Toast.makeText(this, "Đang gửi mã tới $m", Toast.LENGTH_SHORT).show()
    }

    private fun gotCode() {
        getSharedPreferences("cloud", MODE_PRIVATE).edit().putString("lastEmail", email).apply()
        sent = true; resendAt = android.os.SystemClock.elapsedRealtime() + 45_000; currentFocus?.clearFocus(); body.removeAllViews(); render()
    }

    private fun codeStep() {
        head("Nhập mã 6 số", "Đã gửi tới $email. Không thấy thì xem trong mục Thư rác.", Mascot.Mood.HAPPY)
        val e = errView()
        val f = Ui.field(this, "······").apply {
            inputType = InputType.TYPE_CLASS_NUMBER; typeface = Ui.font(context, 700); textSize = 28f; letterSpacing = .35f; gravity = Gravity.CENTER; background = Ui.bg(Ui.CARD, 18f, null, context); tag = "acc:code"
            filters = arrayOf(android.text.InputFilter.LengthFilter(8)); imeOptions = EditorInfo.IME_ACTION_GO or Ui.IME_KEEP
        }
        lateinit var go: Button
        fun login() {
            val code = f.text.toString().filter { it.isDigit() }
            if (code.length != 6) { err(e, "Mã có 6 chữ số"); return }
            ask(go, e, "Đang đăng nhập…", { Cloud.login(applicationContext, email, code); Chat.reset(applicationContext) }) { done() }
        }
        go = Ui.button(this, "Đăng nhập", primary = true) { login() }
        f.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) { if (s != null && s.count { it.isDigit() } == 6) login() } // đủ 6 số là vào luôn
        })
        f.setOnEditorActionListener { _, _, _ -> login(); true }
        body.addView(f, Ui.lp()); body.addView(e); body.addView(go, Ui.lp(h = Ui.dp(this, 54f), top = Ui.dp(this, 14f)))
        val again = Ui.button(this, "") { ask(null, e, "", { Cloud.sendCode(applicationContext, email) }) { gotCode() } }
        fun tick() {
            val left = ((resendAt - android.os.SystemClock.elapsedRealtime()) / 1000).toInt()
            again.text = if (left > 0) "Gửi lại mã sau $left giây" else "Gửi lại mã"; Ui.enable(again, left <= 0)
            if (left > 0 && again.isAttachedToWindow || left > 0 && !again.isLaidOut) ui.postDelayed({ if (!isDestroyed) tick() }, 1000)
        }
        tick()
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false }
        row.addView(Ui.shrink(Ui.button(this, "Mở app email") {
            try { startActivity(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_EMAIL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Throwable) { Toast.makeText(this, "Mở app email trên máy rồi quay lại đây", Toast.LENGTH_LONG).show() }
        }, 15), LinearLayout.LayoutParams(0, Ui.dp(this, 50f), 1f))
        row.addView(Ui.shrink(again, 15), LinearLayout.LayoutParams(0, Ui.dp(this, 50f), 1f).apply { marginStart = Ui.dp(this@AccountActivity, 10f) })
        body.addView(row, Ui.lp(top = Ui.dp(this, 10f)))
        body.addView(Ui.text(this, "Đổi email khác", 14.5f, Ui.ACCENT_TEXT, true).apply { gravity = Gravity.CENTER; setPadding(0, Ui.dp(context, 20f), 0, Ui.dp(context, 10f)); setOnClickListener { sent = false; currentFocus?.clearFocus(); this@AccountActivity.body.removeAllViews(); render() } })
        f.requestFocus()
        f.postDelayed({ if (!isDestroyed) getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(f, 0) }, 300)
    }

    private fun done() {
        sent = false; adding = false; currentFocus?.clearFocus()
        getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(body.windowToken, 0)
        if (intent.getBooleanExtra("need", false)) { setResult(RESULT_OK); finish(); return }
        Toast.makeText(this, "Đã đăng nhập", Toast.LENGTH_SHORT).show(); body.removeAllViews(); render()
    }

    // ---------- Đã đăng nhập ----------

    private fun signedIn(s: Cloud.State) {
        val a = s.account!!
        val card = Ui.card(this).apply { setPadding(0, Ui.dp(context, 18f), 0, Ui.dp(context, 18f)) }
        card.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(Ui.dp(context, 18f), 0, Ui.dp(context, 18f), 0)
            addView(ImageView(context).apply { setImageDrawable(Mascot(if (s.plan == "full") Mascot.Mood.HAPPY else Mascot.Mood.READY)) }, LinearLayout.LayoutParams(Ui.dp(context, 52f), Ui.dp(context, 52f)).apply { marginEnd = Ui.dp(context, 14f) })
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(Ui.text(context, s.email ?: "Dùng bằng mã", 16f, Ui.TEXT, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE })
                addView(Ui.text(context, planText(this@AccountActivity, s), 14f, if (s.plan == "full") Ui.OK else Ui.MUTED, s.plan == "full").apply { setPadding(0, Ui.dp(context, 3f), 0, 0) })
            }, Ui.lp(w = 0, weight = 1f))
        })
        if (s.selling && a.optString("plan") != "life") card.addView(Ui.button(this, if (s.plan == "full") "Mua trọn đời" else "Mua PadMap", primary = true) { startActivity(Intent(this, BuyActivity::class.java)) },
            Ui.lp(h = Ui.dp(this, 52f), top = Ui.dp(this, 16f)).apply { marginStart = Ui.dp(this@AccountActivity, 18f); marginEnd = Ui.dp(this@AccountActivity, 18f) })
        body.addView(card, Ui.lp(top = Ui.dp(this, 8f)))
        if (s.anon && s.canLogin) body.addView(Ui.card(this).apply { addView(Ui.row(context, R.drawable.ic_shield, "Thêm email để khỏi mất", "Mã đang gắn với riêng máy này. Có email thì đổi máy, cài lại vẫn dùng tiếp", divider = false) { adding = true; this@AccountActivity.body.removeAllViews(); render() }) }, Ui.lp(top = Ui.dp(this, 12f)))

        body.addView(Ui.header(this, "Máy của bạn"))
        val l = s.devices
        body.addView(Ui.card(this).apply {
            l.forEachIndexed { i, d ->
                val on = d.active && s.plan == "full"
                addView(Ui.row(context, R.drawable.ic_device, d.name, when { d.me && on -> "Máy này, đang giữ chỗ chơi"; d.me -> "Máy này"; on -> "Đang giữ chỗ chơi, dùng ${Inbox.ago(d.seen * 1000)}"; else -> "Dùng ${Inbox.ago(d.seen * 1000)}" },
                    value = if (d.me) null else "Đăng xuất", chevron = false, divider = i < l.size - 1) { if (!d.me) kick(d) }.apply { if (d.me) { isClickable = false; isFocusable = false; foreground = null } })
            }
        })
        if (s.plan == "full" && !s.anon) {
            val next = a.optLong("next").let { if (s.movesLeft == 0 && it > 0) " Lượt tiếp theo mở lại ngày ${SimpleDateFormat("dd/MM", Locale.US).format(Date(it * 1000))}." else "" }
            body.addView(Ui.text(this, "Mỗi lúc chơi trên một máy. Còn ${s.movesLeft} trên ${s.moves} lượt chuyển máy trong 30 ngày.$next Hai máy dùng chung Wi‑Fi thì chuyển qua lại không tính lượt.", 13.5f, Ui.MUTED).apply { setLineSpacing(0f, 1.14f); setPadding(Ui.dp(context, 6f), Ui.dp(context, 12f), Ui.dp(context, 6f), 0) })
        }
        body.addView(Ui.header(this, "Khác"))
        body.addView(Ui.card(this).apply {
            if (a.optString("plan") != "life") addView(Ui.row(context, R.drawable.ic_ticket, "Nhập mã kích hoạt", "Mã shop tặng hoặc mã được tặng") { giftDialog(this@AccountActivity) { body.removeAllViews(); render() } })
            addView(Ui.row(context, R.drawable.ic_chat, "Nhắn cho PadMap", divider = !s.anon) { Chat.open(this@AccountActivity) })
            if (!s.anon) addView(Ui.row(context, R.drawable.ic_out, "Đăng xuất", divider = false, chevron = false) { askOut(s) })
        })
    }

    private fun kick(d: Cloud.Device) = Dlg(this).setTitle("Đăng xuất ${d.name}?").setMessage("Máy đó sẽ không dùng được bản đã mua cho tới khi đăng nhập lại.")
        .setPositiveButton("Đăng xuất") { _, _ -> ask(null, null, "", { Cloud.logoutOther(applicationContext, d.id) }) { body.removeAllViews(); render() } }.setNegativeButton("Thôi", null).show()

    private fun askOut(s: Cloud.State) = Dlg(this).setTitle("Đăng xuất khỏi máy này?").setMessage(if (s.plan == "full") "Bản quyền vẫn nằm trong tài khoản. Đăng nhập lại trên chính máy này không mất lượt chuyển máy." else "Bộ phím và cài đặt trên máy vẫn giữ nguyên.")
        .setPositiveButton("Đăng xuất") { _, _ -> thread { MapSwitch.off() }; ask(null, null, "", { Cloud.logout(applicationContext); Chat.reset(applicationContext) }) { body.removeAllViews(); render() } }.setNegativeButton("Thôi", null).show()

    private fun gift() {
        val s = Cloud.state(this); if (s?.selling != true || s.account != null) return
        body.addView(Ui.card(this).apply { addView(Ui.row(context, R.drawable.ic_ticket, "Nhập mã", "Có mã được tặng thì nhập luôn, khỏi đăng nhập", divider = false) { giftDialog(this@AccountActivity) { currentFocus?.clearFocus(); this@AccountActivity.body.removeAllViews(); render() } }) }, Ui.lp(top = Ui.dp(this, 22f)))
    }

    companion object {
        fun planText(a: Activity, s: Cloud.State): String = when (s.plan) {
            "full" -> if (s.account?.optString("plan") == "life") "Bản đầy đủ, dùng mãi" else "Dùng đủ tính năng tới ${SimpleDateFormat("dd/MM/yyyy", Locale.US).format(Date(s.end * 1000))}"
            "trial" -> "Đang dùng thử, còn ${Gate.left(s.end - Cloud.now(a))}"
            "over" -> "Hết dùng thử, đang dùng bản miễn phí"
            "new" -> "Dùng thử ${s.trialDays} ngày, tính từ lần chơi đầu"
            "blocked" -> "Tài khoản đang bị khóa"
            else -> "Đang dùng miễn phí"
        }

        fun giftDialog(a: Activity, ok: () -> Unit) {
            val f = Ui.field(a, "Gõ hoặc dán mã vào đây").apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS; tag = "acc:gift" }
            Dlg(a).setTitle("Nhập mã").setView(f).setPositiveButton("Kích hoạt") { _, _ ->
                val code = f.text.toString().trim(); if (code.isEmpty()) return@setPositiveButton
                thread {
                    val m = try { Cloud.redeem(a.applicationContext, code); null } catch (e: Throwable) { (e as? Cloud.Fail)?.message ?: "Có lỗi, thử lại nhé." }
                    a.runOnUiThread { if (a.isFinishing || a.isDestroyed) return@runOnUiThread
                        if (m == null) { Toast.makeText(a, "Đã kích hoạt", Toast.LENGTH_LONG).show(); ok() } else Dlg(a).setTitle("Chưa kích hoạt được").setMessage(m).setPositiveButton("Thử lại") { _, _ -> giftDialog(a, ok) }.setNegativeButton("Đóng", null).show() }
                }
            }.setNegativeButton("Hủy", null).show()
        }
    }
}

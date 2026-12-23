package com.padmap

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import kotlin.concurrent.thread

/**
 * Hỗ trợ và góp ý: các thư đã gửi ở trên, viết thư mới ở dưới. Gửi qua app email (soạn sẵn tới địa chỉ hỗ trợ),
 * cuối thư có mã để câu trả lời hiện thẳng trong PadMap (xem [Inbox]).
 */
class SupportActivity : Activity() {
    companion object { const val SUPPORT_EMAIL = "padmap.hotro@gmail.com" }

    private val prefs by lazy { getSharedPreferences("padmap", MODE_PRIVATE) }
    private lateinit var mine: LinearLayout
    private lateinit var msg: EditText
    private var reply: Inbox.Ticket? = null // đang viết tiếp thư cũ
    private var sending: Inbox.Ticket? = null // vừa mở app email, chờ xác nhận đã gửi

    override fun onCreate(savedInstanceState: Bundle?) {
        Ui.applyTheme(this)
        super.onCreate(savedInstanceState)
        reply = Inbox.find(this, intent.getStringExtra("ticket"))
        val crash = intent.getStringExtra("crash")
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        mine = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(mine)
        body.addView(Ui.text(this, "Mình đọc hết. Câu trả lời hiện ngay trong PadMap, thường trong 1 đến 2 ngày.", 14.5f, Ui.MUTED).apply { setPadding(Ui.dp(context, 4f), 0, 0, 0) })

        val types = listOf("Báo lỗi", "Góp ý", "Hoàn tiền", "Khác")
        var type = 0
        if (reply == null) {
            body.addView(Ui.header(this, "Bạn cần gì?"))
            body.addView(Ui.choices(this, types, 0) { type = it })
        }
        body.addView(Ui.header(this, "Nội dung"))
        msg = Ui.field(this, if (crash != null) "Lúc đó bạn đang làm gì?" else "Lúc nào, ở game nào, bấm gì thì bị…").apply { minLines = 5; gravity = android.view.Gravity.TOP; background = Ui.bg(Ui.CARD, 20f, null, context) }
        body.addView(msg)
        body.addView(Ui.header(this, "Email (không bắt buộc)"))
        val mail = Ui.field(this, "Để mình trả lời thêm qua email", prefs.getString("contactEmail", "") ?: "").apply {
            inputType = android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS or android.text.InputType.TYPE_CLASS_TEXT
            typeface = Ui.font(context, 400); background = Ui.bg(Ui.CARD, 20f, null, context)
        }
        body.addView(mail)

        var info = true
        val card = Ui.card(this)
        card.addView(Ui.switchRow(this, 0, "Gửi kèm thông tin máy", "Đời máy, Android, tên tay cầm, nhật ký lỗi gần nhất. Không có mật khẩu hay dữ liệu cá nhân", true, divider = false) { info = it; true })
        body.addView(card, Ui.lp(top = Ui.dp(this, 16f)))
        body.addView(Ui.text(this, "Muốn gửi ảnh chụp màn hình thì đính kèm trong app email ở bước sau.", 13f, Ui.MUTED).apply { setPadding(Ui.dp(context, 4f), Ui.dp(context, 12f), 0, 0) })

        val send = Ui.button(this, "Gửi", primary = true) {
            val text = msg.text.toString().trim().ifEmpty { if (crash != null) "PadMap bị thoát đột ngột." else "" }
            if (text.isEmpty()) { Toast.makeText(this, "Gõ nội dung trước đã", Toast.LENGTH_SHORT).show(); msg.requestFocus(); return@button }
            val email = mail.text.toString().trim()
            prefs.edit().putString("contactEmail", email).apply()
            val old = reply; val kind = old?.kind ?: types[type]
            val t = old ?: Inbox.draft(kind, text)
            if (old != null) t.msgs += Inbox.Msg(true, System.currentTimeMillis(), text)
            thread {
                val extra = (if (crash != null) "\n\n----- Lỗi -----\n$crash" else "") + if (info) "\n\n----- Thông tin tự gửi kèm -----\n" + deviceInfo() else ""
                val before = if (old != null) "\n\n(Viết tiếp thư trước)" else ""
                val full = "Loại: $kind\nEmail liên hệ: ${email.ifEmpty { "(không ghi)" }}\n\n$text$before$extra" +
                    "\n\n----- Giữ lại dòng dưới, nhờ nó câu trả lời mới hiện được trong PadMap -----\nMã thư: ${t.code}"
                runOnUiThread { sending = t; send("[PadMap] $kind · ${t.id.take(4)}", full) }
            }
        }
        val foot = LinearLayout(this).apply { addView(send, LinearLayout.LayoutParams(-1, Ui.dp(context, 54f))) }
        Ui.screen(this, if (reply != null) "Viết tiếp" else "Hỗ trợ và góp ý", body, foot)
    }

    override fun onResume() {
        super.onResume()
        val t = sending
        if (t != null) {
            sending = null
            // Chỉ lưu thư khi chắc là đã gửi, để không có thư chờ mãi mà không ai nhận được
            Dlg(this).setTitle("Bạn đã bấm gửi trong app email chưa?").setMessage("Thư phải gửi đi thì mình mới nhận được.").setCancelable(false)
                .setPositiveButton("Đã gửi") { _, _ -> sent(t) }.setNegativeButton("Chưa gửi", null).show()
        }
        renderMine()
        if (reply == null) thread { if (Inbox.poll(this, 45_000).isNotEmpty()) runOnUiThread { if (!isFinishing) renderMine() } }
    }

    private fun sent(t: Inbox.Ticket) {
        t.closed = false; Inbox.put(this, t); msg.setText("")
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 3) // để báo được khi có trả lời
        Toast.makeText(this, "Có trả lời là PadMap báo ngay trên máy này", Toast.LENGTH_LONG).show()
        if (reply != null) finish() else renderMine()
    }

    /** Các thư đã gửi, chưa đọc lên đầu. */
    private fun renderMine() {
        mine.removeAllViews()
        if (reply != null) return
        val l = Inbox.all(this).sortedBy { if (it.unread) 0 else 1 }.take(5); if (l.isEmpty()) return
        mine.addView(Ui.header(this, "Thư của bạn").apply { setPadding(paddingLeft, Ui.dp(context, 4f), 0, paddingBottom) })
        val card = Ui.card(this)
        l.forEachIndexed { i, t ->
            val st = when { t.unread -> "PadMap đã trả lời"; t.closed -> "Đã xong"; t.answered -> "Đã trả lời"; else -> "Đang chờ trả lời" }
            card.addView(Ui.row(this, R.drawable.ic_chat, t.msgs.first().text.replace('\n', ' ').let { if (it.length > 46) it.take(44).trimEnd() + "…" else it }, "$st, ${Inbox.ago(t.last)}", value = if (t.unread) "Mới" else null, divider = i < l.size - 1, chevron = true) {
                startActivity(Intent(this, ThreadActivity::class.java).putExtra("id", t.id)) })
        }
        mine.addView(card, Ui.lp().apply { bottomMargin = Ui.dp(this@SupportActivity, 26f) })
        mine.addView(Ui.text(this, "Viết thư mới", 18f, Ui.TEXT, true).apply { setPadding(Ui.dp(context, 4f), 0, 0, Ui.dp(context, 4f)) })
    }

    private fun send(subject: String, text: String) {
        val i = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
            putExtra(Intent.EXTRA_EMAIL, arrayOf(SUPPORT_EMAIL)); putExtra(Intent.EXTRA_SUBJECT, subject); putExtra(Intent.EXTRA_TEXT, text)
        }
        try { startActivity(i) } catch (_: Throwable) {
            // Không có app email: chia sẻ qua app khác (Zalo, Messenger…)
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"; putExtra(Intent.EXTRA_SUBJECT, subject); putExtra(Intent.EXTRA_TEXT, "Gửi tới $SUPPORT_EMAIL\n\n$text")
            }, "Gửi báo lỗi qua"))
        }
    }

    private fun deviceInfo(): String {
        val dm = resources.displayMetrics
        val pads = android.view.InputDevice.getDeviceIds().toList().mapNotNull { android.view.InputDevice.getDevice(it) }
            .filter { it.sources and android.view.InputDevice.SOURCE_GAMEPAD == android.view.InputDevice.SOURCE_GAMEPAD }.joinToString { "${it.name} (%04x:%04x)".format(it.vendorId, it.productId) }
        val log = try { Bridge.svc?.log?.takeLast(3000) } catch (_: Throwable) { null }
        val games = ConfigStore.games(this).joinToString { it.name + (GameApps.pkgOf(this, it.id)?.let { p -> " [$p]" } ?: "") }
        return "PadMap ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n" +
            "Máy: ${Build.MANUFACTURER} ${Build.MODEL}\nAndroid ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n" +
            "Màn hình: ${dm.widthPixels}x${dm.heightPixels}\nTay cầm: ${pads.ifEmpty { "chưa thấy" }}\n" +
            "Trò: $games. Đang dùng: ${ConfigStore.activeGame(this).name}\n" +
            "Kích hoạt: ${if (Bridge.svc != null) "có" else "chưa"} · Map: ${if (Bridge.running) "đang chạy" else "tắt"}\n" +
            (Starter.lastDiag?.let { "Lỗi kích hoạt gần nhất:\n$it\n" } ?: "") +
            (log?.let { "\nNhật ký:\n$it" } ?: "")
    }
}

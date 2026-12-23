package com.padmap

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.Toast
import kotlin.concurrent.thread

/**
 * Hỗ trợ & góp ý: chọn loại, gõ nội dung, email liên hệ, tùy chọn gửi kèm thông tin máy + nhật ký.
 * Hiện tại gửi qua app email (soạn sẵn tới địa chỉ hỗ trợ). Khi có server bản quyền sẽ gửi thẳng.
 */
class SupportActivity : Activity() {
    companion object { const val SUPPORT_EMAIL = "padmap.hotro@gmail.com" }

    override fun onCreate(savedInstanceState: Bundle?) {
        Ui.applyTheme(this)
        super.onCreate(savedInstanceState)
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(Ui.text(this, "Mình đọc hết và trả lời qua email trong 1 đến 2 ngày.", 14.5f, Ui.MUTED).apply { setPadding(Ui.dp(context, 4f), 0, 0, 0) })

        body.addView(Ui.header(this, "Bạn cần gì?"))
        val types = listOf("Báo lỗi", "Góp ý", "Hoàn tiền", "Khác")
        var type = 0
        body.addView(Ui.choices(this, types, 0) { type = it })

        body.addView(Ui.header(this, "Nội dung"))
        val msg = Ui.field(this, "Lúc nào, ở game nào, bấm gì thì bị…").apply { minLines = 5; gravity = android.view.Gravity.TOP; background = Ui.bg(Ui.CARD, 20f, null, context) }
        body.addView(msg)
        body.addView(Ui.header(this, "Email để mình trả lời"))
        val mail = Ui.field(this, "ban@gmail.com", getSharedPreferences("padmap", MODE_PRIVATE).getString("contactEmail", "") ?: "").apply {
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
            val text = msg.text.toString().trim()
            if (text.isEmpty()) { Toast.makeText(this, "Gõ nội dung trước đã", Toast.LENGTH_SHORT).show(); msg.requestFocus(); return@button }
            val email = mail.text.toString().trim()
            getSharedPreferences("padmap", MODE_PRIVATE).edit().putString("contactEmail", email).apply()
            val kind = types[type]
            thread {
                val extra = if (info) "\n\n----- Thông tin tự gửi kèm -----\n" + deviceInfo() else ""
                val full = "Loại: $kind\nEmail liên hệ: ${email.ifEmpty { "(không ghi)" }}\n\n$text$extra"
                runOnUiThread { send("[PadMap] $kind", full) }
            }
        }
        val foot = LinearLayout(this).apply { addView(send, LinearLayout.LayoutParams(-1, Ui.dp(context, 54f))) }
        Ui.screen(this, "Hỗ trợ và góp ý", body, foot)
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
            .filter { it.sources and android.view.InputDevice.SOURCE_GAMEPAD == android.view.InputDevice.SOURCE_GAMEPAD }.joinToString { it.name }
        val log = try { Bridge.svc?.log?.takeLast(3000) } catch (_: Throwable) { null }
        return "PadMap ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n" +
            "Máy: ${Build.MANUFACTURER} ${Build.MODEL}\nAndroid ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n" +
            "Màn hình: ${dm.widthPixels}x${dm.heightPixels}\nTay cầm: ${pads.ifEmpty { "chưa thấy" }}\n" +
            "Kích hoạt: ${if (Bridge.svc != null) "có" else "chưa"} · Map: ${if (Bridge.running) "đang chạy" else "tắt"}\n" +
            (Starter.lastDiag?.let { "Lỗi kích hoạt gần nhất:\n$it\n" } ?: "") +
            (log?.let { "\nNhật ký:\n$it" } ?: "")
    }
}

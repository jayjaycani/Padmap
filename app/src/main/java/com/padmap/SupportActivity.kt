package com.padmap

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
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
        Ui.fitInsets(body, Ui.dp(this, 20f))
        body.addView(Ui.title(this, "Hỗ trợ & góp ý"))
        body.addView(Ui.text(this, "Mình đọc hết và trả lời qua email trong 1–2 ngày.", 14f, Ui.MUTED))

        body.addView(Ui.header(this, "Loại"))
        val types = arrayOf("Báo lỗi", "Góp ý", "Hoàn tiền", "Khác")
        val group = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        types.forEachIndexed { i, t -> group.addView(RadioButton(this).apply { id = 100 + i; text = t; setTextColor(Ui.TEXT); isChecked = i == 0 }) }
        body.addView(group)

        body.addView(Ui.header(this, "Nội dung"))
        val msg = EditText(this).apply {
            hint = "Bạn gặp gì? Lúc nào, ở game nào, bấm gì thì lỗi…"; minLines = 5; gravity = android.view.Gravity.TOP
            setTextColor(Ui.TEXT); setHintTextColor(Ui.MUTED); background = Ui.bg(Ui.CARD, 12f, Ui.LINE, context)
            val p = Ui.dp(context, 12f); setPadding(p, p, p, p)
        }
        body.addView(msg)
        body.addView(Ui.header(this, "Email để mình trả lời"))
        val mail = EditText(this).apply {
            hint = "ban@gmail.com"; inputType = android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS or android.text.InputType.TYPE_CLASS_TEXT
            setTextColor(Ui.TEXT); setHintTextColor(Ui.MUTED); background = Ui.bg(Ui.CARD, 12f, Ui.LINE, context)
            val p = Ui.dp(context, 12f); setPadding(p, p, p, p)
            setText(getSharedPreferences("padmap", MODE_PRIVATE).getString("contactEmail", ""))
        }
        body.addView(mail)

        val info = CheckBox(this).apply { text = "Gửi kèm thông tin máy và nhật ký lỗi"; isChecked = true; setTextColor(Ui.TEXT) }
        body.addView(info, Ui.lp(top = Ui.dp(this, 12f)))
        body.addView(Ui.text(this, "Gồm: phiên bản PadMap, đời máy, Android, độ phân giải, tên tay cầm, nhật ký gần nhất. Không có mật khẩu hay dữ liệu cá nhân.", 12f, Ui.MUTED))
        body.addView(Ui.text(this, "Muốn gửi ảnh chụp màn hình: đính kèm trong app email ở bước sau.", 12f, Ui.MUTED).apply { setPadding(0, Ui.dp(context, 6f), 0, 0) })

        body.addView(Ui.button(this, "Gửi", primary = true) {
            val text = msg.text.toString().trim()
            if (text.isEmpty()) { Toast.makeText(this, "Gõ nội dung trước đã", Toast.LENGTH_SHORT).show(); return@button }
            val type = types[(group.checkedRadioButtonId - 100).coerceIn(0, 3)]
            val email = mail.text.toString().trim()
            getSharedPreferences("padmap", MODE_PRIVATE).edit().putString("contactEmail", email).apply()
            thread {
                val extra = if (info.isChecked) "\n\n----- Thông tin tự gửi kèm -----\n" + deviceInfo() else ""
                val full = "Loại: $type\nEmail liên hệ: ${email.ifEmpty { "(không ghi)" }}\n\n$text$extra"
                runOnUiThread { send("[PadMap] $type", full) }
            }
        }.apply { minHeight = Ui.dp(context, 54f) }, Ui.lp(top = Ui.dp(this, 20f)))

        setContentView(ScrollView(this).apply { setBackgroundColor(Ui.BG); addView(body) })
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

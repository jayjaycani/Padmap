package com.padmap

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.concurrent.thread

/** Hướng dẫn kích hoạt lần đầu: bật Gỡ lỗi không dây, ghép nối một lần, rồi PadMap tự chạy. */
class SetupActivity : Activity() {
    private val ui = Handler(Looper.getMainLooper())
    private lateinit var status: TextView
    private lateinit var codeField: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        Ui.applyTheme(this)
        super.onCreate(savedInstanceState)
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        Ui.fitInsets(body, Ui.dp(this, 20f))
        body.addView(Ui.title(this, "Kích hoạt PadMap"))
        body.addView(Ui.text(this, "Làm một lần. Không cần cài thêm app nào. Máy cần bật Wi‑Fi (không cần có mạng).", 14f, Ui.MUTED))

        status = Ui.text(this, "", 14f, Ui.ACCENT_TEXT, true).apply {
            setPadding(0, Ui.dp(context, 12f), 0, 0); setOnClickListener { showDiag(this@SetupActivity) }
        }
        body.addView(status)

        body.addView(step(1, "Bật Tùy chọn nhà phát triển",
            "Cài đặt → Thông tin điện thoại → Thông tin phần mềm → chạm 7 lần vào \"Số hiệu bản tạo\" (Build number).",
            "Mở Thông tin điện thoại") { open(Settings.ACTION_DEVICE_INFO_SETTINGS, "build_number") })

        body.addView(step(2, "Bật Gỡ lỗi không dây",
            "Trong Tùy chọn nhà phát triển, bật \"Gỡ lỗi không dây\" (Wireless debugging) và chọn Cho phép.",
            "Tới Gỡ lỗi không dây") { openWireless() })

        val s3 = step(3, "Ghép nối (chỉ lần đầu)",
            "Bấm nút dưới, rồi trong Gỡ lỗi không dây chọn \"Ghép nối thiết bị bằng mã ghép nối\". " +
                "Kéo thanh thông báo xuống, bấm \"Nhập mã\" ở thông báo PadMap và gõ 6 số đang hiện.",
            "Bắt đầu ghép nối", primary = true) { startPairing() }
        codeField = EditText(this).apply {
            hint = "Hoặc gõ mã 6 số ở đây (khi chia đôi màn hình)"
            inputType = InputType.TYPE_CLASS_NUMBER; setTextColor(Ui.TEXT); setHintTextColor(Ui.MUTED)
        }
        s3.addView(codeField, Ui.lp(top = Ui.dp(this, 6f)))
        s3.addView(Ui.button(this, "Ghép nối bằng mã này") { manualPair() }, Ui.lp(top = Ui.dp(this, 6f)))
        body.addView(s3)

        body.addView(step(4, "Kích hoạt",
            "Đã ghép nối rồi thì chỉ cần bật Gỡ lỗi không dây và bấm nút này (ví dụ sau khi khởi động lại máy). " +
                "Kích hoạt xong có thể tắt Gỡ lỗi không dây.",
            "Kích hoạt ngay", primary = true) { activate() })

        body.getChildAt(3)?.tag = "c:s1"; body.getChildAt(4)?.tag = "c:s2"; s3.tag = "c:s3"; body.getChildAt(body.childCount - 1)?.tag = "c:s4"
        setContentView(ScrollView(this).apply { setBackgroundColor(Ui.BG); addView(body) })
        val steps = listOf(
            Coach.Step(null, "Kích hoạt PadMap (làm 1 lần)", "Để PadMap chạm thay bạn, Android cần cấp quyền qua \"Gỡ lỗi không dây\". Không cần máy tính, không cần root. Làm lần lượt 4 bước dưới đây."),
            Coach.Step("c:s1", "Bước 1", "Mở Thông tin điện thoại → Thông tin phần mềm → chạm 7 lần vào \"Số hiệu bản tạo\" cho tới khi báo đã bật chế độ nhà phát triển."),
            Coach.Step("c:s2", "Bước 2", "Vào Tùy chọn nhà phát triển → bật \"Gỡ lỗi không dây\" → Cho phép. Máy phải đang bật Wi‑Fi (không cần có mạng)."),
            Coach.Step("c:s3", "Bước 3 – Ghép nối", "Bấm \"Bắt đầu ghép nối\" → trong Gỡ lỗi không dây chọn \"Ghép nối thiết bị bằng mã\" → kéo thanh thông báo xuống, bấm \"Nhập mã\" ở thông báo PadMap, gõ 6 số đang hiện. Chỉ làm lần đầu."),
            Coach.Step("c:s4", "Bước 4 – Kích hoạt", "Bấm \"Kích hoạt ngay\". Những lần sau (vd sau khi khởi động lại máy) PadMap tự kích hoạt, hoặc chỉ cần bật Gỡ lỗi không dây rồi bấm nút này."),
        )
        Coach.auto(this, "setup", steps)
        Coach.helpButton(this, "setup") { steps }
        if (Build.VERSION.SDK_INT < 30)
            setStatus("Máy Android 10 trở xuống không có Gỡ lỗi không dây. Hãy dùng Shizuku ở mục Công cụ.")
    }

    private fun step(n: Int, title: String, text: String, action: String, primary: Boolean = false, onClick: () -> Unit) =
        Ui.card(this).apply {
            val p = Ui.dp(context, 16f); setPadding(p, p, p, p)
            val head = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            head.addView(TextView(context).apply {
                this.text = "$n"; textSize = 14f; setTextColor(Ui.ON_ACCENT); gravity = Gravity.CENTER
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                background = Ui.bg(Ui.ACCENT, 14f, null, context)
            }, LinearLayout.LayoutParams(Ui.dp(context, 28f), Ui.dp(context, 28f)))
            head.addView(Ui.text(context, title, 16f, Ui.TEXT, true).apply { setPadding(Ui.dp(context, 12f), 0, 0, 0) })
            addView(head)
            addView(Ui.text(context, text, 14f, Ui.MUTED).apply { setPadding(0, Ui.dp(context, 8f), 0, Ui.dp(context, 10f)) })
            addView(Ui.button(context, action, primary) { onClick() })
            layoutParams = Ui.lp(top = Ui.dp(context, 14f))
        }

    /** Mở trang Cài đặt; [highlight] = khóa của mục cần cuộn tới và nháy sáng. */
    private fun open(action: String, highlight: String? = null) {
        val i = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (highlight != null) {
            i.putExtra(":settings:fragment_args_key", highlight)
            i.putExtra(":settings:show_fragment_args", Bundle().apply { putString(":settings:fragment_args_key", highlight) })
        }
        try { startActivity(i) } catch (_: Throwable) { startActivity(Intent(Settings.ACTION_SETTINGS)) }
    }

    private fun setStatus(s: String) = ui.post { status.text = s }

    private fun startPairing() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 3)
            setStatus("Cho phép PadMap gửi thông báo (để nhập mã ghép nối), rồi bấm lại.")
            return
        }
        startForegroundService(Intent(this, PairService::class.java))
        setStatus("Đang chờ mã ghép nối… Mở Gỡ lỗi không dây → Ghép nối thiết bị bằng mã ghép nối.")
        openWireless()
    }

    /** Mở thẳng mục Gỡ lỗi không dây và cho nó nháy sáng để người dùng thấy ngay. */
    private fun openWireless() = open(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, "toggle_adb_wireless")

    private fun manualPair() {
        val code = codeField.text.toString().trim()
        if (code.length < 6) { setStatus("Mã ghép nối có 6 số."); return }
        setStatus("Đang ghép nối…")
        thread { setStatus(explain(PairService.pairManual(this, code)) ?: "Xong! PadMap đã kích hoạt.") }
    }

    private fun activate() {
        setStatus("Đang kích hoạt…")
        thread {
            val r = Starter.ensure(this)
            setStatus(explain(r) ?: "Xong! PadMap đã kích hoạt. Quay lại màn chính để bắt đầu.")
            if (r == null) ui.postDelayed({ finish() }, 900)
        }
    }

    override fun onResume() {
        super.onResume()
        PairService.status.takeIf { it.isNotEmpty() }?.let { status.text = it }
        if (Bridge.svc != null && PairService.status == "Đã kích hoạt") { PairService.status = ""; finish() }
    }

    companion object {
        fun explain(r: String?): String? = when (r) {
            null -> null
            Starter.NEED_PAIR -> "Chưa ghép nối. Làm bước 3."
            Starter.NEED_WIRELESS -> "Chưa kết nối được Gỡ lỗi không dây. Bấm \"Mở Gỡ lỗi qua Wi‑Fi\", tắt rồi bật lại công tắc, quay lại bấm Kích hoạt."
            Starter.FAILED -> "Không khởi động được PadMap. Bấm \"Chi tiết lỗi\" để xem và gửi cho người hỗ trợ."
            else -> r
        }

        /** Mở thẳng mục Gỡ lỗi không dây (nháy sáng). */
        fun openWireless(a: Activity) {
            val k = "toggle_adb_wireless"
            val i = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                .putExtra(":settings:fragment_args_key", k)
                .putExtra(":settings:show_fragment_args", Bundle().apply { putString(":settings:fragment_args_key", k) })
            try { a.startActivity(i) } catch (_: Throwable) { a.startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }

        /** Hộp hiện chi tiết kỹ thuật của lỗi, có nút sao chép. */
        fun showDiag(a: Activity) {
            val d = Starter.lastDiag ?: return
            val tv = TextView(a).apply {
                text = d; textSize = 11f; setTextIsSelectable(true); typeface = android.graphics.Typeface.MONOSPACE
                val p = Ui.dp(a, 16f); setPadding(p, p, p, p)
            }
            android.app.AlertDialog.Builder(a).setTitle("Chi tiết lỗi").setView(ScrollView(a).apply { addView(tv) })
                .setPositiveButton("Sao chép") { _, _ ->
                    (a.getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                        .setPrimaryClip(android.content.ClipData.newPlainText("PadMap", d))
                    android.widget.Toast.makeText(a, "Đã sao chép", android.widget.Toast.LENGTH_SHORT).show()
                }.setNegativeButton("Đóng", null).show()
        }
    }
}

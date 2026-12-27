package com.padmap

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.concurrent.thread

/** Hướng dẫn kích hoạt lần đầu: bật Gỡ lỗi không dây, ghép nối một lần, rồi PadMap tự chạy. */
class SetupActivity : Activity() {
    private val ui = Handler(Looper.getMainLooper())
    private lateinit var status: TextView
    private lateinit var codeField: EditText
    private val steps = ArrayList<Step>()

    /** Một bước: số thứ tự (thành dấu tích khi xong), việc cần làm, nút bấm. */
    private inner class Step(val n: Int, title: String, text: String, action: String, tg: String, onClick: () -> Unit) : LinearLayout(this@SetupActivity) {
        private val badge = FrameLayout(context)
        private val num = Ui.text(context, "$n", 15f, Ui.TEXT, true).apply { gravity = Gravity.CENTER; includeFontPadding = false }
        private val tick = ImageView(context).apply { setImageResource(R.drawable.ic_check); val p = Ui.dp(context, 8f); setPadding(p, p, p, p) }
        val btn = Ui.button(context, action) { onClick() }
        init {
            orientation = VERTICAL; tag = tg
            val p = Ui.dp(context, 18f); setPadding(p, p, p, p)
            background = Ui.bg(Ui.CARD, 24f, null, context)
            val head = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            badge.addView(num, FrameLayout.LayoutParams(-1, -1)); badge.addView(tick, FrameLayout.LayoutParams(-1, -1))
            head.addView(badge, LayoutParams(Ui.dp(context, 32f), Ui.dp(context, 32f)))
            head.addView(Ui.text(context, title, 17f, Ui.TEXT, true).apply { setPadding(Ui.dp(context, 12f), 0, 0, 0) }, Ui.lp(w = 0, weight = 1f))
            addView(head)
            addView(Ui.text(context, text, 14.5f, Ui.MUTED).apply { setPadding(0, Ui.dp(context, 10f), 0, Ui.dp(context, 14f)); setLineSpacing(0f, 1.14f) })
            addView(btn, Ui.lp(h = Ui.dp(context, 50f)))
        }
        fun show(done: Boolean, now: Boolean) {
            num.visibility = if (done) View.INVISIBLE else View.VISIBLE; tick.visibility = if (done) View.VISIBLE else View.GONE
            badge.background = Ui.bg(if (done) Color.argb(40, 61, 200, 120) else if (now) Ui.ACCENT else Ui.CARD2, 16f, null, context)
            tick.imageTintList = ColorStateList.valueOf(Ui.OK); num.setTextColor(if (now) Ui.ON_ACCENT else Ui.TEXT)
            btn.background = Ui.bg(if (now) Ui.ACCENT else Ui.CARD2, 100f, null, context); btn.setTextColor(if (now) Ui.ON_ACCENT else Ui.TEXT)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        Ui.applyTheme(this)
        super.onCreate(savedInstanceState)
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(Ui.text(this, "Làm một lần, không cần máy tính. Máy cần bật Wi‑Fi, có mạng hay không đều được.", 14.5f, Ui.MUTED).apply { setPadding(Ui.dp(context, 4f), 0, Ui.dp(context, 4f), 0) })
        status = Ui.text(this, "", 14.5f, Ui.ACCENT_TEXT, true).apply {
            background = Ui.bg(Ui.ACCENT_SOFT, 18f, null, context); val p = Ui.dp(context, 14f); setPadding(p, p, p, p); visibility = View.GONE
            setOnClickListener { showDiag(this@SetupActivity) }
        }
        body.addView(status, Ui.lp(top = Ui.dp(this, 14f)))

        steps += Step(1, "Bật Tùy chọn nhà phát triển", buildHint(),
            "Mở Thông tin điện thoại", "c:s1") { open(Settings.ACTION_DEVICE_INFO_SETTINGS, "build_number") }
        steps += Step(2, "Bật Gỡ lỗi không dây", "Trong Tùy chọn nhà phát triển, bật \"Gỡ lỗi không dây\" (Wireless debugging) rồi chọn Cho phép.",
            "Tới Gỡ lỗi không dây", "c:s2") { openWireless() }
        val s3 = Step(3, "Ghép nối", "Bấm nút dưới, rồi trong Gỡ lỗi không dây chọn \"Ghép nối thiết bị bằng mã ghép nối\". Thông báo PadMap tự thả xuống, bấm \"Nhập mã\" và gõ 6 số đang hiện. Đừng rời màn đó.",
            "Bắt đầu ghép nối", "c:s3") { startPairing() }
        steps += s3
        codeField = Ui.field(this, "Hoặc gõ mã 6 số ở đây").apply { inputType = InputType.TYPE_CLASS_NUMBER; typeface = Ui.font(context, 400) }
        s3.addView(codeField, Ui.lp(top = Ui.dp(this, 10f)))
        val pair = Ui.button(this, "Ghép nối bằng mã này") { manualPair() }.apply { visibility = View.GONE }
        s3.addView(pair, Ui.lp(h = Ui.dp(this, 50f), top = Ui.dp(this, 10f)))
        codeField.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(e: android.text.Editable) { pair.visibility = if (e.isNotEmpty()) View.VISIBLE else View.GONE }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        steps += Step(4, "Kích hoạt", "Lần sau, ví dụ khi khởi động lại máy, PadMap tự kích hoạt. Không được thì bật Gỡ lỗi không dây rồi bấm nút này.",
            "Kích hoạt ngay", "c:s4") { activate() }
        for (s in steps) body.addView(s, Ui.lp(top = Ui.dp(this, 14f)))

        val coach = listOf(
            Coach.Step(null, "Kích hoạt PadMap", "Để PadMap chạm thay bạn, Android cần cấp quyền qua \"Gỡ lỗi không dây\". Không cần máy tính, không cần root. Bước nào xong sẽ có dấu tích xanh."),
            Coach.Step("c:s1", "Bước 1", buildHint() + " Chạm tới khi máy báo đã bật chế độ nhà phát triển (có máy hỏi mật khẩu màn khóa)."),
            Coach.Step("c:s2", "Bước 2", "Vào Tùy chọn nhà phát triển, bật \"Gỡ lỗi không dây\" rồi Cho phép. Máy phải đang bật Wi‑Fi."),
            Coach.Step("c:s3", "Bước 3", "Bấm \"Bắt đầu ghép nối\", trong Gỡ lỗi không dây chọn \"Ghép nối thiết bị bằng mã\", kéo thanh thông báo xuống, bấm \"Nhập mã\" ở thông báo PadMap rồi gõ 6 số đang hiện. Chỉ làm lần đầu."),
            Coach.Step("c:s4", "Bước 4", "Bấm \"Kích hoạt ngay\". Từ lần sau PadMap tự kích hoạt."),
        )
        Ui.screen(this, "Kích hoạt", body, help = { Coach.show(window.decorView as ViewGroup, "setup", coach) })
        Coach.auto(this, "setup", coach)
        mark()
        if (Build.VERSION.SDK_INT < 30)
            setStatus("Máy Android 10 trở xuống không có Gỡ lỗi không dây. Hãy dùng Shizuku: Cài đặt › Kích hoạt bằng Shizuku.")
    }

    /** Đánh dấu bước đã xong, tô cam bước cần làm tiếp. */
    private fun mark() {
        fun on(k: String) = try { Settings.Global.getInt(contentResolver, k, 0) == 1 } catch (_: Throwable) { false }
        val active = Bridge.svc != null
        val paired = active || AdbStarter.paired(this)
        val dev = active || on(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED)
        // Đã từng kích hoạt thì PadMap tự bật Gỡ lỗi không dây được, khỏi cần làm lại bước 2
        val wifi = active || on("adb_wifi_enabled") || paired && Starter.canToggleWireless(this)
        val done = listOf(dev, wifi, paired, active)
        val next = done.indexOf(false)
        steps.forEachIndexed { i, s -> s.show(done[i], i == next) }
    }

    /** Mở trang Cài đặt; [highlight] = khóa của mục cần cuộn tới và nháy sáng. */
    /** Chỗ "chạm 7 lần" mỗi hãng một khác: chỉ đúng đường của máy đang cầm. */
    private fun buildHint(): String = when (android.os.Build.MANUFACTURER.lowercase()) {
        "samsung" -> "Bấm nút dưới, vào \"Thông tin phần mềm\", chạm 7 lần vào \"Số hiệu bản tạo\"."
        "xiaomi", "redmi", "poco" -> "Bấm nút dưới (Giới thiệu điện thoại), chạm 7 lần vào \"Phiên bản HyperOS\" hoặc \"Phiên bản MIUI\"."
        "oppo", "realme", "oneplus" -> "Bấm nút dưới (Giới thiệu thiết bị), vào \"Phiên bản\", chạm 7 lần vào \"Số phiên bản\"."
        "vivo", "iqoo" -> "Bấm nút dưới (Về điện thoại), vào \"Phiên bản phần mềm\" nếu có, chạm 7 lần vào \"Phiên bản phần mềm\"."
        "huawei", "honor" -> "Bấm nút dưới (Về điện thoại), chạm 7 lần vào \"Số bản tạo\"."
        else -> "Bấm nút dưới (Giới thiệu về điện thoại), chạm 7 lần vào \"Số bản dựng\" (Build number). Không thấy thì tìm trong mục \"Phiên bản\" hoặc \"Thông tin phần mềm\"."
    }

    private fun open(action: String, highlight: String? = null) {
        val i = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (highlight != null) {
            i.putExtra(":settings:fragment_args_key", highlight)
            i.putExtra(":settings:show_fragment_args", Bundle().apply { putString(":settings:fragment_args_key", highlight) })
        }
        try { startActivity(i) } catch (_: Throwable) { startActivity(Intent(Settings.ACTION_SETTINGS)) }
    }

    private fun setStatus(s: String) = ui.post { status.text = s; status.visibility = if (s.isEmpty()) View.GONE else View.VISIBLE; mark() }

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
        PairService.status.takeIf { it.isNotEmpty() }?.let { setStatus(it) }
        mark()
        if (Bridge.svc != null && PairService.status == "Đã kích hoạt") { PairService.status = ""; finish() }
    }

    companion object {
        fun explain(r: String?): String? = when (r) {
            null -> null
            Starter.NEED_PAIR -> "Chưa ghép nối. Làm bước 3."
            Starter.NEED_WIRELESS -> "Chưa nối được Gỡ lỗi không dây. Mở mục đó, tắt rồi bật lại công tắc, quay lại đây bấm Kích hoạt."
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
            val tv = Dlg.note(a, d).apply { textSize = 11.5f; setTextIsSelectable(true); typeface = android.graphics.Typeface.MONOSPACE }
            Dlg(a).setTitle("Chi tiết lỗi").setView(tv)
                .setPositiveButton("Sao chép") { _, _ ->
                    (a.getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                        .setPrimaryClip(android.content.ClipData.newPlainText("PadMap", d))
                    android.widget.Toast.makeText(a, "Đã sao chép", android.widget.Toast.LENGTH_SHORT).show()
                }.setNegativeButton("Đóng", null).show()
        }
    }
}

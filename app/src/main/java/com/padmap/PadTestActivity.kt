package com.padmap

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.hardware.input.InputManager
import android.os.Bundle
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.concurrent.thread

/** Bấm thử tay cầm: nút nào sáng nút đó, cần gạt hiện vị trí, báo nếu tay cầm đang sai chế độ. */
class PadTestActivity : Activity() {
    private val names = listOf("a" to "A", "b" to "B", "x" to "X", "y" to "Y", "lb" to "LB", "rb" to "RB", "lt" to "LT", "rt" to "RT",
        "l3" to "L3", "r3" to "R3", "select" to "Select", "start" to "Start",
        "dup" to "↑", "ddown" to "↓", "dleft" to "←", "dright" to "→")
    private val chips = HashMap<String, TextView>()
    private lateinit var status: TextView
    private lateinit var sticks: StickView
    private var seenKeyboard = false

    override fun onCreate(savedInstanceState: Bundle?) {
        Ui.applyTheme(this)
        super.onCreate(savedInstanceState)
        // Tạm dừng map phím để Android giao nút cho màn này
        val s = Bridge.svc
        if (s != null && Bridge.running) {
            getSharedPreferences("padmap", MODE_PRIVATE).edit().putBoolean("resumeAfterEdit", true).apply()
            Bridge.running = false
            thread { try { s.stop() } catch (_: Throwable) {} }
        }
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        Ui.fitInsets(body, Ui.dp(this, 20f))
        body.addView(Ui.title(this, "Bấm thử tay cầm"))
        status = Ui.text(this, "", 14f, Ui.MUTED).apply { setPadding(0, Ui.dp(context, 6f), 0, Ui.dp(context, 12f)) }
        body.addView(status)
        val card = Ui.card(this).apply { val p = Ui.dp(context, 12f); setPadding(p, p, p, p); tag = "c:keys" }
        names.chunked(4).forEach { row ->
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for ((k, label) in row) {
                val t = Ui.text(this, label, 16f, Ui.TEXT, true).apply {
                    gravity = Gravity.CENTER; setPadding(0, Ui.dp(context, 12f), 0, Ui.dp(context, 12f))
                    background = Ui.bg(Ui.CARD, 10f, Ui.LINE, context)
                }
                chips[k] = t
                r.addView(t, Ui.lp(w = 0, weight = 1f).apply { val m = Ui.dp(this@PadTestActivity, 4f); setMargins(m, m, m, m) })
            }
            card.addView(r)
        }
        body.addView(card)
        sticks = StickView().apply { tag = "c:sticks" }
        body.addView(sticks, Ui.lp(h = Ui.dp(this, 150f), top = Ui.dp(this, 12f)))
        body.addView(Ui.text(this, "Nút sáng cam khi bấm. Bấm sai nút (vd bấm A mà B sáng) hoặc không sáng gì: chuyển tay cầm sang chế độ Android / X-input (GameSir: xem hướng dẫn tổ hợp nút bật nguồn của tay cầm).",
            13f, Ui.MUTED).apply { setPadding(0, Ui.dp(context, 12f), 0, 0) })
        // Chi tiết kỹ thuật (trước là "Xem mã nút" ở màn chính)
        body.addView(Ui.header(this, "Chi tiết kỹ thuật").apply { tag = "c:tech" })
        val tech = Ui.card(this)
        tech.addView(MainActivity.tile(this, R.drawable.ic_tool, "Gửi dữ liệu cần trái",
            "Vào trận rê rồi buông cần vài lần, quay lại bấm đây để gửi cho người hỗ trợ", true) {
            val s = Bridge.svc ?: run { android.widget.Toast.makeText(this, "PadMap chưa kích hoạt", android.widget.Toast.LENGTH_SHORT).show(); return@tile }
            thread {
                val t = try { s.trace() } catch (e: Throwable) { "Lỗi: $e" }
                runOnUiThread {
                    startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND)
                        .setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, t), "Gửi dữ liệu cần trái"))
                }
            }
        })
        val logView = Ui.text(this, "", 11f, Ui.MUTED).apply {
            typeface = android.graphics.Typeface.MONOSPACE; visibility = View.GONE
            val p = Ui.dp(context, 12f); setPadding(p, p, p, p)
        }
        tech.addView(MainActivity.tile(this, R.drawable.ic_tool, "Nhật ký phần chạy nền", "Tín hiệu tay cầm và thông báo của PadMap", false) {
            if (logView.visibility == View.VISIBLE) { logView.visibility = View.GONE; return@tile }
            val s = Bridge.svc
            thread {
                val t = try { s?.log ?: "PadMap chưa kích hoạt" } catch (e: Throwable) { "Lỗi: $e" }
                runOnUiThread { logView.text = t.ifEmpty { "(trống)" }; logView.visibility = View.VISIBLE }
            }
        })
        tech.addView(logView)
        body.addView(tech)

        body.addView(Ui.text(this, "Danh sách thiết bị nhập ›", 14f, Ui.ACCENT_TEXT, true).apply {
            setPadding(0, Ui.dp(context, 18f), 0, Ui.dp(context, 8f))
            setOnClickListener {
                val sv = Bridge.svc ?: run { android.widget.Toast.makeText(this@PadTestActivity, "Kích hoạt PadMap trước", android.widget.Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                kotlin.concurrent.thread {
                    val r = try { sv.listDevices() } catch (e: Throwable) { "Lỗi: $e" }
                    runOnUiThread { android.app.AlertDialog.Builder(this@PadTestActivity).setTitle("Thiết bị").setMessage(r).setPositiveButton("Đóng", null).show() }
                }
            }
        })
        setContentView(ScrollView(this).apply { setBackgroundColor(Ui.BG); addView(body) })
        val steps = listOf(
            Coach.Step("c:keys", "Bấm thử từng nút", "Bấm nút nào trên tay cầm thì ô đó sáng cam. Không sáng hoặc sáng sai nút: chuyển tay cầm sang chế độ Android / X‑input."),
            Coach.Step("c:sticks", "Hai cần analog", "Đẩy cần trái, cần phải: chấm di chuyển theo. Buông tay chấm phải về giữa."),
            Coach.Step("c:tech", "Chi tiết kỹ thuật", "Dành khi cần hỗ trợ: \"Gửi dữ liệu cần trái\" (khi joystick bị trôi) và nhật ký phần chạy nền (khi đá AI hay kích hoạt lỗi)."),
        )
        Coach.auto(this, "padtest", steps)
        Coach.helpButton(this, "padtest") { steps }
        updateStatus()
        (getSystemService(INPUT_SERVICE) as InputManager).registerInputDeviceListener(object : InputManager.InputDeviceListener {
            override fun onInputDeviceAdded(id: Int) = updateStatus()
            override fun onInputDeviceRemoved(id: Int) = updateStatus()
            override fun onInputDeviceChanged(id: Int) = updateStatus()
        }, null)
    }

    override fun onDestroy() {
        // Quay lại màn chính / trò chơi thì map phím tự chạy tiếp
        Bridge.resumeAfterEdit(this)
        super.onDestroy()
    }

    private fun pads(): List<InputDevice> = InputDevice.getDeviceIds().toList().mapNotNull { id -> InputDevice.getDevice(id) }
        .filter { it.sources and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD ||
            it.sources and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK }

    private fun updateStatus() {
        val p = pads()
        status.text = when {
            p.isNotEmpty() -> "Đã thấy tay cầm: " + p.joinToString { it.name } + ". Bấm thử từng nút."
            seenKeyboard -> "Tay cầm đang gửi phím như bàn phím, có thể đang ở sai chế độ (iOS / Switch). Chuyển sang chế độ Android."
            else -> "Chưa thấy tay cầm. Bật Bluetooth, ghép tay cầm ở chế độ Android rồi thử lại."
        }
        status.setTextColor(if (p.isNotEmpty()) Ui.ACCENT_TEXT else Color.rgb(255, 130, 110))
    }

    private fun light(k: String, on: Boolean) {
        chips[k]?.background = Ui.bg(if (on) Ui.ACCENT else Ui.CARD, 10f, if (on) null else Ui.LINE, this)
        chips[k]?.setTextColor(if (on) Ui.ON_ACCENT else Ui.TEXT)
    }

    private fun keyName(code: Int): String? = when (code) {
        KeyEvent.KEYCODE_BUTTON_A -> "a"; KeyEvent.KEYCODE_BUTTON_B -> "b"
        KeyEvent.KEYCODE_BUTTON_X -> "x"; KeyEvent.KEYCODE_BUTTON_Y -> "y"
        KeyEvent.KEYCODE_BUTTON_L1 -> "lb"; KeyEvent.KEYCODE_BUTTON_R1 -> "rb"
        KeyEvent.KEYCODE_BUTTON_L2 -> "lt"; KeyEvent.KEYCODE_BUTTON_R2 -> "rt"
        KeyEvent.KEYCODE_BUTTON_THUMBL -> "l3"; KeyEvent.KEYCODE_BUTTON_THUMBR -> "r3"
        KeyEvent.KEYCODE_BUTTON_SELECT -> "select"; KeyEvent.KEYCODE_BUTTON_START -> "start"
        KeyEvent.KEYCODE_DPAD_UP -> "dup"; KeyEvent.KEYCODE_DPAD_DOWN -> "ddown"
        KeyEvent.KEYCODE_DPAD_LEFT -> "dleft"; KeyEvent.KEYCODE_DPAD_RIGHT -> "dright"
        else -> null
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.keyCode == KeyEvent.KEYCODE_BACK && e.source and InputDevice.SOURCE_GAMEPAD != InputDevice.SOURCE_GAMEPAD)
            return super.dispatchKeyEvent(e)
        val n = keyName(e.keyCode)
        if (n == null) {
            // Phím lạ từ thiết bị không phải tay cầm: dấu hiệu tay cầm sai chế độ
            if (e.device?.isVirtual == false && e.source and InputDevice.SOURCE_KEYBOARD == InputDevice.SOURCE_KEYBOARD &&
                pads().isEmpty()) { seenKeyboard = true; updateStatus() }
            return super.dispatchKeyEvent(e)
        }
        light(n, e.action == KeyEvent.ACTION_DOWN)
        return true
    }

    override fun dispatchGenericMotionEvent(e: MotionEvent): Boolean {
        if (e.source and InputDevice.SOURCE_JOYSTICK != InputDevice.SOURCE_JOYSTICK) return super.dispatchGenericMotionEvent(e)
        val lt = maxOf(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE))
        val rt = maxOf(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS))
        light("lt", lt > 0.4f); light("rt", rt > 0.4f)
        val hx = e.getAxisValue(MotionEvent.AXIS_HAT_X); val hy = e.getAxisValue(MotionEvent.AXIS_HAT_Y)
        light("dleft", hx < -0.5f); light("dright", hx > 0.5f); light("dup", hy < -0.5f); light("ddown", hy > 0.5f)
        sticks.set(e.getAxisValue(MotionEvent.AXIS_X), e.getAxisValue(MotionEvent.AXIS_Y),
            e.getAxisValue(MotionEvent.AXIS_Z), e.getAxisValue(MotionEvent.AXIS_RZ))
        return true
    }

    /** Hai vòng tròn hiện vị trí cần trái / cần phải. */
    private inner class StickView : View(this@PadTestActivity) {
        private var v = floatArrayOf(0f, 0f, 0f, 0f)
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.LINE; style = Paint.Style.STROKE; strokeWidth = 4f }
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.ACCENT }
        private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.MUTED; textSize = Ui.dp(context, 12f).toFloat(); textAlign = Paint.Align.CENTER }
        fun set(lx: Float, ly: Float, rx: Float, ry: Float) { v = floatArrayOf(lx, ly, rx, ry); invalidate() }
        override fun onDraw(c: Canvas) {
            val r = minOf(width / 4f, height / 2f) - Ui.dp(context, 14f)
            for (i in 0..1) {
                val cx = width * (if (i == 0) 0.25f else 0.75f); val cy = height / 2f - Ui.dp(context, 6f)
                c.drawCircle(cx, cy, r, ring)
                c.drawCircle(cx + v[i * 2] * r, cy + v[i * 2 + 1] * r, Ui.dp(context, 9f).toFloat(), dot)
                c.drawText(if (i == 0) "Cần trái" else "Cần phải", cx, height - 4f, label)
            }
        }
    }
}

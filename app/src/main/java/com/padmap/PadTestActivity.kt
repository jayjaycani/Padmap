package com.padmap

import android.app.Activity
import android.content.Intent
import android.hardware.input.InputManager
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import kotlin.concurrent.thread

/** Bấm thử tay cầm: nút nào sáng nút đó, cần gạt nghiêng theo, báo nếu tay cầm đang sai chế độ. */
class PadTestActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var hint: TextView
    private lateinit var bt: Button
    private lateinit var view: PadView
    private var seenKeyboard = false
    private val watch = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(id: Int) = updateStatus()
        override fun onInputDeviceRemoved(id: Int) = updateStatus()
        override fun onInputDeviceChanged(id: Int) = updateStatus()
    }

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
        val card = Ui.card(this).apply { val p = Ui.dp(context, 18f); setPadding(p, Ui.dp(context, 20f), p, Ui.dp(context, 20f)); tag = "c:keys" }
        status = Ui.text(this, "", 18f, Ui.TEXT, true).apply { gravity = Gravity.CENTER }
        hint = Ui.text(this, "", 14f, Ui.MUTED).apply { gravity = Gravity.CENTER; setPadding(0, Ui.dp(context, 4f), 0, Ui.dp(context, 20f)) }
        view = PadView(this)
        card.addView(status); card.addView(hint); card.addView(view)
        bt = Ui.button(this, "Mở cài đặt Bluetooth", primary = true) {
            try { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) } catch (_: Throwable) { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
        card.addView(bt, Ui.lp(h = Ui.dp(this, 52f), top = Ui.dp(this, 18f)))
        body.addView(card, Ui.lp(top = Ui.dp(this, 6f)))
        view.setOnTouchListener { v, e -> if (fixing && e.actionMasked == MotionEvent.ACTION_UP) view.keyAt(e.x, e.y)?.let { v.performClick(); fix(it) }; fixing }
        val set = Ui.card(this).apply { tag = "c:fix" }
        fixRow = Ui.row(this, R.drawable.ic_tool, "Nút sáng sai chỗ?", "Chạm nút trên hình rồi bấm nút thật để dạy lại") { setFixing(!fixing) }
        set.addView(fixRow)
        set.addView(Ui.row(this, R.drawable.ic_keys, "Ký hiệu nút", "Chữ và hình hiện trong app và trên game",
            value = if (PadLabel.pref(this) < 0) "Tự nhận" else PadLabel.NAMES[PadLabel.pref(this)].substringBefore(','), divider = false) {
            Dlg(this).setTitle("Ký hiệu nút").setSingleChoiceItems((listOf("Tự nhận theo tay cầm") + PadLabel.NAMES).toTypedArray(), PadLabel.pref(this) + 1) { _, w -> PadLabel.setPref(this, w - 1); recreate() }.show()
        })
        body.addView(set, Ui.lp(top = Ui.dp(this, 14f)))
        body.addView(Ui.text(this, "Không nút nào sáng: chuyển tay cầm sang chế độ Android hoặc X‑input. Với GameSir, xem tổ hợp nút bật nguồn trong hướng dẫn của tay cầm.",
            14f, Ui.MUTED).apply { setPadding(Ui.dp(context, 4f), Ui.dp(context, 16f), Ui.dp(context, 4f), 0) })

        body.addView(Ui.header(this, "Khi cần hỗ trợ").apply { tag = "c:tech" })
        val tech = Ui.card(this)
        tech.addView(Ui.row(this, R.drawable.ic_stick, "Gửi dữ liệu cần trái", "Khi cần bị trôi: vào trận rê rồi buông vài lần, quay lại bấm đây") {
            val sv = Bridge.svc ?: run { toast("PadMap chưa kích hoạt"); return@row }
            thread {
                val t = try { sv.trace() } catch (e: Throwable) { "Lỗi: $e" }
                runOnUiThread { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), "Gửi dữ liệu cần trái")) }
            }
        })
        tech.addView(Ui.row(this, R.drawable.ic_list, "Nhật ký phần chạy nền", "Tín hiệu tay cầm và thông báo của PadMap") {
            val sv = Bridge.svc
            thread {
                val t = try { sv?.log ?: "PadMap chưa kích hoạt" } catch (e: Throwable) { "Lỗi: $e" }
                runOnUiThread { mono("Nhật ký phần chạy nền", t.ifEmpty { "(trống)" }) }
            }
        })
        tech.addView(Ui.row(this, R.drawable.ic_pad, "Danh sách thiết bị nhập", divider = false) {
            val sv = Bridge.svc ?: run { toast("Kích hoạt PadMap trước"); return@row }
            thread {
                val t = try { sv.listDevices() } catch (e: Throwable) { "Lỗi: $e" }
                runOnUiThread { mono("Thiết bị nhập", t) }
            }
        })
        body.addView(tech)

        val steps = listOf(
            Coach.Step("c:keys", "Bấm thử", "Bấm nút nào trên tay cầm thì nút đó sáng cam trên hình. Đẩy cần thì cần trên hình nghiêng theo, buông tay phải về giữa."),
            Coach.Step("c:fix", "Tay cầm lạ", "PadMap tự nhận mã nút của từng hãng. Nếu vẫn có nút sáng sai, bấm \"Nút sáng sai chỗ?\", chạm nút đó trên hình rồi bấm nút thật một lần. PadMap nhớ cho riêng tay cầm này."),
            Coach.Step("c:tech", "Khi cần hỗ trợ", "Gửi dữ liệu cần trái khi joystick bị trôi. Nhật ký dùng khi Đá AI hoặc kích hoạt bị lỗi."),
        )
        Ui.screen(this, "Bấm thử tay cầm", body, help = { Coach.show(window.decorView as ViewGroup, "padtest", steps) })
        Coach.auto(this, "padtest", steps)
        updateStatus()
        (getSystemService(INPUT_SERVICE) as InputManager).registerInputDeviceListener(watch, null)
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    // ---------- Dạy lại nút ----------

    private var fixing = false
    private var waiting = false
    private lateinit var fixRow: LinearLayout

    private fun setFixing(on: Boolean) {
        if (on && Bridge.svc == null) { toast("Kích hoạt PadMap ở Trang chủ trước"); return }
        if (on && pads().isEmpty()) { toast("Kết nối tay cầm trước"); return }
        fixing = on
        if (on) { hint.text = "Chạm nút cần sửa trên hình"; hint.setTextColor(Ui.ACCENT_TEXT); (window.decorView.findViewWithTag<View>("c:keys")?.parent?.parent as? android.widget.ScrollView)?.smoothScrollTo(0, 0) }
        else { hint.setTextColor(Ui.MUTED); updateStatus() }
        val d = pads().firstOrNull()
        if (on && d != null && PadCal.has(this, PadProfile.key(d.vendorId, d.productId))) Dlg(this).setTitle("Tay cầm này đã được dạy lại").setMessage("Sửa thêm nút, hoặc bỏ hết phần đã dạy để dùng lại bản tự nhận.")
            .setPositiveButton("Sửa thêm") { _, _ -> }.setNegativeButton("Bỏ phần đã dạy") { _, _ -> PadCal.clear(this, PadProfile.key(d.vendorId, d.productId)); setFixing(false); toast("Đã về bản tự nhận") }.show()
    }

    /** Các bước dạy cho nút vừa chạm: cần thì đẩy sang phải rồi xuống dưới. */
    private fun fix(k: String) {
        if (waiting) return
        if (k == "ls" || k == "rs") {
            val left = k == "ls"; val nm = if (left) "cần trái" else "cần phải"
            Dlg(this).setTitle(nm.replaceFirstChar { it.uppercase() }).setItems(arrayOf("Dạy lại hướng đẩy cần", "Dạy lại nút bấm cần (${if (left) "L3" else "R3"})")) { _, w ->
                if (w == 1) teach(listOf((if (left) "l3" else "r3") to "Ấn $nm xuống"))
                else teach(listOf((if (left) "lx" else "rx") to "Đẩy $nm sang phải", (if (left) "ly" else "ry") to "Đẩy $nm xuống dưới"))
            }.show()
        } else teach(listOf(k to "Bấm ${ConfigStore.prettyKey(k)} trên tay cầm"))
    }

    private fun teach(steps: List<Pair<String, String>>) {
        val sv = Bridge.svc ?: return
        waiting = true
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val say = Ui.text(this, steps[0].second, 18f, Ui.TEXT, true).apply { gravity = Gravity.CENTER; setPadding(Ui.dp(context, 22f), Ui.dp(context, 10f), Ui.dp(context, 22f), Ui.dp(context, 6f)) }
        box.addView(say)
        box.addView(Ui.text(this, "PadMap đang nghe, bấm một lần là xong", 14f, Ui.MUTED).apply { gravity = Gravity.CENTER; setPadding(Ui.dp(context, 22f), 0, Ui.dp(context, 22f), Ui.dp(context, 14f)) })
        var closed = false
        val d = Dlg(this).setView(box).setNegativeButton("Hủy") { _, _ -> }.setOnDismissListener { closed = true; waiting = false }
        d.show()
        thread {
            var ok = true
            for ((name, text) in steps) {
                runOnUiThread { say.text = text }
                Thread.sleep(350) // chờ cần về giữa sau bước trước
                val info = try { sv.auto("pad") } catch (_: Throwable) { "" }
                val got = if (closed || info.isEmpty()) "" else try { sv.auto("padwait 6000") } catch (_: Throwable) { "" }
                if (closed) return@thread
                if (!got.startsWith("key ") && !got.startsWith("abs ")) { ok = false; break }
                PadCal.teach(this, JSONObject(info), name, got)
            }
            runOnUiThread { d.dismiss(); toast(if (ok) "Đã nhớ" else "Không thấy tín hiệu, thử lại"); view.invalidate() }
        }
    }

    private fun mono(title: String, t: String) {
        Dlg(this).setTitle(title).setView(Dlg.note(this, t).apply { typeface = android.graphics.Typeface.MONOSPACE; textSize = 11.5f; setTextIsSelectable(true) })
            .setPositiveButton("Sao chép") { _, _ ->
                (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("PadMap", t)); toast("Đã sao chép")
            }.setNegativeButton("Đóng", null).show()
    }

    override fun onDestroy() {
        (getSystemService(INPUT_SERVICE) as InputManager).unregisterInputDeviceListener(watch)
        // Quay lại màn chính / trò chơi thì map phím tự chạy tiếp
        Bridge.resumeAfterEdit(this)
        super.onDestroy()
    }

    private fun pads(): List<InputDevice> = InputDevice.getDeviceIds().toList().mapNotNull { id -> InputDevice.getDevice(id) }
        .filter { it.sources and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD ||
            it.sources and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK }

    private fun updateStatus() {
        val p = pads()
        PadLabel.refresh(this); view.invalidate()
        status.text = if (p.isNotEmpty()) p.first().name else if (seenKeyboard) "Tay cầm sai chế độ" else "Chưa thấy tay cầm"
        hint.text = when {
            p.isNotEmpty() && fixing -> "Chạm nút cần sửa trên hình"
            p.isNotEmpty() -> "Đã kết nối. Bấm thử từng nút"
            seenKeyboard -> "Đang gửi phím như bàn phím. Chuyển tay cầm sang chế độ Android"
            else -> "Bật tay cầm ở chế độ Android rồi kết nối Bluetooth"
        }
        bt.visibility = if (p.isEmpty()) View.VISIBLE else View.GONE
        view.alpha = if (p.isEmpty()) .45f else 1f
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.keyCode == KeyEvent.KEYCODE_BACK && e.source and InputDevice.SOURCE_GAMEPAD != InputDevice.SOURCE_GAMEPAD)
            return super.dispatchKeyEvent(e)
        val n = PadLabel.nameOf(e)
        if (n == null) {
            // Phím lạ từ thiết bị không phải tay cầm: dấu hiệu tay cầm sai chế độ
            if (e.device?.isVirtual == false && e.source and InputDevice.SOURCE_KEYBOARD == InputDevice.SOURCE_KEYBOARD &&
                pads().isEmpty()) { seenKeyboard = true; updateStatus() }
            return super.dispatchKeyEvent(e)
        }
        view.set(n, e.action == KeyEvent.ACTION_DOWN)
        return true
    }

    override fun dispatchGenericMotionEvent(e: MotionEvent): Boolean {
        if (e.source and InputDevice.SOURCE_JOYSTICK != InputDevice.SOURCE_JOYSTICK) return super.dispatchGenericMotionEvent(e)
        val lt = PadCapture.trigger(e, "lt"); val rt = PadCapture.trigger(e, "rt")
        view.set("lt", lt > 0.4f); view.set("rt", rt > 0.4f); view.triggers(lt, rt)
        val hx = e.getAxisValue(MotionEvent.AXIS_HAT_X); val hy = e.getAxisValue(MotionEvent.AXIS_HAT_Y)
        view.set("dleft", hx < -0.5f); view.set("dright", hx > 0.5f); view.set("dup", hy < -0.5f); view.set("ddown", hy > 0.5f)
        val r = PadCapture.right(e)
        fun ax(n: String, std: Int) = PadLabel.axisOf(n)?.let { (a, flip) -> e.getAxisValue(a).let { if (flip) -it else it } } ?: e.getAxisValue(std)
        view.sticks(ax("lx", MotionEvent.AXIS_X), ax("ly", MotionEvent.AXIS_Y), r.first, r.second)
        return true
    }
}

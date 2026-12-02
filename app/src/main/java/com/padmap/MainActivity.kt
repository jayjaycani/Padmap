package com.padmap

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.net.Uri
import android.util.DisplayMetrics
import android.view.View
import android.view.WindowInsets
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import rikka.shizuku.Shizuku
import kotlin.math.max
import kotlin.math.min

class MainActivity : Activity() {
    private var svc: IMapperService?
        get() = Bridge.svc
        set(v) { Bridge.svc = v }
    private val ui = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("padmap", MODE_PRIVATE) }
    private lateinit var status: TextView
    private lateinit var editor: EditText
    private lateinit var logView: TextView
    private var polling = false

    private val args by lazy {
        Shizuku.UserServiceArgs(ComponentName(packageName, MapperService::class.java.name))
            .daemon(true) // vẫn chạy khi bạn chuyển sang game
            .processNameSuffix("mapper")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (binder != null && binder.pingBinder()) {
                svc = IMapperService.Stub.asInterface(binder)
                setStatus("Đã kết nối Shizuku. Bấm ▶ Chạy.")
            }
        }
        override fun onServiceDisconnected(name: ComponentName?) {
            svc = null
            setStatus("Mất kết nối service.")
        }
    }

    private val permListener = Shizuku.OnRequestPermissionResultListener { _, result ->
        if (result == PackageManager.PERMISSION_GRANTED) bind() else setStatus("Bạn đã từ chối quyền Shizuku.")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Shizuku.addRequestPermissionResultListener(permListener)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
            isFocusableInTouchMode = true // không tự focus vào ô cấu hình
        }
        status = TextView(this).apply { textSize = 15f; text = "Chưa kết nối. Bấm 'Kết nối Shizuku'." }
        root.addView(status)

        fun btn(label: String, onClick: () -> Unit) = Button(this).apply {
            text = label; isAllCaps = false; setOnClickListener { onClick() }
        }
        fun row(vararg b: Button) = LinearLayout(this).apply {
            for (x in b) addView(x, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }
        root.addView(row(btn("Kết nối Shizuku") { connect() }, btn("▶ Chạy") { run() }, btn("■ Dừng") { Bridge.running = false; call { it.stop(); "Đã dừng." } }))
        root.addView(row(btn("Xem mã nút") { toggleLog() }, btn("Thiết bị") { call { it.listDevices() } }, btn("Tắt hẳn") { killService() }))
        root.addView(row(
            btn("Bố trí nút") { openBindings() },
            btn("Chỉnh vị trí") { openLayoutEditor() },
            btn("Độ nhạy") { startActivity(Intent(this, SensitivityActivity::class.java)) },
        ))

        editor = EditText(this).apply {
            typeface = Typeface.MONOSPACE; textSize = 12f
            setText(ConfigStore.loadText(this@MainActivity))
            setHorizontallyScrolling(true)
            visibility = View.GONE
        }
        val logScroll = ScrollView(this)
        logView = TextView(this).apply { typeface = Typeface.MONOSPACE; textSize = 12f; setPadding(0, 16, 0, 0) }
        logScroll.addView(logView)

        lateinit var cfgBtn: Button
        lateinit var resetBtn: Button
        cfgBtn = btn("Sửa cấu hình ▾") {
            val show = editor.visibility != View.VISIBLE
            editor.visibility = if (show) View.VISIBLE else View.GONE
            logScroll.visibility = if (show) View.GONE else View.VISIBLE
            resetBtn.visibility = if (show) View.VISIBLE else View.GONE
            cfgBtn.text = if (show) "Ẩn cấu hình ▴" else "Sửa cấu hình ▾"
        }
        resetBtn = btn("Khôi phục mặc định") { editor.setText(Config.DEFAULT) }.apply { visibility = View.GONE }
        root.addView(row(cfgBtn, resetBtn))

        root.addView(logScroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        root.addView(editor, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        // Chừa chỗ cho thanh trạng thái / điều hướng (Android 15 vẽ tràn viền)
        root.setOnApplyWindowInsetsListener { v, insets ->
            val bars = if (Build.VERSION.SDK_INT >= 30)
                insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                    .let { intArrayOf(it.left, it.top, it.right, it.bottom) }
            else @Suppress("DEPRECATION") intArrayOf(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            v.setPadding(24 + bars[0], 24 + bars[1], 24 + bars[2], 24 + bars[3])
            insets
        }
        setContentView(root)
        root.requestFocus()

        if (Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) bind()
    }

    override fun onResume() {
        super.onResume()
        // Màn khác có thể vừa sửa cấu hình: hiện bản mới, và nạp lại nếu đang chạy
        if (::editor.isInitialized) editor.setText(ConfigStore.loadText(this))
        if (prefs.getBoolean("resumeAfterEdit", false)) {
            prefs.edit().putBoolean("resumeAfterEdit", false).apply()
            Bridge.running = true
            Thread { Bridge.reload(this)?.let { setStatus(it) } }.start()
        }
    }

    /** Màn Bố trí nút cần đọc tay cầm trực tiếp: tạm dừng map phím, quay lại thì chạy tiếp. */
    private fun openBindings() {
        val s = svc
        if (s != null && Bridge.running) {
            prefs.edit().putBoolean("resumeAfterEdit", true).apply()
            Bridge.running = false
            Thread { try { s.stop() } catch (_: Throwable) {} }.start()
        }
        startActivity(Intent(this, BindingsActivity::class.java))
    }

    private fun openLayoutEditor() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            setStatus("Bật 'Hiển thị trên ứng dụng khác' cho PadMap rồi bấm lại 'Chỉnh vị trí'.")
            return
        }
        startForegroundService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_EDIT))
        setStatus("Mở game, rồi bấm nút ✎ màu cam nổi trên màn hình để chỉnh vị trí các điểm.")
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permListener)
        polling = false
        super.onDestroy()
    }

    private fun setStatus(s: String) = ui.post { status.text = s }

    private fun connect() {
        if (!Shizuku.pingBinder()) { setStatus("Shizuku chưa chạy. Mở app Shizuku → Start (qua Wireless debugging)."); return }
        if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) bind() else Shizuku.requestPermission(1)
    }

    private fun bind() {
        try { Shizuku.bindUserService(args, conn) } catch (e: Throwable) { setStatus("Lỗi bind: $e") }
    }

    private fun killService() {
        try { Shizuku.unbindUserService(args, conn, true) } catch (_: Throwable) {}
        stopService(Intent(this, OverlayService::class.java))
        svc = null
        Bridge.running = false
        setStatus("Đã tắt service.")
    }

    private fun call(block: (IMapperService) -> String) {
        val s = svc ?: run { setStatus("Chưa kết nối. Bấm 'Kết nối Shizuku'."); return }
        Thread {
            val r = try { block(s) } catch (e: Throwable) { "Lỗi: $e" }
            setStatus(r)
        }.start()
    }

    private fun run() {
        val text = editor.text.toString()
        try { JSONObject(text) } catch (e: Exception) { setStatus("JSON sai: ${e.message}"); return }
        ConfigStore.saveText(this, text)
        val prepared = ConfigStore.prepared(this, text)
        // Con trỏ ảo cần quyền hiển thị trên ứng dụng khác
        if (!Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            setStatus("Bật 'Hiển thị trên ứng dụng khác' cho PadMap rồi quay lại bấm ▶ Chạy (để thấy con trỏ).")
            if (!prefs.getBoolean("askedOverlay", false)) { prefs.edit().putBoolean("askedOverlay", true).apply(); return }
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 2)
        }
        try { startForegroundService(Intent(this, OverlayService::class.java)) } catch (_: Throwable) {}
        Bridge.running = true
        call { it.setCallback(OverlayService.callback); it.start(prepared) }
    }

    private fun screenSize(): Pair<Int, Int> =
        if (Build.VERSION.SDK_INT >= 30) {
            windowManager.maximumWindowMetrics.bounds.let { it.width() to it.height() }
        } else {
            val m = DisplayMetrics()
            @Suppress("DEPRECATION") windowManager.defaultDisplay.getRealMetrics(m)
            m.widthPixels to m.heightPixels
        }

    private fun toggleLog() {
        polling = !polling
        if (!polling) return
        val r = object : Runnable {
            override fun run() {
                if (!polling) return
                val s = svc
                if (s != null) Thread {
                    val t = try { s.log } catch (e: Throwable) { "Lỗi: $e" }
                    ui.post { logView.text = t }
                }.start()
                ui.postDelayed(this, 300)
            }
        }
        ui.post(r)
    }
}

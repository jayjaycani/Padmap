package com.padmap

import android.app.Activity
import android.content.ComponentName
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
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
    private var svc: IMapperService? = null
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

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 24, 24, 24) }
        status = TextView(this).apply { textSize = 14f; text = "Chưa kết nối. Mở app Shizuku và bật nó trước." }
        root.addView(status)

        fun btn(label: String, onClick: () -> Unit) = Button(this).apply {
            text = label; isAllCaps = false; setOnClickListener { onClick() }
        }
        val row1 = LinearLayout(this)
        row1.addView(btn("Kết nối Shizuku") { connect() })
        row1.addView(btn("▶ Chạy") { run() })
        row1.addView(btn("■ Dừng") { call { it.stop(); "Đã dừng." } })
        root.addView(row1)
        val row2 = LinearLayout(this)
        row2.addView(btn("Xem mã nút") { toggleLog() })
        row2.addView(btn("Thiết bị") { call { it.listDevices() } })
        row2.addView(btn("Mặc định") { editor.setText(Config.DEFAULT) })
        row2.addView(btn("Tắt hẳn") { killService() })
        root.addView(row2)

        logView = TextView(this).apply { typeface = Typeface.MONOSPACE; textSize = 12f }
        root.addView(logView)

        root.addView(TextView(this).apply { text = "Cấu hình (JSON):"; setPadding(0, 16, 0, 0) })
        editor = EditText(this).apply {
            typeface = Typeface.MONOSPACE; textSize = 12f
            setText(prefs.getString("config", null) ?: Config.DEFAULT)
            setHorizontallyScrolling(true)
        }
        root.addView(editor, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        setContentView(ScrollView(this).apply { addView(root) })

        if (Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) bind()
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
        svc = null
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
        val json = try { JSONObject(text) } catch (e: Exception) { setStatus("JSON sai: ${e.message}"); return }
        prefs.edit().putString("config", text).apply()
        val (w, h) = screenSize()
        json.put("screenW", max(w, h)) // game chạy ngang
        json.put("screenH", min(w, h))
        call { it.start(json.toString()) }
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

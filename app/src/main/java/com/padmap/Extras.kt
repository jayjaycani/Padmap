package com.padmap

import android.app.Activity
import android.app.Application
import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.LinearLayout
import android.widget.Toast
import java.io.File
import kotlin.concurrent.thread

/** Màn cần đọc thẳng tay cầm (gán nút, bấm thử, ghi macro): mở lên thì tạm dừng map, rời app thì map chạy tiếp. */
interface NeedsPad

/** Ghi lại lỗi văng app để lần mở sau hỏi gửi báo lỗi; tạm dừng / chạy tiếp map theo màn đang mở. */
class PadApp : Application() {
    private var started = 0

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(a: Activity) { started++; if (a is NeedsPad) Bridge.pauseForEdit(a) }
            override fun onActivityStopped(a: Activity) { started = maxOf(0, started - 1); if (started == 0 && !a.isChangingConfigurations) Bridge.resumeAfterEdit(a) }
            override fun onActivityCreated(a: Activity, b: android.os.Bundle?) {}
            override fun onActivityResumed(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: android.os.Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        })
        val old = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                File(filesDir, "crash.txt").writeText("PadMap ${BuildConfig.VERSION_NAME}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}\n" +
                    java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).format(java.util.Date()) + ", luồng ${t.name}\n" + e.stackTraceToString().take(6000))
            } catch (_: Throwable) {}
            old?.uncaughtException(t, e)
        }
    }
}

object Crash {
    /** Lần trước app bị văng: hỏi gửi một lần rồi thôi. Trả true nếu đang hỏi. */
    fun ask(a: Activity): Boolean {
        val f = File(a.filesDir, "crash.txt"); if (!f.exists()) return false
        val t = try { f.readText() } catch (_: Throwable) { "" }
        f.delete(); if (t.isEmpty()) return false
        Dlg(a).setTitle("Lần trước PadMap bị thoát đột ngột").setMessage("Gửi báo lỗi để sửa nhanh hơn. Nội dung chỉ gồm tên máy, phiên bản và chỗ bị lỗi.")
            .setPositiveButton("Gửi báo lỗi") { _, _ -> a.startActivity(Intent(a, if (Cloud.on) ChatActivity::class.java else SupportActivity::class.java).putExtra("crash", t)) }
            .setNegativeButton("Bỏ qua", null).show()
        return true
    }
}

/** "Có gì mới": hiện một lần sau khi cập nhật, xem lại trong Cài đặt. */
object News {
    /** Tăng khi danh sách dưới đây đổi. */
    private const val ID = 4
    private val LINES = listOfNotNull(
        if (Cloud.on) Triple(R.drawable.ic_chat, "Nhắn thẳng trong app", "Báo lỗi, góp ý, gửi ảnh ngay trong PadMap. Có trả lời là máy báo.") else null,
        Triple(R.drawable.ic_download, "Cập nhật một chạm", "Bấm Cập nhật là tự tải, tự cài rồi mở lại. Bộ phím giữ nguyên."),
        if (Cloud.on) Triple(R.drawable.ic_swap, "Đổi điện thoại không mất gì", "Đăng nhập bằng email, bản quyền đi theo bạn.") else null,
        Triple(R.drawable.ic_ball, "FC Mobile có sẵn bộ phím", "Máy cài FC Mobile là trò tự hiện, đủ cứa lòng, sút lốp, giả sút, kỹ thuật."),
        Triple(R.drawable.ic_target, "Đặt nút nhanh", "Vào trận, PadMap hỏi nút nào thì chạm vào nút đó. Khỏi phải kéo."),
        Triple(R.drawable.ic_macro, "Macro và turbo", "Bấm một nút ra cả chuỗi, ghi thẳng bằng tay cầm. Giữ nút là chạm liên tục."),
    )

    fun auto(a: Activity): Boolean {
        val p = a.getSharedPreferences("padmap", Context.MODE_PRIVATE)
        val seen = p.getInt("newsSeen", 0); if (seen >= ID) return false
        p.edit().putInt("newsSeen", ID).apply()
        // Mới cài lần đầu thì mọi thứ đều mới, không cần kể
        if (!p.getBoolean("introSeen", false)) return false
        show(a); return true
    }

    fun show(a: Activity) {
        val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dp(a, 4f), 0, Ui.dp(a, 4f), 0) }
        for ((i, l) in LINES.withIndex()) box.addView(Ui.row(a, l.first, l.second, l.third, divider = i < LINES.size - 1, chevron = false) {}.apply { isClickable = false; isFocusable = false; foreground = null })
        Dlg(a).setTitle("Có gì mới").setView(box).setPositiveButton("Đã hiểu") { _, _ -> }.show()
    }
}

/** Lối tắt từng game: giữ icon PadMap là thấy, hoặc đưa hẳn ra màn hình chính. Một chạm là bật map và vào game. */
object Shortcuts {
    private fun mgr(c: Context) = c.getSystemService(ShortcutManager::class.java)
    fun canPin(c: Context) = try { mgr(c)?.isRequestPinShortcutSupported == true } catch (_: Throwable) { false }

    private fun intent(c: Context, id: String) = Intent(c, MainActivity::class.java).setAction("com.padmap.PLAY").putExtra("act", "play").putExtra("game", id)
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Icon game đặt giữa nền tranh của nó, để máy bo góc kiểu nào cũng đẹp. */
    private fun icon(c: Context, art: GameArt.Art?): Icon {
        if (art == null) return Icon.createWithResource(c, R.mipmap.ic_launcher)
        val n = 324; val b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888); val cv = Canvas(b); val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        cv.drawBitmap(art.cover, null, Rect(0, 0, n, n), p)
        val m = n / 6; cv.drawBitmap(art.icon, null, Rect(m, m, n - m, n - m), p)
        return Icon.createWithAdaptiveBitmap(b)
    }

    private fun info(c: Context, g: ConfigStore.Game, art: GameArt.Art?) = ShortcutInfo.Builder(c, "play_${g.id}").setShortLabel(g.name.take(24)).setLongLabel("Chơi ${g.name}".take(40))
        .setIcon(icon(c, art)).setIntent(intent(c, g.id)).build()

    fun pin(a: Activity, id: String) {
        val g = ConfigStore.games(a).firstOrNull { it.id == id } ?: return
        GameArt.load(a, id, GameApps.pkgOf(a, id), g.name) { art ->
            try { mgr(a)?.requestPinShortcut(info(a, g, art), null) } catch (_: Throwable) { Toast.makeText(a, "Màn hình chính của máy không cho thêm lối tắt", Toast.LENGTH_LONG).show() }
        }
    }

    /** Cập nhật danh sách khi giữ icon PadMap. Gọi ngoài luồng giao diện. */
    fun update(c: Context) {
        try {
            val m = mgr(c) ?: return
            val on = ConfigStore.activeId(c)
            m.dynamicShortcuts = ConfigStore.games(c).filter { GameApps.pkgOf(c, it.id) != null }.sortedBy { if (it.id == on) 0 else 1 }.take(minOf(4, m.maxShortcutCountPerActivity))
                .map { info(c, it, GameArt.cached(c, it.id, GameApps.pkgOf(c, it.id), it.name)) }
        } catch (_: Throwable) {}
    }
}

/** Bật / tắt map từ bất kỳ đâu (ô cài đặt nhanh, menu nổi) mà không cần mở app. */
object MapSwitch {
    /** Trả null nếu đã bật, khác null = lý do. Gọi ngoài luồng giao diện. */
    fun on(c: Context): String? {
        Starter.ensure(c)?.let { return it }
        val s = Bridge.svc ?: return "PadMap chưa kích hoạt"
        Gate.quiet(c)?.let { return it }
        try { if (Settings.canDrawOverlays(c)) c.startForegroundService(Intent(c, OverlayService::class.java)) } catch (_: Throwable) {}
        Bridge.running = true
        return try { s.setCallback(OverlayService.callback); s.start(ConfigStore.prepared(c)).let { if (it.startsWith("HET")) { Bridge.running = false; Gate.reason(c) } else null } } catch (e: Throwable) { Bridge.running = false; "Lỗi: ${e.message ?: e}" }
    }
    fun off() {
        Bridge.running = false; AutoMap.activeId = null
        try { Bridge.svc?.stop() } catch (_: Throwable) {}
        android.os.Handler(android.os.Looper.getMainLooper()).post { OverlayService.instance?.hud?.reset() }
    }
}

/** Ô PadMap trên thanh cài đặt nhanh: chạm để bật / tắt map cho trò đang chọn. */
class PadTile : TileService() {
    override fun onStartListening() { super.onStartListening(); thread { if (Bridge.svc == null) SocketMapper.connect(this)?.let { Bridge.attach(it) }; show() } }

    private fun show(busy: Boolean = false) {
        val t = qsTile ?: return
        val ready = Bridge.svc != null
        t.state = if (Bridge.running && ready) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        t.label = "PadMap"
        val sub = if (busy) "Đang bật…" else if (!ready) "Chưa kích hoạt" else if (Bridge.running) ConfigStore.activeGame(this).name else "Đang tắt"
        if (Build.VERSION.SDK_INT >= 29) t.subtitle = sub
        t.contentDescription = "PadMap, $sub"
        try { t.updateTile() } catch (_: Throwable) {}
    }

    override fun onClick() {
        super.onClick()
        if (Bridge.running && Bridge.svc != null) { thread { MapSwitch.off(); show() }; return }
        show(busy = true)
        thread { if (MapSwitch.on(this) != null) openApp(); show() }
    }

    @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
    private fun openApp() {
        val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 7, i, PendingIntent.FLAG_IMMUTABLE)) else startActivityAndCollapse(i) } catch (_: Throwable) {}
    }

    companion object {
        /** Android 13+: mời thêm ô ngay từ Cài đặt. Máy cũ thì chỉ cách. */
        fun invite(a: Activity) {
            if (Build.VERSION.SDK_INT >= 33) a.getSystemService(StatusBarManager::class.java)?.requestAddTileService(ComponentName(a, PadTile::class.java), "PadMap", Icon.createWithResource(a, R.drawable.ic_stat), a.mainExecutor) { r ->
                if (r == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) Toast.makeText(a, "Ô PadMap đã có sẵn trên thanh cài đặt nhanh", Toast.LENGTH_LONG).show()
            } else Dlg(a).setTitle("Thêm ô bật nhanh").setMessage("Vuốt thanh thông báo xuống hai lần, bấm biểu tượng bút (hoặc Sửa nút), rồi kéo ô PadMap lên.").setPositiveButton("Đã hiểu", null).show()
        }
    }
}

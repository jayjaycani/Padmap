package com.padmap

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import kotlin.concurrent.thread

/** Khởi động lại máy xong: tự kích hoạt PadMap (tự bật Gỡ lỗi không dây rồi tắt), người dùng không phải làm gì. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Intent.ACTION_BOOT_COMPLETED && i.action != Intent.ACTION_LOCKED_BOOT_COMPLETED) return
        if (Build.VERSION.SDK_INT < 30 || !AdbStarter.paired(c) || !Starter.canToggleWireless(c)) return
        if (!c.getSharedPreferences("padmap", Context.MODE_PRIVATE).getBoolean("autoBoot", true)) return
        try { c.startForegroundService(Intent(c, BootService::class.java)) } catch (_: Throwable) {}
    }
}

class BootService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("boot", "Tự kích hoạt", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "boot").setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("PadMap đang tự kích hoạt…").setContentText("Chờ Wi‑Fi rồi bật lại phần chạy nền.").build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(9, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(9, n)
        thread {
            // Chờ Wi‑Fi tối đa 3 phút (máy mới bật thường chưa bắt Wi‑Fi ngay)
            var waited = 0
            while (!Starter.onWifi(this) && waited < 180) { Thread.sleep(3000); waited += 3 }
            // Máy vừa bật, Gỡ lỗi không dây có thể chưa sẵn sàng: thử lại trong khoảng 2 phút
            var r: String? = "no_wifi"
            val end = System.currentTimeMillis() + 120_000
            while (System.currentTimeMillis() < end) {
                if (Starter.onWifi(this)) {
                    r = Starter.ensure(this)
                    if (r == null || r == Starter.NEED_PAIR) break
                }
                Thread.sleep(10_000)
            }
            val done = Notification.Builder(this, "boot").setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(if (r == null) "PadMap đã sẵn sàng" else "PadMap chưa tự kích hoạt được")
                .setContentText(if (r == null) "Mở game và bắt đầu chơi." else "Mở PadMap và bấm Kích hoạt.")
                .setAutoCancel(true)
                .setContentIntent(android.app.PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
                    android.app.PendingIntent.FLAG_IMMUTABLE)).build()
            if (r == null) AutoMap.ensure(this)
            @Suppress("DEPRECATION") stopForeground(true)
            nm.notify(10, done)
            stopSelf()
        }
        return START_NOT_STICKY
    }
}

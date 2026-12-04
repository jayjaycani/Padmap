package com.padmap

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import io.github.muntashirakon.adb.android.AdbMdns
import kotlin.concurrent.thread

/**
 * Ghép nối lần đầu: tìm cổng "Ghép nối bằng mã" của Gỡ lỗi không dây rồi cho nhập mã ngay trong thông báo,
 * để không phải rời màn Cài đặt (rời đi thì hộp mã ghép nối tự đóng).
 */
class PairService : Service() {
    private var mdns: AdbMdns? = null
    private val main = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_REPLY -> {
                val code = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_CODE)?.toString()?.trim()
                if (code.isNullOrEmpty()) show("Chưa nhập mã", "Nhập mã 6 số trong hộp Ghép nối thiết bị.", true)
                else pairWith(code)
            }
            ACTION_STOP -> stopAll()
            else -> begin()
        }
        return START_NOT_STICKY
    }

    private fun begin() {
        channel(this)
        val n = build("Đang chờ mã ghép nối…",
            "Trong Gỡ lỗi không dây, bấm \"Ghép nối thiết bị bằng mã ghép nối\".", false)
        if (Build.VERSION.SDK_INT >= 34) startForeground(NOTI_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(NOTI_ID, n)
        status = "Đang chờ mã ghép nối…"
        mdns?.stop()
        mdns = AdbMdns(this, AdbMdns.SERVICE_TYPE_TLS_PAIRING) { host, port ->
            if (host != null && port > 0) {
                pairHost = host.hostAddress ?: "127.0.0.1"; pairPort = port
                main.post { show("Đã thấy mã ghép nối", "Kéo xuống, bấm \"Nhập mã\" và gõ 6 số đang hiện.", true) }
            }
        }.also { it.start() }
        main.postDelayed({ if (pairPort <= 0) stopAll() }, 10 * 60_000L)
    }

    private fun pairWith(code: String) {
        val port = pairPort
        if (port <= 0) { show("Chưa thấy mã ghép nối", "Mở lại hộp Ghép nối thiết bị bằng mã ghép nối.", false); return }
        show("Đang ghép nối…", "Chờ vài giây.", false)
        thread {
            val msg = try {
                if (!AdbStarter.pair(this, pairHost, port, code)) "Sai mã. Mở lại hộp ghép nối và nhập mã mới."
                else when (val r = Starter.ensure(this)) {
                    null -> null
                    else -> "Đã ghép nối. Mở PadMap và bấm Kích hoạt." + (SetupActivity.explain(r)?.let { "\n$it" } ?: "")
                }
            } catch (e: Throwable) { "Ghép nối lỗi: ${e.message ?: e}" }
            main.post {
                if (msg == null) {
                    status = "Đã kích hoạt"
                    show("PadMap đã sẵn sàng", "Có thể tắt Gỡ lỗi không dây. Mở PadMap để bắt đầu.", false)
                    stopSelfKeepNote()
                } else show("Chưa xong", msg, msg.startsWith("Sai"))
            }
        }
    }

    private fun stopSelfKeepNote() {
        mdns?.stop(); mdns = null; pairPort = -1
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_DETACH) else @Suppress("DEPRECATION") stopForeground(false)
        stopSelf()
    }

    private fun stopAll() {
        mdns?.stop(); mdns = null; pairPort = -1
        @Suppress("DEPRECATION") stopForeground(true)
        stopSelf()
    }

    override fun onDestroy() { mdns?.stop(); super.onDestroy() }

    private fun show(title: String, text: String, askCode: Boolean) {
        status = title
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(NOTI_ID, build(title, text, askCode))
    }

    private fun build(title: String, text: String, askCode: Boolean): Notification {
        val b = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title).setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setOngoing(askCode).setOnlyAlertOnce(false)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE))
        if (askCode) {
            val ri = RemoteInput.Builder(KEY_CODE).setLabel("Mã 6 số").build()
            val pi = PendingIntent.getService(this, 1, Intent(this, PairService::class.java).setAction(ACTION_REPLY),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
            b.addAction(Notification.Action.Builder(null, "Nhập mã", pi).addRemoteInput(ri).build())
        }
        b.addAction(Notification.Action.Builder(null, "Hủy", PendingIntent.getService(this, 2,
            Intent(this, PairService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)).build())
        return b.build()
    }

    companion object {
        const val ACTION_REPLY = "com.padmap.PAIR_REPLY"
        const val ACTION_STOP = "com.padmap.PAIR_STOP"
        const val KEY_CODE = "code"
        const val CHANNEL = "pair"
        const val NOTI_ID = 7
        @Volatile var pairHost = "127.0.0.1"
        @Volatile var pairPort = -1
        @Volatile var status = ""

        fun channel(c: Context) {
            val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Ghép nối", NotificationManager.IMPORTANCE_HIGH))
        }

        /** Ghép nối bằng mã gõ trong app (khi chia đôi màn hình hoặc thông báo không hiện). */
        fun pairManual(c: Context, code: String): String? {
            val port = pairPort
            if (port <= 0) return "Chưa thấy hộp ghép nối. Mở \"Ghép nối thiết bị bằng mã ghép nối\" trước."
            return try {
                if (!AdbStarter.pair(c, pairHost, port, code)) "Sai mã ghép nối." else Starter.ensure(c)
            } catch (e: Throwable) { "Ghép nối lỗi: ${e.message ?: e}" }
        }
    }
}

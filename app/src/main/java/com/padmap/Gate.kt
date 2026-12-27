package com.padmap

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

/**
 * Cửa vào trước khi bật map. Còn dùng thử hoặc đã mua thì qua ngay, không phải đợi mạng;
 * không thì chỉ đúng một việc cần làm (mua, chuyển máy, bật mạng).
 */
object Gate {
    /** Câu ngắn cho chỗ không mở được hộp thoại (thông báo, menu nổi, ô cài đặt nhanh). */
    fun reason(c: Context): String { val s = Cloud.state(c); return when {
        s == null -> "Cần mạng để bắt đầu. Mở PadMap khi có mạng."
        s.plan == "over" -> "Đang dùng bản miễn phí. Mở PadMap để mở khóa."
        s.plan == "blocked" -> "Tài khoản đang bị khóa. Mở PadMap để nhắn hỗ trợ."
        s.plan == "full" && !s.seat -> "Tài khoản đang chơi ở ${other(s)}. Mở PadMap để chuyển về máy này."
        else -> "Mở PadMap để bắt đầu."
    } }

    private fun other(s: Cloud.State) = s.devices.firstOrNull { it.active && !it.me }?.name ?: "máy khác"

    /** null = được chơi, khác null = lý do. Cho những chỗ bật map mà không mở app. Gọi ngoài luồng giao diện. */
    fun quiet(c: Context): String? {
        if (!Cloud.on) return null
        if (Cloud.allowed(c) || Cloud.free(c)) { if (Cloud.age(c) > 600) thread { try { Cloud.start(c); after(c) } catch (_: Throwable) {} }; return null }
        return try { Cloud.start(c); if (Cloud.allowed(c) || Cloud.free(c)) null else reason(c) }
        catch (e: Cloud.Fail) { if (e.net && Cloud.never(c)) null else if (e.net) reason(c) else e.message }
        catch (_: Throwable) { reason(c) }
    }

    /** Bấm Bắt đầu / Chơi trong app. [wait] = đang hỏi máy chủ (hiện vòng quay). */
    fun pass(a: Activity, wait: (Boolean) -> Unit, take: Boolean = false, go: () -> Unit) {
        if (!Cloud.on || (Cloud.allowed(a) || Cloud.free(a)) && !take) {
            if (Cloud.free(a)) freeNote(a)
            go()
            // Vẫn báo máy chủ để giữ chỗ và nhận tình trạng mới, nhưng không bắt người chơi đợi
            if (Cloud.on) thread { try { Cloud.start(a.applicationContext) } catch (e: Cloud.Fail) { if (e.code == "may_khac" || e.code == "het_luot") try { Cloud.ping(a.applicationContext) } catch (_: Throwable) {} } catch (_: Throwable) {}; after(a.applicationContext) }
            return
        }
        wait(true)
        thread {
            var f: Cloud.Fail? = null
            try { Cloud.start(a, take) } catch (e: Cloud.Fail) { f = e } catch (e: Throwable) { f = Cloud.Fail("mang", "Có lỗi, thử lại nhé.") }
            a.runOnUiThread {
                wait(false)
                if (a.isFinishing || a.isDestroyed) return@runOnUiThread
                val e = f
                when {
                    e == null && Cloud.allowed(a) -> go()
                    e == null && Cloud.free(a) -> { freeNote(a); go() }
                    e == null -> blocked(a)
                    e.net && Cloud.never(a) -> go() // chưa nối được máy chủ lần nào: phần chạy nền cho dùng tạm một ngày
                    e.net -> Dlg(a).setTitle("Cần mạng để kiểm tra bản quyền").setMessage("Đã lâu PadMap chưa nối được máy chủ. Bật Wi‑Fi hoặc 4G rồi thử lại.")
                        .setPositiveButton("Thử lại") { _, _ -> pass(a, wait, take, go) }.setNegativeButton("Đóng", null).show()
                    e.code == "may_khac" -> move(a, e, wait, go)
                    e.code == "het_luot" -> {
                        val day = e.info.optLong("next").let { if (it > 0) SimpleDateFormat("dd/MM", Locale.US).format(Date(it * 1000)) else null }
                        Dlg(a).setTitle("Hết lượt chuyển máy").setMessage(e.message + (day?.let { "\n\nLượt tiếp theo mở lại vào ngày $it." } ?: ""))
                            .setPositiveButton("Nhắn cho PadMap") { _, _ -> Chat.open(a, "Mình vừa đổi điện thoại, nhờ PadMap mở thêm lượt chuyển máy.") }.setNegativeButton("Đóng", null).show()
                    }
                    else -> Dlg(a).setTitle("Chưa chơi được").setMessage(e.message ?: "").setPositiveButton("Nhắn cho PadMap") { _, _ -> Chat.open(a) }.setNegativeButton("Đóng", null).show()
                }
            }
        }
    }

    /** Lần đầu chơi bản miễn phí sau khi hết thử: nói một lần những gì còn và mất. Không chặn lượt chơi. */
    private fun freeNote(a: Activity) {
        val s = Cloud.state(a) ?: return
        once(a, "freeTold", s.end) {
            Dlg(a).setTitle("Đang dùng bản miễn phí").setMessage("Hết ${s.trialDays} ngày dùng thử. Bạn vẫn chơi được bằng tay cầm: chạm, cần trái, giữ chạy, một bộ nút, Đá AI ${s.freeAi} trận mỗi tuần.\n\nVuốt nhiều hướng, tổ hợp nút, pen, phạt góc, turbo, macro cần mở khóa. Bộ phím của bạn vẫn còn nguyên.")
                .setPositiveButton("Mở khóa") { _, _ -> a.startActivity(Intent(a, BuyActivity::class.java)) }.setNegativeButton("Chơi bản miễn phí", null).show()
        }
    }

    private fun move(a: Activity, e: Cloud.Fail, wait: (Boolean) -> Unit, go: () -> Unit) {
        val left = e.info.optInt("left"); val free = e.info.optBoolean("free")
        Dlg(a).setTitle("Chuyển sang máy này?")
            .setMessage(e.message + "\n\n" + if (free) "Hai máy dùng chung mạng nên lần này không tính lượt." else "Chuyển xong còn ${maxOf(0, left - 1)} lượt trong 30 ngày.")
            .setPositiveButton("Chuyển và chơi") { _, _ -> pass(a, wait, take = true, go = go) }.setNegativeButton("Để sau", null).show()
    }

    private fun blocked(a: Activity) {
        val s = Cloud.state(a)
        if (s?.plan == "blocked") Dlg(a).setTitle("Tài khoản đang bị khóa").setMessage("Nhắn cho PadMap để được kiểm tra lại.").setPositiveButton("Nhắn cho PadMap") { _, _ -> Chat.open(a) }.setNegativeButton("Đóng", null).show()
        else a.startActivity(Intent(a, BuyActivity::class.java))
    }

    // ---------- Trong lúc đang chơi ----------

    /** Xem lại tình trạng vừa nhận: mất chỗ thì dừng, hết thử thì chỉ nhắc (không cắt ngang trận), có tin thì báo. */
    fun after(c: Context) {
        val s = Cloud.state(c) ?: return
        val gone = s.plan == "blocked" || s.plan == "full" && !s.seat
        val ai = Bridge.svc != null && try { Bridge.svc?.auto("status")?.startsWith("Đang tự") == true } catch (_: Throwable) { false }
        if (gone && (Bridge.running || ai)) {
            if (ai) try { Bridge.svc?.auto("stop") } catch (_: Throwable) {}
            MapSwitch.off()
            tell(c, "PadMap đã dừng ở máy này", if (s.plan == "blocked") "Tài khoản đang bị khóa." else "Tài khoản vừa chuyển sang chơi ở ${other(s)}.", MainActivity::class.java, loud = true)
        }
        // Hết thử: không dừng gì cả. Trận này đá nốt đủ tính năng, lần bật sau là bản miễn phí
        if (s.plan == "over" && Bridge.running) once(c, "overTold", s.end) { tell(c, "Hết dùng thử", "Trận này cứ đá nốt. Từ lần bật sau là bản miễn phí: chạm, cần trái, giữ chạy. Mở khóa để giữ vuốt, tổ hợp, pen.", BuyActivity::class.java) }
        if (s.plan == "trial" && s.end - Cloud.now(c) in 0..86_400 && Bridge.running) once(c, "lastDayTold", s.end) { tell(c, "Còn chưa đầy một ngày dùng thử", "Hết hạn thì về bản miễn phí (không vuốt, không tổ hợp). Mở khóa để giữ đủ tính năng.", BuyActivity::class.java) }
        if (s.unread > 0) Chat.notify(c, s)
    }

    /** Mỗi mốc [v] chỉ báo một lần. */
    private fun once(c: Context, k: String, v: Long, f: () -> Unit) {
        val p = c.getSharedPreferences("cloud", Context.MODE_PRIVATE); if (p.getLong(k, 0L) == v) return
        p.edit().putLong(k, v).apply(); f()
    }

    /** [loud] = nhô ra trên màn hình (map vừa bị dừng, phải biết ngay). Còn lại chỉ nằm trên thanh thông báo, không che trận đang đá. */
    private fun tell(c: Context, title: String, text: String, go: Class<out Activity>, loud: Boolean = false) {
        val nm = c.getSystemService(NotificationManager::class.java); val ch = if (loud) "account" else "account_quiet"
        nm.createNotificationChannel(NotificationChannel(ch, if (loud) "Tài khoản" else "Nhắc hạn dùng thử", if (loud) NotificationManager.IMPORTANCE_HIGH else NotificationManager.IMPORTANCE_LOW))
        val i = PendingIntent.getActivity(c, go.name.hashCode(), Intent(c, go).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        try { nm.notify(8, Notification.Builder(c, ch).setSmallIcon(R.drawable.ic_stat).setColor(Ui.ACCENT).setContentTitle(title).setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text)).setContentIntent(i).setAutoCancel(true).build()) } catch (_: Throwable) {}
    }

    /** "3 ngày", "5 giờ", "20 phút" còn lại. Ngày thì làm tròn lên: vừa bắt đầu thử 3 ngày phải thấy ghi 3 ngày. */
    fun left(sec: Long): String = when { sec > 86_400 -> "${(sec + 86_399) / 86_400} ngày"; sec >= 3600 -> "${sec / 3600} giờ"; else -> "${maxOf(1, sec / 60)} phút" }
}

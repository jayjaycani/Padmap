package com.padmap

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Base64
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.concurrent.thread

/**
 * Hộp thư hỗ trợ: khách gửi góp ý bằng email, cuối thư có mã. Câu trả lời được đặt lên GitHub, mã hóa bằng khóa nằm trong
 * mã thư đó, app tự lấy về và báo ngay trên máy khách. Không cần máy chủ; người khác mở tệp ra cũng không đọc được.
 * Gửi trả lời bằng tools/tra_loi.py. Khi chuyển kho sang riêng tư thì đổi [REPO] sang kho công khai mới (cùng lúc với Updater).
 */
object Inbox {
    private const val REPO = "jayjaycani/Padmap"
    private const val BRANCH = "tin"
    private const val DAY = 24 * 3600_000L
    private const val WAIT_DAYS = 60 // sau chừng này ngày không có gì mới thì thôi hỏi

    class Msg(val mine: Boolean, val at: Long, val text: String)
    class Ticket(val id: String, val key: String, val kind: String, val msgs: MutableList<Msg>, var unread: Boolean = false, var closed: Boolean = false) {
        val last get() = msgs.maxOfOrNull { it.at } ?: 0L
        val code get() = "$id.$key"
        val answered get() = msgs.lastOrNull()?.mine == false
        fun json(): JSONObject = JSONObject().put("id", id).put("key", key).put("kind", kind).put("unread", unread).put("closed", closed)
            .put("msgs", JSONArray(msgs.map { JSONObject().put("me", it.mine).put("at", it.at).put("t", it.text) }))
    }

    private fun prefs(c: Context) = c.getSharedPreferences("padmap", Context.MODE_PRIVATE)
    private fun read(o: JSONObject) = Ticket(o.getString("id"), o.getString("key"), o.optString("kind"), o.getJSONArray("msgs").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
        .map { Msg(it.optBoolean("me"), it.optLong("at"), it.optString("t")) }.toMutableList(), o.optBoolean("unread"), o.optBoolean("closed"))

    /** Mọi thư, mới nhất trước. */
    @Synchronized fun all(c: Context): List<Ticket> = try { JSONArray(prefs(c).getString("tickets", null) ?: "[]").let { a -> (0 until a.length()).map { read(a.getJSONObject(it)) } }.sortedByDescending { it.last } }
        catch (_: Exception) { emptyList() }
    @Synchronized private fun save(c: Context, l: List<Ticket>) { prefs(c).edit().putString("tickets", JSONArray(l.map { it.json() }).toString()).apply() }
    fun find(c: Context, id: String?) = all(c).firstOrNull { it.id == id }
    fun unread(c: Context) = all(c).count { it.unread }

    /** Thư mới, chưa lưu: chỉ lưu khi người dùng xác nhận đã gửi email. */
    fun draft(kind: String, text: String): Ticket {
        val rnd = SecureRandom(); val abc = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"
        val id = (1..10).map { abc[rnd.nextInt(abc.length)] }.joinToString("")
        val key = Base64.encodeToString(ByteArray(16).also { rnd.nextBytes(it) }, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        return Ticket(id, key, kind, mutableListOf(Msg(true, System.currentTimeMillis(), text)))
    }

    @Synchronized fun put(c: Context, t: Ticket) { save(c, all(c).filter { it.id != t.id } + t); schedule(c) }
    @Synchronized fun edit(c: Context, id: String, f: (Ticket) -> Unit) { val l = all(c); l.firstOrNull { it.id == id }?.let(f); save(c, l); schedule(c) }
    @Synchronized fun delete(c: Context, id: String) { save(c, all(c).filter { it.id != id }); schedule(c) }

    /** Thư còn có thể có trả lời. Thư đã "Đã ổn" vẫn hỏi khi mở app, vì có khi sửa xong mình báo thêm một câu; chỉ không chạy nền nữa. */
    private fun waiting(c: Context, all: Boolean) = all(c).filter { (all || !it.closed) && System.currentTimeMillis() - it.last < WAIT_DAYS * DAY }

    /** Thư vừa chuyển sang app email, chưa biết đã gửi chưa. Ghi ra máy vì Android có thể đóng PadMap trong lúc người dùng ở app email. */
    fun setSending(c: Context, t: Ticket?) { prefs(c).edit().apply { if (t == null) remove("mailSending") else putString("mailSending", t.json().toString()) }.apply() }
    fun sending(c: Context): Ticket? = try { prefs(c).getString("mailSending", null)?.let { read(JSONObject(it)) } } catch (_: Exception) { null }

    /** Quay lại từ app email: hỏi đã gửi chưa, gửi rồi mới lưu để không có thư chờ mãi mà không ai nhận. [then] nhận thư và câu trả lời. */
    fun askSent(a: Activity, then: (Boolean) -> Unit): Boolean {
        val t = sending(a) ?: return false
        Dlg(a).setTitle("Bạn đã bấm gửi trong app email chưa?").setMessage("Thư phải gửi đi thì mình mới nhận được.").setCancelable(false)
            .setPositiveButton("Đã gửi") { _, _ ->
                setSending(a, null); t.closed = false; put(a, t)
                if (Build.VERSION.SDK_INT >= 33 && a.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                    a.requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 3) // để báo được khi có trả lời
                android.widget.Toast.makeText(a, "Có trả lời là PadMap báo ngay trên máy này", android.widget.Toast.LENGTH_LONG).show()
                then(true)
            }.setNegativeButton("Chưa gửi") { _, _ -> setSending(a, null); then(false) }.show()
        return true
    }

    /** [text] null = chưa có trả lời · [ok] false = không hỏi được (mất mạng, GitHub bận). */
    private class Net(val text: String?, val ok: Boolean)

    /** Tệp trả lời của một thư. GitHub API trước, bị giới hạn lượt hỏi thì sang đường tải thẳng. */
    private fun fetch(id: String): Net {
        var why = ""
        for ((u, api) in listOf("https://api.github.com/repos/$REPO/contents/t/$id?ref=$BRANCH" to true, "https://raw.githubusercontent.com/$REPO/$BRANCH/t/$id" to false)) try {
            val h = URL(u).openConnection() as HttpURLConnection
            h.connectTimeout = 8000; h.readTimeout = 8000; h.useCaches = false
            if (api) h.setRequestProperty("Accept", "application/vnd.github.raw")
            when (h.responseCode) { 200 -> return Net(h.inputStream.bufferedReader().use { it.readText() }, true); 404 -> return Net(null, true) }
            why += " ${h.responseCode}"
        } catch (e: Throwable) { why += " ${e.javaClass.simpleName}" }
        android.util.Log.w("padmap", "hộp thư: không hỏi được,$why")
        return Net(null, false)
    }

    /** Mở khóa: 12 byte đầu là số ngẫu nhiên của lần mã hóa, còn lại là AES-GCM của {"r":[{"at":ms,"t":"…"}]}. */
    internal fun open(raw: String, key: String): List<Msg>? = try {
        val b = Base64.decode(raw.trim(), Base64.DEFAULT); val k = Base64.decode(key, Base64.URL_SAFE)
        val x = Cipher.getInstance("AES/GCM/NoPadding"); x.init(Cipher.DECRYPT_MODE, SecretKeySpec(k, "AES"), GCMParameterSpec(128, b, 0, 12))
        JSONObject(String(x.doFinal(b, 12, b.size - 12), Charsets.UTF_8)).getJSONArray("r").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.map { Msg(false, it.getLong("at"), it.getString("t")) }
    } catch (_: Throwable) { null }

    /** Hỏi xem có trả lời mới không, cách lần trước ít nhất [gap] ms. Gọi ngoài luồng giao diện. Trả các thư vừa có trả lời. */
    fun poll(c: Context, gap: Long): List<Ticket> {
        val now = System.currentTimeMillis()
        if (now - prefs(c).getLong("mailAt", 0) < gap) return emptyList()
        val wait = waiting(c, all = true); if (wait.isEmpty()) return emptyList()
        prefs(c).edit().putLong("mailAt", now).apply()
        val fresh = ArrayList<Ticket>()
        for (w in wait) {
            val n = fetch(w.id)
            if (!n.ok) prefs(c).edit().putLong("mailAt", 0).apply() // lần mở app sau hỏi lại ngay, không đợi
            val got = open(n.text ?: continue, w.key) ?: continue
            edit(c, w.id) { t ->
                val have = t.msgs.filter { !it.mine }.map { it.at }.toSet(); val add = got.filter { it.at !in have }
                if (add.isNotEmpty()) { t.msgs += add; t.msgs.sortBy { it.at }; t.unread = true; t.closed = false; fresh += t }
            }
        }
        return fresh
    }

    /** Báo trên thanh thông báo. */
    fun notify(c: Context, t: Ticket) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("reply", "Trả lời góp ý", NotificationManager.IMPORTANCE_DEFAULT))
        val text = t.msgs.last { !it.mine }.text
        val go = PendingIntent.getActivity(c, t.id.hashCode(), Intent(c, ThreadActivity::class.java).putExtra("id", t.id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        try {
            nm.notify(t.id, 5, Notification.Builder(c, "reply").setSmallIcon(R.drawable.ic_stat).setColor(Ui.ACCENT).setContentTitle("PadMap trả lời bạn").setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text)).setContentIntent(go).setAutoCancel(true).build())
        } catch (_: Throwable) {}
    }

    /** Còn thư chờ trả lời thì cứ vài giờ hỏi một lần, kể cả khi không mở app. Hết thư chờ thì thôi, không tốn pin. */
    fun schedule(c: Context) {
        if (Cloud.on) return // có máy chủ thì [Chat] lo việc này
        val js = c.getSystemService(JobScheduler::class.java) ?: return
        try {
            if (waiting(c, all = false).isEmpty()) { js.cancel(ReplyJob.ID); return }
            if (js.allPendingJobs.any { it.id == ReplyJob.ID }) return
            js.schedule(JobInfo.Builder(ReplyJob.ID, ComponentName(c, ReplyJob::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(4 * 3600_000L).setPersisted(true).build())
        } catch (_: Throwable) {}
    }

    /** Có trả lời chưa đọc mà chưa mời xem lần nào thì mở tờ báo. Trả true nếu vừa mở. */
    fun popup(a: Activity): Boolean {
        val t = all(a).firstOrNull { it.unread && it.last > prefs(a).getLong("mailShown", 0) } ?: return false
        prefs(a).edit().putLong("mailShown", t.last).apply()
        val text = t.msgs.last { !it.mine }.text
        Dlg(a).setTitle("PadMap trả lời bạn").setMessage(if (text.length > 420) text.take(400).trimEnd() + "…" else text)
            .setPositiveButton("Xem thư") { _, _ -> a.startActivity(Intent(a, ThreadActivity::class.java).putExtra("id", t.id)) }
            .setNegativeButton("Để sau", null).show()
        return true
    }

    fun ago(ms: Long): String {
        val d = System.currentTimeMillis() - ms
        return when { d < 60_000 -> "vừa xong"; d < 3600_000 -> "${d / 60_000} phút trước"; d < DAY -> "${d / 3600_000} giờ trước"; d < 7 * DAY -> "${d / DAY} ngày trước"
            else -> java.text.SimpleDateFormat("dd/MM/yyyy", Locale.US).format(java.util.Date(ms)) }
    }
}

/** Chạy nền vài giờ một lần khi còn thư chờ: có trả lời thì hiện thông báo. */
class ReplyJob : JobService() {
    override fun onStartJob(p: JobParameters): Boolean {
        thread {
            try {
                if (Cloud.on) { Chat.notify(this, Cloud.ping(this)); Chat.schedule(this) }
                else { for (t in Inbox.poll(this, 0)) Inbox.notify(this, t); Inbox.schedule(this) }
            } catch (_: Throwable) {}
            jobFinished(p, false)
        }
        return true
    }
    override fun onStopJob(p: JobParameters) = false
    companion object { const val ID = 77 }
}

/** Một cuộc trao đổi: lời khách bên phải, trả lời của PadMap bên trái. */
class ThreadActivity : Activity() {
    private lateinit var body: LinearLayout
    private lateinit var foot: LinearLayout
    private var id = ""
    private var shownSize = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        Ui.applyTheme(this)
        super.onCreate(savedInstanceState)
        id = intent.getStringExtra("id").orEmpty()
        val t = Inbox.find(this, id) ?: run { finish(); return }
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        foot = LinearLayout(this)
        Ui.screen(this, t.kind.ifEmpty { "Thư của bạn" }, body, foot)
        render()
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); id = i.getStringExtra("id").orEmpty(); shownSize = -1; if (Inbox.find(this, id) == null) finish() else render() }

    override fun onResume() {
        super.onResume()
        if (isFinishing) return
        Inbox.edit(this, id) { it.unread = false }
        getSystemService(NotificationManager::class.java).cancel(id, 5)
        render()
        thread { Inbox.poll(this, 45_000); runOnUiThread { if (!isFinishing) { Inbox.edit(this, id) { it.unread = false }; render() } } }
    }

    private fun render() {
        val t = Inbox.find(this, id) ?: return
        if (t.msgs.size + (if (t.closed) 1000 else 0) == shownSize) return
        shownSize = t.msgs.size + if (t.closed) 1000 else 0
        body.removeAllViews()
        for (m in t.msgs) body.addView(bubble(m), Ui.lp(top = Ui.dp(this, 12f)))
        if (!t.answered && !t.closed) body.addView(Ui.even(Ui.text(this, "Đang chờ trả lời, thường mất 1 đến 2 ngày. Có trả lời là PadMap báo ngay trên máy này.", 13.5f, Ui.MUTED)).apply {
            gravity = Gravity.CENTER; setPadding(Ui.dp(context, 20f), Ui.dp(context, 22f), Ui.dp(context, 20f), 0) })
        if (t.closed) body.addView(Ui.text(this, "Bạn đã đánh dấu xong. Vẫn còn vướng thì cứ viết tiếp.", 13.5f, Ui.MUTED).apply { gravity = Gravity.CENTER; setPadding(0, Ui.dp(context, 22f), 0, 0) })
        foot.removeAllViews()
        val more = Ui.button(this, "Viết tiếp", primary = !t.answered || t.closed) { startActivity(Intent(this, SupportActivity::class.java).putExtra("ticket", id)) }
        val side = if (t.closed || !t.answered) Ui.button(this, "Xóa thư") { askDelete() }
            else Ui.button(this, "Đã ổn", primary = true) { Inbox.edit(this, id) { it.closed = true }; android.widget.Toast.makeText(this, "Cảm ơn bạn", android.widget.Toast.LENGTH_SHORT).show(); finish() }
        foot.addView(if (t.answered && !t.closed) Ui.footer(this, more, side) else Ui.footer(this, side, more), Ui.lp())
        body.post { (body.parent as? android.widget.ScrollView)?.fullScroll(android.view.View.FOCUS_DOWN) }
    }

    private fun askDelete() = Dlg(this).setTitle("Xóa thư này?").setMessage("Xóa rồi thì có trả lời PadMap cũng không báo nữa.")
        .setPositiveButton("Xóa") { _, _ -> Inbox.delete(this, id); finish() }.setNegativeButton("Thôi", null).show()

    private fun bubble(m: Inbox.Msg) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = if (m.mine) Gravity.END else Gravity.START
        val gap = Ui.dp(context, 44f)
        if (m.mine) setPadding(gap, 0, 0, 0) else {
            setPadding(0, 0, Ui.dp(context, 20f), 0)
            addView(ImageView(context).apply { setImageDrawable(Mascot(Mascot.Mood.HAPPY)) }, LinearLayout.LayoutParams(Ui.dp(context, 36f), Ui.dp(context, 36f)).apply { marginEnd = Ui.dp(context, 10f) })
        }
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL; background = Ui.bg(if (m.mine) Ui.ACCENT_SOFT else Ui.CARD, 22f, null, context)
            val p = Ui.dp(context, 16f); setPadding(p, Ui.dp(context, 12f), p, Ui.dp(context, 12f))
            addView(Ui.text(context, m.text, 15.5f).apply { setTextIsSelectable(true); setLineSpacing(0f, 1.08f) })
            addView(Ui.text(context, (if (m.mine) "Bạn, " else "PadMap, ") + Inbox.ago(m.at), 12f, Ui.MUTED).apply { setPadding(0, Ui.dp(context, 6f), 0, 0) })
        }, LinearLayout.LayoutParams(-2, -2))
    }
}

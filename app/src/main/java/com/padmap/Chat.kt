package com.padmap

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.concurrent.thread

/** Cuộc trò chuyện với PadMap: giữ bản trên máy để mở ra là thấy ngay, báo khi có trả lời. */
object Chat {
    class Msg(val id: Int, val mine: Boolean, val at: Long, val text: String, val image: String?)
    /** Tin chưa gửi được: [err] khác null là vừa lỗi, chạm để gửi lại. */
    class Out(val key: Long, val text: String, val photo: String?, var err: String? = null)

    private fun file(c: Context) = File(c.filesDir, "chat.json")
    private fun sp(c: Context) = c.getSharedPreferences("cloud", Context.MODE_PRIVATE)
    private fun read(o: JSONObject) = Msg(o.getInt("id"), o.optInt("mine") == 1, o.optLong("at"), o.optString("text"), o.optString("image").takeIf { it.isNotEmpty() && it != "null" })

    private fun load(c: Context): JSONObject = try { JSONObject(file(c).readText()) } catch (_: Exception) { JSONObject() }
    @Synchronized fun all(c: Context): List<Msg> = try { load(c).optJSONArray("list")?.let { a -> (0 until a.length()).map { read(a.getJSONObject(it)) } } ?: emptyList() } catch (_: Exception) { emptyList() }
    @Synchronized fun outbox(c: Context): List<Out> = try { load(c).optJSONArray("out")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } }?.map { Out(it.getLong("key"), it.optString("text"), it.optString("photo").ifEmpty { null }, it.optString("err").ifEmpty { null }) } ?: emptyList() } catch (_: Exception) { emptyList() }
    @Synchronized private fun keep(c: Context, list: List<Msg> = all(c), out: List<Out> = outbox(c)) {
        val j = JSONObject().put("list", JSONArray(list.takeLast(300).map { JSONObject().put("id", it.id).put("mine", if (it.mine) 1 else 0).put("at", it.at).put("text", it.text).put("image", it.image ?: "") }))
            .put("out", JSONArray(out.map { JSONObject().put("key", it.key).put("text", it.text).put("photo", it.photo ?: "").put("err", it.err ?: "") }))
        val f = File(c.filesDir, "chat.tmp"); try { f.writeText(j.toString()); f.renameTo(file(c)) } catch (_: Exception) {}
    }

    /** Lấy tin mới từ máy chủ. [reading] = đang mở màn này nên tính là đã đọc. Trả số tin mới. */
    fun fetch(c: Context, reading: Boolean): Int {
        val had = all(c); val r = Cloud.messages(c, had.lastOrNull()?.id ?: 0, reading).optJSONArray("messages") ?: return 0
        val add = (0 until r.length()).map { read(r.getJSONObject(it)) }.filter { m -> had.none { it.id == m.id } }
        if (add.isNotEmpty()) keep(c, list = (all(c) + add).distinctBy { it.id }.sortedBy { it.id })
        schedule(c); return add.size
    }

    fun put(c: Context, o: Out) = keep(c, out = outbox(c).filter { it.key != o.key } + o)
    fun drop(c: Context, key: Long) { outbox(c).firstOrNull { it.key == key }?.photo?.let { File(it).delete() }; keep(c, out = outbox(c).filter { it.key != key }) }

    /** Gửi một tin đang chờ. Ném [Cloud.Fail] nếu không được. */
    fun send(c: Context, o: Out) {
        if (o.photo != null) Cloud.photo(c, File(o.photo).readBytes())
        else {
            // Kèm thông tin máy ở tin đầu và cách nửa ngày một lần, để xem lỗi mà khỏi hỏi lại khách
            val p = sp(c); val due = p.getBoolean("chatInfo", true) && System.currentTimeMillis() - p.getLong("infoAt", 0L) > 12 * 3600_000L
            Cloud.say(c, o.text, if (due) Support.info(c) else null)
            if (due) p.edit().putLong("infoAt", System.currentTimeMillis()).apply()
        }
        drop(c, o.key)
        try { fetch(c, true) } catch (_: Throwable) {}
    }

    /** Đăng nhập sang tài khoản khác: cuộc trò chuyện là của tài khoản đó, tải lại từ đầu. */
    fun reset(c: Context) = keep(c, list = emptyList())

    fun open(a: Activity, text: String? = null) = a.startActivity(Intent(a, if (Cloud.on) ChatActivity::class.java else SupportActivity::class.java).apply { if (text != null) putExtra("text", text) })

    /** Màn trò chuyện đang mở thì không cần báo. */
    @Volatile var visible = false

    /** Báo có trả lời, mỗi tin một lần. */
    fun notify(c: Context, s: Cloud.State) {
        val r = s.reply ?: return; val id = r.optInt("id")
        if (visible || sp(c).getInt("toldMsg", 0) >= id) return
        sp(c).edit().putInt("toldMsg", id).apply()
        val nm = c.getSystemService(NotificationManager::class.java)
        // Đang trong trận thì báo lặng, không nhô ra che màn hình
        val ch = if (Bridge.running) "reply_quiet" else "reply"
        nm.createNotificationChannel(NotificationChannel(ch, if (Bridge.running) "Trả lời góp ý, lúc đang chơi" else "Trả lời góp ý", if (Bridge.running) NotificationManager.IMPORTANCE_LOW else NotificationManager.IMPORTANCE_HIGH))
        val go = PendingIntent.getActivity(c, 9, Intent(c, ChatActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val t = r.optString("text")
        try { nm.notify(9, Notification.Builder(c, ch).setSmallIcon(R.drawable.ic_stat).setColor(Ui.ACCENT).setContentTitle("PadMap trả lời bạn").setContentText(t)
            .setStyle(Notification.BigTextStyle().bigText(t)).setContentIntent(go).setAutoCancel(true).build()) } catch (_: Throwable) {}
    }

    /** Mở app mà có trả lời chưa đọc: mời xem ngay, mỗi tin một lần. */
    fun popup(a: Activity): Boolean {
        val r = Cloud.state(a)?.reply ?: return false; val id = r.optInt("id")
        if (sp(a).getInt("shownMsg", 0) >= id) return false
        sp(a).edit().putInt("shownMsg", id).putInt("toldMsg", id).apply()
        a.getSystemService(NotificationManager::class.java).cancel(9)
        val t = r.optString("text")
        Dlg(a).setTitle("PadMap trả lời bạn").setMessage(if (t.length > 380) t.take(370).trimEnd() + "…" else t).setPositiveButton("Xem và trả lời") { _, _ -> open(a) }.setNegativeButton("Để sau", null).show()
        return true
    }

    /** Đang đợi trả lời thì nửa tiếng hỏi một lần kể cả khi không mở app; lâu không ai nhắn thì thôi, không tốn pin. */
    fun schedule(c: Context) {
        val js = c.getSystemService(JobScheduler::class.java) ?: return
        try {
            val last = all(c).lastOrNull(); val old = if (last == null) Long.MAX_VALUE else System.currentTimeMillis() / 1000 - last.at
            val gap = when { last == null || !last.mine || old > 14 * 86_400 -> 0L; old < 3 * 86_400 -> 30 * 60_000L; else -> 4 * 3600_000L }
            val cur = js.allPendingJobs.firstOrNull { it.id == ReplyJob.ID }
            if (gap == 0L) { if (cur != null) js.cancel(ReplyJob.ID); return }
            if (cur != null && cur.intervalMillis == gap) return
            js.schedule(JobInfo.Builder(ReplyJob.ID, ComponentName(c, ReplyJob::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(gap).setPersisted(true).build())
        } catch (_: Throwable) {}
    }
}

/** Nhắn cho PadMap: cuộc trò chuyện ngay trong app, gửi được ảnh, có mấy cách tự xử lý nhanh trước khi phải nhắn. */
class ChatActivity : Activity() {
    private val ui = Handler(Looper.getMainLooper())
    private lateinit var body: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var field: EditText
    private lateinit var sendBtn: ImageView
    private var shown = ""
    private var alive = false

    override fun onCreate(savedInstanceState: Bundle?) {
        Ui.applyTheme(this)
        super.onCreate(savedInstanceState)
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        field = EditText(this).apply {
            Ui.styleField(this); hint = "Nhắn cho PadMap"; background = Ui.bg(Ui.CARD2, 24f, null, context); maxLines = 5; minHeight = Ui.dp(context, 48f)
            setPadding(Ui.dp(context, 18f), Ui.dp(context, 11f), Ui.dp(context, 18f), Ui.dp(context, 11f)); tag = "chat:field"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE; typeface = Ui.font(context, 400)
            filters = arrayOf(android.text.InputFilter.LengthFilter(3000))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { Ui.enable(sendBtn, !s.isNullOrBlank()) }
            })
        }
        sendBtn = Ui.iconButton(this, R.drawable.ic_send, "Gửi", Ui.ON_ACCENT, Ui.ACCENT, 48f, 13f) { sendText() }
        val foot = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.BOTTOM; setBackgroundColor(Ui.BG)
            addView(Ui.iconButton(context, R.drawable.ic_image, "Gửi ảnh", Ui.TEXT, Ui.CARD2, 48f, 12.5f) { pickPhoto() })
            addView(field, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = Ui.dp(context, 8f); marginEnd = Ui.dp(context, 8f) })
            addView(sendBtn)
        }
        Ui.enable(sendBtn, false)
        scroll = Ui.screen(this, "Nhắn cho PadMap", body, foot, more = Ui.iconButton(this, R.drawable.ic_dots, "Thêm lựa chọn") { menu() })
        intent.getStringExtra("text")?.let { if (savedInstanceState == null) { field.setText(it); field.setSelection(it.length) } }
        val crash = intent.getStringExtra("crash")
        if (crash != null && savedInstanceState == null) { queue(Chat.Out(System.nanoTime(), "PadMap bị thoát đột ngột.\n\n$crash".take(3000), null)); Toast.makeText(this, "Đã gửi báo lỗi. Bạn kể thêm lúc đó đang làm gì thì càng tốt.", Toast.LENGTH_LONG).show() }
        render()
    }

    override fun onResume() {
        super.onResume(); alive = true; Chat.visible = true
        getSystemService(NotificationManager::class.java).cancel(9)
        poll()
    }
    override fun onPause() { alive = false; Chat.visible = false; ui.removeCallbacksAndMessages(null); super.onPause() }

    /** Đang mở màn này thì hỏi tin mới liên tục, để trò chuyện như nhắn tin bình thường. */
    private fun poll() {
        thread {
            val ok = try { Chat.fetch(this, true); Cloud.seen(this); true } catch (_: Throwable) { false }
            ui.post { if (alive) { render(); ui.postDelayed({ poll() }, if (ok) 6000 else 12000) } }
        }
    }

    // ---------- Gửi ----------

    private fun sendText() {
        val t = field.text.toString().trim(); if (t.isEmpty()) return
        field.setText(""); queue(Chat.Out(System.nanoTime(), t, null))
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 3) // để báo được khi có trả lời
    }

    private fun queue(o: Chat.Out) {
        o.err = null; Chat.put(this, o); render(toEnd = true)
        thread {
            try { Chat.send(this, o) } catch (e: Throwable) { Chat.put(this, o.apply { err = (e as? Cloud.Fail)?.takeIf { !it.net }?.message?.trimEnd('.') ?: "Chưa gửi được" }) }
            ui.post { if (!isDestroyed) render(toEnd = true) }
        }
    }

    private fun pickPhoto() {
        val i = if (Build.VERSION.SDK_INT >= 33) Intent(android.provider.MediaStore.ACTION_PICK_IMAGES).setType("image/*") else Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE)
        @Suppress("DEPRECATION")
        try { startActivityForResult(i, 61) } catch (_: Throwable) { Toast.makeText(this, "Máy không mở được thư viện ảnh. Gửi bằng email ở nút ba chấm nhé.", Toast.LENGTH_LONG).show() }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
        val u = data?.data ?: return; if (requestCode != 61 || resultCode != RESULT_OK) return
        thread {
            val f = try { shrink(u)?.let { b -> File(filesDir, "tin_${System.nanoTime()}.jpg").apply { writeBytes(b) } } } catch (_: Throwable) { null }
            ui.post { if (f == null) Toast.makeText(this, "Không đọc được ảnh này", Toast.LENGTH_LONG).show() else queue(Chat.Out(System.nanoTime(), "", f.path)) }
        }
    }

    /** Thu ảnh về dưới 900 KB, cạnh dài tối đa 1600 px, xoay đúng chiều. */
    private fun shrink(u: Uri): ByteArray? {
        val raw = contentResolver.openInputStream(u)!!.use { it.readBytes() }
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeByteArray(raw, 0, raw.size, o)
        var k = 1; while (maxOf(o.outWidth, o.outHeight) / (k * 2) >= 1600) k *= 2
        var b = BitmapFactory.decodeByteArray(raw, 0, raw.size, BitmapFactory.Options().apply { inSampleSize = k }) ?: return null
        val turn = try { when (android.media.ExifInterface(raw.inputStream()).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) { 6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f } } catch (_: Throwable) { 0f }
        val s = minOf(1f, 1600f / maxOf(b.width, b.height))
        if (turn != 0f || s < 1f) b = Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postScale(s, s); postRotate(turn) }, true)
        for (q in intArrayOf(85, 72, 58, 42, 28)) { val out = ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.JPEG, q, out); if (out.size() < 880_000) return out.toByteArray() }
        return null
    }

    private fun menu() {
        val p = getSharedPreferences("cloud", MODE_PRIVATE); val info = p.getBoolean("chatInfo", true)
        Dlg(this).setTitle("Nhắn cho PadMap").setItems(listOf("Gửi bằng email", if (info) "Đang gửi kèm thông tin máy: tắt" else "Gửi kèm thông tin máy: bật"), intArrayOf(R.drawable.ic_mail, R.drawable.ic_info)) { _, w ->
            if (w == 0) mail() else { p.edit().putBoolean("chatInfo", !info).apply(); Toast.makeText(this, if (info) "Từ giờ chỉ gửi đúng chữ bạn gõ" else "Tin nhắn sẽ kèm đời máy, tay cầm và nhật ký lỗi", Toast.LENGTH_LONG).show() }
        }.show()
    }

    /** Soạn sẵn thư, cho ai muốn đính kèm video hoặc nhiều ảnh. */
    private fun mail() {
        val text = field.text.toString().trim()
        thread {
            val i = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).putExtra(Intent.EXTRA_EMAIL, arrayOf(SupportActivity.SUPPORT_EMAIL)).putExtra(Intent.EXTRA_SUBJECT, "[PadMap] Cần hỗ trợ")
                .putExtra(Intent.EXTRA_TEXT, "$text\n\n\n----- Thông tin tự gửi kèm -----\n" + (Cloud.state(this)?.email?.let { "Tài khoản: $it\n" } ?: "") + Support.info(this))
            ui.post { try { startActivity(i) } catch (_: Throwable) { Toast.makeText(this, "Máy chưa có app email. Địa chỉ: ${SupportActivity.SUPPORT_EMAIL}", Toast.LENGTH_LONG).show() } }
        }
    }

    // ---------- Vẽ ----------

    private fun render(toEnd: Boolean = false) {
        if (isDestroyed) return
        val list = Chat.all(this); val out = Chat.outbox(this)
        val sig = "${list.size}/${list.lastOrNull()?.id}/" + out.joinToString { "${it.key}${it.err}" } + "/" + list.lastOrNull()?.at?.let { Inbox.ago(it * 1000) }
        if (sig == shown && !toEnd) return
        val first = shown.isEmpty(); val grew = sig != shown; shown = sig
        val nearEnd = scroll.scrollY + scroll.height >= body.height - Ui.dp(this, 160f)
        body.removeAllViews()
        if (list.isEmpty() && out.isEmpty()) { empty(); return }
        list.forEachIndexed { i, m ->
            val next = list.getOrNull(i + 1)
            val label = next == null && out.isEmpty() || next != null && (next.mine != m.mine || next.at - m.at > 600)
            body.addView(bubble(m.mine, m.text, m.image?.let { img -> { v: ImageView -> photo(v, img) } }, if (label) Inbox.ago(m.at * 1000) else null, face = !m.mine && (i == 0 || list[i - 1].mine)),
                Ui.lp(top = Ui.dp(this, if (i > 0 && list[i - 1].mine == m.mine) 4f else 14f)))
        }
        for (o in out) body.addView(bubble(true, o.text, o.photo?.let { p -> { v: ImageView -> v.setImageBitmap(BitmapFactory.decodeFile(p, BitmapFactory.Options().apply { inSampleSize = 2 })) } },
            o.err?.let { "$it, chạm để gửi lại" } ?: "Đang gửi…", bad = o.err != null) { if (o.err != null) queue(o) }, Ui.lp(top = Ui.dp(this, 14f)))
        if (list.lastOrNull()?.mine == true && out.isEmpty()) body.addView(Ui.even(Ui.text(this, "PadMap nhận được rồi. Có trả lời là báo ngay trên máy này.", 13f, Ui.MUTED)).apply {
            gravity = Gravity.CENTER; setPadding(Ui.dp(context, 24f), Ui.dp(context, 20f), Ui.dp(context, 24f), 0) })
        if (first || toEnd || grew && nearEnd) scroll.post { scroll.fullScroll(View.FOCUS_DOWN); if (field.hasFocus()) field.requestFocus() }
    }

    private class Fix(val icon: Int, val title: String, val text: String, val act: String, val start: String, val go: (Activity) -> Unit)
    private fun fixes() = listOfNotNull(
        Fix(R.drawable.ic_bolt, "Không kích hoạt được", "Máy phải bắt Wi‑Fi (không cần có mạng) và bật Gỡ lỗi không dây. Mở màn Kích hoạt rồi làm lại từ bước đang đỏ, máy khởi động lại thì đợi một phút cho PadMap tự bật.", "Mở Kích hoạt", "Không kích hoạt được. ") { it.startActivity(Intent(it, SetupActivity::class.java)) },
        Fix(R.drawable.ic_target, "Bấm nút mà game nhận sai chỗ", "Vào một trận, bấm nút tay cầm nổi, chọn Đặt nút nhanh rồi chạm lần lượt vào từng nút của game. Mỗi máy chỉ cần làm một lần.", "Xem hướng dẫn", "Nút bấm bị lệch. ") { it.startActivity(Intent(it, GuideActivity::class.java)) },
        Fix(R.drawable.ic_pad, "Tay cầm không nhận", "Bấm thử từng nút xem có sáng không. Không sáng nút nào thì chuyển tay cầm sang chế độ Android hoặc X‑input rồi nối lại Bluetooth.", "Bấm thử tay cầm", "Tay cầm không nhận. ") { it.startActivity(Intent(it, PadTestActivity::class.java)) },
        if (Cloud.state(this)?.selling == true) Fix(R.drawable.ic_cash, "Đã chuyển tiền mà chưa mở khóa", "Xem lại nội dung chuyển khoản có đúng mã đơn không. Gửi ảnh chụp biên lai vào đây, PadMap kiểm tra rồi mở khóa cho bạn.", "Gửi ảnh biên lai", "Mình đã chuyển khoản mà chưa mở khóa. ") { (it as ChatActivity).pickPhoto() } else null,
    )

    /** Chưa nhắn lần nào: mấy cách tự xử lý nhanh, vẫn vướng thì nhắn luôn. */
    private fun empty() {
        if (!Ui.flat(this)) body.addView(ImageView(this).apply { setImageDrawable(Mascot(Mascot.Mood.READY, withBg = false)) }, LinearLayout.LayoutParams(Ui.dp(this, 128f), Ui.dp(this, 96f)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = Ui.dp(this@ChatActivity, 12f) })
        body.addView(Ui.even(Ui.text(this, "Vướng chỗ nào cứ nhắn", 22f, Ui.TEXT, true)).apply { gravity = Gravity.CENTER; setPadding(0, Ui.dp(context, 14f), 0, 0) })
        body.addView(Ui.even(Ui.text(this, "Người làm PadMap đọc và trả lời từng tin. Câu trả lời hiện ngay ở đây.", 14.5f, Ui.MUTED)).apply { gravity = Gravity.CENTER; setPadding(Ui.dp(context, 20f), Ui.dp(context, 6f), Ui.dp(context, 20f), 0) })
        body.addView(Ui.header(this, "Thử cách này trước cho nhanh"))
        val l = fixes()
        body.addView(Ui.card(this).apply { l.forEachIndexed { i, f -> addView(Ui.row(context, f.icon, f.title, divider = i < l.size - 1) {
            Dlg(this@ChatActivity).setTitle(f.title).setMessage(f.text).setPositiveButton(f.act) { _, _ -> f.go(this@ChatActivity) }.setNegativeButton("Vẫn không được") { _, _ -> write(f.start) }.show()
        }) } })
        body.addView(Ui.even(Ui.text(this, "Tin đầu tiên gửi kèm đời máy, tay cầm và nhật ký lỗi để sửa nhanh hơn. Không có mật khẩu hay dữ liệu cá nhân, tắt được ở nút ba chấm.", 13f, Ui.MUTED)).apply { gravity = Gravity.CENTER; setPadding(Ui.dp(context, 12f), Ui.dp(context, 18f), Ui.dp(context, 12f), 0) })
    }

    private fun write(s: String) {
        field.setText(s); field.setSelection(s.length); field.requestFocus()
        field.postDelayed({ getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(field, 0) }, 250)
    }

    private fun photo(v: ImageView, id: String) {
        val f = File(cacheDir, "tin_$id.jpg")
        fun show() { val b = BitmapFactory.decodeFile(f.path) ?: return; v.setImageBitmap(b); v.setOnClickListener { full(b) } }
        if (f.exists()) { show(); return }
        v.minimumHeight = Ui.dp(this, 120f); v.minimumWidth = Ui.dp(this, 160f); v.setBackgroundColor(Ui.CARD2)
        thread { try { Cloud.image(this, id)?.let { f.writeBytes(it) } } catch (_: Throwable) {}; ui.post { if (!isDestroyed && f.exists()) show() } }
    }

    private fun full(b: Bitmap) {
        val d = android.app.Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        d.setContentView(ImageView(this).apply { setImageBitmap(b); scaleType = ImageView.ScaleType.FIT_CENTER; contentDescription = "Ảnh, chạm để đóng"; setOnClickListener { d.dismiss() } }, ViewGroup.LayoutParams(-1, -1)); d.show()
    }

    private fun bubble(mine: Boolean, text: String, image: ((ImageView) -> Unit)?, label: String?, face: Boolean = false, bad: Boolean = false, tap: (() -> Unit)? = null) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = if (mine) Gravity.END else Gravity.START
        if (mine) setPadding(Ui.dp(context, 56f), 0, 0, 0) else {
            setPadding(0, 0, Ui.dp(context, 32f), 0)
            val a = Ui.dp(context, 34f); val end = LinearLayout.LayoutParams(a, a).apply { marginEnd = Ui.dp(context, 9f) }
            if (face) addView(ImageView(context).apply { setImageDrawable(Mascot(Mascot.Mood.HAPPY)) }, end) else addView(View(context), end)
        }
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL; gravity = if (mine) Gravity.END else Gravity.START
            if (image != null) addView(ImageView(context).apply {
                adjustViewBounds = true; scaleType = ImageView.ScaleType.FIT_CENTER; maxHeight = Ui.dp(context, 280f); maxWidth = Ui.dp(context, 240f); contentDescription = "Ảnh đã gửi"
                background = Ui.bg(Ui.CARD2, 18f, null, context); clipToOutline = true; image(this)
            }, LinearLayout.LayoutParams(-2, -2))
            if (text.isNotEmpty()) addView(Ui.text(context, text, 15.5f).apply {
                background = Ui.bg(if (mine) Ui.ACCENT_SOFT else Ui.CARD, 20f, null, context); setTextIsSelectable(true); setLineSpacing(0f, 1.08f)
                setPadding(Ui.dp(context, 15f), Ui.dp(context, 10f), Ui.dp(context, 15f), Ui.dp(context, 11f))
                android.text.util.Linkify.addLinks(this, android.text.util.Linkify.WEB_URLS); setLinkTextColor(Ui.ACCENT_TEXT)
            }, LinearLayout.LayoutParams(-2, -2))
            if (label != null) addView(Ui.text(context, label, 12f, if (bad) Ui.DANGER else Ui.MUTED).apply { setPadding(Ui.dp(context, 6f), Ui.dp(context, 4f), Ui.dp(context, 6f), 0); if (tap != null) setOnClickListener { tap() } }, LinearLayout.LayoutParams(-2, -2))
        }, LinearLayout.LayoutParams(-2, -2))
        if (tap != null) setOnClickListener { tap() }
    }
}

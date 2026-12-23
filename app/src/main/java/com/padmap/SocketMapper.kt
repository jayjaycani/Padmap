package com.padmap

import android.content.Context
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** Phía app: nói chuyện với [Server] qua cổng nội bộ, trông như IMapperService để phần còn lại không đổi. */
class SocketMapper private constructor(private val sock: Socket) : IMapperService.Stub() {
    private val inp = DataInputStream(sock.getInputStream().buffered())
    private val out = DataOutputStream(sock.getOutputStream().buffered())
    private val ids = AtomicInteger(1)
    private val waiting = ConcurrentHashMap<Int, LinkedBlockingQueue<String>>()
    @Volatile private var cb: ICursorCallback? = null
    @Volatile var alive = true; private set

    private fun readLoop() {
        try {
            while (true) {
                when (inp.readInt()) {
                    0 -> { val id = inp.readInt(); val s = Wire.readStr(inp); waiting.remove(id)?.offer(s) }
                    1 -> {
                        val v = inp.readBoolean(); val x = inp.readFloat(); val y = inp.readFloat()
                        try { cb?.onCursor(v, x, y) } catch (_: Throwable) {}
                    }
                    2 -> { val id = Wire.readStr(inp); val name = Wire.readStr(inp); try { cb?.onLayout(id, name) } catch (_: Throwable) {} }
                    else -> throw IOException("bad frame")
                }
            }
        } catch (_: Throwable) {
            alive = false
            for (q in waiting.values) q.offer("Mất kết nối PadMap.")
            if (Bridge.svc === this) { Bridge.svc = null; Bridge.running = false }
            try { sock.close() } catch (_: Throwable) {}
        }
    }

    private fun req(cmd: String, arg: String = "", wait: Long = 10_000): String {
        if (!alive) throw IOException("PadMap chưa chạy")
        val id = ids.getAndIncrement()
        val q = LinkedBlockingQueue<String>(1)
        waiting[id] = q
        synchronized(out) { out.writeInt(id); Wire.writeStr(out, cmd); Wire.writeStr(out, arg); out.flush() }
        return q.poll(wait, TimeUnit.MILLISECONDS) ?: run { waiting.remove(id); throw IOException("Hết thời gian chờ") }
    }

    override fun start(configJson: String): String = req("start", configJson)
    override fun stop() { req("stop") }
    override fun getLog(): String = req("log")
    override fun listDevices(): String = req("devices")
    override fun status(): String = req("status", wait = 3000)
    override fun trace(): String = req("trace")
    override fun auto(cmd: String): String = req("auto", cmd, wait = 8000)
    /** Lệnh chạy lâu (cài bản mới). */
    fun autoWait(cmd: String, ms: Long): String = req("auto", cmd, wait = ms)
    override fun setCallback(cb: ICursorCallback?) { this.cb = cb; req("cb") }
    override fun destroy() {
        try { req("destroy", wait = 1500) } catch (_: Throwable) {}
        alive = false
        try { sock.close() } catch (_: Throwable) {}
    }

    companion object {
        /**
         * Kết nối tới server đang chạy. Server bản cũ (app vừa cập nhật) thì bảo nó tự chạy lại bằng mã mới, khỏi cần Wi‑Fi;
         * nó không biết làm thì tắt đi (trả null để khởi động bản mới).
         */
        fun connect(ctx: Context, renew: Boolean = true): SocketMapper? {
            val s = Socket()
            return try {
                s.connect(InetSocketAddress("127.0.0.1", Server.PORT), 800)
                s.tcpNoDelay = true
                val o = DataOutputStream(s.getOutputStream().buffered())
                Wire.writeStr(o, token(ctx)); o.flush()
                s.soTimeout = 3000
                val i = DataInputStream(s.getInputStream().buffered())
                if (i.readInt() != 0) throw IOException("bad hello")
                i.readInt()
                val ver = Wire.readStr(i).toIntOrNull()
                s.soTimeout = 0
                // Dùng lại luồng đã mở: tạo SocketMapper trên chính socket này
                val m = SocketMapper(s)
                thread(name = "padmap-link") { m.readLoop() }
                if (ver != BuildConfig.VERSION_CODE) {
                    val ai = ctx.applicationInfo
                    val r = if (renew && ver != null && ver < BuildConfig.VERSION_CODE) try { m.req("auto", "doi ${ai.sourceDir} ${ai.nativeLibraryDir}", 3000) } catch (e: Throwable) { "$e" } else ""
                    android.util.Log.i("padmap", "phần nền bản $ver, app bản ${BuildConfig.VERSION_CODE}, tự đổi mã: $r")
                    if (r != "ok") { m.destroy(); return null }
                    try { s.close() } catch (_: Throwable) {}
                    Thread.sleep(1200) // đợi cái cũ tắt hẳn rồi mới gõ cửa cái mới
                    for (i in 0 until 30) { connect(ctx, renew = false)?.let { return it }; Thread.sleep(200) }
                    return null
                }
                m
            } catch (_: Throwable) {
                try { s.close() } catch (_: Throwable) {}
                null
            }
        }

        /** Mã bí mật dùng chung giữa app và server, lưu trong bộ nhớ riêng của app. */
        fun token(ctx: Context): String {
            val p = ctx.getSharedPreferences("padmap", Context.MODE_PRIVATE)
            p.getString("serverToken", null)?.let { return it }
            val t = java.util.UUID.randomUUID().toString().replace("-", "") +
                java.util.UUID.randomUUID().toString().replace("-", "")
            p.edit().putString("serverToken", t).apply()
            return t
        }
    }
}

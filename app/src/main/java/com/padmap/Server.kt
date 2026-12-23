package com.padmap

import android.os.Looper
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/**
 * Tiến trình chạy với quyền shell, do PadMap tự khởi động qua Gỡ lỗi không dây (không cần Shizuku):
 *   CLASSPATH=<apk> app_process /system/bin --nice-name=padmap_server com.padmap.Server <token> <libDir>
 * App nói chuyện với nó qua cổng TCP nội bộ 127.0.0.1, có mã bí mật để app khác không điều khiển được.
 */
object Server {
    const val PORT = 41837
    /** Mã bí mật và thư mục thư viện lúc khởi động, để tự chạy lại bằng mã mới sau khi app được cập nhật. null = chạy qua Shizuku. */
    @Volatile var token: String? = null; private set
    @Volatile var libDir = ""; private set

    @JvmStatic
    fun main(args: Array<String>) {
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            System.err.println("PadMap: lỗi ở luồng ${t.name}: ${e.stackTraceToString()}"); System.err.flush(); exitProcess(3)
        }
        System.err.println("PadMap server ${BuildConfig.VERSION_NAME} bắt đầu, uid=${android.os.Process.myUid()}")
        try { run(args) } catch (e: Throwable) {
            System.err.println("PadMap: lỗi khởi động: ${e.stackTraceToString()}"); System.err.flush(); exitProcess(4)
        }
    }

    private fun run(args: Array<String>) {
        if (args.getOrNull(0) == "check") {
            // Chế độ kiểm tra: nạp đủ thứ như khi chạy thật rồi thoát
            args.getOrNull(1)?.let { System.load("$it/libevdev.so") }
            MapperService()
            println("check ok: ${Evdev.listDevices().lines().count { it.isNotBlank() }} thiết bị nhập")
            System.out.flush(); exitProcess(0)
        }
        val token = args.getOrNull(0) ?: exitProcess(1)
        this.token = token; libDir = args.getOrNull(1) ?: ""
        args.getOrNull(1)?.let { dir -> try { System.load("$dir/libevdev.so") } catch (_: Throwable) {} }
        Looper.prepareMainLooper()
        val svc = MapperService()
        // Phần nền cũ vừa bị tắt có khi chưa nhả cổng ngay: thử lại vài giây rồi mới chịu thua
        var ss: ServerSocket? = null
        for (i in 1..25) {
            try { ss = ServerSocket(PORT, 8, InetAddress.getByName("127.0.0.1")); break }
            catch (e: Throwable) { if (i == 25) { System.err.println("PadMap: không mở được cổng $PORT: $e"); exitProcess(2) }; Thread.sleep(200) }
        }
        System.err.println("PadMap: đang nghe cổng $PORT"); System.err.flush()
        thread(name = "padmap-accept") {
            while (true) {
                val s = try { ss!!.accept() } catch (_: Throwable) { break }
                thread(name = "padmap-client") { handle(s, token, svc) }
            }
        }
        Looper.loop()
    }

    private fun handle(s: Socket, token: String, svc: MapperService) {
        try {
            s.tcpNoDelay = true
            val inp = DataInputStream(s.getInputStream().buffered())
            val out = DataOutputStream(s.getOutputStream().buffered())
            s.soTimeout = 5000
            if (Wire.readStr(inp) != token) { s.close(); return }
            s.soTimeout = 0
            fun reply(id: Int, text: String) = synchronized(out) {
                out.writeInt(0); out.writeInt(id); Wire.writeStr(out, text); out.flush()
            }
            reply(0, BuildConfig.VERSION_CODE.toString())
            val cb = object : ICursorCallback.Stub() {
                override fun onCursor(visible: Boolean, x: Float, y: Float) = synchronized(out) {
                    out.writeInt(1); out.writeBoolean(visible); out.writeFloat(x); out.writeFloat(y); out.flush()
                }
                override fun onLayout(id: String, name: String) = synchronized(out) {
                    out.writeInt(2); Wire.writeStr(out, id); Wire.writeStr(out, name); out.flush()
                }
            }
            while (true) {
                val id = inp.readInt()
                val cmd = Wire.readStr(inp)
                val arg = Wire.readStr(inp)
                val r = try {
                    when (cmd) {
                        "start" -> svc.start(arg)
                        "stop" -> { svc.stop(); "Đã dừng." }
                        "log" -> svc.log
                        "devices" -> svc.listDevices()
                        "status" -> svc.status()
                        "trace" -> svc.trace()
                        "auto" -> svc.auto(arg)
                        "cb" -> { svc.setCallback(cb); "" }
                        "destroy" -> { reply(id, "bye"); svc.destroy(); "" }
                        else -> "?"
                    }
                } catch (e: Throwable) { "Lỗi: $e" }
                reply(id, r)
            }
        } catch (_: Throwable) {
            try { s.close() } catch (_: Throwable) {}
        }
    }
}

/** Đóng gói chuỗi có độ dài (writeUTF giới hạn 64KB). */
object Wire {
    fun writeStr(o: DataOutputStream, s: String) {
        val b = s.toByteArray(Charsets.UTF_8); o.writeInt(b.size); o.write(b)
    }
    fun readStr(i: DataInputStream): String {
        val n = i.readInt()
        if (n < 0 || n > 8 shl 20) throw java.io.IOException("bad length $n")
        val b = ByteArray(n); i.readFully(b); return String(b, Charsets.UTF_8)
    }
}

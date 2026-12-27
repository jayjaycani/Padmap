package com.padmap

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import org.lsposed.hiddenapibypass.HiddenApiBypass
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/** Chạy trong tiến trình riêng với quyền shell (Shizuku UserService). */
class MapperService() : IMapperService.Stub() {

    constructor(@Suppress("UNUSED_PARAMETER") ctx: Context) : this()

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) HiddenApiBypass.addHiddenApiExemptions("L")
        // Khi chạy bằng PadMap Server, thư viện đã được nạp theo đường dẫn đầy đủ
        try { System.loadLibrary("evdev") } catch (_: UnsatisfiedLinkError) {}
    }

    private val injector by lazy { TouchInjector() }
    private val logLines = ArrayDeque<String>()
    private val lastAbsLogged = HashMap<Int, Int>()
    /** Mã trục của 2 cần analog: không ghi log (quá nhiều dòng). */
    @Volatile private var stickCodes: Set<Int> = emptySet()

    @Volatile private var running = false
    @Volatile private var callback: ICursorCallback? = null

    override fun setCallback(cb: ICursorCallback?) { callback = cb }
    private var fd = -1
    private var reader: Thread? = null
    private var ht: HandlerThread? = null
    private var mapper: Mapper? = null

    private fun log(s: String) = synchronized(logLines) {
        logLines.addLast(s)
        while (logLines.size > 80) logLines.removeFirst()
    }

    override fun getLog(): String = synchronized(logLines) { logLines.joinToString("\n") }

    override fun listDevices(): String = Evdev.listDevices()

    // Tự bắt lại tay cầm khi nó kết nối lại (hết pin, ngủ, rớt Bluetooth)
    @Volatile private var wanted = false
    @Volatile private var lastCfg: String? = null
    @Volatile private var waiting = false
    private var watcher: Thread? = null

    override fun trace(): String = StickTrace.dump()

    private val autoPlay by lazy { AutoPlay(injector) { log(it) } }
    init { Thread { try { Thread.sleep(3000); autoPlay.restoreBright() } catch (_: Throwable) {} }.start() } // trả độ sáng nếu lần trước bị tắt giữa chừng
    override fun auto(cmd: String): String = try {
        when {
            cmd == "pad" -> padInfo()
            cmd == "sn" -> serial()
            // Không có vé (hết dùng thử, chưa mua): Đá AI được vài trận mỗi tuần
            cmd.startsWith("start ") -> org.json.JSONObject(cmd.substring(6)).let { j -> autoPlay.free = if (denied(j) == null) -1 else j.optInt("freeAi", Free.AI_WEEK).coerceIn(0, 50); autoPlay.handle(cmd) }
            cmd.startsWith("cai ") -> install(cmd.substring(4).trim())
            cmd.startsWith("doi ") -> renew(cmd.substring(4).trim())
            cmd == "cu" -> sh("run-as com.padmap cat shared_prefs/padmap.xml")
            cmd == "cuanh" -> sh("run-as com.padmap sh -c 'cd files && for f in icon_*.png; do echo \"#\$f\"; base64 -w 0 \"\$f\"; echo; done'")
            cmd.startsWith("padwait") -> padWait(cmd.substringAfter(' ', "6000").toLongOrNull() ?: 6000)
            else -> autoPlay.handle(cmd)
        }
    } catch (e: Throwable) { "Lỗi: $e" }

    /** Chạy một lệnh, trả mọi thứ nó in ra. */
    private fun sh(cmd: String): String {
        val p = ProcessBuilder("sh", "-c", cmd).redirectErrorStream(true).start(); p.outputStream.close()
        return p.inputStream.bufferedReader().use { it.readText() }.also { p.waitFor() }
    }

    /** Số máy đã băm (không đưa số thật ra ngoài). Trống nếu máy không có số riêng. */
    private fun serial(): String {
        val s = sh("getprop ro.serialno").trim()
        return if (s.length < 5 || s.all { it == s[0] } || s.equals("unknown", true) || s.startsWith("0123456789", true)) "" else Ve.sha("padmap-sn:${Build.MANUFACTURER}:$s")
    }

    /** Không có vé dùng được thì trả lý do. [j] là cấu hình app gửi sang, có kèm vé (xem Cloud.stamp). */
    private fun denied(j: org.json.JSONObject): String? {
        if (BuildConfig.MAY_CHU.isEmpty()) return null
        val t = System.currentTimeMillis() / 1000
        val v = Ve.read(j.optString("ve"))
        if (v != null && v.tag == j.optString("may") && t + j.optLong("lech") < v.exp + Ve.SLACK) return null
        return if (j.optBoolean("tam") && spare(t)) null else Ve.DENIED
    }

    /** Chưa nối được máy chủ lần nào: cho dùng tạm một ngày. Ghi ở chỗ gỡ app ra cũng không mất, để không cài lại xin thêm ngày. */
    private fun spare(t: Long): Boolean {
        val f = java.io.File("/data/local/tmp/.padmap_tam")
        val t0 = try { f.readText().trim().toLong() } catch (_: Throwable) { 0L }
        if (t0 == 0L) { try { f.writeText("$t") } catch (_: Throwable) {}; return true }
        return t - t0 in -600..86_400
    }

    /**
     * Cài đè bản mới app vừa tải về, chạy lại phần nền bằng mã mới rồi mở lại PadMap: không cần Wi‑Fi hay Gỡ lỗi không dây.
     * Gói cả chuỗi vào một lệnh, vì cài xong thì mã cũ của tiến trình này không còn trên máy.
     */
    private fun install(path: String): String {
        val pkg = path.substringAfter("/Android/data/", "").substringBefore('/')
        if (!(pkg.startsWith("vn.padmap.") || pkg == "com.padmap") || !Regex("^/[\\w./-]+\\.apk$").matches(path)) return "Lỗi: sai đường dẫn"
        val t = "/data/local/tmp/padmap_moi.apk"; val open = "am start -n $pkg/com.padmap.MainActivity >/dev/null 2>&1"
        return sh("cp $path $t && pm install -r $t || exit 1; rm -f $t; " + (Server.token?.let { "A=$(pm path $pkg | head -n 1 | cut -d: -f2); " + relaunch("\$A", "\${A%/*}/lib/" + Server.libDir.trimEnd('/').substringAfterLast('/')) } ?: "sleep 1; ") + open)
    }

    /** App vừa được cài đè bằng đường khác (trình duyệt): phần nền cũ tự chạy lại bằng mã mới. Trả "ok" rồi mới tắt mình. */
    private fun renew(arg: String): String {
        val (apk, lib) = arg.split(' ').takeIf { it.size == 2 } ?: return "Lỗi"
        val ok = Regex("^/(data|mnt)/[\\w./=~+-]+$")
        if (Server.token == null || !ok.matches(apk) || !ok.matches(lib)) return "Lỗi: sai đường dẫn"
        stop(); ProcessBuilder("sh", "-c", "sleep 0.4; " + relaunch("'$apk'", "'$lib'")).start(); return "ok"
    }

    /** Lệnh tắt tiến trình này (cha của phiên sh) rồi chạy cái mới, đợi tới khi nó sẵn sàng. */
    private fun relaunch(apk: String, lib: String): String {
        val log = "/data/local/tmp/padmap.log"
        // Bịt đường in ra trước: tiến trình cha chết rồi mà còn in thì lệnh này bị hệ thống dừng giữa chừng
        return "exec >/dev/null 2>&1; kill -9 \$PPID; CLASSPATH=$apk setsid nohup app_process /system/bin --nice-name=padmap_server com.padmap.Server ${Server.token} $lib >$log 2>&1 </dev/null & " +
            "for i in 1 2 3 4 5 6 7 8 9 10; do sleep 0.5; grep -q ${Server.PORT} $log && break; done; "
    }

    private fun findPad(want: String): List<String>? {
        val pads = Evdev.listDevices().lines().map { it.split("|") }.filter { it.size >= 3 && it[2] == "1" }
        return pads.firstOrNull { it[1].contains(want, ignoreCase = true) } ?: pads.firstOrNull()
    }

    /** Hồ sơ tay cầm đang cắm (JSON), "" nếu chưa có tay cầm. */
    private fun padInfo(): String {
        val d = findPad("GameSir") ?: return ""
        val f = Evdev.open(d[0]); if (f < 0) return ""
        return try { PadProfile.read(f, d[0], d[1])?.toJson()?.toString() ?: "" } finally { Evdev.close(f) }
    }

    /** Dạy lại nút: chờ người dùng bấm một nút hoặc đẩy một trục. Trả "key 304", "abs 9 +", hoặc "" nếu hết giờ. */
    private fun padWait(ms: Long): String {
        val d = findPad("GameSir") ?: return ""
        val f = Evdev.open(d[0]); if (f < 0) return ""
        try {
            val rest = HashMap<Int, IntArray>()
            for (c in Evdev.codes(f, Evdev.EV_ABS) ?: IntArray(0)) Evdev.absInfo(f, c)?.let { rest[c] = it }
            val buf = IntArray(64 * 3); val end = android.os.SystemClock.uptimeMillis() + ms.coerceAtMost(7000)
            var best: String? = null; var bestAt = 0L
            while (android.os.SystemClock.uptimeMillis() < end) {
                val n = Evdev.read(f, buf, 60)
                if (n < 0) break
                for (i in 0 until n) {
                    val c = buf[i * 3 + 1]; val v = buf[i * 3 + 2]
                    when (buf[i * 3]) {
                        // Cò gửi cả nút lẫn trục: chờ thêm chút, có trục thì lấy trục
                        Evdev.EV_KEY -> if (v == 1 && best == null) { best = "key $c"; bestAt = android.os.SystemClock.uptimeMillis() }
                        Evdev.EV_ABS -> { val r = rest[c] ?: continue; val span = (r[1] - r[0]).toFloat(); if (span <= 0) continue
                            val hat = c in 16..23; val moved = (v - r[3]) / span
                            if (kotlin.math.abs(moved) > if (hat) .3f else .42f) return "abs $c " + if (moved > 0) "+" else "-" }
                    }
                }
                if (best != null && android.os.SystemClock.uptimeMillis() - bestAt > 220) return best
            }
            return best ?: ""
        } finally { Evdev.close(f) }
    }
    private var hidPad = false

    override fun status(): String = when { running -> "running"; wanted -> "waiting"; else -> "stopped" }

    private fun watchReconnect() {
        if (watcher?.isAlive == true) return
        waiting = true
        watcher = thread(name = "pad-watch") {
            log("Đang chờ tay cầm kết nối lại…")
            while (wanted && !running) {
                Thread.sleep(1000)
                if (!wanted) break
                val hasPad = Evdev.listDevices().lines().any { it.split("|").let { p -> p.size >= 3 && p[2] == "1" } }
                if (hasPad) {
                    Thread.sleep(400) // chờ thiết bị sẵn sàng
                    val cfg = lastCfg ?: break
                    val r = startInner(cfg)
                    if (running) { log("► Đã bắt lại tay cầm"); break } else log(r.lines().first())
                }
            }
            waiting = false
        }
    }

    @Synchronized
    override fun start(configJson: String): String {
        val j = try { org.json.JSONObject(configJson) } catch (e: Exception) { wanted = false; stopInternal(); return "Lỗi config: ${e.message}" }
        // Không có vé: chạy bản miễn phí (chạm, cần trái, giữ chạy, một bộ nút) thay vì từ chối
        val cfg = if (denied(j) == null) configJson else Free.strip(j).toString()
        wanted = true; lastCfg = cfg
        val r = startInner(cfg)
        if (!running) watchReconnect()
        return r
    }

    @Synchronized
    private fun startInner(configJson: String): String {
        stopInternal()
        val cfg = try { Config(configJson) } catch (e: Exception) { return "Lỗi config: ${e.message}" }

        val devices = Evdev.listDevices().lines().filter { it.isNotBlank() }.map { it.split("|") }
        val pads = devices.filter { it.size >= 3 && it[2] == "1" }
        val dev = pads.firstOrNull { it[1].contains(cfg.deviceName, ignoreCase = true) } ?: pads.firstOrNull()
            ?: return "Không tìm thấy tay cầm. Thiết bị đang có:\n" + devices.joinToString("\n") { it.take(2).joinToString("  ") }

        val f = Evdev.open(dev[0])
        if (f < 0) return "Không mở được ${dev[0]} (errno ${-f})"
        fd = f
        // Giấu tay cầm khỏi game (để đá AI vẫn dùng điều khiển cảm ứng)
        if (org.json.JSONObject(configJson).optBoolean("hidePad", false)) { autoPlay.hidePad(dev[1]); hidPad = true }
        else if (hidPad) { autoPlay.showPad(); hidPad = false }
        if (cfg.grab) {
            val g = Evdev.grab(fd, true)
            if (g < 0) log("Cảnh báo: không grab được tay cầm (errno ${-g})")
        }

        // Mã nút thật của đúng tay cầm này (Xbox, PlayStation, Nintendo, 8BitDo… mỗi hãng một kiểu)
        val prof = try { PadProfile.read(fd, dev[0], dev[1]) } catch (e: Throwable) { log("Không đọc được bảng phím: $e"); null }
        prof?.let { cfg.usePad(it) }

        stickCodes = cfg.axisCodes.filterValues { it in setOf("lx", "ly", "rx", "ry") }.keys
        val abs = HashMap<Int, IntArray>()
        for (code in cfg.axisCodes.keys) Evdev.absInfo(fd, code)?.let { abs[code] = it }

        val hthread = HandlerThread("mapper").apply { start() }
        ht = hthread
        val handler = Handler(hthread.looper)
        val m = try {
            // Handler riêng cho bộ hẹn giờ của mapper, để khi nó xóa hẹn giờ không làm mất sự kiện tay cầm
            Mapper(cfg, injector, Handler(hthread.looper), abs, onCursor = { visible, x, y ->
                val cb = callback
                if (cb != null) try { cb.onCursor(visible, x, y) } catch (_: Throwable) { callback = null }
            }, log = { log(it) }, onLayout = { id, name ->
                val cb = callback
                if (cb != null) try { cb.onLayout(id, name) } catch (_: Throwable) {}
            }, foreground = { autoPlay.foreground() })
        } catch (e: Throwable) {
            stopInternal(); return "Lỗi khởi tạo: $e"
        }
        mapper = m
        handler.post { m.announce() }

        running = true
        val myFd = fd
        reader = thread(name = "evdev-reader") {
            val buf = IntArray(64 * 3)
            while (running) {
                val n = Evdev.read(myFd, buf, 200)
                if (n < 0) {
                    log("Mất kết nối tay cầm (errno ${-n})")
                    running = false
                    handler.post { m.release() }
                    if (wanted) watchReconnect()
                    break
                }
                if (n == 0) continue
                val copy = buf.copyOf(n * 3)
                handler.post {
                    for (i in 0 until n) {
                        val t = copy[i * 3]; val c = copy[i * 3 + 1]; val v = copy[i * 3 + 2]
                        logRaw(t, c, v, abs)
                        try { m.onEvent(t, c, v) } catch (e: Throwable) { log("Lỗi: $e") }
                    }
                }
            }
        }

        val axes = abs.entries.joinToString { "${cfg.axisCodes[it.key]}=${it.key}[${it.value[0]}..${it.value[1]}]" }
        return "PadMap ${BuildConfig.VERSION_NAME} đang chạy: ${dev[1]} (${dev[0]})\nBảng phím: ${prof?.let { it.layout.substringAfterLast('/').ifEmpty { "tự đoán" } + " (" + it.key + ")" } ?: "mặc định"}\nTrục: $axes\nMàn hình: ${cfg.screenW.toInt()}x${cfg.screenH.toInt()}"
    }

    private fun logRaw(t: Int, c: Int, v: Int, abs: Map<Int, IntArray>) {
        when (t) {
            Evdev.EV_KEY -> if (v != 2) log("NÚT  code=$c  ${if (v != 0) "bấm" else "nhả"}")
            Evdev.EV_ABS -> if (c !in stickCodes) {
                val r = abs[c]
                val step = if (r != null) ((r[1] - r[0]) / 5).coerceAtLeast(1) else 1
                val last = lastAbsLogged[c]
                if (last == null || kotlin.math.abs(v - last) >= step) {
                    lastAbsLogged[c] = v
                    log("TRỤC code=$c  giá trị=$v" + (r?.let { "  (${it[0]}..${it[1]})" } ?: ""))
                }
            }
        }
    }

    private fun stopInternal() {
        running = false
        reader?.join(500); reader = null
        val h = ht
        if (h != null) {
            val m = mapper
            // nhấc hết ngón ảo trên đúng thread của mapper
            Handler(h.looper).post { m?.release() }
            h.quitSafely(); h.join(300)
        }
        ht = null; mapper = null
        if (fd >= 0) { Evdev.grab(fd, false); Evdev.close(fd); fd = -1 }
    }

    @Synchronized
    override fun stop() { wanted = false; stopInternal(); if (hidPad) { autoPlay.showPad(); hidPad = false } }

    override fun destroy() {
        wanted = false
        stopInternal()
        exitProcess(0)
    }
}

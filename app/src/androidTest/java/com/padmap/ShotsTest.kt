package com.padmap

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import android.widget.ScrollView
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Mở từng màn với trạng thái giả rồi chụp lại, để soi giao diện. Không kiểm tra đúng sai. */
@RunWith(AndroidJUnit4::class)
class ShotsTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context = ins.targetContext
    private val prefs = ctx.getSharedPreferences("padmap", Context.MODE_PRIVATE)
    private val out = File(ctx.filesDir, "shots").apply { mkdirs() }

    /** Phần chạy nền giả: đủ để màn hình tưởng đã kích hoạt. */
    class Fake : IMapperService.Stub() {
        override fun destroy() {}
        override fun start(configJson: String?) = "PadMap 1: GameSir (/dev/input/event9) đang chạy"
        override fun stop() {}
        override fun getLog() = "09:10:01 sẵn sàng"
        override fun listDevices() = "/dev/input/event9  GameSir-Nova 2 Lite"
        override fun setCallback(cb: ICursorCallback?) {}
        override fun status() = if (Bridge.running) "running" else "stopped"
        override fun trace() = ""
        override fun auto(cmd: String?) = when (cmd) { "fg" -> GAME; "state" -> STATE; "status" -> STATUS; else -> "Đang tắt" }
    }

    @Before fun seed() {
        prefs.edit().clear()
            .putBoolean("introSeen", true).putBoolean("coachOff", true).putBoolean("termsOk", true).putBoolean("askedOverlay", true)
            .putLong("updAt", System.currentTimeMillis()).putInt("theme", 0).commit()
        File(ctx.filesDir, "icon_efootball.png").delete()
        ctx.filesDir.listFiles()?.filter { it.name.startsWith("icon_") }?.forEach { it.delete() }
        art("efootball", 0xFF1B0B6B.toInt(), 0xFFFF2BD6.toInt(), 0xFF17E3F0.toInt())
        GameApps.setPkg(ctx, "efootball", pkgs().first())
        Bridge.running = false; Bridge.svc = null
    }

    private fun pkgs(): List<String> = GameApps.list(ctx).map { it.pkg }

    /** Giữ khóa kích hoạt để app đứng yên ở trạng thái "chưa kích hoạt" (máy ảo vốn tự kích hoạt được). */
    private fun asleep(f: () -> Unit) {
        val done = java.util.concurrent.CountDownLatch(1); val got = java.util.concurrent.CountDownLatch(1)
        Thread { synchronized(Starter) { got.countDown(); done.await() } }.start(); got.await()
        try { f() } finally { done.countDown(); Thread.sleep(300) }
    }

    private fun touch(action: Int, x: Float, y: Float, down: Long) {
        val e = android.view.MotionEvent.obtain(down, android.os.SystemClock.uptimeMillis(), action, x, y, 0)
        e.source = android.view.InputDevice.SOURCE_TOUCHSCREEN; ins.uiAutomation.injectInputEvent(e, true); e.recycle()
    }
    private fun center(v: View): Pair<Float, Float> { val l = IntArray(2); v.getLocationOnScreen(l); return l[0] + v.width / 2f to l[1] + v.height / 2f }
    private fun byTag(t: String): View? = roots().asReversed().firstNotNullOfOrNull { it.findViewWithTag<View>(t) }
    private fun byDesc(v: View, t: String): View? {
        if (v.contentDescription?.toString() == t) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) byDesc(v.getChildAt(i), t)?.let { return it }
        return null
    }

    /** Icon giả nhiều màu thay icon game thật. */
    private fun art(id: String, a: Int, b: Int, c: Int) {
        val bmp = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888); val cv = Canvas(bmp); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 192f, 192f, a, a, Shader.TileMode.CLAMP); cv.drawRect(0f, 0f, 192f, 192f, p)
        p.shader = RadialGradient(150f, 30f, 110f, b, b and 0xFFFFFF, Shader.TileMode.CLAMP); cv.drawRect(0f, 0f, 192f, 192f, p)
        p.shader = RadialGradient(30f, 160f, 120f, c, c and 0xFFFFFF, Shader.TileMode.CLAMP); cv.drawRect(0f, 0f, 192f, 192f, p)
        p.shader = null; p.color = 0xFFFFFFFF.toInt(); cv.drawCircle(96f, 96f, 44f, p)
        p.color = a; cv.drawCircle(96f, 96f, 17f, p)
        for (i in 0 until 5) { val t = Math.PI * 2 * i / 5 - Math.PI / 2; cv.drawCircle(96f + 38f * Math.cos(t).toFloat(), 96f + 38f * Math.sin(t).toFloat(), 9f, p) }
        File(ctx.filesDir, "icon_$id.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun moreGames() {
        val pk = pkgs()
        fun add(name: String, tpl: String?, a: Int, b: Int, c: Int, i: Int, custom: Boolean = true) {
            val g = ConfigStore.addGame(ctx, name, Templates.build(tpl) ?: Config.blank()); Thread.sleep(3)
            if (custom) art(g.id, a, b, c)
            pk.getOrNull(i)?.let { GameApps.setPkg(ctx, g.id, it) }
        }
        add("PUBG Mobile", "shooter", 0xFF2A3B1E.toInt(), 0xFFF0B429.toInt(), 0xFF6B7D3A.toInt(), 1)
        add("Liên Quân Mobile", "moba", 0xFF12235E.toInt(), 0xFFFFC04D.toInt(), 0xFF7A2BE0.toInt(), 2)
        add("FC Mobile", "football", 0, 0, 0, 3, custom = false)
        add("Trò tự đặt tên rất dài", null, 0, 0, 0, 99, custom = false)
        ConfigStore.setActive(ctx, "efootball")
    }

    private fun theme(t: Int) { prefs.edit().putInt("theme", t).commit() }

    private fun save(name: String) {
        Thread.sleep(250)
        val b = ins.uiAutomation.takeScreenshot() ?: return
        File(out, "$name.jpg").outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    }

    private fun shot(name: String, cls: Class<out Activity>, id: String? = null, wait: Long = 900, body: (Activity) -> Unit = {}) {
        try {
            val i = Intent(ctx, cls).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            if (id != null) i.putExtra("id", id)
            val a = ins.startActivitySync(i)
            Thread.sleep(wait)
            body(a)
            @Suppress("DEPRECATION")
            File(out, "flags.txt").appendText("$name icon tối=${a.window.decorView.systemUiVisibility and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR != 0} sáng=${Ui.light}\n")
            save(name)
            ins.runOnMainSync { a.finish() }
            Thread.sleep(200)
        } catch (e: Throwable) {
            File(out, "$name.err.txt").writeText(android.util.Log.getStackTraceString(e))
        }
    }

    /** Mọi cửa sổ đang mở của app (máy dưới Android 10 chưa có WindowInspector). */
    @Suppress("UNCHECKED_CAST")
    private fun roots(): List<View> = if (android.os.Build.VERSION.SDK_INT >= 29) WindowInspector.getGlobalWindowViews() else {
        org.lsposed.hiddenapibypass.HiddenApiBypass.addHiddenApiExemptions("L")
        val c = Class.forName("android.view.WindowManagerGlobal"); val g = c.getMethod("getInstance").invoke(null)
        (c.getDeclaredField("mViews").apply { isAccessible = true }.get(g) as List<View>).toList()
    }

    private fun find(v: View, t: String): View? {
        if (v is TextView && v.isShown && v.text.toString().contains(t, true)) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i), t)?.let { return it }
        return null
    }

    private fun tap(t: String, wait: Long = 700) {
        ins.runOnMainSync {
            val v = roots().asReversed().firstNotNullOfOrNull { find(it, t) }
            var x: View? = v
            while (x != null && !x.isClickable) x = x.parent as? View
            if (x is View) x.performClick() else android.util.Log.w("shots", "không thấy: $t")
        }
        Thread.sleep(wait)
    }

    private fun scroll(a: Activity, y: Int) {
        ins.runOnMainSync {
            fun go(v: View) { if (v is ScrollView && v.isShown) v.scrollTo(0, y) else if (v is ViewGroup) for (i in 0 until v.childCount) go(v.getChildAt(i)) }
            go(a.window.decorView)
        }
        Thread.sleep(300)
    }

    private fun home(name: String, tab: Int = 0, body: (Activity) -> Unit = {}) { MainActivity.lastTab = tab; shot(name, MainActivity::class.java, body = body) }

    @Test fun a_noPad() {
        asleep {
            home("01_home_sleep_dark"); theme(1); home("04_home_sleep_light"); theme(0)
            home("06_home_busy_dark") { ins.runOnMainSync { byTag("c:mainbtn")?.performClick() }; Thread.sleep(700) }
            home("07_home_error") { a ->
                MainActivity::class.java.getDeclaredField("lastResult").apply { isAccessible = true }.set(a, Starter.NEED_WIRELESS)
                MainActivity::class.java.getDeclaredMethod("refresh", String::class.java).apply { isAccessible = true }.invoke(a, SetupActivity.explain(Starter.NEED_WIRELESS)); Thread.sleep(500)
            }
            shot("50_setup", SetupActivity::class.java); theme(1); shot("50_setup_light", SetupActivity::class.java) { scroll(it, 5000) }; theme(0)
        }
        Bridge.svc = Fake()
        home("02_home_nopad_dark")
        theme(1); home("03_home_nopad_light"); theme(0)
        shot("05_padtest_nopad", PadTestActivity::class.java)
    }

    @Test fun b_withPad() {
        Bridge.svc = Fake()
        home("10_home_ready_dark")
        Bridge.running = true; home("11_home_running_dark"); Bridge.running = false
        STATUS = "Đang tự đá · trận 3"; home("16_home_ai_on"); STATUS = "Đang tắt"
        home("17_home_update") { a -> MainActivity::class.java.getDeclaredMethod("showUpdate", String::class.java, String::class.java).apply { isAccessible = true }.let { m -> ins.runOnMainSync { m.invoke(a, "build-99", "https://example.com") } }; Thread.sleep(400) }
        theme(1); home("12_home_ready_light")
        Bridge.running = true; home("13_home_running_light"); Bridge.running = false; theme(0)
        moreGames()
        for ((n, k) in listOf("a" to 0, "b" to 3, "c" to 6)) home("18_focus_$n") { ins.setInTouchMode(false); repeat(k) { ins.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_DPAD_DOWN); Thread.sleep(120) }; if (k == 3) ins.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_DPAD_RIGHT); Thread.sleep(300) }
        home("18_focus_set", 2) { ins.setInTouchMode(false); repeat(2) { ins.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_DPAD_DOWN); Thread.sleep(120) } }
        ins.setInTouchMode(true)
        home("14_home_many_dark"); home("15_home_many_scrolled") { scroll(it, 3000) }
        home("20_games_dark", 1); theme(1); home("21_games_light", 1); theme(0)
        home("30_settings_dark", 2); home("31_settings_dark_end", 2) { scroll(it, 5000) }
        theme(1); home("32_settings_light", 2); theme(0)
        val pubg = ConfigStore.games(ctx)[1].id
        shot("40_hub_efb_dark", GameActivity::class.java, "efootball")
        shot("41_hub_efb_dark_end", GameActivity::class.java, "efootball") { scroll(it, 5000) }
        theme(1); shot("42_hub_efb_light", GameActivity::class.java, "efootball"); theme(0)
        shot("43_hub_custom_dark", GameActivity::class.java, pubg)
        shot("44_hub_custom_dark_end", GameActivity::class.java, pubg) { scroll(it, 5000) }
        ConfigStore.setActive(ctx, "efootball")
        shot("51_padtest", PadTestActivity::class.java)
        shot("52_support", SupportActivity::class.java)
        shot("53_guide", GuideActivity::class.java)
        shot("53_guide_open", GuideActivity::class.java) { tap("Đá AI") }
        shot("54_intro1", IntroActivity::class.java)
        for (k in 1..4) shot("54_intro${k + 1}", IntroActivity::class.java) { repeat(k) { tap("Tiếp", 350) } }
        theme(1); shot("54_intro3_light", IntroActivity::class.java) { repeat(2) { tap("Tiếp", 350) } }; theme(0)
        shot("55_sensitivity", SensitivityActivity::class.java)
        shot("56_bindings", BindingsActivity::class.java)
        shot("56_bindings_edit", BindingsActivity::class.java) { tap("Vuốt lên") }
        shot("56_bindings_edit2", BindingsActivity::class.java) { tap("Vuốt lên"); tap("Bấm nút trên tay cầm") }
        shot("57_autorules", AutoRulesActivity::class.java)
        theme(1)
        shot("70_light_padtest", PadTestActivity::class.java); shot("70_light_support", SupportActivity::class.java)
        shot("70_light_sens", SensitivityActivity::class.java); shot("70_light_bindings", BindingsActivity::class.java)
        shot("70_light_edit", BindingsActivity::class.java) { tap("Vuốt lên") }
        shot("70_light_rules", AutoRulesActivity::class.java); shot("70_light_hubsheet", GameActivity::class.java, pubg) { tap("Game, ảnh") }
        home("70_light_theme", 2) { tap("Giao diện") }; home("70_light_warn", 1) { ins.runOnMainSync { roots().asReversed().firstNotNullOfOrNull { byDesc(it, "Game có chống gian lận") }?.performClick() }; Thread.sleep(700) }
        shot("70_light_guide", GuideActivity::class.java) { tap("Kích hoạt") }
        theme(0)
        dialogs(pubg)
    }

    private fun dialogs(pubg: String) {
        home("60_dlg_create", 1) { tap("Thêm") }
        home("61_dlg_picker", 1) { tap("Thêm"); tap("đã cài", 2500) }
        home("62_dlg_name", 1) { tap("Thêm"); tap("Tự đặt tên", 1200) }
        home("62_dlg_template", 1) { tap("Thêm"); tap("Tự đặt tên"); ins.runOnMainSync { (roots().last().findFocus() as? TextView)?.text = "Liên Quân" }; tap("Tiếp", 1200) }
        theme(1); home("62_dlg_template_light", 1) { tap("Thêm"); tap("Tự đặt tên"); tap("Tiếp", 1200) }; theme(0)
        home("63_dlg_theme", 2) { tap("Giao diện") }
        home("64_dlg_backup", 2) { tap("Sao lưu") }
        home("65_dlg_terms", 2) { scroll(it, 5000); tap("Điều khoản") }
        shot("66_dlg_mouse", GameActivity::class.java, pubg) { tap("Chuột ảo") }
        shot("66_dlg_ai", GameActivity::class.java, "efootball") { tap("Tùy chọn Đá AI") }
        shot("66_dlg_game", GameActivity::class.java, pubg) { tap("Game, ảnh") }
        shot("66_dlg_share", GameActivity::class.java, pubg) { tap("Chia sẻ"); tap("Nhập bộ phím", 1200) }
        home("67_coach") { ins.runOnMainSync { Coach.show(it.window.decorView as ViewGroup, "x", listOf(Coach.Step("c:mainbtn", "Nút chính", "Lần đầu: bấm để kích hoạt (có hướng dẫn từng bước, làm 1 lần).\nTừ lần sau: bấm để bật hoặc tắt map phím."), Coach.Step(null, "", ""))) }; Thread.sleep(500) }
        home("68_warn", 1) { tap("Game có chống") ; ins.runOnMainSync { roots().asReversed().firstNotNullOfOrNull { byDesc(it, "Game có chống gian lận") }?.performClick() }; Thread.sleep(700) }
        // Giữ thẻ rồi kéo (chưa tới ô khác, tới ô khác), và giữ yên rồi thả
        home("69_drag_done", 1) {
            val v = byTag("game:$pubg") ?: return@home; val (x, y) = center(v); val t = android.os.SystemClock.uptimeMillis()
            touch(0, x, y, t); Thread.sleep(500); save("69_drag_a")
            for (k in 1..12) { touch(2, x - k * 12f, y + k * 11f, t); Thread.sleep(16) }
            Thread.sleep(250); save("69_drag_b")
            for (k in 1..12) { touch(2, x - 144f - k * 24f, y + 132f + k * 32f, t); Thread.sleep(16) }
            Thread.sleep(350); save("69_drag_c"); touch(1, x - 432f, y + 516f, t); Thread.sleep(500)
        }
        home("69_hold", 1) { val v = byTag("game:$pubg") ?: return@home; val (x, y) = center(v); val t = android.os.SystemClock.uptimeMillis(); touch(0, x, y, t); Thread.sleep(420); touch(1, x, y, t); Thread.sleep(700) }
    }

    private fun tapAt(x: Float, y: Float, wait: Long = 900) { val d = android.os.SystemClock.uptimeMillis(); touch(0, x, y, d); Thread.sleep(60); touch(1, x, y, d); Thread.sleep(wait) }

    /** Thay nội dung màn bằng cảnh trận bóng tràn viền, giống đang ở trong game. */
    private fun match(a: Activity) {
        val pos = ConfigStore.fitPos(ctx, ConfigStore.load(ctx))
        val pts = listOf("joystick", "pass", "through", "shoot", "dash").mapNotNull { k -> pos.optJSONArray(k)?.let { it.getDouble(0).toFloat() to it.getDouble(1).toFloat() } }
        ins.runOnMainSync { a.setContentView(FakeMatch(a, pts)); if (android.os.Build.VERSION.SDK_INT >= 30) a.window.insetsController?.hide(android.view.WindowInsets.Type.systemBars()) }
        Thread.sleep(700)
    }

    /** Nút nổi và màn chỉnh trên game (màn ngang). */
    @Test fun c_overlay() {
        Bridge.svc = Fake(); GAME = GameApps.pkgOf(ctx, "efootball")!!
        ins.uiAutomation.setRotation(android.app.UiAutomation.ROTATION_FREEZE_90); Thread.sleep(800)
        home("80_home_land_dark"); theme(1); home("80_home_land_light"); theme(0)
        home("80_games_land_dark", 1)
        for (t in 0..1) {
            theme(t); val m = if (t == 0) "dark" else "light"; land()
            home("86_after_$m") {
                Bridge.running = true; match(it)
                ctx.startForegroundService(Intent(ctx, OverlayService::class.java).setAction(OverlayService.ACTION_EDIT)); Thread.sleep(2600)
                save("81_floater_$m")
                val f = roots().firstNotNullOfOrNull { byDesc(it, "Menu PadMap") } ?: return@home
                val (x, y) = center(f); tapAt(x, y)
                save("82_floater_menu_$m")
                tap("Sửa vị trí nút", 1200); save("83_editor_$m")
                // chạm vào một chấm để mở bảng
                val p = ConfigStore.fitPos(ctx, ConfigStore.load(ctx)).getJSONArray("pass")
                tapAt(p.getDouble(0).toFloat() * 2340f, p.getDouble(1).toFloat() * 1080f)
                save("84_editor_panel_$m")
                tap("Phạt góc", 500); save("84_editor_panel2_$m")
                tap("+ Nút", 700); save("85_editor_add_$m")
                ctx.startService(Intent(ctx, OverlayService::class.java).setAction(OverlayService.ACTION_CLOSE_EDITOR)); Thread.sleep(700)
            }
            ctx.stopService(Intent(ctx, OverlayService::class.java)); Thread.sleep(500)
        }
        theme(0)
        // Nút AI nổi: đang chạy, tạm dừng, menu
        land()
        home("89_ai_end") {
            match(it); STATE = """{"st":"run","done":3,"target":0,"secs":900}"""
            ctx.startForegroundService(Intent(ctx, OverlayService::class.java).setAction(OverlayService.ACTION_AUTO_BUBBLE)); Thread.sleep(2500)
            val b = roots().firstOrNull { v -> v.javaClass.name.contains("AutoBubble") } ?: return@home
            save("87_ai_run"); val (x, y) = center(b); tapAt(x, y); save("87_ai_run_menu")
            tapAt(1500f, 500f); STATE = """{"st":"pause","done":12,"target":20,"secs":900}"""; Thread.sleep(1200); tapAt(x, y); save("88_ai_pause_menu")
            STATE = """{"st":"off"}"""; Thread.sleep(3000)
        }
        ctx.stopService(Intent(ctx, OverlayService::class.java))
        ins.uiAutomation.setRotation(android.app.UiAutomation.ROTATION_FREEZE_0); Thread.sleep(800)
        ins.uiAutomation.setRotation(android.app.UiAutomation.ROTATION_UNFREEZE)
    }

    private fun land() { ins.uiAutomation.setRotation(android.app.UiAutomation.ROTATION_FREEZE_90); Thread.sleep(700) }

    /**
     * Chạy thật từ đầu tới cuối: app tự kích hoạt qua ADB của máy ảo (kể cả khi phần chạy nền cũ còn giữ cổng
     * với mã khác, như lúc cài lại app), tay cầm ảo tự bấm (pad_loop.json),
     * bấm nút Bắt đầu trên giao diện rồi ghi lại mọi chỗ PadMap chạm xuống màn hình.
     */
    @Test fun e_real() {
        val log = StringBuilder(); fun put(s: String) { log.append(s).append('\n'); File(out, "real.txt").writeText(log.toString()) }
        // Tay cầm ảo tự bấm bắt đầu sau 19 giây, lúc đó màn trận đấu đã hiện
        ins.uiAutomation.executeShellCommand("uinput /data/local/tmp/pad_loop.json"); val padAt = System.currentTimeMillis()
        Thread.sleep(3500); land()
        val touches = java.util.Collections.synchronizedList(ArrayList<String>())
        home("a3_real_stopped") { a ->
            val t0 = System.currentTimeMillis()
            while (Bridge.svc == null && System.currentTimeMillis() - t0 < 15000) Thread.sleep(300)
            put("kích hoạt: ${Bridge.svc?.javaClass?.simpleName} sau ${System.currentTimeMillis() - t0} ms"); Thread.sleep(700); save("a1_real_ready")
            ins.runOnMainSync { byTag("c:mainbtn")?.performClick() }; Thread.sleep(3500)
            put("sau khi bấm Bắt đầu: running=${Bridge.running} status=${try { Bridge.svc?.status() } catch (e: Throwable) { "$e" }}"); save("a2_real_running")
            tap("Đã hiểu")
            put("thiết bị:\n" + try { Bridge.svc?.listDevices() } catch (e: Throwable) { "$e" })
            match(a)
            ins.runOnMainSync { a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0).setOnTouchListener { v, e ->
                val i = e.actionIndex; touches.add("%d ngón=%d %.3f %.3f".format(e.actionMasked, e.pointerCount, e.getRawXCompat(i) / v.width, e.getRawYCompat(i) / v.height)); true } }
            Thread.sleep((padAt + 27_000 - System.currentTimeMillis()).coerceAtLeast(3000))
            put("chạm nhận được khi đang chạy: ${touches.size}"); touches.filter { !it.startsWith("2") }.take(40).forEach { put("  $it") }
            val mv = touches.filter { it.startsWith("2") }; put("  di chuyển: ${mv.size}, vd ${mv.take(3)} … ${mv.takeLast(2)}")
            val pos = ConfigStore.fitPos(ctx, ConfigStore.load(ctx)); put("vị trí: pass=${pos.optJSONArray("pass")} joystick=${pos.optJSONArray("joystick")}")
            save("a2_real_match")
            Bridge.svc?.stop(); Bridge.running = false; Thread.sleep(700); touches.clear(); Thread.sleep(4000)
            put("chạm nhận được sau khi dừng: ${touches.size}")
        }
        // Bấm Chơi ở trang trò chơi: mở đúng app, map chạy, nút nổi hiện
        ins.uiAutomation.setRotation(android.app.UiAutomation.ROTATION_FREEZE_0); Thread.sleep(700)
        val pkg = GameApps.pkgOf(ctx, "efootball")!!
        fun fg() = try { Bridge.svc?.auto("fg") } catch (e: Throwable) { "$e" }
        shot("a5_after_play", GameActivity::class.java, "efootball") {
            tap("Chơi", 6000); put("bấm Chơi: đang mở=${fg()} cần=$pkg map=${Bridge.running}"); save("a4_play")
        }
        // Tự bật khi mở game, thoát thì tắt
        try { Bridge.svc?.stop() } catch (_: Throwable) {}; Bridge.running = false; AutoMap.activeId = null
        val home = android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME
        ins.uiAutomation.performGlobalAction(home); Thread.sleep(2500); AutoMap.set(ctx, "efootball", true); Thread.sleep(2500)
        put("tự bật, chưa mở game: đang mở=${fg()} map=${Bridge.running}")
        ctx.startActivity(ctx.packageManager.getLaunchIntentForPackage(pkg)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); Thread.sleep(7000)
        put("tự bật, đã mở game: đang mở=${fg()} map=${Bridge.running}"); save("a6_automap")
        ins.uiAutomation.performGlobalAction(home); Thread.sleep(6000)
        put("tự bật, đã thoát game: đang mở=${fg()} map=${Bridge.running}"); AutoMap.set(ctx, "efootball", false)
        put("nhật ký:\n" + try { Bridge.svc?.log?.takeLast(1500) } catch (e: Throwable) { "$e" })
        try { Bridge.svc?.destroy() } catch (_: Throwable) {}; Bridge.svc = null
    }

    private fun android.view.MotionEvent.getRawXCompat(i: Int) = if (android.os.Build.VERSION.SDK_INT >= 29) getRawX(i) else getX(i)
    private fun android.view.MotionEvent.getRawYCompat(i: Int) = if (android.os.Build.VERSION.SDK_INT >= 29) getRawY(i) else getY(i)

    /** Vài màn chính ở cỡ màn / cỡ chữ khác; tiền tố tên lấy từ tham số "tag". */
    @Test fun d_sizes() {
        val g = InstrumentationRegistry.getArguments().getString("tag") ?: "x"
        Bridge.svc = Fake(); moreGames(); val pubg = ConfigStore.games(ctx)[1].id
        home("9${g}_1home"); home("9${g}_2games", 1); home("9${g}_3settings", 2)
        shot("9${g}_4hub", GameActivity::class.java, pubg)
        shot("9${g}_5bindings", BindingsActivity::class.java)
        home("9${g}_6template", 1) { tap("Thêm"); tap("Tự đặt tên"); tap("Tiếp", 1200) }
        shot("9${g}_7intro", IntroActivity::class.java)
        Bridge.svc = null; asleep { home("9${g}_0sleep") }
    }

    companion object { @Volatile var GAME = ""; @Volatile var STATE = "{}"; @Volatile var STATUS = "Đang tắt" }
}

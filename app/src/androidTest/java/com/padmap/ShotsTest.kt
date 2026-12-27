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
        override fun auto(cmd: String?) = when (cmd) { "fg" -> GAME; "state" -> STATE; "status" -> STATUS; "shot" -> screenB64(); else -> "Đang tắt" }
    }

    @Before fun seed() {
        prefs.edit().clear()
            .putBoolean("introSeen", true).putBoolean("coachOff", true).putBoolean("termsOk", true).putBoolean("askedOverlay", true)
            .putLong("updAt", System.currentTimeMillis()).putInt("theme", 0).putInt("newsSeen", 99).putBoolean("gameAdv", true).commit()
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

    private fun scrollAll(y: Int) { ins.runOnMainSync { for (r in roots()) { fun go(v: View) { if (v is ScrollView && v.isShown) v.scrollTo(0, y) else if (v is ViewGroup) for (i in 0 until v.childCount) go(v.getChildAt(i)) }; go(r) } }; Thread.sleep(300) }

    private fun tapExact(t: String, wait: Long = 700) {
        fun go(v: View): View? { if (v is TextView && v.isShown && v.text.toString() == t) return v; if (v is ViewGroup) for (i in 0 until v.childCount) go(v.getChildAt(i))?.let { return it }; return null }
        ins.runOnMainSync { var x: View? = roots().asReversed().firstNotNullOfOrNull { go(it) }; while (x != null && !x.isClickable) x = x.parent as? View; x?.performClick() ?: put2("không thấy đúng chữ: $t") }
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
        prefs.edit().putString("updJson", "{\"build\":9999,\"name\":\"0.99\",\"notes\":\"Sửa chọc khe ra sút trên màn 20:9.\",\"url\":\"https://example.com/a.apk\"}").commit(); if (!Cloud.on) home("17_home_update"); prefs.edit().remove("updJson").commit()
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

    /** Giữ thẻ (chưa nhả tay): menu phải hiện; kéo tiếp thì menu đóng và thẻ đi theo tay. */
    private fun holdMenu(id: String) {
        val v = byTag("game:$id") ?: return; val (x, y) = center(v); val t = android.os.SystemClock.uptimeMillis()
        touch(0, x, y, t); Thread.sleep(330); save("f01_hold_a_lift"); Thread.sleep(750); save("f01_hold_b_menu")
        put2("menu hiện khi chưa nhả tay: ${roots().any { find(it, "Đưa ra màn hình chính") != null }}")
        for (k in 1..12) { touch(2, x - k * 24f, y + k * 30f, t); Thread.sleep(16) }
        Thread.sleep(500); save("f01_hold_c_dragafter"); put2("kéo tiếp thì menu đóng: ${roots().none { find(it, "Đưa ra màn hình chính") != null }}")
        touch(1, x - 288f, y + 360f, t); Thread.sleep(600); put2("thứ tự sau khi thả: ${ConfigStore.games(ctx).map { it.name }}")
        // Giữ rồi nhả: menu vẫn mở, bấm Xóa ra hộp hỏi
        val w = byTag("game:$id") ?: return; val (a, b) = center(w); val t2 = android.os.SystemClock.uptimeMillis()
        touch(0, a, b, t2); Thread.sleep(900); touch(1, a, b, t2); Thread.sleep(400); put2("nhả tay menu vẫn còn: ${roots().any { find(it, "Đưa ra màn hình chính") != null }}")
        tap("Xóa", 60); for (k in 0..4) { save("f01_hold_d_next$k") }
    }
    /** Mỗi bài chạy trong một tiến trình riêng nên ghi nối vào chung một tệp. */
    private fun put2(s: String) = File(out, "new.txt").appendText(s + "\n")

    private fun cfgOf(id: String, f: (org.json.JSONObject) -> Unit) { val old = ConfigStore.activeId(ctx); ConfigStore.setActive(ctx, id); val c = ConfigStore.load(ctx); f(c); ConfigStore.save(ctx, c); ConfigStore.setActive(ctx, old) }
    private fun step(k: String, h: Int, n: Int) = org.json.JSONObject().put("k", k).put("hold", h).put("next", n)

    /** Các màn và tính năng mới của bản này. */
    @Test fun f_new() {
        Bridge.svc = Fake(); moreGames(); val pubg = ConfigStore.games(ctx)[1].id
        home("f01_hold_z", 1) { holdMenu(pubg) }
        home("f02_home") ; home("f02_settings", 2) { scroll(it, 900) }
        home("f03_news", 2) { scroll(it, 5000); tap("Có gì mới", 900) }
        home("f03_tile", 2) { scroll(it, 900); tap("Ô bật nhanh", 1500) }
        ins.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); Thread.sleep(700) // đóng hộp mời thêm ô của hệ thống
        home("f02_shelf_hold") { val v = byDescStart("Liên Quân") ?: return@home; val (x, y) = center(v); val t = android.os.SystemClock.uptimeMillis(); touch(0, x, y, t); Thread.sleep(1100); put2("giữ thẻ ở Trang chủ cũng ra menu: ${roots().any { find(it, "Đổi tên") != null }}"); touch(1, x, y, t); Thread.sleep(300) }
        shot("f04_hub", GameActivity::class.java, "efootball") { scroll(it, 700) }
        shot("f04_display", GameActivity::class.java, "efootball") { prefs.edit().putBoolean("labels", true).commit(); tap("Hiển thị khi chơi") }
        prefs.edit().putBoolean("labels", false).commit()
        ConfigStore.setActive(ctx, "efootball")
        shot("f05_chart_efb", KeyChartActivity::class.java); theme(1); shot("f05_chart_light", KeyChartActivity::class.java); theme(0)
        ConfigStore.setActive(ctx, pubg); shot("f05_chart_pubg", KeyChartActivity::class.java); ConfigStore.setActive(ctx, "efootball")
        ins.runOnMainSync { val c = ConfigStore.load(ctx); val b = KeyChart.bitmap(android.view.ContextThemeWrapper(ctx, R.style.PadMap), c, "normal")
            File(out, "f05_chart_image.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        // Kiểu bấm và macro
        shot("f06_bind", BindingsActivity::class.java)
        shot("f06_bind_add", BindingsActivity::class.java) { tap("Thêm thao tác") }
        shot("f07_edit_turbo", BindingsActivity::class.java) { tap("Vuốt lên"); tap("Liên tục"); ins.runOnMainSync { roots().last().findViewWithTag<View>("x"); fun go(v: View) { if (v is ScrollView && v.isShown) v.scrollTo(0, 900) else if (v is ViewGroup) for (i in 0 until v.childCount) go(v.getChildAt(i)) }; go(roots().last()) }; Thread.sleep(300) }
        var mid = ""; cfgOf("efootball") { c -> mid = "mtest"; ConfigStore.actions(c).put(org.json.JSONObject().put("id", mid).put("name", "Rê rồi sút").put("group", "Macro").put("custom", true).put("mode", "normal").put("dir", "macro").put("repeat", "once")
            .put("combos", org.json.JSONArray(listOf("r3"))).put("steps", org.json.JSONArray(listOf(step("rs:right", 80, 240), step("rs:up-left", 80, 300), step("rb+a", 60, 160), step("rt", 600, 380), step("b", 220, 320))))) }
        shot("f08_macro", MacroActivity::class.java, mid); theme(1); shot("f08_macro_light", MacroActivity::class.java, mid); theme(0)
        shot("f08_macro_step", MacroActivity::class.java, mid) { tap("Skill"); tap("Bước", 200); tap("Rê", 200); ins.runOnMainSync { }; tap("Chuyền", 900) }
        shot("f08_macro_kind", MacroActivity::class.java, mid) { tap("Thêm bước", 900) }
        shot("f08_macro_rec", MacroActivity::class.java, mid) { tap("Ghi lại", 900); tap("Ghi lại", 1200) }
        cfgOf("efootball") { c -> val a = ConfigStore.actions(c); for (i in 0 until a.length()) if (a.getJSONObject(i).optString("id") == mid) a.getJSONObject(i).put("steps", org.json.JSONArray()).put("combos", org.json.JSONArray()) }
        shot("f08_macro_empty", MacroActivity::class.java, mid)
        // Ghi macro bằng tín hiệu tay cầm giả: A, RB+A, gạt cần phải sang phải rồi xoay xuống, RB bấm riêng
        shot("f08_macro_recorded", MacroActivity::class.java, mid) {
            tapExact("Ghi", 900); fun k(c: Int, d: Boolean) = padKey(c, d)
            k(96, true); Thread.sleep(80); k(96, false); Thread.sleep(200)
            k(103, true); Thread.sleep(60); k(96, true); Thread.sleep(120); k(96, false); Thread.sleep(30); k(103, false); Thread.sleep(150)
            stick(.95f, 0f); Thread.sleep(120); stick(.68f, .68f); Thread.sleep(60); stick(0f, .95f); Thread.sleep(120); stick(0f, 0f); Thread.sleep(200)
            k(103, true); Thread.sleep(70); k(103, false); Thread.sleep(200); save("f08_macro_recording")
            tapExact("Xong", 900)
        }
        cfgOf("efootball") { c -> val a = ConfigStore.actions(c); for (i in 0 until a.length()) if (a.getJSONObject(i).optString("id") == mid) put2("macro ghi được: ${a.getJSONObject(i).opt("steps")}\n  (cần: a, rb+a, rs:right, rs:down-right, rs:down, rb)") }
        shot("f09_edit_from_chart", KeyChartActivity::class.java) { tap("Chọc khe", 1500) }
        shot("f05_chart_press_a", KeyChartActivity::class.java) { padKey(96, true); Thread.sleep(80); padKey(96, false); Thread.sleep(500) }
        shot("f05_chart_press_l3", KeyChartActivity::class.java) { padKey(106, true); Thread.sleep(80); padKey(106, false); Thread.sleep(500) }
        shot("f05_chart_assign", KeyChartActivity::class.java) { padKey(106, true); Thread.sleep(80); padKey(106, false); Thread.sleep(400); tapExact("Gán", 900) }
        shot("f09_bind_macro", BindingsActivity::class.java) { scroll(it, 5000) }
        // Ký hiệu theo hãng
        for ((n, s) in listOf("ps" to 1, "nin" to 2)) { PadLabel.setPref(ctx, s); shot("f10_test_$n", PadTestActivity::class.java); shot("f10_bind_$n", BindingsActivity::class.java); shot("f10_chart_$n", KeyChartActivity::class.java) }
        PadLabel.setPref(ctx, -1)
        shot("f10_test", PadTestActivity::class.java) { scroll(it, 500) }; shot("f10_label", PadTestActivity::class.java) { tap("Ký hiệu nút") }
        shot("f10_fix", PadTestActivity::class.java) { tap("Nút sáng sai chỗ") }
        shot("f11_sens", SensitivityActivity::class.java) { scroll(it, 900) }
        overlayNew()
    }

    /** Trên game: nhãn nút, tên layout, menu mới, bảng phím, kính lúp, kiểu bấm lần lượt. */
    private fun overlayNew() {
        GAME = GameApps.pkgOf(ctx, "efootball")!!; ConfigStore.setActive(ctx, "efootball")
        cfgOf("efootball") { c -> val a = ConfigStore.actions(c); for (i in 0 until a.length()) a.getJSONObject(i).let { if (it.optString("at") == "through" && it.optString("dir") == "tap" && it.optString("mode") == "normal") Press.set(c, it, "seq") } }
        land(); prefs.edit().putBoolean("labels", true).commit()
        home("f20_end") {
            Bridge.running = true; match(it)
            ctx.startForegroundService(Intent(ctx, OverlayService::class.java).setAction(OverlayService.ACTION_EDIT)); Thread.sleep(2200)
            OverlayService.callback.onLayout("normal", "Đá thường"); Thread.sleep(700); save("f21_labels")
            OverlayService.callback.onLayout("corner", "Phạt góc"); Thread.sleep(350); save("f22_layout_chip"); Thread.sleep(1500)
            OverlayService.callback.onLayout("normal", "Đá thường"); Thread.sleep(1700)
            val f = roots().firstNotNullOfOrNull { byDesc(it, "Menu PadMap") } ?: return@home; val (x, y) = center(f); tapAt(x, y); save("f23_menu")
            tap("Bảng phím", 900); save("f24_chart"); tap("Phạt góc", 500); save("f24_chart2")
            ins.runOnMainSync { roots().firstNotNullOfOrNull { byDesc(it, "Đóng bảng phím") }?.performClick() }; Thread.sleep(400)
            tapAt(x, y); tap("Sửa vị trí nút", 2200); save("f25_editor")
            val p = ConfigStore.fitPos(ctx, ConfigStore.load(ctx)).getJSONArray("pass"); val px = p.getDouble(0).toFloat() * 2340f; val py = p.getDouble(1).toFloat() * 1080f
            val t = android.os.SystemClock.uptimeMillis(); touch(0, px, py, t); for (k in 1..15) { touch(2, px - k * 9f, py - k * 7f, t); Thread.sleep(16) }; Thread.sleep(300); save("f26_loupe"); touch(1, px - 135f, py - 105f, t); Thread.sleep(500)
            save("f27_moved"); ins.runOnMainSync { roots().firstNotNullOfOrNull { byDesc(it, "Hoàn tác") }?.performClick() }; Thread.sleep(500); save("f28_undo")
            val q = ConfigStore.fitPos(ctx, ConfigStore.load(ctx)).getJSONArray("through"); tapAt(q.getDouble(0).toFloat() * 2340f, q.getDouble(1).toFloat() * 1080f); tap("Kiểu bấm", 700); scrollAll(520); save("f29_press"); scrollAll(980); save("f29_press2")
            ins.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BUTTON_B); Thread.sleep(600); save("f30_padjump")
            // Vẽ đường vuốt cho nút Sút
            scrollAll(4000); tap("Vẽ đường vuốt", 700); save("f31_draw")
            val t3 = android.os.SystemClock.uptimeMillis(); touch(0, 900f, 760f, t3); for (k in 1..24) { val r = k / 24.0; touch(2, (900 + 420 * r).toFloat(), (760 - 330 * Math.sin(r * Math.PI)).toFloat(), t3); Thread.sleep(14) }; save("f32_drawing"); touch(1, 1320f, 760f, t3); Thread.sleep(700); save("f33_drawn")
            padKey(106, true); Thread.sleep(80); padKey(106, false); Thread.sleep(700); save("f34_assigned")
            ctx.startService(Intent(ctx, OverlayService::class.java).setAction(OverlayService.ACTION_CLOSE_EDITOR)); Thread.sleep(700)
        }
        ctx.stopService(Intent(ctx, OverlayService::class.java)); prefs.edit().putBoolean("labels", false).commit(); Bridge.running = false
        ins.uiAutomation.setRotation(android.app.UiAutomation.ROTATION_FREEZE_0); Thread.sleep(700)
    }

    /**
     * Động cơ thật với tay cầm của nhiều hãng (pads/make.py): mỗi tay cầm ảo bấm cùng một bài theo VỊ TRÍ nút,
     * PadMap phải chạm cùng một chuỗi chỗ dù mã nút của từng hãng khác nhau.
     */
    @Test fun g_engine() {
        val log = StringBuilder(); fun put(s: String) { log.append(s).append('\n'); File(out, "engine.txt").writeText(log.toString()) }
        val g = ConfigStore.addGame(ctx, "Thử động cơ", Config.blank()); ConfigStore.setActive(ctx, g.id)
        val c = ConfigStore.load(ctx); val pos = c.getJSONObject("pos"); val acts = ConfigStore.actions(c)
        fun xy(k: String, x: Double, y: Double) = pos.put(k, org.json.JSONArray(listOf(x, y)))
        fun act(id: String, combo: String, x: Double, y: Double, f: org.json.JSONObject.() -> Unit = {}) { xy(id, x, y); acts.put(org.json.JSONObject().put("id", id).put("name", id).put("mode", "all").put("at", id).put("dir", "tap").put("combos", org.json.JSONArray(listOf(combo))).apply(f)) }
        act("c1", "a", .20, .30); act("c2", "b", .35, .30) { put("press", "turbo"); put("rate", 10) }; act("c3", "x", .50, .30) { put("press", "toggle") }
        act("c4", "y", .65, .30) { put("press", "multi"); put("count", 3); put("gap", 90) }
        xy("c5b", .30, .60); xy("c5c", .40, .60); act("c5", "lb", .20, .60) { put("press", "seq"); put("seq", org.json.JSONArray(listOf("c5b", "c5c"))) }
        act("c6", "lt", .80, .30); xy("c7", .70, .60); acts.put(org.json.JSONObject().put("id", "c7").put("name", "cam").put("mode", "all").put("at", "c7").put("dir", "look").put("dist", .3))
        acts.put(org.json.JSONObject().put("id", "m1").put("name", "macro").put("mode", "all").put("dir", "macro").put("repeat", "once").put("combos", org.json.JSONArray(listOf("rb")))
            .put("steps", org.json.JSONArray(listOf(step("a", 60, 160), step("ls:right", 300, 400), step("a", 60, 160), step("r3", 60, 400)))))
        act("c8", "r3", .45, .80) { put("dir", "path"); put("path", org.json.JSONArray("[[0,0,0],[0.05,-0.08,100],[0.1,0,200]]")) }
        ConfigStore.save(ctx, c)
        fun sh(s: String) = android.os.ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(s)).use { it.readBytes().toString(Charsets.UTF_8) }
        val pads = sh("ls /data/local/tmp/pads").split(Regex("\\s+")).filter { it.endsWith(".json") }.sorted(); put("tay cầm: $pads")
        // Bảng phím của máy thiếu gần hết dòng: vẫn phải đủ nút và trục
        val poor = PadProfile.build("thiếu", intArrayOf(5, 0x3537, 0x1010, 1), "x.kl", "key 304 BUTTON_A\naxis 0x00 X\n", setOf(304, 305, 307, 308, 310, 311, 312, 313, 314, 315, 317, 318), setOf(0, 1, 2, 5, 9, 10, 16, 17)) { intArrayOf(0, 255, 0, 128) }
        val want = setOf("a", "b", "x", "y", "lb", "rb", "lt", "rt", "select", "start", "l3", "r3"); val wantAx = mapOf(0 to "lx", 1 to "ly", 2 to "rx", 5 to "ry", 9 to "rt", 10 to "lt", 16 to "hatx", 17 to "haty")
        put("  ${if (poor.buttons.values.toSet() == want && poor.axes == wantAx) "ĐẠT " else "HỎNG"} bảng phím thiếu dòng: ${poor.buttons} ${poor.axes}")
        land(); val touches = java.util.Collections.synchronizedList(ArrayList<Triple<Long, Int, Pair<Float, Float>>>())
        home("g_end") { a ->
            val s0 = System.currentTimeMillis(); while (Bridge.svc == null && System.currentTimeMillis() - s0 < 60000) Thread.sleep(300)
            put("kích hoạt: ${Bridge.svc != null} sau ${System.currentTimeMillis() - s0} ms, ${Starter.lastDiag}"); val sv = Bridge.svc ?: return@home
            put("màn ngang=${wide()}"); if (!wide()) return@home // màn dọc thì chỗ chạm tính sai hết, không có gì để so
            ins.runOnMainSync { a.setContentView(View(a).apply { setBackgroundColor(android.graphics.Color.BLACK); setOnTouchListener { v, e ->
                if (e.actionMasked != 2) { val i = e.actionIndex; touches.add(Triple(System.currentTimeMillis(), e.actionMasked, e.getRawXCompat(i) / v.width to e.getRawYCompat(i) / v.height)) }
                else for (i in 0 until e.pointerCount) touches.add(Triple(System.currentTimeMillis(), 2, e.getRawXCompat(i) / v.width to e.getRawYCompat(i) / v.height)); true } }); a.window.insetsController?.hide(android.view.WindowInsets.Type.systemBars()) }
            Thread.sleep(800)
            teach(sv, ::put, touches)
            for (p in pads) if (!p.startsWith("0_")) {
                ins.uiAutomation.executeShellCommand("uinput /data/local/tmp/pads/$p"); val t0 = System.currentTimeMillis(); Thread.sleep(3200)
                val info = try { org.json.JSONObject(sv.auto("pad")) } catch (e: Throwable) { put("$p: không đọc được hồ sơ $e"); Thread.sleep(13000); continue }
                put("\n=== $p  ${info.optString("name")} ${info.optString("key")} bảng=${info.optString("layout")}\n  nút ${info.opt("buttons")}\n  trục ${info.opt("axes")}")
                Bridge.running = true; val r = try { sv.start(ConfigStore.prepared(ctx)) } catch (e: Throwable) { "$e" }; put("  " + r.lines().take(3).joinToString(" | ")); touches.clear()
                Thread.sleep((t0 + 15_600 - System.currentTimeMillis()).coerceAtLeast(1000))
                try { sv.stop() } catch (_: Throwable) {}; Bridge.running = false
                val l = touches.toList(); val base = l.firstOrNull()?.first ?: 0
                fun near(x: Double, y: Double, q: Pair<Float, Float>) = Math.hypot(q.first - x, (q.second - y) * .5) < .02
                fun downs(x: Double, y: Double) = l.filter { (it.second == 0 || it.second == 5) && near(x, y, it.third) }
                fun ups(x: Double, y: Double) = l.filter { (it.second == 1 || it.second == 6) && near(x, y, it.third) }
                fun ok(n: String, v: Boolean, d: String) = put("  ${if (v) "ĐẠT " else "HỎNG"} $n: $d")
                ok("A thường + 2 lần trong macro", downs(.20, .30).size == 3, "${downs(.20, .30).size} lần")
                ok("turbo", downs(.35, .30).size in 6..8, "${downs(.35, .30).size} lần trong 0,7 giây")
                val d3 = downs(.50, .30); val u3 = ups(.50, .30); ok("bấm để giữ", d3.size == 1 && u3.size == 1 && u3[0].first - d3[0].first in 400..650, "giữ ${if (d3.isNotEmpty() && u3.isNotEmpty()) u3[0].first - d3[0].first else -1} ms")
                ok("nhiều lần", downs(.65, .30).size == 3, "${downs(.65, .30).size} lần")
                ok("lần lượt", listOf(.20, .30, .40).all { downs(it, .60).size == 1 }, "${listOf(.20, .30, .40).map { downs(it, .60).size }}")
                ok("cò trái", downs(.80, .30).size == 1, "${downs(.80, .30).size} lần")
                val look = l.filter { it.second == 2 && Math.abs(it.third.second - .60) < .05 && it.third.first > .71 }; ok("cần phải xoay camera", downs(.70, .60).isNotEmpty() && look.isNotEmpty(), "chạm ${downs(.70, .60).size}, kéo tới ${look.maxOfOrNull { it.third.first }}")
                val j = pos.getJSONArray("joystick"); val joy = l.filter { it.second == 2 && Math.abs(it.third.second - j.getDouble(1)) < .05 && it.third.first > j.getDouble(0) + .02 }; ok("macro gạt cần trái", joy.isNotEmpty(), "kéo tới ${joy.maxOfOrNull { it.third.first }}")
                val mid = l.filter { it.second == 2 && near(.50, .72, it.third) }; ok("vuốt theo đường vẽ", downs(.45, .80).size == 1 && mid.isNotEmpty() && ups(.55, .80).size == 1, "chạm ${downs(.45, .80).size}, qua đỉnh ${mid.size}, nhả đúng chỗ ${ups(.55, .80).size}")
                ok("nhả hết ngón", l.lastOrNull()?.second == 1, "cuối cùng ${l.lastOrNull()?.second}")
                put("  chuỗi: " + l.filter { it.second != 2 }.joinToString(" ") { "%.2f%s(%.2f,%.2f)".format((it.first - base) / 1000f, if (it.second == 0 || it.second == 5) "↓" else "↑", it.third.first, it.third.second) })
                Thread.sleep((t0 + 17_500 - System.currentTimeMillis()).coerceAtLeast(500))
            }
            // Đang giữ khóa một nút mà thoát ra màn hình chính: phải tự nhả
            ins.uiAutomation.executeShellCommand("uinput /data/local/tmp/pads/0_guard.json"); val g0 = System.currentTimeMillis(); Thread.sleep(3200)
            Bridge.running = true; sv.start(ConfigStore.prepared(ctx)); touches.clear(); Thread.sleep((g0 + 9_500 - System.currentTimeMillis()).coerceAtLeast(500))
            put("\nrời game khi đang giữ khóa: chạm ${touches.count { it.second == 0 }}, nhả ${touches.count { it.second == 1 }} (cần 1 và 0)")
            ins.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME); Thread.sleep(5000)
            put("  ${if (sv.log.contains("Rời game")) "ĐẠT " else "HỎNG"} ra màn hình chính thì tự nhả"); sv.stop(); Bridge.running = false
            put("\nnhật ký:\n" + try { sv.log.takeLast(1200) } catch (e: Throwable) { "$e" })
        }
        try { Bridge.svc?.destroy() } catch (_: Throwable) {}; Bridge.svc = null
        ins.uiAutomation.setRotation(android.app.UiAutomation.ROTATION_FREEZE_0); Thread.sleep(500)
    }

    /** Dạy lại nút: phần nền phải nghe đúng nút và cò, bộ phím phải theo mã mới. */
    private fun teach(sv: IMapperService, put: (String) -> Unit, touches: MutableList<Triple<Long, Int, Pair<Float, Float>>>) {
        ins.uiAutomation.executeShellCommand("uinput /data/local/tmp/pads/0_teach.json"); val t0 = System.currentTimeMillis(); Thread.sleep(4500)
        val info = org.json.JSONObject(sv.auto("pad")); val a = sv.auto("padwait 6000"); val b = sv.auto("padwait 6000")
        put("dạy lại nút: nghe được \"$a\" và \"$b\" (cần: key 304, abs 10 +)")
        PadCal.teach(ctx, info, "a", "key 305"); PadCal.teach(ctx, info, "rt", b)
        put("  đã nhớ: ${PadCal.all(ctx)}")
        touches.clear(); Bridge.running = true; sv.start(ConfigStore.prepared(ctx)); Thread.sleep((t0 + 17_000 - System.currentTimeMillis()).coerceAtLeast(500)); sv.stop(); Bridge.running = false
        put("  bấm mã 305 sau khi dạy là A: chạm ${touches.filter { it.second == 0 }.map { "%.2f,%.2f".format(it.third.first, it.third.second) }} (cần 0.20,0.30)")
        PadCal.clear(ctx, info.getString("key")); Thread.sleep(3000)
    }

    private fun padKey(code: Int, down: Boolean) { val t = android.os.SystemClock.uptimeMillis()
        ins.uiAutomation.injectInputEvent(android.view.KeyEvent(t, t, if (down) 0 else 1, code, 0, 0, 5, 0, 0, android.view.InputDevice.SOURCE_GAMEPAD), true) }
    private fun stick(x: Float, y: Float) { val t = android.os.SystemClock.uptimeMillis()
        val p = android.view.MotionEvent.PointerProperties().apply { id = 0 }; val c = android.view.MotionEvent.PointerCoords().apply { setAxisValue(android.view.MotionEvent.AXIS_Z, x); setAxisValue(android.view.MotionEvent.AXIS_RZ, y) }
        val e = android.view.MotionEvent.obtain(t, t, 2, 1, arrayOf(p), arrayOf(c), 0, 0, 1f, 1f, 5, 0, android.view.InputDevice.SOURCE_JOYSTICK, 0); ins.uiAutomation.injectInputEvent(e, true); e.recycle() }

    private fun byDescStart(t: String): View? = roots().asReversed().firstNotNullOfOrNull { r -> fun go(v: View): View? { if (v.isShown && v.contentDescription?.startsWith(t) == true) return v; if (v is ViewGroup) for (i in 0 until v.childCount) go(v.getChildAt(i))?.let { return it }; return null }; go(r) }

    private fun cmd(s: String) = android.os.ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(s)).use { it.readBytes().toString(Charsets.UTF_8) }
    private fun wide(): Boolean { val p = android.graphics.Point(); @Suppress("DEPRECATION") (ctx.getSystemService(Context.DISPLAY_SERVICE) as android.hardware.display.DisplayManager).getDisplay(0).getRealSize(p); return p.x > p.y }

    /** Ép cỡ màn nằm ngang, dùng khi máy ảo tự trả chiều xoay về dọc (DisplayRotationReversionController sau khi qua màn hình chính). */
    private fun forceWide() { cmd("cmd window user-rotation lock 0"); cmd("wm size 2340x1080"); Thread.sleep(3000) }

    /** Xoay ngang. Máy ảo có lúc kẹt màn dọc (sau khi đổi cỡ màn): khi đó ép luôn cỡ màn nằm ngang, shots.sh trả lại sau mỗi bài. */
    private fun land() {
        for (i in 0 until 2) {
            ins.uiAutomation.setRotation(android.app.UiAutomation.ROTATION_FREEZE_90); Thread.sleep(700); if (wide()) return
            cmd("cmd window user-rotation lock 1"); Thread.sleep(900); if (wide()) return
        }
        // Màn hình chính của máy ảo chỉ chạy dọc: mở thử một màn của app rồi mới kết luận là kẹt
        val a = ins.startActivitySync(Intent(ctx, GuideActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        for (i in 0 until 8) { Thread.sleep(400); if (wide()) break }
        if (!wide()) {
            val f = File(out, "rotation.txt"); f.appendText(cmd("dumpsys window displays").lines().filter { "otation" in it || "rientation" in it }.joinToString("\n") + "\n")
            forceWide(); f.appendText("ép cỡ màn nằm ngang: ${wide()}\n\n")
        }
        ins.runOnMainSync { a.finish() }; Thread.sleep(500)
    }

    /**
     * Chạy thật từ đầu tới cuối: app tự kích hoạt qua ADB của máy ảo (kể cả khi phần chạy nền cũ còn giữ cổng
     * với mã khác, như lúc cài lại app), tay cầm ảo tự bấm (pad_loop.json),
     * bấm nút Bắt đầu trên giao diện rồi ghi lại mọi chỗ PadMap chạm xuống màn hình.
     */
    @Test fun e_real() {
        val log = StringBuilder(); fun put(s: String) { log.append(s).append('\n'); File(out, "real.txt").writeText(log.toString()) }
        // Tay cầm ảo tự bấm bắt đầu sau 27 giây, lúc đó màn trận đấu đã hiện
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
            Thread.sleep((padAt + 35_000 - System.currentTimeMillis()).coerceAtLeast(3000))
            put("chạm nhận được khi đang chạy: ${touches.size} (màn ngang=${wide()})"); touches.filter { !it.startsWith("2") }.take(40).forEach { put("  $it") }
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
        val h0 = System.currentTimeMillis(); ins.uiAutomation.performGlobalAction(home); val seen = ArrayList<String>()
        while (System.currentTimeMillis() - h0 < 12_000) { val f = fg().orEmpty(); if (seen.lastOrNull()?.endsWith(f) != true) seen.add("${System.currentTimeMillis() - h0}ms $f"); Thread.sleep(300) }
        put("sau khi bấm Home, app trên cùng lần lượt: $seen")
        AutoMap.set(ctx, "efootball", true); Thread.sleep(2500)
        put("tự bật, chưa mở game: đang mở=${fg()} map=${Bridge.running}")
        ctx.startActivity(ctx.packageManager.getLaunchIntentForPackage(pkg)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); Thread.sleep(7000)
        put("tự bật, đã mở game: đang mở=${fg()} map=${Bridge.running}"); save("a6_automap")
        ins.uiAutomation.performGlobalAction(home); Thread.sleep(6000)
        put("tự bật, đã thoát game: đang mở=${fg()} map=${Bridge.running}"); AutoMap.set(ctx, "efootball", false)
        // Bật tên nút trên một app khác đang nằm ngang: lớp phủ không được làm Android chặn chạm (máy chặn khi lớp phủ đậm từ 80%).
        // Hai lớp phủ đặc chồng nhau là để biết phép thử có tác dụng (một lớp thì Android tự hạ xuống 80%)
        // Không dùng app Cài đặt: nó tự giấu mọi lớp phủ. Cần app chạy được màn ngang
        for (p in listOf("com.google.android.deskclock", "com.google.android.contacts", "com.android.chrome", "com.google.android.documentsui")) {
            val go = ctx.packageManager.getLaunchIntentForPackage(p) ?: continue
            GameApps.setPkg(ctx, "efootball", p); ctx.startActivity(go.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); Thread.sleep(2500)
            if (!wide()) { ins.uiAutomation.setRotation(android.app.UiAutomation.ROTATION_FREEZE_90); Thread.sleep(2000) }
            if (!wide()) forceWide()
            put("thử lớp nhãn trên $p: màn ngang=${wide()}"); if (wide()) break
        }
        val on = MapSwitch.on(ctx); Thread.sleep(1500)
        fun blocked() = cmd("logcat -d -s InputDispatcher").lines().count { "untrusted touch" in it }
        fun taps() { for (i in 0 until 5) tapAt(2340f * .6f, 1080f * .55f, 250) }
        val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager; val thick = listOf(View(ctx), View(ctx)); val b0 = blocked()
        ins.runOnMainSync { for (v in thick) wm.addView(v, android.view.WindowManager.LayoutParams(-1, -1, android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, android.graphics.PixelFormat.TRANSLUCENT)) }
        Thread.sleep(700); taps(); val b1 = blocked(); ins.runOnMainSync { for (v in thick) wm.removeView(v) }; Thread.sleep(500)
        val b2 = blocked(); ins.runOnMainSync { OverlayService.instance?.hud?.setLabels(true) }; Thread.sleep(2200); save("a7_labels"); taps(); val b3 = blocked()
        put("chạm bị Android chặn: lớp phủ đặc ${b1 - b0} (cần > 0), tên nút ${b3 - b2} (cần 0), đang mở=${fg()} map=${Bridge.running} $on màn ngang=${wide()}")
        ins.runOnMainSync { OverlayService.instance?.hud?.setLabels(false) }
        put("nhật ký:\n" + try { Bridge.svc?.log?.takeLast(1500) } catch (e: Throwable) { "$e" })
        try { Bridge.svc?.destroy() } catch (_: Throwable) {}; Bridge.svc = null
    }

    private fun check(b: Boolean, s: String) = put2("  ${if (b) "ĐẠT " else "HỎNG"} $s")
    private fun desc(t: String, wait: Long = 700) { ins.runOnMainSync { roots().asReversed().firstNotNullOfOrNull { byDesc(it, t) }?.performClick() ?: put2("không thấy nút: $t") }; Thread.sleep(wait) }
    private fun shown(t: String) = roots().any { find(it, t) != null }

    /** Bộ phím dựng sẵn cho FC Mobile: thêm tay, tự thêm khi máy có game, cảnh báo trước lần chơi đầu, các màn của trò này. */
    @Test fun h_ready() {
        Bridge.svc = Fake(); val pk = pkgs(); val p = Ready.LIST[0]
        home("h01_add", 1) { tap("Thêm") }
        put2("== h_ready")
        home("h02_warn", 1) { tap("Thêm"); tap("FC Mobile, có sẵn", 2200) }
        home("h03_hub_nogame", 1) { tap("Thêm"); tap("FC Mobile, có sẵn", 1500); tap("Tôi hiểu"); tapExact("Vẫn thêm", 5000) }
        val g = ConfigStore.games(ctx).firstOrNull { it.name == "FC Mobile" }
        check(g != null && ConfigStore.games(ctx)[1].id == g.id && GameApps.pkgOf(ctx, g.id) == null, "thêm khi máy chưa cài game: ${ConfigStore.games(ctx).map { it.name }}")
        check(Ready.missing(ctx).isEmpty(), "đã có rồi thì không mời thêm nữa"); check(Ready.sync(ctx).isEmpty(), "máy không có FC Mobile thì không tự thêm")
        // Máy có game: app khác đóng vai FC Mobile. Cài sau khi đã thêm thì gắn vào trò cũ, không đẻ thêm trò
        val fake = listOf(Ready.Preset("fcmobile", "FC Mobile", listOf(pk[3] to "FC Mobile")))
        check(Ready.sync(ctx, fake).isEmpty() && g != null && GameApps.pkgOf(ctx, g.id) == pk[3] && ConfigStore.games(ctx).size == 2, "cài game sau: gắn vào trò đã có, ${ConfigStore.games(ctx).map { it.name }}")
        if (g != null) ConfigStore.deleteGame(ctx, g.id)
        check(Ready.sync(ctx, fake).isEmpty() && ConfigStore.games(ctx).size == 1, "đã xóa thì không tự thêm lại"); prefs.edit().remove("ready_${pk[3]}").commit()
        check(Ready.sync(ctx, fake) == listOf("FC Mobile") && ConfigStore.games(ctx).size == 2, "máy có sẵn game thì tự thêm")
        val f = ConfigStore.games(ctx)[1]; ConfigStore.setActive(ctx, "efootball"); art(f.id, 0xFF0A2A3C.toInt(), 0xFF38E8B0.toInt(), 0xFF1257C9.toInt())
        prefs.edit().putBoolean("gameAdv", true).commit(); shot("h03_automap", GameActivity::class.java, f.id) { put2("  (h03 gameAdv=${prefs.getBoolean("gameAdv", false)} thấy=${shown("Hiển thị khi chơi")} pkg=${GameApps.pkgOf(ctx, f.id)})"); if (!shown("Hiển thị khi chơi")) { ins.runOnMainSync { it.window.decorView.findViewWithTag<View>("c:adv")?.performClick() }; Thread.sleep(600); put2("mở phần nâng cao: ${shown("Hiển thị khi chơi")}") }; scroll(it, 1400); tap("Tự bật khi mở game", 1500); put2("  (h03 sau khi bấm: bật=${AutoMap.isOn(ctx, f.id)} hộp=${shown("Tôi hiểu")} ${shown("chống gian lận")})"); check(shown("có chống gian lận") && !AutoMap.isOn(ctx, f.id), "bật Tự bật cũng hỏi trước") }
        home("h04_home"); theme(1); home("h04_home_light"); theme(0); home("h05_games", 1)
        home("h03_games_nogame", 1) { val n = Ready.add(ctx, Ready.Preset("fcmobile", "FC Mobile", emptyList()), null); ins.runOnMainSync { it.recreate() }; Thread.sleep(1800); save("h03_games_nogame2"); ConfigStore.deleteGame(ctx, n.id) }
        ConfigStore.setActive(ctx, "efootball")
        home("h06_gate", 1) { startPlay(it, f.id); check(shown("có chống gian lận"), "bấm Chơi lần đầu thì hỏi trước"); check(!Bridge.running && ConfigStore.activeId(ctx) == "efootball", "chưa đồng ý thì chưa chạy") }
        shot("h07_hub", GameActivity::class.java, f.id); shot("h07_hub_end", GameActivity::class.java, f.id) { scroll(it, 5000) }
        ConfigStore.setActive(ctx, f.id)
        shot("h08_bind", BindingsActivity::class.java); shot("h08_bind_mid", BindingsActivity::class.java) { scroll(it, 1700) }; shot("h08_bind_end", BindingsActivity::class.java) { scroll(it, 9000) }
        shot("h08_bind_edit", BindingsActivity::class.java) { tap("Sút cứa lòng") }
        shot("h09_chart", KeyChartActivity::class.java); theme(1); shot("h09_chart_light", KeyChartActivity::class.java); theme(0); shot("h09_chart_b", KeyChartActivity::class.java) { padKey(97, true); Thread.sleep(80); padKey(97, false); Thread.sleep(500) }
        ins.runOnMainSync { File(out, "h09_chart_image.png").outputStream().use { KeyChart.bitmap(android.view.ContextThemeWrapper(ctx, R.style.PadMap), ConfigStore.load(ctx), "normal").compress(Bitmap.CompressFormat.PNG, 100, it) } }
        shot("h10_sens", SensitivityActivity::class.java); shot("h10_sens_end", SensitivityActivity::class.java) { scroll(it, 9000) }
        home("h11_dls", 1) { a -> ins.runOnMainSync { Ready.confirm(a, "com.firsttouchgames.dls7", "Dream League Soccer 2026") { put2("  HỎNG chưa bấm mà đã thêm") } }; Thread.sleep(900) }
        home("h12_news", 2) { scroll(it, 5000); tap("Có gì mới", 900) }
        home("h13_templates", 1) { tap("Thêm"); tap("Tự đặt tên"); ins.runOnMainSync { (roots().last().findFocus() as? TextView)?.text = "FC Mobile 2" }; tap("Tiếp", 1200) }
    }
    private fun startPlay(a: Activity, id: String) { ins.runOnMainSync { a.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra("act", "play").putExtra("game", id)) }; Thread.sleep(1500) }

    /** Đặt nút nhanh trên cảnh trận bóng giả: chạm vào từng chỗ, lùi lại, lưu, rồi so với chỗ đã chạm. */
    @Test fun h_quick() {
        put2("== h_quick")
        Bridge.svc = Fake(); val pk = pkgs()[3]; val g = Ready.add(ctx, Ready.LIST[0], pk, asked = true); GAME = pk; ConfigStore.setActive(ctx, g.id); land()
        val want = listOf("joystick" to (.170 to .700), "pass" to (.760 to .800), "shoot" to (.925 to .520), "through" to (.835 to .585), "dash" to (.880 to .860))
        home("h29_end") {
            Bridge.running = true; match(it); if (!wide()) { put2("  (máy ảo trả về màn dọc, ép nằm ngang)"); forceWide(); match(it) }
            ctx.startForegroundService(Intent(ctx, OverlayService::class.java).setAction(OverlayService.ACTION_EDIT)); Thread.sleep(3200); save("h20_nudge")
            check(shown("Đặt nút nhanh"), "trò mới thì tự nhắc cạnh nút nổi")
            tap("Đặt nút nhanh", 2600); save("h21_first"); check(!Bridge.running, "đang chỉ chỗ thì tạm dừng map")
            fun hit(k: Int, name: String? = null) { val (x, y) = want[k].second; val px = (x * 2340).toFloat(); val py = (y * 1080).toFloat(); val t = android.os.SystemClock.uptimeMillis()
                touch(0, px - 30, py + 24, t); Thread.sleep(60); touch(2, px, py, t); Thread.sleep(120); if (name != null) save(name); touch(1, px, py, t); Thread.sleep(350) }
            hit(0, "h22_loupe_joy"); hit(1, "h23_loupe_pass"); save("h24_third")
            tap("Lùi lại", 400); check(shown("Chuyền"), "lùi lại thì hỏi lại nút Chuyền"); hit(1); hit(2, "h25_loupe_shoot"); hit(3); hit(4); save("h26_done")
            tap("Chơi luôn", 1500); save("h27_play"); check(Bridge.running, "xong thì chạy tiếp"); check(QuickPlace.done(ctx), "nhớ là đã đặt")
            val pos = ConfigStore.fitPos(ctx, ConfigStore.load(ctx))
            for ((k, v) in want) { val a = pos.getJSONArray(k); check(Math.abs(a.getDouble(0) - v.first) < .003 && Math.abs(a.getDouble(1) - v.second) < .005, "$k lưu ${a.getDouble(0)}, ${a.getDouble(1)} (chạm ${v.first}, ${v.second})") }
            roots().firstNotNullOfOrNull { byDesc(it, "Menu PadMap") }?.let { val (x, y) = center(it); tapAt(x, y, 1200) }; save("h28_menu"); check(shown("Đặt nút nhanh"), "menu nút nổi có Đặt nút nhanh")
            tap("Đặt nút nhanh", 2600); tap("Bỏ qua nút này", 400); tap("Thoát", 900); check(Math.abs(ConfigStore.fitPos(ctx, ConfigStore.load(ctx)).getJSONArray("pass").getDouble(0) - .760) < .003, "thoát giữa chừng thì giữ nguyên chỗ cũ"); check(Bridge.running, "thoát giữa chừng thì chạy tiếp")
        }
        ctx.stopService(Intent(ctx, OverlayService::class.java)); Bridge.running = false
        ins.uiAutomation.setRotation(android.app.UiAutomation.ROTATION_FREEZE_0); Thread.sleep(700)
    }

    /** Động cơ thật với bộ phím FC Mobile: tay cầm ảo bấm từng tổ hợp (pads/0_fc.json), so chỗ chạm và hướng vuốt. */
    @Test fun h_engine() {
        put2("== h_engine")
        val g = Ready.add(ctx, Ready.LIST[0], pkgs()[3], asked = true); ConfigStore.setActive(ctx, g.id); land()
        val touches = java.util.Collections.synchronizedList(ArrayList<Triple<Long, Int, Pair<Float, Float>>>())
        home("h40_end") { a ->
            val s0 = System.currentTimeMillis(); while (Bridge.svc == null && System.currentTimeMillis() - s0 < 60000) Thread.sleep(300)
            if (!wide()) { put2("  (máy ảo trả về màn dọc, ép nằm ngang)"); forceWide() }
            put2("kích hoạt: ${Bridge.svc != null} sau ${System.currentTimeMillis() - s0} ms, màn ngang=${wide()}"); val sv = Bridge.svc ?: return@home; check(wide(), "màn nằm ngang"); if (!wide()) return@home
            ins.runOnMainSync { a.setContentView(View(a).apply { setBackgroundColor(android.graphics.Color.BLACK); setOnTouchListener { v, e -> val i = e.actionIndex
                touches.add(Triple(System.currentTimeMillis(), e.actionMasked, e.getRawXCompat(i) / v.width to e.getRawYCompat(i) / v.height)); true } }); a.window.insetsController?.hide(android.view.WindowInsets.Type.systemBars()) }
            Thread.sleep(800); ins.uiAutomation.executeShellCommand("uinput /data/local/tmp/pads/0_fc.json"); val t0 = System.currentTimeMillis(); Thread.sleep(3500)
            Bridge.running = true; put2(sv.start(ConfigStore.prepared(ctx)).lines().take(2).joinToString(" | ")); touches.clear()
            Thread.sleep((t0 + 16_500 - System.currentTimeMillis()).coerceAtLeast(1000)); sv.stop(); Bridge.running = false
            // Mỗi cú = một lần đặt tay tới lúc nhấc
            class Hit(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val ms: Long)
            val hits = ArrayList<Hit>(); var d: Triple<Long, Int, Pair<Float, Float>>? = null
            for (t in touches.toList()) when (t.second) { 0, 5 -> d = t; 1, 6 -> { d?.let { hits += Hit(it.third.first, it.third.second, t.third.first, t.third.second, t.first - it.first) }; d = null } }
            val pos = ConfigStore.fitPos(ctx, ConfigStore.load(ctx)); val sw = .13 * 1080 / 2340; val fl = .18 * 1080 / 2340
            val want = listOf(Triple("A chuyền", "pass", 0.0 to 0.0), Triple("X chuyền bổng", "pass", 0.0 to -.13), Triple("RB+B cứa lòng", "shoot", 0.0 to .13), Triple("LB+B sút lốp", "shoot", 0.0 to -.13),
                Triple("LT+X giả sút", "shoot", -sw to 0.0), Triple("LT+B sút uy lực", "shoot", sw to 0.0), Triple("LB đổi người", "pass", 0.0 to 0.0), Triple("LT+A lốp nhẹ, chạm 1", "pass", 0.0 to 0.0), Triple("LT+A lốp nhẹ, chạm 2", "pass", 0.0 to 0.0),
                Triple("RB+Y thủ môn", "through", 0.0 to .13), Triple("RT giữ chạy", "dash", 0.0 to 0.0), Triple("R3 kỹ thuật khi đang chạy", "dash", 0.0 to 0.0), Triple("chạy tiếp", "dash", 0.0 to 0.0), Triple("cần phải gạt sang phải", "dash", fl to 0.0), Triple("chạy tiếp", "dash", 0.0 to 0.0))
            check(hits.size == want.size, "số cú: ${hits.size} (cần ${want.size})")
            want.forEachIndexed { i, (n, k, v) -> val h = hits.getOrNull(i) ?: return@forEachIndexed; val p = pos.getJSONArray(k); val x = p.getDouble(0); val y = p.getDouble(1)
                check(Math.abs(h.x0 - x) < .012 && Math.abs(h.y0 - y) < .02 && Math.abs(h.x1 - x - v.first) < .015 && Math.abs(h.y1 - y - v.second) < .03, "$n: %.3f,%.3f tới %.3f,%.3f trong ${h.ms} ms".format(h.x0, h.y0, h.x1, h.y1)) }
            put2("nhật ký:\n" + try { sv.log.takeLast(700) } catch (e: Throwable) { "$e" })
        }
        try { Bridge.svc?.destroy() } catch (_: Throwable) {}; Bridge.svc = null
        ins.uiAutomation.setRotation(android.app.UiAutomation.ROTATION_FREEZE_0); Thread.sleep(500)
    }

    /** Hộp thư: gửi góp ý, lấy câu trả lời thật trên GitHub (thư thử TESTPAD222, tạo bằng tools/tra_loi.py), báo và đọc. */
    @Test fun h_mail() {
        if (Cloud.on) return // có máy chủ thì nhắn tin đi đường khác, xem k_chat
        put2("== h_mail")
        Bridge.svc = Fake(); val now = System.currentTimeMillis()
        fun type(t: String) = ins.runOnMainSync { fun go(v: View): android.widget.EditText? { if (v is android.widget.EditText && v.isShown) return v; if (v is ViewGroup) for (i in 0 until v.childCount) go(v.getChildAt(i))?.let { return it }; return null }
            roots().asReversed().firstNotNullOfOrNull { go(it) }?.setText(t) }
        shot("h30_support", SupportActivity::class.java)
        shot("h33_sent", SupportActivity::class.java) {
            type("Vào trận mà bấm chọc khe toàn ra sút, máy Redmi Note 13"); tapExact("Gửi", 3500); save("h31_mailapp")
            for (k in 0 until 3) if (!shown("Bạn đã bấm gửi")) { ins.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); Thread.sleep(1500) }
            save("h32_ask"); check(shown("Bạn đã bấm gửi"), "quay lại thì hỏi đã gửi chưa"); check(Inbox.all(ctx).isEmpty() && Inbox.sending(ctx) != null, "chưa xác nhận thì chưa lưu, nhưng có nhớ"); tapExact("Đã gửi", 1500); check(Inbox.all(ctx).size == 1, "xác nhận rồi thì lưu: ${Inbox.all(ctx).map { it.code.length }}")
        }
        // PadMap bị Android đóng trong lúc ở app email: mở lại từ Trang chủ vẫn hỏi
        Inbox.setSending(ctx, Inbox.draft("Góp ý", "Thêm game Dream League đi")); home("h32_ask_home") { Thread.sleep(700); check(shown("Bạn đã bấm gửi"), "mở lại app vẫn hỏi đã gửi chưa"); tapExact("Chưa gửi", 900) }; check(Inbox.sending(ctx) == null && Inbox.all(ctx).size == 1, "chưa gửi thì bỏ, không lưu")
        val js = ctx.getSystemService(android.app.job.JobScheduler::class.java); check(js.allPendingJobs.any { it.id == ReplyJob.ID }, "có thư chờ thì hẹn giờ hỏi lại"); shot("h34_waiting", ThreadActivity::class.java, Inbox.all(ctx).first().id)
        for (t in Inbox.all(ctx)) Inbox.delete(ctx, t.id); check(js.allPendingJobs.none { it.id == ReplyJob.ID }, "hết thư chờ thì thôi hỏi")
        fun ask() = Inbox.put(ctx, Inbox.Ticket("TESTPAD222", "2NBToWbZMcxKc-_NAspyFA", "Báo lỗi", mutableListOf(Inbox.Msg(true, 1_700_000_000_000L.coerceAtLeast(now - 26 * 3600_000L), "Vào trận mà bấm chọc khe toàn ra sút, máy Redmi Note 13"))))
        ask(); var got = Inbox.poll(ctx, 0); for (k in 0 until 4) if (got.isEmpty()) { put2("  lần ${k + 1} chưa lấy được, thử lại"); Thread.sleep(3000); got = Inbox.poll(ctx, 0) }; check(got.size == 1 && Inbox.unread(ctx) == 1, "lấy trả lời thật từ GitHub: ${got.firstOrNull()?.msgs?.filter { !it.mine }?.map { it.text }}")
        check(Inbox.poll(ctx, 0).isEmpty(), "hỏi lại thì không báo trùng"); check(Inbox.open("AAAA", "2NBToWbZMcxKc-_NAspyFA") == null, "tệp hỏng thì bỏ qua")
        home("h35_popup") { Thread.sleep(900) }; home("h36_dot"); theme(1); home("h36_dot_light"); theme(0); home("h37_settings", 2) { Thread.sleep(300) }
        shot("h38_list", SupportActivity::class.java); theme(1); shot("h38_list_light", SupportActivity::class.java); theme(0)
        shot("h39_thread", ThreadActivity::class.java, "TESTPAD222") { Thread.sleep(500) }; check(Inbox.unread(ctx) == 0, "mở thư ra là đã đọc")
        theme(1); shot("h39_thread_light", ThreadActivity::class.java, "TESTPAD222"); theme(0)
        shot("h41_more", ThreadActivity::class.java, "TESTPAD222") { tapExact("Viết tiếp", 1500) }
        shot("h42_done", ThreadActivity::class.java, "TESTPAD222") { tapExact("Đã ổn", 1200) }; check(Inbox.find(ctx, "TESTPAD222")?.closed == true && js.allPendingJobs.none { it.id == ReplyJob.ID }, "Đã ổn thì đóng thư, thôi chạy nền")
        Inbox.edit(ctx, "TESTPAD222") { t -> t.msgs.removeAt(t.msgs.size - 1) }; check(Inbox.poll(ctx, 0).size == 1 && Inbox.find(ctx, "TESTPAD222")?.closed == false, "thư đã đóng mà mình báo thêm thì vẫn nhận được, mở lại thư")
        // Chạy nền: hẹn giờ tới thì tự hỏi và hiện thông báo
        Inbox.delete(ctx, "TESTPAD222"); ask(); val nm = ctx.getSystemService(android.app.NotificationManager::class.java); nm.cancelAll()
        put2(cmd("cmd jobscheduler run -f ${ctx.packageName} ${ReplyJob.ID}").trim()); val s0 = System.currentTimeMillis(); while (nm.activeNotifications.isEmpty() && System.currentTimeMillis() - s0 < 20000) Thread.sleep(300)
        check(nm.activeNotifications.any { it.tag == "TESTPAD222" }, "chạy nền thì hiện thông báo sau ${System.currentTimeMillis() - s0} ms")
        cmd("am broadcast -a com.android.systemui.demo -e command exit"); ins.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME); Thread.sleep(800)
        cmd("cmd statusbar expand-notifications"); Thread.sleep(2500); save("h43_notif"); cmd("cmd statusbar collapse")
        ins.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); Thread.sleep(500); for (t in Inbox.all(ctx)) Inbox.delete(ctx, t.id); nm.cancelAll()
    }

    // ---------- Máy chủ: chạy thật với máy chủ tại chỗ (server/dev.sh, máy ảo gọi qua 10.0.2.2) ----------

    private val host = BuildConfig.MAY_CHU
    private fun web(path: String, body: org.json.JSONObject? = null, auth: String? = null, ip: String? = null): org.json.JSONObject {
        val h = java.net.URL(host + path).openConnection() as java.net.HttpURLConnection; h.connectTimeout = 8000; h.readTimeout = 15000
        if (auth != null) h.setRequestProperty("Authorization", auth); if (ip != null) h.setRequestProperty("cf-connecting-ip", ip)
        if (body != null) { h.requestMethod = "POST"; h.doOutput = true; h.setRequestProperty("Content-Type", "application/json"); h.outputStream.use { it.write(body.toString().toByteArray()) } }
        val t = (if (h.responseCode < 400) h.inputStream else h.errorStream).use { it.readBytes().toString(Charsets.UTF_8) }
        return if (t.startsWith("[")) org.json.JSONObject().put("list", org.json.JSONArray(t)) else org.json.JSONObject(t)
    }
    private fun ql(path: String, vararg kv: Pair<String, Any?>) = web("/api/ql/$path", if (kv.isEmpty()) null else org.json.JSONObject(kv.toMap()), "Bearer quan-ly-thu")
    private fun obj(vararg kv: Pair<String, Any?>) = org.json.JSONObject(kv.toMap())
    private fun typeIn(tag: String, t: String, wait: Long = 500) { ins.runOnMainSync { (byTag(tag) as? android.widget.EditText)?.setText(t) ?: put2("không thấy ô $tag") }; Thread.sleep(wait) }
    private fun until(ms: Long, f: () -> Boolean): Boolean { val t0 = System.currentTimeMillis(); while (System.currentTimeMillis() - t0 < ms) { if (f()) return true; Thread.sleep(200) }; return f() }
    private fun fresh(selling: Boolean) {
        web("/dev/xoa"); Cloud.forget(ctx); File(ctx.filesDir, "chat.json").delete()
        ql("cai-dat", "selling" to selling, "bank_bin" to "970422", "bank_name" to "MB Bank", "bank_no" to "0123456789", "bank_owner" to "NGUYEN VAN A", "sepay_key" to "khoa")
    }
    private fun ready(a: Activity? = null) { until(20000) { Bridge.svc != null }; check(Bridge.svc is SocketMapper, "kích hoạt thật qua ADB máy ảo: ${Bridge.svc?.javaClass?.simpleName}"); if (a != null) Thread.sleep(900) }
    private fun main() { ins.runOnMainSync { byTag("c:mainbtn")?.performClick() } }

    /** Dùng miễn phí → bật bán → dùng thử → hết thử → đăng nhập → mua bằng QR → tiền về → mở khóa, trên giao diện thật và phần chạy nền thật. */
    @Test fun k_buy() {
        put2("== k_buy"); fresh(selling = false)
        home("k01_free") { a -> ready(a); check(until(8000) { Cloud.state(ctx)?.plan == "free" } && Cloud.allowed(ctx), "chưa bán: miễn phí, có vé"); Thread.sleep(400)
            check(byTag("c:plan")?.visibility == View.GONE, "miễn phí thì không nói gì về dùng thử")
            main(); check(until(6000) { Bridge.running && Bridge.svc?.status() != "stopped" }, "miễn phí thì bấm Bắt đầu là chạy: ${Bridge.svc?.status()}"); Thread.sleep(600); if (shown("Đã hiểu")) tap("Đã hiểu"); main(); Thread.sleep(900) }
        // Phần chạy nền tự chặn khi không có vé, dù app có bị sửa để bỏ qua cửa
        val s = Bridge.svc!!; val good = ConfigStore.prepared(ctx); fun with(f: (org.json.JSONObject) -> Unit) = org.json.JSONObject(good).also(f).toString()
        check(!s.start(good).startsWith("HET"), "vé thật: phần chạy nền nhận"); s.stop()
        // Không có vé hợp lệ: phần chạy nền chạy bản miễn phí (tự lọc cấu hình), không từ chối
        check(!s.start(with { it.remove("ve") }).startsWith("HET"), "không vé: chạy bản miễn phí"); s.stop(); check(!s.start(with { it.put("ve", it.getString("ve").dropLast(4) + "AAAA") }).startsWith("HET"), "vé sửa chữ ký: chỉ bản miễn phí"); s.stop()
        check(!s.start(with { it.put("may", "0123456789abcdef") }).startsWith("HET"), "vé của máy khác: chỉ bản miễn phí"); s.stop(); check(s.status() == "stopped", "dừng được")
        Free.strip(org.json.JSONObject(good)).let { f -> val acts = f.getJSONArray("actions"); val all = (0 until acts.length()).map { acts.getJSONObject(it) }
            check(all.isNotEmpty() && all.all { it.optString("id") == "dash" || it.optString("dir", "tap") in setOf("tap", "look") }, "bản miễn phí chỉ còn chạm, giữ chạy, xoay camera")
            check(all.all { a -> a.optJSONArray("combos")?.let { c -> (0 until c.length()).none { c.getString(it).contains('+') } } ?: true }, "bản miễn phí không còn tổ hợp nút")
            check((f.optJSONArray("layouts")?.length() ?: 0) <= 1 && f.optDouble("flickThreshold") > 2 && !f.optBoolean("rDrag", true), "bản miễn phí: một bộ nút, không flick") }
        cmd("rm -f /data/local/tmp/.padmap_tam"); check(!s.start(with { it.remove("ve"); it.put("tam", true) }).startsWith("HET"), "chưa nối được máy chủ lần nào: cho dùng tạm"); s.stop()
        ins.uiAutomation.executeShellCommandRwe("sh")[1].use { o -> android.os.ParcelFileDescriptor.AutoCloseOutputStream(o).use { it.write("echo 1000000000 > /data/local/tmp/.padmap_tam\n".toByteArray()) } }; Thread.sleep(500)
        check(!s.start(with { it.remove("ve"); it.put("tam", true) }).startsWith("HET"), "quá một ngày vẫn chưa nối được: về bản miễn phí"); s.stop()
        // Bật bán
        ql("cai-dat", "selling" to true); Cloud.ping(ctx); check(Cloud.state(ctx)?.plan == "new" && !Cloud.allowed(ctx), "bật bán: máy này được dùng thử, vé miễn phí bị thu")
        home("k02_new") { Thread.sleep(500); check(shown("Dùng thử 5 ngày"), "Trang chủ ghi có 5 ngày dùng thử") }
        home("k03_trial") { main(); check(until(9000) { Bridge.running }, "bấm Bắt đầu: tính dùng thử rồi chạy"); if (shown("Đã hiểu")) tap("Đã hiểu"); check(Cloud.state(ctx)?.plan == "trial" && Cloud.allowed(ctx), "đang dùng thử"); Thread.sleep(700); save("k03_trial_run"); main(); Thread.sleep(1200); check(shown("dùng thử"), "ô nhỏ ghi còn bao lâu") }
        theme(1); home("k04_trial_light"); home("k05_settings_light", 2); theme(0); home("k05_settings", 2) { check(shown("Mua PadMap") && shown("Đăng nhập"), "Cài đặt có nhóm Tài khoản") }
        shot("k06_offer_trial", BuyActivity::class.java)
        // Cài lại app vẫn là máy cũ
        Cloud.forget(ctx); val again = Cloud.ping(ctx); check(again.plan == "trial" && again.end - again.j.getLong("now") > 0, "gỡ ra cài lại: vẫn tính tiếp, không được thử lại từ đầu")
        // Hết hạn
        home("k07_over_run") { main(); until(9000) { Bridge.running }; web("/dev/lui?ngay=5"); Thread.sleep(1500); Cloud.ping(ctx); Gate.after(ctx); check(Cloud.state(ctx)?.plan == "over" && Bridge.running && Bridge.svc?.status() != "stopped", "hết thử giữa trận: không cắt ngang"); check(Bridge.reload(ctx)?.startsWith("HET") == false, "giữa trận vẫn chỉnh nút được"); Thread.sleep(500)
            web("/dev/lui?ngay=1"); Cloud.ping(ctx); Gate.after(ctx); Thread.sleep(700); check(Bridge.running, "hết thử đã lâu: vẫn chạy, lần bật sau là bản miễn phí"); main(); Thread.sleep(900) }
        check(ctx.getSystemService(android.app.NotificationManager::class.java).activeNotifications.any { it.id == 8 }, "có thông báo hết dùng thử")
        home("k08_over") { Thread.sleep(400); check(shown("Bản miễn phí") && shown("Bắt đầu"), "Trang chủ: hết dùng thử, vẫn bắt đầu được bản miễn phí") }; theme(1); home("k08_over_light"); theme(0)
        check(Gate.quiet(ctx) == null, "hết thử: tự bật và Đá AI chạy bản miễn phí")
        // Mua
        shot("k09_offer", BuyActivity::class.java) { Thread.sleep(800); check(shown("Hết 5 ngày dùng thử") && shown("49.000đ"), "trang giá khi hết thử") }; theme(1)
        shot("k09_offer_light", BuyActivity::class.java); theme(0)
        shot("k14_paid", BuyActivity::class.java) {
            tap("Mở khóa 49.000đ", 1500); save("k10_login"); typeIn("acc:mail", "sai"); tapExact("Gửi mã", 600); check(shown("Email chưa đúng"), "email sai thì nhắc")
            typeIn("acc:mail", "khach.thu@gmail.com"); tapExact("Gửi mã", 200); check(until(8000) { shown("Nhập mã 6 số") }, "gửi mã xong qua bước nhập mã"); Thread.sleep(900); save("k11_code")
            typeIn("acc:code", "000000", 1500); check(shown("Mã chưa đúng"), "mã sai thì báo"); typeIn("acc:code", web("/dev/ma?email=khach.thu@gmail.com").getString("code"), 400)
            check(until(9000) { shown("Điều khoản sử dụng") }, "đủ 6 số là tự đăng nhập, quay về mua tiếp"); Thread.sleep(500); save("k12_terms")
            ins.runOnMainSync { for (r in roots()) { fun go(v: View) { if (v is android.widget.CheckBox) v.isChecked = true else if (v is ViewGroup) for (i in 0 until v.childCount) go(v.getChildAt(i)) }; go(r) } }; tapExact("Đồng ý", 400)
            check(until(9000) { byTag("buy:qr") != null }, "ra màn chuyển khoản"); Thread.sleep(700); save("k13_qr")
            val order = ql("don").getJSONArray("list").getJSONObject(0); val shotB = ins.uiAutomation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false); val px = IntArray(shotB.width * shotB.height); shotB.getPixels(px, 0, shotB.width, 0, 0, shotB.width, shotB.height)
            val qr = try { com.google.zxing.qrcode.QRCodeReader().decode(com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(com.google.zxing.RGBLuminanceSource(shotB.width, shotB.height, px)))).text } catch (e: Throwable) { "$e" }
            check(qr.contains(order.getString("id")) && qr.contains("970422") && qr.contains("0123456789") && qr.contains("540549000"), "chụp màn hình rồi đọc QR ra đúng đơn: $qr")
            tapExact("Lưu ảnh QR", 2500); val saved = ctx.contentResolver.query(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, null, "_display_name LIKE 'PadMap-PM%'", null, null)?.use { it.count } ?: 0; check(saved == 1, "đã lưu ảnh QR vào thư viện: $saved")
            Qr.poster(ctx, Cloud.order(ctx, order.getString("id"))).let { b -> File(out, "k13_poster.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            tapExact("Đã chuyển", 1800); save("k13_told"); check(ql("don").getJSONArray("list").getJSONObject(0).optInt("told") == 1, "chủ app thấy khách báo đã chuyển"); tap("Đã hiểu", 600)
            val pay = web("/sepay", obj("id" to 991, "transferType" to "in", "transferAmount" to 49000, "content" to "NGUYEN B CK ${order.getString("id")}", "gateway" to "MB"), "Apikey khoa"); check(pay.optBoolean("success"), "ngân hàng báo tiền về")
            check(until(12000) { shown("Mở khóa rồi") }, "màn hình tự chuyển sang đã mở khóa"); Thread.sleep(700)
        }
        check(Cloud.state(ctx)?.plan == "full" && Cloud.state(ctx)?.account?.optString("plan") == "life", "tài khoản đã là trọn đời")
        home("k15_full") { main(); check(until(9000) { Bridge.running && Bridge.svc?.status() != "stopped" }, "mua xong chơi được ngay"); check(Cloud.state(ctx)?.seat == true && Cloud.allowed(ctx), "đang giữ chỗ chơi"); check(byTag("c:plan")?.visibility == View.GONE, "đã mua thì không còn nhắc dùng thử"); main(); Thread.sleep(800) }
        home("k16_settings_full", 2); fresh(selling = false)
    }

    /** Mã shop: nhập ở màn mua là chơi luôn, không đăng nhập; thêm email sau vẫn giữ. */
    @Test fun k_code() {
        put2("== k_code"); fresh(selling = true)
        val codes = ql("ma", "shop" to "Tay cầm Tuấn", "plan" to "days", "days" to 30, "n" to 5).getJSONArray("codes"); val c0 = codes.getString(0)
        home("k70_home") { ready(it) }
        home("k70_settings", 2) { check(shown("Nhập mã"), "Cài đặt có dòng Nhập mã") }
        shot("k71_buy", BuyActivity::class.java) {
            check(shown("Nhập mã"), "màn mua có ô nhập mã"); tapExact("Nhập mã", 900); check(!shown("Đăng nhập trước đã"), "nhập mã không bắt đăng nhập"); typeIn("acc:gift", c0.dropLast(6).lowercase() + "-" + c0.takeLast(6)); save("k72_dlg")
            tapExact("Kích hoạt", 400); check(until(8000) { shown("Mở khóa rồi") }, "nhập mã xong là mở khóa"); save("k73_done"); check(shown("Thêm email"), "gợi ý thêm email")
        }
        check(Cloud.state(ctx)?.plan == "full" && Cloud.state(ctx)?.anon == true && Cloud.state(ctx)?.email == null, "đủ tính năng, chưa có email")
        home("k74_play") { main(); check(until(9000) { Bridge.running }, "chơi được ngay"); if (shown("Đã hiểu")) tap("Đã hiểu"); MapSwitch.off() }
        shot("k75_account", AccountActivity::class.java) { check(shown("Dùng bằng mã") && !shown("Đăng xuất"), "Tài khoản ghi dùng bằng mã, không có Đăng xuất")
            tap("Thêm email để khỏi mất", 900); save("k76_mail"); typeIn("acc:mail", "khach.shop@gmail.com"); tapExact("Gửi mã", 200); check(until(8000) { shown("Nhập mã 6 số") }, "gửi mã"); typeIn("acc:code", web("/dev/ma?email=khach.shop@gmail.com").getString("code"))
            check(until(8000) { shown("khach.shop@gmail.com") }, "thêm email xong"); save("k77_linked") }
        check(Cloud.state(ctx)?.plan == "full" && Cloud.state(ctx)?.email == "khach.shop@gmail.com", "thêm email vẫn giữ quyền dùng")
        theme(1); home("k78_light", 2); theme(0)
    }

    /** Một tài khoản một máy: máy thứ hai giành chỗ, máy này dừng, chuyển lại, hết lượt; mã kích hoạt; đăng xuất. */
    @Test fun k_seat() {
        put2("== k_seat"); fresh(selling = true); val mail = "hai.may@gmail.com"
        fun login(auth: String?, ip: String?) { if (auth == null) { Cloud.sendCode(ctx, mail); Cloud.login(ctx, mail, web("/dev/ma?email=$mail").getString("code")) } else { web("/api/login/code", obj("email" to mail), auth, ip); web("/api/login", obj("email" to mail, "code" to web("/dev/ma?email=$mail").getString("code")), auth, ip) } }
        home("k20_home") { ready(it) }
        shot("k21_nofull", AccountActivity::class.java); login(null, null); shot("k22_account_trial", AccountActivity::class.java)
        val code = ql("ma", "n" to 1, "plan" to "life", "max" to 1).getJSONArray("codes").getString(0)
        shot("k23_gift", AccountActivity::class.java) { tap("Nhập mã kích hoạt", 900); typeIn("acc:gift", "SAI-MA"); save("k23_gift_dlg"); tapExact("Kích hoạt", 1800); check(shown("không đúng"), "mã sai thì báo"); tapExact("Thử lại", 800); typeIn("acc:gift", code.lowercase()); tapExact("Kích hoạt", 400); check(until(8000) { Cloud.state(ctx)?.plan == "full" }, "mã đúng thì mở khóa"); Thread.sleep(900) }
        home("k24_play") { main(); check(until(9000) { Bridge.running }, "máy này chơi"); if (shown("Đã hiểu")) tap("Đã hiểu") }
        // Máy thứ hai, ở mạng khác
        val r = web("/api/may", obj("aid" to Ve.sha("may-hai"), "model" to "Redmi Note 13", "android" to "14", "build" to BuildConfig.VERSION_CODE), ip = "2.2.2.2"); val b = "Bearer ${r.getString("id")}.${r.getString("key")}"; login(b, "2.2.2.2")
        val no = web("/api/start", obj(), b, "2.2.2.2"); check(no.optString("error") == "may_khac" && no.optBoolean("busy") && !no.optBoolean("free"), "máy hai hỏi chơi: được báo máy này đang chơi ($no)")
        check(web("/api/start", obj("take" to true), b, "2.2.2.2").optBoolean("seat"), "máy hai chuyển sang"); Cloud.ping(ctx, true); Gate.after(ctx); Thread.sleep(500)
        check(!Bridge.running && Bridge.svc?.status() == "stopped", "máy này dừng khi mất chỗ"); val nm = ctx.getSystemService(android.app.NotificationManager::class.java); check(nm.activeNotifications.any { it.id == 8 && it.notification.extras.getString("android.text").orEmpty().contains("Redmi Note 13") }, "có thông báo máy nào vừa vào chơi")
        home("k25_lost") { Thread.sleep(500); check(shown("Đang chơi ở máy khác"), "Trang chủ ghi đang chơi ở máy khác"); main(); check(until(9000) { shown("Chuyển sang máy này?") }, "bấm Bắt đầu thì hỏi chuyển máy"); Thread.sleep(500); save("k26_move"); tapExact("Chuyển và chơi", 400); check(until(9000) { Bridge.running }, "chuyển về máy này rồi chạy"); check(Cloud.state(ctx)?.movesLeft == 3, "đã dùng 2 lượt: còn ${Cloud.state(ctx)?.movesLeft}"); main(); Thread.sleep(700) }
        shot("k27_account", AccountActivity::class.java) { check(shown("Redmi Note 13") && shown("Còn 3 trên 5 lượt"), "màn Tài khoản thấy đủ hai máy và số lượt") }; theme(1); shot("k27_account_light", AccountActivity::class.java); theme(0)
        web("/api/start", obj("take" to true), b, "2.2.2.2"); Cloud.start(ctx, take = true); web("/api/start", obj("take" to true), b, "2.2.2.2"); try { Cloud.ping(ctx) } catch (_: Throwable) {}
        home("k28_out") { main(); check(until(9000) { shown("Hết lượt chuyển máy") }, "quá 5 lượt thì báo ngày có lượt mới"); Thread.sleep(500); check(!Bridge.running, "không chạy") }
        val o = web("/api/start", obj("take" to true), b, "2.2.2.2"); check(o.optBoolean("seat"), "máy đang giữ chỗ thì vẫn chơi bình thường")
        // Đăng xuất rồi vào lại cùng máy không mất lượt; đuổi máy kia
        shot("k29_kick", AccountActivity::class.java) { tapExact("Đăng xuất", 900); save("k29_kick_dlg") }
        val left = Cloud.state(ctx)?.movesLeft; Cloud.logout(ctx); check(Cloud.state(ctx)?.account == null && !Cloud.allowed(ctx), "đăng xuất: hết quyền"); login(null, null); check(Cloud.state(ctx)?.movesLeft == left, "đăng nhập lại không mất lượt"); fresh(selling = false)
    }

    /** Nhắn tin trong app: gửi chữ, gửi ảnh, mất mạng gửi lại, chủ app trả lời, thông báo khi không mở app. */
    @Test fun k_chat() {
        put2("== k_chat"); fresh(selling = true); Bridge.svc = Fake(); Cloud.ping(ctx)
        val nm = ctx.getSystemService(android.app.NotificationManager::class.java); nm.cancelAll()
        shot("k30_chat_empty", ChatActivity::class.java); theme(1); shot("k30_chat_empty_light", ChatActivity::class.java); theme(0)
        shot("k31_fix", ChatActivity::class.java) { tap("Bấm nút mà game nhận sai chỗ", 900); save("k31_fix_dlg"); tapExact("Vẫn không được", 1300) }
        shot("k32_sent", ChatActivity::class.java) { typeIn("chat:field", "Vào trận mà bấm chọc khe toàn ra sút, máy Redmi Note 13"); desc("Gửi", 300); check(until(15000) { Chat.outbox(ctx).isEmpty() && Chat.all(ctx).size == 1 }, "gửi xong: ${Chat.outbox(ctx).firstOrNull()?.err}"); Thread.sleep(900) }
        val t = ql("tin").getJSONArray("list").getJSONObject(0); val id = t.getInt("id"); val m = ql("tin/$id").getJSONArray("messages").getJSONObject(0)
        check(t.optInt("todo") == 1 && m.getString("text").contains("chọc khe"), "chủ app nhận được tin"); check(m.optString("info").let { "GameSir" in it || "Tay cầm" in it } && "Đọc chữ: chạy tốt" in m.optString("info"), "kèm thông tin máy: ${m.optString("info").lines().firstOrNull { "Đọc chữ" in it }}")
        check(ctx.getSystemService(android.app.job.JobScheduler::class.java).allPendingJobs.any { it.id == ReplyJob.ID && it.intervalMillis == 30 * 60_000L }, "đang đợi trả lời: nửa tiếng hỏi một lần")
        shot("k33_reply", ChatActivity::class.java) { ql("tin/$id", "text" to "Chào bạn! Máy này màn dài hơn nên nút bị lệch. Bạn vào trận, bấm nút tay cầm nổi › Đặt nút nhanh rồi chạm lần lượt vào từng nút nhé."); check(until(12000) { shown("màn dài hơn") }, "đang mở màn chat thì thấy trả lời ngay"); Thread.sleep(700) }
        check(Cloud.ping(ctx).unread == 0, "mở ra là đã đọc"); check(ql("tin/$id").getJSONArray("messages").let { it.getJSONObject(it.length() - 1).optInt("read") } == 1, "chủ app biết khách đã xem")
        val jpg = File(ctx.filesDir, "tin_thu.jpg"); ins.uiAutomation.takeScreenshot().let { b -> jpg.outputStream().use { o -> b.compress(Bitmap.CompressFormat.JPEG, 60, o) } }
        Chat.put(ctx, Chat.Out(77, "", jpg.path)); Chat.send(ctx, Chat.outbox(ctx).first()); check(!jpg.exists() && Chat.all(ctx).last().image != null, "gửi ảnh"); shot("k34_photo", ChatActivity::class.java, wait = 2500); theme(1); shot("k34_photo_light", ChatActivity::class.java, wait = 1800); theme(0)
        // Mất mạng
        cmd("svc wifi disable"); cmd("svc data disable"); Thread.sleep(3000)
        shot("k35_offline", ChatActivity::class.java) { typeIn("chat:field", "Tin lúc mất mạng"); desc("Gửi", 300); check(until(25000) { Chat.outbox(ctx).firstOrNull()?.err != null }, "mất mạng: tin nằm chờ, có báo"); Thread.sleep(600); save("k35_offline_msg"); cmd("svc wifi enable"); cmd("svc data enable"); Thread.sleep(9000); tap("chạm để gửi lại", 300); check(until(20000) { Chat.outbox(ctx).isEmpty() }, "có mạng lại, chạm là gửi được: ${Chat.outbox(ctx).firstOrNull()?.err}") }
        // Không mở app: thông báo
        ql("tin/$id", "text" to "Bản 0.81 sửa rồi, bạn cập nhật giúp mình nhé"); nm.cancelAll(); cmd("cmd jobscheduler run -f ${ctx.packageName} ${ReplyJob.ID}"); check(until(20000) { nm.activeNotifications.any { it.id == 9 } }, "chạy nền: hiện thông báo có trả lời")
        cmd("am broadcast -a com.android.systemui.demo -e command exit"); ins.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME); Thread.sleep(800); cmd("cmd statusbar expand-notifications"); Thread.sleep(4000); save("k36_notif"); cmd("cmd statusbar collapse"); Thread.sleep(700)
        ql("tin/$id", "text" to "Cần gì cứ nhắn nhé"); Cloud.ping(ctx); home("k37_popup") { check(until(8000) { shown("PadMap trả lời bạn") }, "mở app thì mời xem trả lời"); Thread.sleep(500) }; home("k38_dot"); home("k39_settings", 2) { check(shown("tin mới"), "Cài đặt ghi số tin mới") }
        // Thông báo chung và lỗi văng app
        ql("cai-dat", "notice_title" to "eFootball vừa cập nhật", "notice_text" to "Nút Sút đổi chỗ. Vào trận bấm Đặt nút nhanh một lần là khớp lại."); Cloud.ping(ctx); home("k40_notice") { check(shown("eFootball vừa cập nhật"), "thông báo chung hiện ở Trang chủ"); desc("Ẩn thông báo", 600); check(!shown("eFootball vừa cập nhật"), "ẩn được") }
        shot("k41_crash", ChatActivity::class.java, wait = 100) {}; Chat.reset(ctx); fresh(selling = false)
    }

    /** Thấy trọn vẹn trên màn, không bị cắt hay phải cuộn. */
    private fun full(v: View?): Boolean { var ok = false; ins.runOnMainSync { val r = android.graphics.Rect(); ok = v != null && v.isShown && v.width > 0 && v.getGlobalVisibleRect(r) && r.width() >= v.width - 1 && r.height() >= v.height - 1 }; return ok }
    private fun text(t: String): View? = roots().asReversed().firstNotNullOfOrNull { find(it, t) }
    private fun keys(tag: String) { ins.runOnMainSync { byTag(tag)?.let { it.requestFocus(); ctx.getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(it, 0) } }; Thread.sleep(2200) }

    /** Đá AI với game giả: vòng xoay mãi thì tắt bật Wi-Fi thật, chọn bừa đội, bấm Enter, vào chặng sáng, chặng tối hết thì bỏ qua sự kiện. */
    @Test fun o_ai() {
        put2("== o_ai"); val sv = { try { cmd("settings get global wifi_on").trim() } catch (_: Throwable) { "?" } }
        put2("  wifi_on lúc đầu: ${sv()}"); fresh(selling = false); land()
        home("o9_end") { a ->
            ready(); check(until(8000) { Cloud.state(ctx)?.plan == "free" } && Cloud.allowed(ctx), "có vé chơi"); lateinit var g: FakeEvents
            val net0 = java.util.concurrent.atomic.AtomicBoolean(true)
            ins.runOnMainSync { g = FakeEvents(a) { net0.get() }; a.setContentView(g); if (android.os.Build.VERSION.SDK_INT >= 30) a.window.insetsController?.hide(android.view.WindowInsets.Type.systemBars()) }
            Thread.sleep(1200); put2("  khung ${g.width}x${g.height}")
            var go = true; val states = ArrayList<String>()
            val w = kotlin.concurrent.thread { while (go) { net0.set(sv() != "0"); Thread.sleep(400) } }
            val oc = kotlin.concurrent.thread { while (go) { val id = try { OcrWatch.cycle() } catch (_: Throwable) { null }; if (id != null) states.add(id); Thread.sleep(if (id != null) 2600 else 1300) } }
            fun start(net: Boolean) = put2("  bắt đầu: " + Bridge.svc!!.auto("start " + Cloud.stamp(ctx, org.json.JSONObject().put("matches", 0).put("rules", org.json.JSONArray(AutoPresets.EFOOTBALL)).put("pkg", "").put("net", net))))
            // Lượt 1: xoay mãi → nối lại mạng → chọn đội → Enter → chặng 1
            start(true)
            check(until(15000) { g.st == "spin" }, "bấm Continue ở danh sách"); save("o1_spin"); val t0 = System.currentTimeMillis()
            check(until(60000) { !net0.get() }, "xoay mãi thì tự tắt Wi-Fi, sau ${(System.currentTimeMillis() - t0) / 1000}s"); check(until(30000) { net0.get() }, "Wi-Fi tự bật lại, wifi_on=${sv()}")
            check(until(20000) { g.st != "spin" }, "game nối lại được"); save("o2_team")
            check(until(25000) { g.team >= 0 }, "chọn bừa một đội: ${g.team}"); check(until(25000) { g.st == "ask" }, "đội đã chọn thì bấm Next"); save("o3_ask")
            check(until(25000) { g.st == "stage" }, "bảng hỏi thì bấm Enter"); save("o4_stage"); check(until(25000) { g.st == "done" }, "bấm chặng đang sáng")
            check(g.log.none { "xám" in it || "trượt" in it }, "không bấm nhầm chỗ nào"); put2("  bước: ${g.log}\n  đọc chữ: $states\n  ${Bridge.svc!!.auto("state")}")
            check(Bridge.svc!!.auto("state").contains("\"net\":1"), "chỉ nối lại mạng một lần"); Bridge.svc!!.auto("stop")
            // Lượt 2: chặng đang mở nằm ngoài màn bên phải
            ins.runOnMainSync { g.log.clear(); g.stage = 2; g.scroll = 0f; g.st = "stage"; g.invalidate() }; start(true)
            check(until(40000) { g.st == "done" }, "chặng 3 ngoài màn: vuốt tìm rồi bấm"); put2("  bước: ${g.log}"); Bridge.svc!!.auto("stop")
            // Lượt 3: chặng nào cũng tối → quay ra, bỏ qua thẻ đó, sang thẻ sau
            ins.runOnMainSync { g.log.clear(); g.allDark = true; g.scroll = 0f; g.st = "list"; g.invalidate() }; start(true)
            check(until(25000) { g.st == "stage" }, "xoay ngắn thì chờ, không tắt mạng"); check(until(90000) { g.st == "done" }, "chặng tối hết thì bỏ qua, sang sự kiện sau"); save("o5_next")
            val j = Bridge.svc!!.auto("state"); check(j.contains("\"skipped\":1") && j.contains("\"net\":0"), "ghi nhận bỏ qua 1 sự kiện"); put2("  bước: ${g.log}\n  $j")
            check(sv() != "0", "xong việc Wi-Fi vẫn bật"); Bridge.svc!!.auto("stop"); go = false; w.join(3000); oc.join(5000)
            put2("  nhật ký:\n" + cmd("tail -n 40 /data/local/tmp/padmap.log"))
        }
    }

    /** Ghép mã: thông báo nhập mã tự thả xuống, chạm vào thân thông báo không rời màn đang mở. */
    @Test fun n_pair() {
        put2("== n_pair"); val i = Intent(ctx, PairService::class.java); shot("n0", SetupActivity::class.java) { ctx.startForegroundService(i); Thread.sleep(1200) }; cmd("input keyevent KEYCODE_HOME")
        for (k in 1..3) {
            check(until(6000) { PairService.instance != null }, "dịch vụ ghép nối chạy"); Thread.sleep(1500)
            ins.runOnMainSync { PairService.instance!!.found("127.0.0.1", 40000 + k) }; Thread.sleep(1600); save("n${k}_drop")
            val n = (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager).activeNotifications.firstOrNull { it.id == PairService.CODE_ID }?.notification
            check(n != null && n.contentIntent == null && n.actions[0].remoteInputs?.isNotEmpty() == true, "lần $k: có ô nhập mã, chạm vào không mở app"); Thread.sleep(6500)
        }
        ctx.startService(Intent(ctx, PairService::class.java).setAction(PairService.ACTION_STOP)); Thread.sleep(800)
    }

    /** Thiếu quyền hiện trên app khác: mở đúng trang cài đặt, bật xong tự về và làm nốt. */
    @Test fun m_need() {
        put2("== m_need"); val top = { cmd("dumpsys activity activities").lines().firstOrNull { "topResumedActivity" in it || "mResumedActivity" in it } ?: "" }
        Bridge.svc = Fake(); cmd("appops set ${ctx.packageName} SYSTEM_ALERT_WINDOW deny"); Thread.sleep(800)
        shot("m1_need", GameActivity::class.java) {
            tap("Đặt nút", 900); check(shown("Mở cài đặt"), "thiếu quyền: hiện hướng dẫn có nút mở cài đặt"); save("m1_ask")
            tapExact("Mở cài đặt", 2500); check("settings" in top(), "mở đúng trang cài đặt: ${top().takeLast(90)}")
            cmd("input keyevent KEYCODE_BACK"); check(until(6000) { shown("Vẫn chưa bật được") }, "quay về chưa bật: chỉ cách gỡ khóa mờ"); Thread.sleep(500); save("m2_stuck")
            tapExact("Mở cài đặt", 2500); cmd("appops set ${ctx.packageName} SYSTEM_ALERT_WINDOW allow")
            check(until(9000) { ctx.packageName in top() }, "vừa bật là tự quay về PadMap"); check(until(6000) { OverlayService.instance != null }, "tự làm nốt việc đang dở")
            Thread.sleep(2500); check(ctx.packageName in top(), "vẫn đứng ở PadMap"); check("settings" !in cmd("dumpsys activity activities").lines().filter { "ActivityRecord" in it && "Hist" in it }.joinToString(), "không còn trang cài đặt nằm dưới")
        }
        cmd("appops set ${ctx.packageName} SYSTEM_ALERT_WINDOW allow"); ctx.stopService(Intent(ctx, OverlayService::class.java)); Bridge.svc = null
    }

    /** Điện thoại nằm ngang (gắn trên tay cầm): giá, ô đăng nhập, mã QR, khung nhắn tin vẫn hiện trọn. */
    @Test fun k_wide() {
        put2("== k_wide"); fresh(selling = true); Bridge.svc = Fake(); Cloud.ping(ctx); Cloud.start(ctx); land(); if (!wide()) forceWide(); check(wide(), "máy nằm ngang")
        home("k60_trial") { check(full(byTag("c:mainbtn")), "đang dùng thử: nút chính hiện trọn") }
        web("/dev/lui?ngay=6"); Cloud.ping(ctx); home("k61_over") { check(shown("Bản miễn phí") && full(byTag("c:mainbtn")), "hết dùng thử: bản miễn phí, nút chính hiện trọn") }; theme(1); home("k61_over_light")
        shot("k62_offer_light", BuyActivity::class.java); theme(0)
        shot("k68_paid", BuyActivity::class.java) {
            save("k62_offer"); check(full(text("49.000đ")) && full(byTag("buy:go")), "trang giá: thấy giá và nút mua")
            tap("Mở khóa 49.000đ", 1500); save("k63_login"); check(full(byTag("acc:mail")) && full(text("Gửi mã")), "đăng nhập: thấy ô email và nút gửi mã")
            keys("acc:mail"); save("k63_login_keys"); check(full(byTag("acc:mail")), "đang mở bàn phím vẫn thấy ô email")
            typeIn("acc:mail", "nam.ngang@gmail.com"); tapExact("Gửi mã", 200); check(until(8000) { shown("Nhập mã 6 số") }, "gửi mã"); Thread.sleep(2200); save("k64_code_keys"); check(full(byTag("acc:code")), "đang mở bàn phím vẫn thấy ô mã")
            typeIn("acc:code", web("/dev/ma?email=nam.ngang@gmail.com").getString("code"), 400); check(until(9000) { shown("Điều khoản sử dụng") }, "vào được, quay về mua tiếp"); Thread.sleep(700); save("k65_terms")
            ins.runOnMainSync { for (r in roots()) { fun go(v: View) { if (v is android.widget.CheckBox) v.isChecked = true else if (v is ViewGroup) for (i in 0 until v.childCount) go(v.getChildAt(i)) }; go(r) } }; tapExact("Đồng ý", 400)
            check(until(9000) { byTag("buy:qr") != null }, "ra màn chuyển khoản"); Thread.sleep(900); save("k66_qr"); check(full(byTag("buy:qr")), "mã QR hiện trọn, không phải cuộn")
            val b = ins.uiAutomation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false); val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
            val qr = try { com.google.zxing.qrcode.QRCodeReader().decode(com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(com.google.zxing.RGBLuminanceSource(b.width, b.height, px)))).text } catch (e: Throwable) { "$e" }
            val id = ql("don").getJSONArray("list").getJSONObject(0).getString("id"); check(qr.contains(id), "chụp màn hình ngang đọc được QR")
            theme(1); ins.runOnMainSync { it.recreate() }; Thread.sleep(1500); save("k66_qr_light"); check(byTag("buy:qr") != null, "xoay máy hay đổi nền giữa chừng vẫn giữ đơn")
            web("/sepay", obj("id" to 992, "transferType" to "in", "transferAmount" to 49000, "content" to "CK $id", "gateway" to "MB"), "Apikey khoa"); check(until(14000) { shown("Mở khóa rồi") }, "tiền về là mở khóa"); Thread.sleep(700); check(full(text("Chơi ngay")), "nút Chơi ngay hiện trọn")
        }; theme(0)
        shot("k70_chat", ChatActivity::class.java) { save("k69_chat"); check(shown("Không kích hoạt được") && full(text("Không kích hoạt được")), "nhắn tin: thấy cách tự xử lý"); keys("chat:field"); check(full(byTag("chat:field")), "đang mở bàn phím vẫn thấy ô nhắn") }
        shot("k71_account", AccountActivity::class.java); fresh(selling = false); Bridge.svc = null
        cmd("wm size 1080x2340"); ins.uiAutomation.setRotation(android.app.UiAutomation.ROTATION_FREEZE_0); Thread.sleep(700)
    }

    /** Có bản mới: thẻ ở Trang chủ, bắt buộc cập nhật. Tự cài thật thì thử ở .github/e2e.sh vì app bị thay giữa chừng. */
    @Test fun k_update() {
        put2("== k_update"); fresh(selling = false); Bridge.svc = Fake()
        ql("ban", "build" to 9001, "name" to "0.99", "notes" to "Sửa chọc khe ra sút trên màn 20:9.", "main" to obj("url" to "/apk/khong-co.apk", "size" to 14_000_000, "sha" to "00"), "test" to obj("url" to "/apk/t.apk", "size" to 1, "sha" to "00"))
        check(Cloud.ping(ctx).update == null, "chưa duyệt thì khách không thấy"); ql("ban/9001/phat-hanh", "percent" to 100); Cloud.ping(ctx); check(Updater.known(ctx)?.build == 9001, "duyệt rồi thì khách thấy bản mới")
        home("k50_update") { check(shown("Có bản mới 0.99"), "thẻ bản mới ở Trang chủ"); tapExact("Cập nhật", 300); check(until(15000) { shown("Chưa tải được bản mới") }, "tải lỗi thì báo, bấm lại được") }; theme(1); home("k50_update_light"); theme(0)
        ql("cai-dat", "min_build" to 9001); Cloud.ping(ctx); home("k51_must") { check(until(5000) { shown("Cần cập nhật để chơi tiếp") }, "bản quá cũ thì bắt cập nhật"); Thread.sleep(500) }; fresh(selling = false)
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

    companion object {
        fun screenB64(): String { val b = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return "ERR"; val o = java.io.ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.JPEG, 80, o); return android.util.Base64.encodeToString(o.toByteArray(), android.util.Base64.NO_WRAP) }
        @Volatile var GAME = ""; @Volatile var STATE = "{}"; @Volatile var STATUS = "Đang tắt" }
}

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
        override fun auto(cmd: String?) = "Đang tắt"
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
            save(name)
            ins.runOnMainSync { a.finish() }
            Thread.sleep(200)
        } catch (e: Throwable) {
            File(out, "$name.err.txt").writeText(android.util.Log.getStackTraceString(e))
        }
    }

    private fun roots(): List<View> = WindowInspector.getGlobalWindowViews()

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
        home("01_home_sleep_dark")
        Bridge.svc = Fake()
        home("02_home_nopad_dark")
        theme(1); home("03_home_nopad_light"); theme(0)
        Bridge.svc = null; theme(1); home("04_home_sleep_light"); theme(0)
        Bridge.svc = Fake()
        shot("05_padtest_nopad", PadTestActivity::class.java)
    }

    @Test fun b_withPad() {
        Bridge.svc = Fake()
        home("10_home_ready_dark")
        Bridge.running = true; home("11_home_running_dark"); Bridge.running = false
        theme(1); home("12_home_ready_light")
        Bridge.running = true; home("13_home_running_light"); Bridge.running = false; theme(0)
        moreGames()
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
        shot("50_setup", SetupActivity::class.java)
        shot("51_padtest", PadTestActivity::class.java)
        shot("52_support", SupportActivity::class.java)
        shot("53_guide", GuideActivity::class.java)
        shot("54_intro", IntroActivity::class.java)
        shot("55_sensitivity", SensitivityActivity::class.java)
        shot("56_bindings", BindingsActivity::class.java)
        shot("57_autorules", AutoRulesActivity::class.java)
        dialogs(pubg)
    }

    private fun dialogs(pubg: String) {
        home("60_dlg_create", 1) { tap("Thêm") }
        home("61_dlg_picker", 1) { tap("Thêm"); tap("đã cài", 1800) }
        home("62_dlg_template", 1) { tap("Thêm"); tap("tự đặt tên"); tap("Tiếp") }
        home("63_dlg_theme", 2) { tap("Giao diện") }
        home("64_dlg_backup", 2) { tap("Sao lưu") }
        home("65_dlg_terms", 2) { tap("Điều khoản") }
        shot("66_dlg_mouse", GameActivity::class.java, pubg) { tap("Chuột ảo") }
        home("67_coach") { ins.runOnMainSync { Coach.show(it.window.decorView as ViewGroup, "x", listOf(Coach.Step("c:status", "Thẻ trạng thái", "Cho biết PadMap đã kích hoạt chưa và tay cầm đã kết nối chưa."))) }; Thread.sleep(500) }
    }
}

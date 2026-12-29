package io.github.tellyskin.theme

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.HardwareRenderer
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.media.ImageReader
import android.view.KeyEvent
import android.view.View
import io.github.tellyskin.home.AppColor
import io.github.tellyskin.home.HomeItem
import io.github.tellyskin.saver.SaverView
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.ParameterizedRobolectricTestRunner.Parameters
import org.robolectric.Robolectric
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Opens every theme file as the app does and draws it with real Android views. The pictures go to build/theme-pictures. */
@RunWith(ParameterizedRobolectricTestRunner::class)
class ThemePicturesTest(private val name: String) {
    @get:Rule val temp = TemporaryFolder()
    private val activity = run {
        // As on a TV with a remote. In touch mode nothing takes the focus.
        org.robolectric.shadows.ShadowInstrumentation.getInstrumentation().setInTouchMode(false)
        android.os.SystemClock.setCurrentTimeMillis(java.util.GregorianCalendar(2026, 11, 29, 10, 8).timeInMillis)
        Robolectric.buildActivity(Activity::class.java).setup().get()
    }

    /** Made-up apps, so no real logo gets into a theme's preview. The last two have only an icon. */
    private fun apps(count: Int): List<HomeItem> {
        val colors = listOf(0xE5484D, 0x1F8BFF, 0x7C4DFF, 0x12B886, 0xFFB000, 0xFF6B9D, 0x21C7D9)
        val names = listOf("TV", "Cinema", "Kids", "Prime Stories", "Songs", "Photo Album", "Weather")
        return List(count - 1) { i ->
            val icon = i >= 5
            val color = colors[i] or 0xFF000000.toInt()
            val picture = if (icon) picture(96, 96) { drawCircle(48f, 48f, 44f, it.apply { this.color = color }); drawCircle(48f, 48f, 16f, it.apply { this.color = -1 }) }
            else picture(320, 180) { drawColor(color); it.color = -1; it.textSize = if (names[i].length > 8) 44f else 64f; it.textAlign = Paint.Align.CENTER; it.isFakeBoldText = true; drawText(names[i], 160f, 110f, it) }
            HomeItem("app$i", names[i], picture, AppColor.of(intArrayOf(color)), edge = color.takeUnless { icon })
        } + HomeItem("all-apps", "All apps", activity.getDrawable(io.github.tellyskin.R.drawable.all_apps))
    }

    private fun picture(w: Int, h: Int, draw: Canvas.(Paint) -> Unit): Drawable =
        BitmapDrawable(activity.resources, Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { Canvas(it).draw(Paint(Paint.ANTI_ALIAS_FLAG)) })

    private fun shoot(view: View, file: String): Bitmap {
        // Through Android's graphics pipeline, because a plain Canvas leaves out rounded corners.
        val reader = ImageReader.newInstance(SCREEN_W, SCREEN_H, PixelFormat.RGBA_8888, 1)
        val node = RenderNode("theme").apply { setPosition(0, 0, SCREEN_W, SCREEN_H) }
        view.draw(node.beginRecording())
        node.endRecording()
        HardwareRenderer().run { setSurface(reader.surface); setContentRoot(node); createRenderRequest().setWaitForPresent(true).syncAndDraw(); destroy() }
        val picture = Bitmap.createBitmap(SCREEN_W, SCREEN_H, Bitmap.Config.ARGB_8888)
        reader.acquireNextImage().use { picture.copyPixelsFromBuffer(it.planes[0].buffer) }
        reader.close()
        File("build/theme-pictures").apply { mkdirs() }.resolve("$file.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return picture
    }

    /** Packs the theme's folder first, so it goes through the same checks as a file from a phone. */
    private fun open() = ThemePackage.install(temp.newFile("$name.tvtheme").also { file ->
        val folder = File("../themes/$name")
        ZipOutputStream(file.outputStream()).use { zip ->
            folder.walk().filter { it.isFile }.forEach { zip.putNextEntry(ZipEntry(it.relativeTo(folder).invariantSeparatorsPath)); zip.write(it.readBytes()) }
        }
    }, temp.root) {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeStream(it, null, o)
        Size(o.outWidth, o.outHeight).takeIf { s -> s.w > 0 }
    }

    @Test fun `draws with one, four and eight apps, and the remote moves between them`() {
        val spec = open()
        val pictures = spec.pictures.associateWith { BitmapFactory.decodeFile(File(temp.root, "${spec.id}/$it").path) }
        for (count in listOf(1, 4, 8)) for (motion in listOf(Motion.FULL, Motion.STILL)) {
            var left = false
            var shot = false
            val view = ThemeView(activity, spec, spec.font, pictures, apps(count), motion, 0, {}, {}, { left = true }, {})
            activity.setContentView(view)
            view.measure(View.MeasureSpec.makeMeasureSpec(SCREEN_W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(SCREEN_H, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, SCREEN_W, SCREEN_H)
            assertTrue(view.focusSelected())
            fun press(key: Int) {
                view.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
                org.robolectric.shadows.ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS)
            }
            val seen = mutableSetOf(view.selected)
            press(0)
            if (motion == Motion.STILL && count == 8) shoot(view, "$name-first")
            repeat(count * 3) { k ->
                press(if (k % 2 == 1) KeyEvent.KEYCODE_DPAD_DOWN else KeyEvent.KEYCODE_DPAD_RIGHT); seen += view.selected
                if (motion == Motion.FULL && !shot && (view.selected >= 2 || count == 1)) {
                    shot = true
                    val lit = shoot(view, "$name-$count").run { var n = 0; for (y in 0 until SCREEN_H step 8) for (x in 0 until SCREEN_W step 8) getPixel(x, y).let { if (maxOf(Color.red(it), Color.green(it), Color.blue(it)) > 110) n++ }; n }
                    assertTrue("$name $count is almost black: $lit", lit > 25)
                }
            }
            assertTrue("$name $count: the remote moves nothing", count == 1 || seen.size > 2)
            press(KeyEvent.KEYCODE_DPAD_UP)
            if (count == 1) assertTrue("$name: Up must lead to Inputs and Settings", left)
        }
    }

    @Test fun `its screensaver is dark but not empty`() {
        val spec = open()
        val pictures = spec.pictures.associateWith { BitmapFactory.decodeFile(File(temp.root, "${spec.id}/$it").path) }
        val view = SaverView(activity, spec, spec.font, pictures, Motion.LIGHT)
        activity.setContentView(view)
        org.robolectric.shadows.ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS)
        val picture = shoot(view, "$name-saver")
        val light = (0 until SCREEN_H step 8).flatMap { y -> (0 until SCREEN_W step 8).map { x -> Color.luminance(picture.getPixel(x, y)) } }
        assertTrue("$name: nothing to see", light.count { it > .2f } > 20)
        assertTrue("$name: too bright, ${light.average()}", light.average() < .06)
    }

    companion object {
        @JvmStatic @Parameters(name = "{0}")
        fun themes() = File("../themes").listFiles()!!.filter { it.isDirectory }.map { arrayOf(it.name) }.sortedBy { it[0] }
    }
}

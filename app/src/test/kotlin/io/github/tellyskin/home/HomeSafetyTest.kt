package io.github.tellyskin.home

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.graphics.drawable.BitmapDrawable
import io.github.tellyskin.saver.SaverView
import io.github.tellyskin.theme.DotsView
import io.github.tellyskin.theme.Layer
import io.github.tellyskin.theme.Motion
import io.github.tellyskin.theme.ThemeSpec
import io.github.tellyskin.theme.ThemeView
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowInstrumentation
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/** Things that would leave the family without a home screen. */
@RunWith(RobolectricTestRunner::class)
class HomeSafetyTest {
    private fun View.all(): List<View> = listOf(this) + ((this as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { g.getChildAt(it).all() } } ?: emptyList())
    private fun wait(done: () -> Boolean) {
        val end = System.nanoTime() + 20_000_000_000
        while (!done()) { check(System.nanoTime() < end) { "nothing happened" }; Thread.sleep(20); ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS) }
    }

    @Before fun remote() = ShadowInstrumentation.getInstrumentation().setInTouchMode(false)

    @Test fun `an app update while the screensaver is tried leaves no freed picture on the screen`() {
        val home = Robolectric.buildActivity(HomeActivity::class.java).setup().get()
        wait { home.ready }
        home.closeDownTo(null)
        home.settings(HomeActivity.Part.SAVER)
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        home.window.decorView.all().last { it.contentDescription?.startsWith("See it now") == true }.performClick()
        assertTrue(home.window.decorView.all().any { it is SaverView })
        val theme = home.window.decorView.all().first { it is ThemeView }
        home.sendBroadcast(Intent(Intent.ACTION_PACKAGE_CHANGED, Uri.parse("package:com.example")))
        wait { theme !in home.window.decorView.all() }
        val freed = home.window.decorView.all().filter { ((it as? ImageView)?.drawable as? BitmapDrawable)?.bitmap?.isRecycled == true }
        assertTrue("$freed", freed.isEmpty())
    }

    @Test fun `one crash is counted once, also after the screen was made again`() {
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Robolectric.buildActivity(HomeActivity::class.java).setup().pause().stop().destroy()
        assertSame(before, Thread.getDefaultUncaughtExceptionHandler())
    }

    @Test fun `the selected app has its ring from the start`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val items = List(3) { HomeItem("app$it", "App $it", null) }
        val view = ThemeView(activity, ThemeSpec.PLAIN, "clean", emptyMap(), items, Motion.STILL, 0, {}, {}, {}, {})
        val ring = view.all().first { it.isFocusable && it.contentDescription == "App 0" }.foreground
        val picture = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        ring.setBounds(0, 0, 100, 100)
        ring.draw(Canvas(picture))
        assertTrue(Color.alpha(picture.getPixel(50, 1)) > 200)
    }

    @Test fun `an app without a name can be shown in lamps`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        DotsView(activity, listOf(HomeItem("nameless", " ", null), HomeItem("b", "", null)), Color.WHITE, false).show(1, active = true, animate = false)
    }

    @Test fun `a drifting screensaver picture never shows its edges`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val plain = ThemeSpec.PLAIN
        val spec = ThemeSpec("a.b", "", "", 1, plain.colors, "clean", listOf(Layer.Image("images/a.webp", depth = 4f)) + plain.layers)
        val view = ThemeView(activity, spec, "clean", mapOf("images/a.webp" to Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)), emptyList(), Motion.FULL, 0, {}, {}, {}, {})
        activity.setContentView(view)
        view.drift()
        val picture = view.all().first { it is ImageView }
        repeat(20) {
            ShadowLooper.idleMainLooper(50, TimeUnit.MILLISECONDS)
            assertTrue("${picture.scaleX} ${picture.translationX}", 1920 * (picture.scaleX - 1) / 2 >= kotlin.math.abs(picture.translationX))
        }
    }

    @Test fun `the moving light leaves the black of a picture black`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val plain = ThemeSpec.PLAIN
        val spec = ThemeSpec("a.b", "", "", 1, plain.colors, "clean", listOf(Layer.Image("images/a.webp", sweep = true)) + plain.layers)
        val black = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.BLACK) }
        val view = ThemeView(activity, spec, "clean", mapOf("images/a.webp" to black), emptyList(), Motion.FULL, 0, {}, {}, {}, {})
        activity.setContentView(view)
        ShadowLooper.idleMainLooper(2, TimeUnit.SECONDS)
        val drawn = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888).also { view.draw(android.graphics.Canvas(it)) }
        val brightest = (0 until 1920 step 20).maxOf { android.graphics.Color.red(drawn.getPixel(it, 540)) }
        assertTrue("$brightest", brightest < 8)
    }
}

package io.github.tellyskin.home

import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import io.github.tellyskin.theme.ThemeView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowInstrumentation
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.concurrent.TimeUnit

/** The real home screen: Settings > Wallpaper. */
@RunWith(RobolectricTestRunner::class)
class WallpaperSettingsTest {
    private lateinit var home: HomeActivity
    private val deep = "io.github.tellyskin.deep-field"
    private lateinit var photo: String

    private fun wait(done: () -> Boolean) {
        val end = System.nanoTime() + 20_000_000_000
        while (!done()) { check(System.nanoTime() < end) { "nothing happened" }; Thread.sleep(20); ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS) }
    }
    private fun View.all(): List<View> = listOf(this) + ((this as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { g.getChildAt(it).all() } } ?: emptyList())
    private fun row(text: String) = home.window.decorView.all().last { it.isClickable && it.contentDescription?.startsWith(text) == true }
    private fun drawn() = home.window.decorView.all().first { it is ThemeView }
    /** Presses OK on a new wallpaper and waits until it is drawn, so that nothing is left for the next test. */
    private fun use(text: String) { val before = drawn(); press(text); wait { drawn() !== before } }
    private fun press(text: String) { row(text).performClick(); ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS) }

    @Before fun open() {
        ShadowInstrumentation.getInstrumentation().setInTouchMode(false)
        val app = RuntimeEnvironment.getApplication()
        val file = File(app.cacheDir, "photo").apply { outputStream().use { Bitmap.createBitmap(64, 36, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) } }
        photo = app.themeStore().apply { choose(deep) }.addWallpaper(deep, file)
        home = Robolectric.buildActivity(HomeActivity::class.java).setup().get()
        wait { home.ready }
        home.closeDownTo(null)
        home.settings(HomeActivity.Part.WALLPAPER)
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
    }

    @Test fun `my photo can be chosen, and the theme's own look again`() {
        press("My picture 1")
        assertNull("only shown until it is chosen", home.themes.wallpaper(deep))
        use("My picture 1")
        assertEquals(photo, home.themes.wallpaper(deep))
        home.settings(HomeActivity.Part.WALLPAPER)
        assertTrue(row("My picture 1").contentDescription.contains("In use now"))
        press("The theme")
        use("The theme")
        assertNull(home.themes.wallpaper(deep))
    }

    @Test fun `my photo can be removed after a question`() {
        row("My picture 1").performLongClick()
        press("Yes, remove it")
        assertEquals(1, home.themes.wallpapers(deep).size)
    }
}

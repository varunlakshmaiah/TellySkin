package io.github.tellyskin.saver

import android.Manifest
import android.provider.Settings
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import io.github.tellyskin.home.HomeActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowInstrumentation
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/** The real home screen, from its Settings to the TV's own setting. */
@RunWith(RobolectricTestRunner::class)
class SaverSettingsTest {
    private lateinit var home: HomeActivity
    private fun wait(done: () -> Boolean) {
        val end = System.nanoTime() + 20_000_000_000
        while (!done()) { check(System.nanoTime() < end) { "nothing happened" }; Thread.sleep(20); ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS) }
    }
    private fun View.all(): List<View> = listOf(this) + ((this as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { g.getChildAt(it).all() } } ?: emptyList())
    private fun views() = home.window.decorView.all()
    private fun press(text: String) { views().last { it.isClickable && it.contentDescription?.startsWith(text) == true }.performClick(); ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS) }
    private fun chosen() = Settings.Secure.getString(home.contentResolver, "screensaver_components")

    @Before fun open() {
        ShadowInstrumentation.getInstrumentation().setInTouchMode(false)
        home = Robolectric.buildActivity(HomeActivity::class.java).setup().get()
        wait { home.ready }
        home.closeDownTo(null)
        home.settings(HomeActivity.Part.SAVER)
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
    }

    @Test fun `without the permission nothing changes and the panel says what to do`() {
        press("TellySkin")
        assertNull(chosen())
        assertTrue(views().any { it is TextView && "pm grant io.github.tellyskin" in it.text })
    }

    @Test fun `with the permission it switches there and back`() {
        shadowOf(home.application).grantPermissions(Manifest.permission.WRITE_SECURE_SETTINGS)
        Settings.Secure.putString(home.contentResolver, "screensaver_components", "com.google/.Backdrop")
        press("TellySkin")
        assertEquals("io.github.tellyskin/io.github.tellyskin.saver.ThemeSaver", chosen())
        press("The TV")
        assertEquals("com.google/.Backdrop", chosen())
    }

    @Test fun `see it now fills the screen until a button is pressed`() {
        press("See it now")
        val saver = views().single { it is SaverView }
        assertTrue(saver.isFocused)
        home.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER))
        assertFalse(views().any { it is SaverView })
    }
}

package io.github.tellyskin.update

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import io.github.tellyskin.home.HomeActivity
import io.github.tellyskin.home.saved
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowInstrumentation
import org.robolectric.shadows.ShadowLooper
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit

/** Settings > Updates on the real home screen, with a pretend GitHub. */
@RunWith(RobolectricTestRunner::class)
class UpdateSettingsTest {
    private lateinit var home: HomeActivity
    private var github: (String) -> InputStream = { throw IOException("offline") }
    private val asked = mutableListOf<String>()

    private fun View.all(): List<View> = listOf(this) + ((this as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { g.getChildAt(it).all() } } ?: emptyList())
    private fun views() = home.window.decorView.all()
    private fun says(text: String) = views().any { it is TextView && text in it.text }
    private fun wait(done: () -> Boolean) {
        val end = System.nanoTime() + 20_000_000_000
        while (!done()) { check(System.nanoTime() < end) { "nothing happened" }; Thread.sleep(20); ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS) }
    }
    private fun press(text: String) = views().last { it.isClickable && it.contentDescription?.startsWith(text) == true }.performClick()
    private fun release(version: String) = """{"tag_name":"v$version","body":"Better","assets":[{"name":"TellySkin.apk","size":9,"digest":"sha256:${"0".repeat(64)}"}]}""".byteInputStream()

    @Before fun open() {
        Updates.fetch = { synchronized(asked) { asked += it }; github(it) }
        ShadowInstrumentation.getInstrumentation().setInTouchMode(false)
        home = Robolectric.buildActivity(HomeActivity::class.java).setup().get()
        wait { home.ready }
        home.closeDownTo(null)
        home.settings(HomeActivity.Part.UPDATES)
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
    }

    @After fun close() { Updates.fetch = ::https }

    @Test fun `a newer version is offered with what is new`() {
        github = { release("99.0.0") }
        press("Check for updates")
        wait { says("99.0.0") }
        assertTrue(says("Better"))
        assertTrue("Android must allow it first", views().any { it.isClickable && it.contentDescription?.startsWith("Allow updates") == true })
        shadowOf(home.packageManager).setCanRequestPackageInstalls(true)
        press("Look once a day") // Draws the page again.
        assertTrue(views().any { it.isClickable && it.contentDescription?.startsWith("Update to 99.0.0") == true })
    }

    @Test fun `the same version means up to date, and so does a page without releases`() {
        github = { release("0.0.1") }
        press("Check for updates")
        wait { says("You have the newest") }
        github = { throw FileNotFoundException() }
        press("Check for updates")
        wait { asked.size == 2 && says("You have the newest") }
    }

    @Test fun `without internet it says so`() {
        press("Check for updates")
        wait { says("Cannot reach GitHub") }
    }

    @Test fun `a file that does not fit its checksum is never installed`() {
        github = { if ("api.github.com" in it) release("99.0.0") else "wrong app".byteInputStream() }
        shadowOf(home.packageManager).setCanRequestPackageInstalls(true)
        press("Check for updates")
        wait { says("99.0.0") }
        press("Update to 99.0.0")
        wait { says("not complete") }
        assertTrue(home.packageManager.packageInstaller.mySessions.isEmpty())
    }

    @Test fun `it looks once a day, and not at all when switched off`() {
        github = { release("99.0.0") }
        val saved = home.saved()
        val now = 1_800_000_000_000
        val updates = Updates(home, saved) {}
        assertTrue(updates.due(now))
        saved.edit().putLong("updateChecked", now).apply()
        assertFalse(updates.due(now + 3_600_000))
        assertTrue(updates.due(now + 25 * 3_600_000))
        assertTrue("a clock that went back must not stop it", updates.due(now - 1000 * 3_600_000L))
        press("Look once a day")
        assertFalse(updates.due(now + 25 * 3_600_000))
        assertEquals(0, asked.size)
    }
}

package io.github.tellyskin.home

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import io.github.tellyskin.camera.Camera
import io.github.tellyskin.camera.CameraActivity
import io.github.tellyskin.camera.defaultView
import io.github.tellyskin.camera.multiCam
import io.github.tellyskin.camera.saveCameraNumbers
import io.github.tellyskin.remote.Job
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowInstrumentation
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/** Settings, Cameras: a second way to set up and open cameras. */
@RunWith(RobolectricTestRunner::class)
class CameraSettingsTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private fun View.all(): List<View> = listOf(this) + ((this as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { g.getChildAt(it).all() } } ?: emptyList())
    private fun HomeActivity.row(name: String) = window.decorView.all().last { it.contentDescription?.startsWith(name) == true }
    private fun HomeActivity.has(name: String) = window.decorView.all().any { it.contentDescription?.startsWith(name) == true }
    private fun HomeActivity.opened(): Intent = shadowOf(this).nextStartedActivity

    @Before fun remote() = ShadowInstrumentation.getInstrumentation().setInTouchMode(false)

    private fun settings(): HomeActivity {
        val home = Robolectric.buildActivity(HomeActivity::class.java).setup().get()
        val end = System.nanoTime() + 20_000_000_000
        while (!home.ready) { check(System.nanoTime() < end) { "nothing happened" }; Thread.sleep(20); ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS) }
        home.closeDownTo(null)
        home.settings(HomeActivity.Part.CAMERAS)
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        return home
    }

    private fun same(expected: Intent, real: Intent) {
        assertEquals(expected.component, real.component)
        for (key in expected.extras!!.keySet() + real.extras!!.keySet()) assertEquals(key, expected.extras!!.get(key), real.extras!!.get(key))
    }

    @Test fun `without a recorder it offers only the setup`() {
        val home = settings()
        assertTrue(!home.has("Camera 1") && !home.has("MultiCam"))
        home.row("Set up cameras").performClick()
        same(CameraActivity.intent(app, setup = true), home.opened())
    }

    @Test fun `each camera opens, and the recorder can be set up again`() {
        saveCameraNumbers(app, listOf(0, 1, 2).map { Camera(it, "/live/$it") })
        val home = settings()
        home.row("Camera 2").performClick()
        same(CameraActivity.intent(app, Job.Cameras(listOf(2))), home.opened())
        home.row("Add or change cameras").performClick()
        same(CameraActivity.intent(app, setup = true), home.opened())
    }

    @Test fun `a camera gets a name that is easy to remember`() {
        saveCameraNumbers(app, listOf(1, 2).map { Camera(it, "/live/$it") })
        val home = settings()
        home.row("Name your cameras").performClick()
        home.row("Camera 2").performClick()
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog() as android.app.AlertDialog
        (dialog.window!!.decorView.all().first { it is android.widget.EditText } as android.widget.EditText).setText("Garden")
        dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick()
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        assertTrue(home.row("Garden").isShown)
        home.pop()
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        home.row("Garden").performClick()
        same(CameraActivity.intent(app, Job.Cameras(listOf(2))), home.opened())
    }

    @Test fun `several cameras open together`() {
        saveCameraNumbers(app, listOf(0, 1, 2, 3).map { Camera(it, "/live/$it") })
        val home = settings()
        home.row("MultiCam").performClick()
        home.row("Camera 1").performClick()
        home.row("Camera 3").performClick()
        home.row("Use these cameras").performClick()
        same(CameraActivity.intent(app, Job.Cameras(listOf(1, 3))), home.opened())
    }

    @Test fun `MultiCam remembers its cameras`() {
        saveCameraNumbers(app, listOf(0, 1, 2, 3).map { Camera(it, "/live/$it") })
        val home = settings()
        assertTrue(home.has("MultiCam. Choose two to 6 cameras"))
        home.row("MultiCam").performClick()
        home.row("Camera 1").performClick()
        home.row("Camera 3").performClick()
        home.row("Use these cameras").performClick()
        assertEquals(listOf(1, 3), multiCam(app))
        home.opened()
        home.closeDownTo(null)
        home.settings(HomeActivity.Part.CAMERAS)
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        assertTrue(home.has("MultiCam. Cameras 1, 3"))
        home.row("MultiCam").performClick()
        home.row("Camera 2").performClick()
        home.row("Use these cameras").performClick()
        same(CameraActivity.intent(app, Job.Cameras(listOf(1, 3, 2))), home.opened())
    }

    @Test fun `the Cameras icon can open one camera or several`() {
        saveCameraNumbers(app, listOf(0, 1, 2, 3).map { Camera(it, "/live/$it") })
        val home = settings()
        assertTrue(home.has("Default view. The Cameras icon opens: All cameras"))
        home.row("Default view").performClick()
        home.row("Camera 2").performClick()
        assertEquals(listOf(2), defaultView(app))
        assertTrue(home.has("Default view. The Cameras icon opens: Camera 2"))
        home.row("Default view").performClick()
        home.row("MultiCam").performClick()
        home.row("Camera 1").performClick()
        home.row("Camera 3").performClick()
        home.row("Use these cameras").performClick()
        assertEquals(listOf(1, 3), defaultView(app))
        assertTrue(home.has("Default view. The Cameras icon opens: Cameras 1, 3"))
        assertEquals(null, shadowOf(home).nextStartedActivity)
    }

    @Test fun `a single camera needs no default`() {
        saveCameraNumbers(app, listOf(Camera(1, "/live/1")))
        assertTrue(!settings().has("Default view"))
    }

    @Test fun `every part of Settings fits on the screen`() {
        val home = settings()
        val last = home.window.decorView.all().first { it is TextView && it.text == "TV settings" }
        val tab = generateSequence(last) { it.parent as View }.first { it.isFocusable }
        val list = tab.parent as View
        assertTrue("${tab.bottom} of ${list.height}", tab.bottom <= list.height)
    }
}

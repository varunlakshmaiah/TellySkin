package io.github.tellyskin.remote

import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import io.github.tellyskin.camera.Camera
import io.github.tellyskin.camera.CameraActivity
import io.github.tellyskin.camera.saveCameraNumbers
import io.github.tellyskin.home.HomeActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowInstrumentation
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/** From Settings > Remote buttons to the cameras, in the real home screen. */
@RunWith(RobolectricTestRunner::class)
class CameraButtonTest {
    private val red = ButtonId(0, 0, 0, KeyEvent.KEYCODE_PROG_RED)
    private lateinit var home: HomeActivity
    private val app get() = RuntimeEnvironment.getApplication()

    private fun View.all(): List<View> = listOf(this) + ((this as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { g.getChildAt(it).all() } } ?: emptyList())
    private fun views() = home.window.decorView.all()
    private fun settle() = ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
    private fun row(text: String) = views().lastOrNull { it.isFocusable && it.contentDescription?.startsWith(text) == true } ?: error("no \"$text\" in ${views().mapNotNull { it.contentDescription }}")
    private fun choose(vararg rows: String) = rows.forEach { row(it).performClick(); settle() }
    private fun press() { for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) home.dispatchKeyEvent(KeyEvent(0, 50, action, red.keyCode, 0)); settle() }

    private fun open() {
        ShadowInstrumentation.getInstrumentation().setInTouchMode(false)
        home = Robolectric.buildActivity(HomeActivity::class.java).setup().get()
        val end = System.nanoTime() + 20_000_000_000
        while (!home.ready) { check(System.nanoTime() < end); Thread.sleep(20); settle() }
        home.closeDownTo(null)
        ButtonWizard(home).also { Buttons.wizard = it::onKey }.open()
        settle()
        press() // Finds the button. Android has no key names here, so Red is "Button 0".
    }

    @After fun reset() { Buttons.map(app).reset(); Buttons.wizard = null }

    @Test fun `a button gets a group of cameras and then opens it`() {
        saveCameraNumbers(app, (0..7).map { Camera(it, "") })
        open()
        choose("Button 0", "When pressed", "Cameras", "MultiCam", "Camera 1", "Camera 2", "Camera 4", "Camera 5", "Camera 6", "Camera 7")
        assertTrue("a seventh could be chosen", !row("Camera 3").isClickable)
        choose("Camera 5", "Camera 6", "Camera 7", "Use these cameras")
        press()
        choose("Keep")
        assertEquals(Job.Cameras(listOf(1, 2, 4)), Buttons.map(app).find(red)?.press)
        assertTrue(views().any { it is TextView && "Cameras 1, 2, 4" in it.text })

        home.closeDownTo(null)
        Buttons.wizard = null
        press()
        val opened = shadowOf(home).nextStartedActivity
        assertEquals(CameraActivity::class.java.name, opened.component?.className)
        assertEquals("cameras:1,2,4", opened.getStringExtra("view"))
    }

    @Test fun `a button gets one camera`() {
        saveCameraNumbers(app, (0..5).map { Camera(it, "") })
        open()
        choose("Button 0", "When pressed", "Cameras", "Camera 3", "Keep")
        assertEquals(Job.Cameras(listOf(3)), Buttons.map(app).find(red)?.press)
    }

    @Test fun `without a recorder it leads to its setup`() {
        open()
        choose("Button 0", "When pressed", "Cameras")
        assertEquals(CameraActivity::class.java.name, shadowOf(home).nextStartedActivity.component?.className)
    }
}

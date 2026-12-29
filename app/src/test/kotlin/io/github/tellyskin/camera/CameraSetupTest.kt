package io.github.tellyskin.camera

import android.app.Activity
import android.content.Context
import android.text.method.PasswordTransformationMethod
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import io.github.tellyskin.R
import io.github.tellyskin.home.askText
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowInstrumentation
import org.robolectric.shadows.ShadowLooper
import java.net.ServerSocket
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** Setting up the recorder with nothing but a remote. The pretend recorder refuses every login. */
@RunWith(RobolectricTestRunner::class)
class CameraSetupTest {
    private val server = ServerSocket(0)
    private val logins = AtomicInteger()

    @Before fun start() {
        ShadowInstrumentation.getInstrumentation().setInTouchMode(false)
        thread(isDaemon = true) {
            while (!server.isClosed) try {
                val socket = server.accept()
                thread(isDaemon = true) { socket.use {
                    val input = it.getInputStream().bufferedReader()
                    while (true) {
                        val head = generateSequence { input.readLine() }.takeWhile { line -> line.isNotEmpty() }.toList().ifEmpty { break }
                        if (head.any { line -> line.startsWith("Authorization") }) logins.incrementAndGet()
                        it.getOutputStream().write("RTSP/1.0 401 Unauthorized\r\nCSeq: 1\r\nWWW-Authenticate: Digest realm=\"vigi\", nonce=\"1\"\r\nContent-Length: 0\r\n\r\n".toByteArray())
                    }
                } }
            } catch (e: Exception) { /* The test is over, or the other side hung up. */ }
        }
    }

    @After fun stop() = server.close()

    private fun View.all(): List<View> = listOf(this) + ((this as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { g.getChildAt(it).all() } } ?: emptyList())
    private fun Activity.all() = window.decorView.all()
    private fun Activity.row(name: String) = all().first { it.contentDescription?.startsWith(name) == true && it !is EditText }
    private fun Activity.field(name: String) = all().first { it is EditText && it.contentDescription == name } as EditText
    private fun Activity.says(text: String) = all().any { it is TextView && it.isShown && text in it.text }
    private fun Activity.press(key: Int) { dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key)); dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key)); idle() }
    private fun idle() = ShadowLooper.idleMainLooper(500, TimeUnit.MILLISECONDS)
    private fun Activity.keyboard() = shadowOf(getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).isSoftInputVisible
    private fun hidden(field: EditText) = field.transformationMethod is PasswordTransformationMethod

    private fun open() = Robolectric.buildActivity(CameraActivity::class.java, CameraActivity.intent(RuntimeEnvironment.getApplication())).setup().visible().get()

    /** Goes to the login by entering the address by hand. */
    private fun login(): CameraActivity {
        val screen = open()
        screen.row("Enter the address").performClick()
        idle()
        assertTrue(screen.field("Address").isFocused && screen.keyboard())
        screen.field("Address").setText("127.0.0.1")
        screen.field("Port").setText("${server.localPort}")
        screen.row("Next").performClick()
        idle()
        return screen
    }

    @Test fun `the keyboard opens by itself for the password, above the lower half`() {
        val screen = login()
        val password = screen.field("Password")
        assertTrue(password.isFocused && screen.keyboard())
        assertTrue("the screen names the recorder", screen.says("127.0.0.1"))
        val at = IntArray(2).also(password::getLocationInWindow)
        assertTrue(at[1] + password.height * screen.window.decorView.height / 1080f <= screen.window.decorView.height * .43f)
    }

    @Test fun `the password can be shown and hidden, and nothing typed is lost`() {
        val screen = login()
        screen.field("Password").setText("s3cret")
        assertTrue(hidden(screen.field("Password")))
        screen.row("Show password").performClick()
        idle()
        assertFalse(hidden(screen.field("Password")))
        assertEquals("s3cret", screen.field("Password").text.toString())
        assertTrue("the remote stays on the button", screen.row("Hide password").isFocused)
        screen.row("Hide password").performClick()
        idle()
        assertTrue(hidden(screen.field("Password")))
    }

    @Test fun `the keyboard's Done key leads to Connect, and the arrows reach everything`() {
        val screen = login()
        screen.field("Password").setText("s3cret")
        screen.field("Password").onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE)
        idle()
        assertTrue(screen.row("Connect").isFocused)
        assertFalse(screen.keyboard())
        screen.press(KeyEvent.KEYCODE_DPAD_UP)
        assertTrue(screen.row("Show password").isFocused)
        screen.press(KeyEvent.KEYCODE_DPAD_UP)
        assertTrue(screen.field("Password").isFocused)
        screen.press(KeyEvent.KEYCODE_DPAD_UP)
        assertTrue(screen.field("User name").isFocused)
    }

    @Test fun `Connect without a password says so and asks nobody`() {
        val screen = login()
        screen.row("Connect").performClick()
        idle()
        assertTrue(screen.says("Type the password first"))
        assertTrue(screen.field("Password").isFocused)
        assertEquals(0, logins.get())
    }

    @Test fun `a refused login is sent once, explains itself and keeps what was typed`() {
        val screen = login()
        screen.field("Password").setText("wrong")
        screen.row("Connect").performClick()
        val end = System.nanoTime() + 15_000_000_000
        while (!screen.says("did not accept")) { check(System.nanoTime() < end) { "no answer" }; Thread.sleep(10); idle() }
        assertEquals("wrong", screen.field("Password").text.toString())
        assertEquals(1, logins.get())
        assertFalse("the message must be readable", screen.keyboard())
    }

    @Test fun `a wrong address is noticed before the login`() {
        val screen = open()
        screen.row("Enter the address").performClick()
        idle()
        screen.field("Address").setText("not an address")
        screen.row("Next").performClick()
        idle()
        assertTrue(screen.says("Check the address"))
        assertTrue(screen.field("Address").isFocused)
    }

    @Test fun `Back to the list and in again keeps what was typed`() {
        val screen = login()
        screen.field("Password").setText("s3cret")
        @Suppress("DEPRECATION") screen.onBackPressed()
        idle()
        screen.row("Enter the address").performClick()
        idle()
        assertEquals("127.0.0.1", screen.field("Address").text.toString())
        screen.row("Next").performClick()
        idle()
        assertEquals("s3cret", screen.field("Password").text.toString())
    }

    @Test fun `also the third field is above a tall keyboard`() {
        val screen = open()
        screen.row("Enter the address").performClick()
        idle()
        val field = screen.field("Number of cameras")
        val at = IntArray(2).also(field::getLocationInWindow)
        assertTrue(at[1] + field.height * screen.window.decorView.height / 1080f <= screen.window.decorView.height * .43f)
    }

    @Test fun `Enter goes one field further, not two`() {
        val screen = open()
        screen.row("Enter the address").performClick()
        idle()
        screen.press(KeyEvent.KEYCODE_ENTER)
        assertTrue(screen.field("Port").isFocused)
        screen.press(KeyEvent.KEYCODE_ENTER)
        screen.press(KeyEvent.KEYCODE_ENTER)
        assertTrue(screen.row("Next").isFocused)
    }

    @Test fun `naming a button opens the keyboard too`() {
        askText(Robolectric.buildActivity(Activity::class.java).setup().get(), R.string.button_name, "", 20) {}
        val mode = ShadowDialog.getLatestDialog().window!!.attributes.softInputMode
        assertEquals(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE, mode and WindowManager.LayoutParams.SOFT_INPUT_MASK_STATE)
    }
}

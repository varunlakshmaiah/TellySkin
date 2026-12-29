package io.github.tellyskin.camera

import android.content.Intent
import android.view.KeyEvent
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import io.github.tellyskin.remote.Button
import io.github.tellyskin.remote.ButtonId
import io.github.tellyskin.remote.ButtonMap
import io.github.tellyskin.remote.Job
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowLooper
import java.net.ServerSocket
import java.security.Provider
import java.security.SecureRandom
import java.security.Security
import java.security.spec.AlgorithmParameterSpec
import java.util.Collections
import java.util.concurrent.TimeUnit
import javax.crypto.KeyGeneratorSpi
import javax.crypto.spec.SecretKeySpec
import kotlin.concurrent.thread

/** The real camera screen with a pretend recorder on this computer. */
@RunWith(RobolectricTestRunner::class)
class CameraViewsTest {
    /** The TV's key store does not exist here, so this one always gives the same key. */
    class SameKey : KeyGeneratorSpi() {
        override fun engineInit(random: SecureRandom?) = Unit
        override fun engineInit(spec: AlgorithmParameterSpec?, random: SecureRandom?) = Unit
        override fun engineInit(size: Int, random: SecureRandom?) = Unit
        override fun engineGenerateKey() = SecretKeySpec(ByteArray(16), "AES")
    }

    private class Keys : Provider("AndroidKeyStore", 1.0, "") {
        init { put("KeyStore.AndroidKeyStore", "com.sun.crypto.provider.JceKeyStore"); put("KeyGenerator.AES", SameKey::class.java.name) }
    }

    private val app get() = RuntimeEnvironment.getApplication()
    private val server = ServerSocket(0)
    /** What was asked, and whether a login came with it. */
    private val asked = Collections.synchronizedList(mutableListOf<Pair<String, Boolean>>())
    private var password = "secret"

    @Before fun recorder() {
        Security.addProvider(Keys())
        thread(isDaemon = true) {
            while (!server.isClosed) try {
                val socket = server.accept()
                thread(isDaemon = true) { socket.use {
                    val input = it.getInputStream().bufferedReader()
                    while (true) {
                        val head = generateSequence { input.readLine() }.takeWhile { line -> line.isNotEmpty() }.toList().ifEmpty { break }
                        val (method, url) = head[0].split(" ")
                        val login = head.find { line -> line.startsWith("Authorization") }
                        if (method == "DESCRIBE") asked += url.substringAfter("//").substringAfter("/") to (login != null)
                        val right = login(listOf("""Digest realm="vigi", nonce="1""""), "admin", password, method, url)
                        val status = if (login != "Authorization: $right") "401 Unauthorized" else "404 Not Found"
                        it.getOutputStream().write("RTSP/1.0 $status\r\nCSeq: 1\r\nWWW-Authenticate: Digest realm=\"vigi\", nonce=\"1\"\r\nContent-Length: 0\r\n\r\n".toByteArray())
                    }
                } }
            } catch (e: Exception) { /* The test is over, or the player hung up. */ }
        }
        CameraStore(app).save(Nvr("127.0.0.1", server.localPort, "admin", "secret", (0..5).map { Camera(it, "/live/$it/1/avm") }))
    }

    @After fun close() { server.close(); Security.removeProvider("AndroidKeyStore") }

    private fun open(vararg numbers: Int) = Robolectric.buildActivity(CameraActivity::class.java, CameraActivity.intent(app, numbers.takeIf { it.isNotEmpty() }?.let { Job.Cameras(it.toList()) })).setup()
    private fun View.all(): List<View> = listOf(this) + ((this as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { g.getChildAt(it).all() } } ?: emptyList())
    private fun CameraActivity.pictures() = window.decorView.all().filterIsInstance<SurfaceView>().size
    private fun CameraActivity.says(text: String) = window.decorView.all().any { it is TextView && it.isShown && text in it.text }
    private fun wait(what: String, done: () -> Boolean) {
        val end = System.nanoTime() + 15_000_000_000
        while (!done()) { check(System.nanoTime() < end) { "$what; asked $asked" }; Thread.sleep(10); ShadowLooper.idleMainLooper(50, TimeUnit.MILLISECONDS) }
    }

    @Test fun `without a button it starts with the first camera, as before`() {
        val screen = open().get()
        assertEquals(1, screen.pictures())
        assertTrue(screen.says("All cameras"))
    }

    @Test fun `a button shows its camera`() {
        val screen = open(3).get()
        assertEquals(1, screen.pictures())
        assertTrue(screen.says("Camera 3"))
    }

    @Test fun `a button shows its group, with the lighter streams first`() {
        val screen = open(1, 2, 4).get()
        assertEquals(3, screen.pictures())
        for (n in listOf(1, 2, 4)) assertTrue(screen.says("Camera $n"))
        wait("no lighter streams") { listOf(1, 2, 4).all { n -> asked.any { it.first == "live/$n/2/avm" } } }
        wait("no full stream after it") { asked.any { it.first == "live/1/1/avm" } }
    }

    @Test fun `setup from Settings asks for the recorder again, and Back leaves without starting a camera`() {
        val screen = Robolectric.buildActivity(CameraActivity::class.java, CameraActivity.intent(app, setup = true)).setup().get()
        assertTrue(screen.says("Enter the address"))
        @Suppress("DEPRECATION") screen.onBackPressed()
        assertTrue(screen.isFinishing)
        Thread.sleep(300)
        assertTrue("$asked", asked.isEmpty())
    }

    @Test fun `cameras that are gone are left out`() {
        assertEquals(2, open(1, 5, 9).get().pictures())
        assertTrue(open(9).get().says("All cameras"))
    }

    @Test fun `a refused login is tried once, not once for each picture`() {
        password = "changed"
        val screen = open(1, 2, 3, 4).get()
        wait("no refusal shown") { screen.window.decorView.all().count { it is TextView && "did not accept" in it.text } == 4 }
        Thread.sleep(300)
        assertEquals(1, asked.count { it.second })
    }

    @Test fun `a refused login is tried once for a single camera too`() {
        password = "changed"
        val screen = open(2).get()
        // The player cannot connect in this test. If it went first, the screen would say that it tries again.
        wait("no refusal shown") { assertTrue(!screen.says("Trying again")); screen.says("did not accept") }
        Thread.sleep(300)
        assertEquals(1, asked.count { it.second })
    }

    @Test fun `another button changes the view without opening a second screen`() {
        val screen = open(1, 2)
        screen.newIntent(CameraActivity.intent(app, Job.Cameras(listOf(5))))
        assertEquals(1, screen.get().pictures())
        assertTrue(screen.get().says("Camera 5"))
    }

    @Test fun `a button for the home screen only also works between cameras`() {
        val red = KeyEvent.KEYCODE_PROG_RED
        // Its own list, because the shared one stays from test to test.
        ButtonMap({ "" }, { app.getSharedPreferences("buttons", 0).edit().putString("buttons", it).commit() }, { 0 }).run { tryOut(Button(ButtonId(0, 0, 0, red), Job.Cameras(listOf(2)), hold = Job.Cameras(listOf(3, 4)))); keep() }
        val screen = open(1).get()
        fun press(ms: Long) { for ((action, time) in listOf(KeyEvent.ACTION_DOWN to 0L, KeyEvent.ACTION_UP to ms)) screen.dispatchKeyEvent(KeyEvent(0, time, action, red, 0)) }
        press(100)
        assertTrue(screen.says("Camera 2") && !screen.says("Camera 1"))
        press(900)
        assertEquals(2, screen.pictures())
    }

    @Test fun `arrows and channel buttons go to the next camera`() {
        val screen = open(2).get()
        for ((key, name) in listOf(KeyEvent.KEYCODE_DPAD_RIGHT to "Camera 3", KeyEvent.KEYCODE_CHANNEL_UP to "Camera 4", KeyEvent.KEYCODE_DPAD_LEFT to "Camera 3", KeyEvent.KEYCODE_CHANNEL_DOWN to "Camera 2")) {
            for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) screen.dispatchKeyEvent(KeyEvent(action, key))
            assertTrue(name, screen.says(name))
        }
    }

    @Test fun `from a group, right opens its first camera alone`() {
        val screen = open(2, 4).get()
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) screen.dispatchKeyEvent(KeyEvent(action, KeyEvent.KEYCODE_DPAD_RIGHT))
        assertEquals(1, screen.pictures())
        assertTrue(screen.says("Camera 2"))
    }

    @Test fun `the home screen learns which cameras there are, but not the login`() {
        open()
        assertEquals((0..5).toList(), cameraNumbers(app))
        assertTrue(app.filesDir.walk().filter { it.isFile }.none { "secret" in it.readText() })
    }
}

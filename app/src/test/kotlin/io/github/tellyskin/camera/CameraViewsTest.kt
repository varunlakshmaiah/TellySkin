package io.github.tellyskin.camera

import android.content.Intent
import android.view.KeyEvent
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.media3.common.C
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
    private var works = emptySet<String>()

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
                        val status = if (login != "Authorization: $right") "401 Unauthorized" else if (works.any(url::endsWith)) "200 OK" else "404 Not Found"
                        it.getOutputStream().write("RTSP/1.0 $status\r\nCSeq: 1\r\nWWW-Authenticate: Digest realm=\"vigi\", nonce=\"1\"\r\nContent-Length: 0\r\n\r\n".toByteArray())
                    }
                } }
            } catch (e: Exception) { /* The test is over, or the player hung up. */ }
        }
        CameraStore(app).save(listOf(recorder(server.localPort, 0..5)))
    }

    private fun recorder(port: Int, numbers: IntRange, password: String = "secret", name: String = "") = Nvr("127.0.0.1", port, "admin", password, numbers.map { Camera(it, "/live/$it/1/avm") }, name)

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

    @Test fun `without a button it starts with the chosen default, one camera or several`() {
        val icon = CameraActivity.intent(app) // The home screen keeps this one, so a later choice must also count.
        saveDefaultView(app, listOf(3))
        val screen = open()
        assertTrue(screen.get().says("Camera 3"))
        saveDefaultView(app, listOf(1, 2))
        screen.newIntent(icon)
        assertEquals(2, screen.get().pictures())
        screen.newIntent(CameraActivity.intent(app, Job.Cameras(listOf(5))))
        assertEquals(1, screen.get().pictures())
        assertTrue(screen.get().says("Camera 5"))
    }

    @Test fun `a default that is gone gives way to the first camera`() {
        saveDefaultView(app, listOf(40))
        assertTrue(open().get().says("All cameras"))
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

    @Test fun `a recorder saved by an earlier version is still there`() {
        val key = SecretKeySpec(ByteArray(16), "AES")
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding").apply { init(javax.crypto.Cipher.ENCRYPT_MODE, key) }
        val old = """{"host":"192.168.1.10","port":554,"user":"admin","password":"secret","cameras":[{"number":3,"path":"/live/3/1/avm"}]}"""
        fun text(b: ByteArray) = android.util.Base64.encodeToString(b, android.util.Base64.NO_WRAP)
        val data = cipher.doFinal(old.toByteArray())
        app.getSharedPreferences("cameras", 0).edit().putString("nvr", text(cipher.iv) + ":" + text(data)).commit()
        val nvr = CameraStore(app).load().single()
        assertEquals(listOf("192.168.1.10", 554, "admin", "secret"), listOf(nvr.host, nvr.port, nvr.user, nvr.password))
        assertEquals(listOf(Camera(3, "/live/3/1/avm")), nvr.cameras)
    }

    @Test fun `cameras of two devices are one list, and one refused login does not stop the other`() {
        // The same pretend recorder, once with a wrong password.
        CameraStore(app).save(listOf(recorder(server.localPort, 0..2, "wrong"), Nvr("localhost", server.localPort, "admin", "secret", listOf(Camera(3, "/lens", "/light")), "Garden")))
        val screen = open(2, 3).get()
        wait("no refusal") { screen.says("did not accept") }
        wait("the other was not asked") { asked.any { it == "light" to true } && asked.any { it == "lens" to true } }
        assertEquals(1, screen.window.decorView.all().count { it is TextView && "did not accept" in it.text })
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) screen.dispatchKeyEvent(KeyEvent(action, KeyEvent.KEYCODE_DPAD_RIGHT))
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) screen.dispatchKeyEvent(KeyEvent(action, KeyEvent.KEYCODE_DPAD_RIGHT))
        assertTrue(screen.says("Camera 3"))
    }

    @Test fun `a second device is added with its own numbers, and can be removed again`() {
        nameCamera(app, 3, "Gate")
        CameraStore(app).save(listOf(recorder(1, 1..3, name = "Hall recorder")))
        works = setOf("/live/1/1/avm", "/live/2/1/avm")
        val controller = Robolectric.buildActivity(CameraActivity::class.java, CameraActivity.intent(app, setup = true)).setup().visible()
        val screen = controller.get()
        fun row(name: String) = screen.window.decorView.all().last { it.isShown && it !is TextView && it.contentDescription?.startsWith(name) == true }
        fun type(name: String, text: String) = (screen.window.decorView.all().first { it is EditText && it.contentDescription == name } as EditText).setText(text)
        fun tap(name: String) { row(name).performClick(); ShadowLooper.idleMainLooper(300, TimeUnit.MILLISECONDS) }
        tap("Enter the address")
        type("Address", "127.0.0.1"); type("Port", "${server.localPort}")
        tap("Next"); type("Password", "secret"); tap("Connect")
        wait("not added") { CameraStore(app).load().size == 2 }
        assertEquals(listOf(1, 2, 3, 4, 5), cameraNumbers(app))
        assertEquals(listOf(4, 5), CameraStore(app).load()[1].cameras.map { it.number })
        assertTrue("the new one is shown", screen.says("Camera 4"))
        controller.newIntent(CameraActivity.intent(app, setup = true))
        ShadowLooper.idleMainLooper(300, TimeUnit.MILLISECONDS)
        tap("Hall recorder"); tap("Remove"); tap("Remove")
        assertEquals(listOf(4, 5), cameraNumbers(app))
        assertEquals("the name does not go to another camera", "Camera 3", cameraName(app, listOf(3)))
    }

    @Test fun `a camera is shown with the name it was given`() {
        nameCamera(app, 2, "  Front door ")
        assertTrue(open(2).get().says("Front door"))
        assertEquals("Front door, Camera 4", cameraName(app, listOf(2, 4)))
        assertEquals("Cameras 1, 4", cameraName(app, listOf(1, 4)))
        nameCamera(app, 2, " ")
        assertEquals("Camera 2", cameraName(app, listOf(2)))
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

    private fun CameraActivity.press(vararg keys: Int) { for (key in keys) for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) dispatchKeyEvent(KeyEvent(action, key)) }
    /** The cameras of the pictures, by the text on them. */
    private fun CameraActivity.shown() = (0..5).filter { n -> window.decorView.all().any { it is TextView && it.text.lines()[0] == "Camera $n" && it.parent.javaClass.simpleName == "Tile" } }

    @Test fun `arrows and channel buttons go to the next camera`() {
        val screen = open(2).get()
        for ((key, name) in listOf(KeyEvent.KEYCODE_DPAD_RIGHT to "Camera 3", KeyEvent.KEYCODE_CHANNEL_UP to "Camera 4", KeyEvent.KEYCODE_DPAD_LEFT to "Camera 3", KeyEvent.KEYCODE_CHANNEL_DOWN to "Camera 2")) {
            screen.press(key)
            assertTrue(name, screen.says(name))
        }
    }

    @Test fun `MultiCam comes after the last camera, with the cameras chosen for it`() {
        saveMultiCam(app, listOf(2, 4))
        val screen = open(5).get()
        screen.press(KeyEvent.KEYCODE_CHANNEL_UP)
        assertEquals(listOf(2, 4), screen.shown())
        screen.press(KeyEvent.KEYCODE_CHANNEL_UP)
        assertTrue(screen.pictures() == 1 && screen.says("All cameras"))
        screen.press(KeyEvent.KEYCODE_CHANNEL_DOWN)
        assertEquals(listOf(2, 4), screen.shown())
        screen.press(KeyEvent.KEYCODE_CHANNEL_DOWN)
        assertTrue(screen.pictures() == 1 && screen.says("Camera 5"))
    }

    @Test fun `MultiCam starts with the first four cameras when none were chosen`() {
        val screen = open(5).get()
        screen.press(KeyEvent.KEYCODE_CHANNEL_UP)
        assertEquals(listOf(1, 2, 3, 4), screen.shown())
    }

    @Test fun `in MultiCam, arrows choose a picture, OK opens it and Back returns`() {
        val screen = open(1, 2, 3, 4).get()
        screen.press(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
        assertTrue(screen.pictures() == 1 && screen.says("Camera 4"))
        @Suppress("DEPRECATION") screen.onBackPressed()
        assertEquals(listOf(1, 2, 3, 4), screen.shown())
        screen.press(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_CENTER)
        assertTrue(screen.pictures() == 1 && screen.says("Camera 3"))
        @Suppress("DEPRECATION") run { screen.onBackPressed(); screen.onBackPressed() }
        assertTrue(screen.isFinishing)
    }

    /** How loud each picture is, in their order. Null while it has no player. */
    private fun CameraActivity.sound() = window.decorView.all().filter { it.javaClass.simpleName == "Tile" }.map { tile ->
        (tile.javaClass.getDeclaredField("player").apply { isAccessible = true }.get(tile) as androidx.media3.common.Player?)?.run { if (C.TRACK_TYPE_AUDIO in trackSelectionParameters.disabledTrackTypes) 0f else volume }
    }

    @Test fun `in MultiCam, only the chosen picture is heard`() {
        works = setOf("/1/avm")
        val screen = open(1, 2, 3).get()
        fun hears(vararg all: Float) = wait("${screen.sound()}") { screen.sound() == all.toList() }
        hears(1f, 0f, 0f)
        screen.press(KeyEvent.KEYCODE_DPAD_RIGHT)
        hears(0f, 1f, 0f)
        screen.press(KeyEvent.KEYCODE_DPAD_CENTER)
        hears(1f)
        @Suppress("DEPRECATION") screen.onBackPressed()
        hears(0f, 1f, 0f)
    }

    @Test fun `Up from the top row, or Menu, offers how many pictures to show, and that is remembered`() {
        for (key in listOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_MENU)) {
            saveMultiCam(app, listOf(4, 2))
            val screen = open(4, 2).get()
            screen.press(key)
            fun pill(text: String) = screen.window.decorView.all().first { it.isShown && it.contentDescription == text }
            assertTrue(!screen.says("Add or change cameras"))
            pill("5 cameras at once").performClick()
            assertEquals(5, screen.pictures())
            assertEquals(listOf(4, 2, 1, 3, 5), multiCam(app))
            pill("3 cameras at once").performClick()
            assertEquals(listOf(4, 2, 1), multiCam(app))
            assertEquals(listOf(1, 2, 4), screen.shown())
        }
    }

    /** The numbers of the pictures, by their places on the screen. */
    private fun CameraActivity.places(): List<String> {
        ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
        return window.decorView.all().filter { it.javaClass.simpleName == "Tile" }.sortedWith(compareBy({ it.top }, { it.left })).map { it.contentDescription.toString().substringAfter(' ') }
    }
    private fun CameraActivity.move() {
        press(KeyEvent.KEYCODE_MENU)
        window.decorView.all().first { it.isShown && it.contentDescription == "Move this camera" }.performClick()
    }

    @Test fun `a camera moves to another place, keeps playing, and stays there`() {
        val screen = open(1, 2, 3, 4).get()
        val videos = screen.window.decorView.all().filterIsInstance<SurfaceView>()
        assertEquals(listOf("1", "2", "3", "4"), screen.places())
        screen.move()
        assertTrue(screen.says("OK when done"))
        screen.press(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals(listOf("2", "4", "3", "1"), screen.places())
        assertEquals("a stream was started again", videos, screen.window.decorView.all().filterIsInstance<SurfaceView>())
        screen.press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTrue(!screen.says("OK when done") && screen.pictures() == 4)
        assertEquals(listOf(2, 4, 3, 1), multiCam(app))
        // The arrows choose again, starting from the moved one.
        screen.press(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_CENTER)
        assertTrue(screen.pictures() == 1 && screen.says("Camera 3"))
        screen.press(KeyEvent.KEYCODE_BACK)
        assertEquals(listOf("2", "4", "3", "1"), screen.places())
    }

    @Test fun `Back ends moving but not MultiCam, and the edge changes nothing`() {
        val screen = open(1, 2).get()
        screen.move()
        screen.press(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_BACK)
        assertTrue(!screen.isFinishing && screen.pictures() == 2 && !screen.says("OK when done"))
        assertEquals(listOf("1", "2"), screen.places())
    }

    @Test fun `leaving MultiCam with its choices open does not keep them for a single camera`() {
        val screen = open(1, 2).get()
        screen.press(KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_CHANNEL_DOWN)
        assertTrue(screen.says("Camera 5") && !screen.says("Choose cameras"))
        screen.press(KeyEvent.KEYCODE_DPAD_UP)
        assertTrue(screen.says("MultiCam") && screen.says("Add or change cameras"))
    }

    @Test fun `the cameras of MultiCam can be changed while watching`() {
        val screen = open(1, 2).get()
        screen.press(KeyEvent.KEYCODE_MENU)
        fun click(text: String) = screen.window.decorView.all().last { it.isShown && it.contentDescription?.startsWith(text) == true }.performClick()
        click("Choose cameras")
        click("Camera 2"); click("Camera 5"); click("Use these cameras")
        assertEquals(listOf(1, 5), screen.shown())
        assertEquals(listOf(1, 5), multiCam(app))
    }

    @Test fun `a default of several cameras follows the changes in MultiCam, also one saved by an earlier version`() {
        java.io.File(app.filesDir, "camera-view.txt").writeText("2,3")
        assertEquals(listOf(2, 3), multiCam(app))
        assertEquals(listOf(2, 3), open().get().shown())
        saveMultiCam(app, listOf(1, 4, 5))
        assertEquals(listOf(1, 4, 5), open().get().shown())
    }

    @Test fun `the home screen learns which cameras there are, but not the login`() {
        open()
        assertEquals((0..5).toList(), cameraNumbers(app))
        assertTrue(app.filesDir.walk().filter { it.isFile }.none { "secret" in it.readText() })
    }
}

package io.github.tellyskin.remote

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ButtonMapTest {
    private var saved = ""
    private var now = 0L
    private fun map() = ButtonMap({ saved }, { saved = it }, { now })

    private val netflix = ButtonId(1, 1, 242, 5001)
    private val hotstar = Job.OpenApp("in.startv.hotstar")
    private fun ButtonMap.keepNow(button: Button, confirmed: Boolean = false) = tryOut(button, confirmed).also { if (it) keep() }

    @Test fun `a kept job is there after a restart`() {
        map().keepNow(Button(netflix, hotstar, Job.AllApps, everywhere = true, needsService = true))
        assertEquals(Button(netflix, hotstar, Job.AllApps, everywhere = true, needsService = true), map().find(netflix))
    }

    @Test fun `arrows, OK, Back, Power and the microphone cannot be set`() {
        for (key in listOf(
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_VOICE_ASSIST,
        )) assertFalse("$key", map().tryOut(Button(ButtonId(1, 1, 9, key), Job.AllApps), confirmed = true))
    }

    @Test fun `Home needs an extra yes`() {
        val home = Button(ButtonId(0, 0, 0, KeyEvent.KEYCODE_HOME), Job.GoHome)
        assertFalse(map().tryOut(home))
        assertTrue(map().tryOut(home, confirmed = true))
    }

    @Test fun `a change is undone when nobody keeps it for 15 seconds`() {
        val map = map()
        map.keepNow(Button(netflix, Job.AllApps))
        map.tryOut(Button(netflix, hotstar))
        now = 14_999
        assertEquals(hotstar, map.find(netflix)?.press)
        now = 15_000
        assertEquals(Job.AllApps, map.find(netflix)?.press)
        assertFalse(map.keep())
        assertEquals(Job.AllApps, map().find(netflix)?.press)
    }

    @Test fun `a named button works when its signal changes`() {
        val map = map()
        map.keepNow(Button(ButtonId(1, 1, 172, KeyEvent.KEYCODE_HOME), Job.GoHome), confirmed = true)
        assertEquals(Job.GoHome, map.find(ButtonId(2, 2, 102, KeyEvent.KEYCODE_HOME))?.press)
    }

    @Test fun `the same button on two remotes keeps two jobs`() {
        val map = map()
        map.keepNow(Button(netflix, hotstar))
        map.keepNow(Button(netflix.copy(product = 2), Job.AllApps))
        assertEquals(hotstar, map.find(netflix)?.press)
        assertEquals(Job.AllApps, map.find(netflix.copy(product = 2))?.press)
    }

    @Test fun `buttons without a name are told apart by their signal`() {
        val map = map()
        map.keepNow(Button(ButtonId(1, 1, 500, 0), hotstar))
        assertEquals(hotstar, map.find(ButtonId(1, 1, 500, 0))?.press)
        assertNull(map.find(ButtonId(1, 1, 501, 0)))
        assertNull(map.find(ButtonId(2, 1, 500, 0)))
    }

    @Test fun `back to normal leaves no other match behind`() {
        val map = map()
        map.keepNow(Button(netflix, hotstar))
        map.keepNow(Button(netflix.copy(scanCode = 7), hotstar))
        map.clear(netflix)
        assertNull(map.find(netflix))
    }

    @Test fun `reset removes everything, also a change being tried`() {
        val map = map()
        map.keepNow(Button(netflix, hotstar))
        map.tryOut(Button(netflix, Job.AllApps))
        map.reset()
        assertNull(map.find(netflix))
        assertNull(map().find(netflix))
    }

    @Test fun `the service is needed only for buttons that use it`() {
        val map = map()
        assertFalse(map.needsService())
        map.keepNow(Button(netflix, hotstar))
        assertFalse(map.needsService())
        map.keepNow(Button(netflix, hotstar, everywhere = true))
        assertTrue(map.needsService())
    }

    @Test fun `a damaged list loads what it can`() {
        saved = "{ nope"
        assertTrue(map().all.isEmpty())
        saved = """[{"press":"allApps"},{"id":[1,1,242,5001],"press":"fly"},{"id":[1,1],"press":"allApps"},{"id":[1,1,3,9],"press":"allApps"},{"id":[1,1,3,4],"press":"allApps"}]"""
        assertEquals(listOf(9), map().all.map { it.id.keyCode })
    }

    @Test fun `every job survives being saved`() {
        for (job in Job.SIMPLE + hotstar) assertEquals(job, Job.parse(job.text))
        assertNull(Job.parse("app:"))
        assertNull(Job.parse(null))
    }

    @Test fun `a button can show one camera, or up to six at once`() {
        for (job in listOf(Job.Cameras(listOf(0)), Job.Cameras(listOf(3)), Job.Cameras(listOf(1, 2, 5, 8)))) assertEquals(job, Job.parse(job.text))
        for (bad in listOf("cameras:", "cameras:x", "cameras:1,", "cameras:-1", "cameras:65", "cameras:1,1", "cameras:1,2,3,4,5,6,7")) assertNull(bad, Job.parse(bad))
    }

    // --- short and long presses

    @Test fun `a quick press is short`() {
        val t = PressTracker()
        t.down(netflix, 0)
        assertEquals(Press.SHORT, t.up(netflix, 200))
    }

    @Test fun `a held button with 20 repeats gives one long press`() {
        val t = PressTracker()
        t.down(netflix, 0)
        assertEquals(listOf(Press.LONG), (1..20).mapNotNull { t.held(400L + it * 50) })
        assertNull(t.up(netflix, 1500))
    }

    @Test fun `a hold without repeats is still long`() {
        val t = PressTracker()
        t.down(netflix, 0)
        assertEquals(Press.LONG, t.up(netflix, 900))
    }

    @Test fun `letting go of a button that was not pressed gives nothing`() {
        val t = PressTracker()
        assertNull(t.up(netflix, 100))
        assertNull(t.held(900))
        t.down(netflix, 0)
        assertNull(t.up(ButtonId(1, 1, 3, 9), 100))
    }

    @Test fun `button names are easy to read`() {
        assertEquals("Netflix", buttonName("KEYCODE_TCL_NETFLIX", "TCL"))
        assertEquals("Red", buttonName("KEYCODE_PROG_RED", "TCL"))
        assertEquals("Channel up", buttonName("KEYCODE_CHANNEL_UP", "TCL"))
        assertEquals("5", buttonName("KEYCODE_5", "TCL"))
        assertNull(buttonName("4514", "TCL"))
        assertNull(buttonName("KEYCODE_UNKNOWN", "TCL"))
    }
}

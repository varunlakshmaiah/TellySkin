package io.github.tellyskin.saver

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SaverChoiceTest {
    private val tv = mutableMapOf<String, String?>("screensaver_components" to "com.google/.Backdrop", "screensaver_enabled" to "1")
    private var before: String? = null
    private val choice = SaverChoice("io.us/io.us.Saver", tv::get, { k, v -> tv[k] = v }, { before }, { before = it })

    @Test fun `knows which screensaver the TV uses`() {
        assertEquals(Saver.SYSTEM, choice.now)
        tv["screensaver_components"] = "io.us/.Saver"
        assertEquals(Saver.OURS, choice.now)
        tv["screensaver_enabled"] = "0"
        assertEquals(Saver.OFF, choice.now)
    }

    @Test fun `going back restores the TV's own screensaver`() {
        choice.use(Saver.OURS)
        assertEquals(Saver.OURS, choice.now)
        choice.use(Saver.OURS)
        choice.use(Saver.SYSTEM)
        assertEquals("com.google/.Backdrop", tv["screensaver_components"])
    }

    @Test fun `off keeps the choice, and choosing one turns it on again`() {
        choice.use(Saver.OURS)
        choice.use(Saver.OFF)
        assertEquals(Saver.OFF, choice.now)
        choice.use(Saver.SYSTEM)
        assertEquals(Saver.SYSTEM, choice.now)
        assertEquals("com.google/.Backdrop", tv["screensaver_components"])
    }

    @Test fun `without a remembered one the TV gets its default back`() {
        tv["screensaver_components"] = "io.us/io.us.Saver"
        choice.use(Saver.SYSTEM)
        assertEquals(null, tv["screensaver_components"])
    }

    @Test fun `an empty or unusual setting is simply not ours`() {
        for (odd in listOf("", "nonsense", "a/b,c/d", "/")) {
            tv["screensaver_components"] = odd
            assertEquals(odd, Saver.SYSTEM, choice.now)
        }
    }

    @Test fun `the clock moves every minute and stays on the screen`() {
        for (minute in 0L..2000L) {
            val (x, y) = clockSpot(minute)
            assertTrue("$x $y", x in 0f..1f && y in 0f..1f)
            val (a, b) = clockSpot(minute + 1)
            assertTrue("$minute", kotlin.math.hypot(a - x, b - y) > .2f)
        }
    }
}

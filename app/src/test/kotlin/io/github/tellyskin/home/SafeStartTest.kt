package io.github.tellyskin.home

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeStartTest {
    private var saved = ""
    private var now = 1_000_000L
    /** A new object each time, as after a real crash: only what was saved survives. */
    private fun app() = SafeStart(load = { saved }, save = { saved = it }, clock = { now })
    private fun crashAfter(ms: Long) { app().started(); now += ms; app().crashed() }

    @Test fun `uses the theme normally at first`() = assertFalse(app().shouldUsePlain())

    @Test fun `one crash is forgiven`() { crashAfter(2_000); assertFalse(app().shouldUsePlain()) }

    @Test fun `two crashes soon after starting give the plain look`() {
        crashAfter(2_000); crashAfter(29_000)
        assertTrue(app().shouldUsePlain())
    }

    @Test fun `crashes long after starting do not count`() {
        crashAfter(31_000); crashAfter(31_000)
        assertFalse(app().shouldUsePlain())
    }

    @Test fun `running well for a minute clears the count`() {
        crashAfter(2_000); app().started(); now += 60_000; app().runningWell(); crashAfter(2_000)
        assertFalse(app().shouldUsePlain())
    }

    @Test fun `choosing a theme again gives it a new chance`() {
        crashAfter(2_000); crashAfter(2_000); app().reset()
        assertFalse(app().shouldUsePlain())
    }

    @Test fun `damaged saved text is treated as no crashes`() { saved = "?!"; assertFalse(app().shouldUsePlain()) }
}

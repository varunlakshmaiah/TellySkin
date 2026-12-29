package io.github.tellyskin.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SetupTest {
    @Test fun `a new user starts at the first step`() = assertEquals(Step.LOOK, setupStep(null, usedBefore = false))

    @Test fun `someone who already uses TellySkin is not asked`() = assertNull(setupStep(null, usedBefore = true))

    @Test fun `setup goes on where it stopped, also after a visit to the TV's settings`() =
        assertEquals(Step.BUTTONS, setupStep("BUTTONS", usedBefore = true))

    @Test fun `finished or damaged means no setup`() {
        assertNull(setupStep("FINISHED", usedBefore = true))
        assertNull(setupStep("nope", usedBefore = false))
    }

    @Test fun `next and back go through every step`() {
        assertEquals(listOf(Step.HOME, Step.BUTTONS, Step.READY, null), Step.entries.map { it.next() })
        assertEquals(listOf(null, Step.LOOK, Step.HOME, Step.BUTTONS), Step.entries.map { it.back() })
    }
}

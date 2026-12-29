package io.github.tellyskin.home

import io.github.tellyskin.remote.Job
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeChoiceTest {
    @Test fun `Android's own choice works only when no other home screen ranks higher`() {
        assertTrue(androidCanChoose(listOf(0, -1000)))
        assertFalse(androidCanChoose(listOf(2, 1, -1000))) // The TCL's own list.
    }

    @Test fun `the TV's own home screen opens until something is changed`() =
        assertEquals(HomeState.SYSTEM, homeState(isDefault = false, homeButton = null, serviceOn = false))

    @Test fun `the button permission alone changes nothing`() =
        assertEquals(HomeState.SYSTEM, homeState(isDefault = false, homeButton = null, serviceOn = true))

    @Test fun `Home opens TellySkin as Android's default, or by catching the button`() {
        assertEquals(HomeState.OURS, homeState(isDefault = true, homeButton = null, serviceOn = false))
        assertEquals(HomeState.OURS, homeState(isDefault = false, homeButton = Job.GoHome, serviceOn = true))
        assertEquals(HomeState.OURS, homeState(isDefault = true, homeButton = Job.GoHome, serviceOn = false))
    }

    @Test fun `chosen but without the permission is not finished`() =
        assertEquals(HomeState.WAITING, homeState(isDefault = false, homeButton = Job.GoHome, serviceOn = false))

    @Test fun `a Home button with another job opens neither, while it is caught`() {
        assertEquals(HomeState.OTHER, homeState(isDefault = true, homeButton = Job.AllApps, serviceOn = true))
        assertEquals(HomeState.SYSTEM, homeState(isDefault = false, homeButton = Job.AllApps, serviceOn = false))
    }
}

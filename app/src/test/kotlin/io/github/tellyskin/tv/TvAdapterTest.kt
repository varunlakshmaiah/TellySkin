package io.github.tellyskin.tv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TvAdapterTest {
    private val adapter = TvAdapter { brand -> File("src/main/assets/adapters/$brand.json").takeIf { it.exists() }?.readText() }
    private val standardSound = Target(action = "android.settings.SOUND_SETTINGS")
    private val tclSound = Target(component = "com.android.tv.settings/.device.displaysound.DisplaySoundActivity")

    @Test fun `the standard way wins when it opens`() =
        assertEquals(standardSound, adapter.actions("TCL") { true }[Kind.SOUND])

    @Test fun `the brand file is used when the standard way does not open`() =
        assertEquals(tclSound, adapter.actions("TCL") { it.component != null }[Kind.SOUND])

    @Test fun `an action that opens nowhere is left out`() {
        assertNull(adapter.actions("TCL") { it != standardSound && it != tclSound }[Kind.SOUND])
        assertTrue(adapter.actions("TCL") { false }.isEmpty())
    }

    @Test fun `an unknown brand uses the standard ways only`() {
        assertEquals(standardSound, adapter.actions("Acme") { true }[Kind.SOUND])
        assertTrue(adapter.actions("Acme") { it.component != null }.isEmpty())
    }

    @Test fun `a strange brand name cannot reach other files`() {
        val asked = mutableListOf<String>()
        TvAdapter { asked += it; null }.actions("../TCL Corp.") { true }
        assertEquals(listOf("tclcorp"), asked)
    }

    @Test fun `live TV means the tuner inside the TV, not an app with channels`() {
        assertEquals("com.tcl.tvinput/.TunerInputService/HW2", builtInTuner(listOf("org.videolan.vlc/.PreviewVideoInputService", "com.tcl.tvinput/.TunerInputService/HW2")))
        assertNull(builtInTuner(listOf("org.videolan.vlc/.PreviewVideoInputService")))
    }

    @Test fun `the brand file names buttons Android cannot name`() {
        assertEquals("Netflix", adapter.buttonNames("TCL")[242])
        assertTrue(adapter.buttonNames("Acme").isEmpty())
        assertEquals(mapOf(5 to "Five"), TvAdapter { """{"buttons":{"x":"No","5":"Five"}}""" }.buttonNames("TCL"))
    }

    @Test fun `every app button in the brand file has a name`() {
        assertTrue(242 in adapter.appButtons("TCL"))
        assertTrue(adapter.buttonNames("TCL").keys.containsAll(adapter.appButtons("TCL")))
        assertTrue(adapter.appButtons("Acme").isEmpty())
    }

    @Test fun `a damaged brand file is ignored`() =
        assertEquals(standardSound, TvAdapter { "{ nope" }.actions("TCL") { true }[Kind.SOUND])
}

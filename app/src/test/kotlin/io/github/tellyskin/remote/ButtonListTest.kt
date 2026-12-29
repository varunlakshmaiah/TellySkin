package io.github.tellyskin.remote

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ButtonListTest {
    private val names = mapOf(242 to "Netflix", 417 to "Input")
    private fun list(changed: List<Button> = emptyList(), seen: List<ButtonId> = emptyList(), names: Map<Int, String> = this.names, has: (Int) -> Boolean = { false }) =
        buttonList(changed, seen, names, setOf(242), serviceOn = true, has = has)
    private fun List<Pair<Group, Button>>.of(group: Group) = filter { it.first == group }.map { it.second.id }

    /** What the real remote sends for Netflix. */
    private val pressed = ButtonId(7, 7, 242, 4514)

    @Test fun `a TV we know shows its buttons before any is pressed`() {
        val list = list()
        assertEquals(listOf(242), list.of(Group.APPS).map { it.scanCode })
        assertEquals(listOf(417), list.of(Group.TV).map { it.scanCode })
        assertEquals(4, list.of(Group.COLOURS).size)
        assertEquals(10, list.of(Group.NUMBERS).size)
        assertEquals(4, list.of(Group.CHANNEL_VOLUME).size)
    }

    @Test fun `another TV shows only common buttons its remote says it has`() {
        val list = list(names = emptyMap(), has = { it == KeyEvent.KEYCODE_GUIDE || it == KeyEvent.KEYCODE_5 })
        assertEquals(listOf(KeyEvent.KEYCODE_GUIDE, KeyEvent.KEYCODE_5), list.map { it.second.id.keyCode })
    }

    @Test fun `a changed button is at the top and listed once`() {
        val list = list(changed = listOf(Button(pressed, Job.AllApps)), seen = listOf(pressed))
        assertEquals(Group.CHANGED to pressed, list.first().let { it.first to it.second.id })
        assertEquals(1, list.count { it.second.id.scanCode == 242 })
    }

    @Test fun `a button nobody knew stays in the list`() {
        val odd = ButtonId(7, 7, 700, 0)
        assertEquals(listOf(odd), list(seen = listOf(odd)).of(Group.OTHER))
    }

    @Test fun `buttons the TV or its channels use start on our home screen only`() {
        val list = list().associate { it.second.id.scanCode + it.second.id.keyCode to it.second }
        assertTrue(list.getValue(242).everywhere)
        assertFalse(list.getValue(417).everywhere)
        assertFalse(list.getValue(KeyEvent.KEYCODE_PROG_RED).everywhere)
    }

    @Test fun `a job given in the list works when the real button is pressed`() {
        var saved = ""
        val map = ButtonMap({ saved }, { saved = it }, { 0L })
        map.tryOut(list().first { it.first == Group.APPS }.second.copy(press = Job.AllApps))
        map.keep()
        assertEquals(Job.AllApps, map.find(pressed)?.press)
        assertNull(map.find(pressed.copy(scanCode = 243, keyCode = 4515)))
        map.clear(pressed)
        assertNull(map.find(pressed))
    }

    @Test fun `pressed buttons and their names are there after a restart`() {
        var saved = ""
        val odd = ButtonId(7, 7, 700, 0)
        SeenButtons({ saved }, { saved = it }).apply { add(odd); add(odd); rename(odd, "  Sports ") }
        SeenButtons({ saved }, { saved = it }).apply {
            assertEquals(listOf(odd), ids)
            assertEquals("Sports", name(odd))
            rename(odd, " ")
            assertNull(name(odd))
        }
        assertTrue(SeenButtons({ "{ nope" }, {}).ids.isEmpty())
    }
}

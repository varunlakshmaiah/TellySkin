package io.github.tellyskin.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortcutsTest {
    private var saved = ""
    private val everything = "a b c d e f g h i".split(" ")
    /** A new object each time, so only what was saved survives. */
    private fun shortcuts(installed: List<String> = everything) = Shortcuts({ saved }, { saved = it }).also { it.installed = installed }
    private fun list(theme: String, installed: List<String> = everything) = shortcuts(installed).forTheme(theme).joinToString("")

    @Test fun `starts with the first seven apps`() = assertEquals("abcdefg", list("one"))

    @Test fun `each theme keeps its own list`() {
        list("one"); list("two")
        shortcuts().remove("one", "a")
        assertEquals("bcdefg", list("one"))
        assertEquals("abcdefg", list("two"))
    }

    @Test fun `a new theme starts with the last used list`() {
        list("one"); shortcuts().remove("one", "a")
        assertEquals("bcdefg", list("two"))
    }

    @Test fun `replace puts the new app in the same place`() {
        list("one"); shortcuts().replace("one", "b", "i")
        assertEquals("aicdefg", list("one"))
    }

    @Test fun `replacing with an app already there swaps the two`() {
        list("one"); shortcuts().replace("one", "a", "c")
        assertEquals("cbadefg", list("one"))
    }

    @Test fun `move goes one step and stops at the ends`() {
        list("one")
        shortcuts().move("one", "b", 1); assertEquals("acbdefg", list("one"))
        shortcuts().move("one", "a", -1); assertEquals("acbdefg", list("one"))
        shortcuts().move("one", "g", 1); assertEquals("acbdefg", list("one"))
    }

    @Test fun `keeps at least three`() {
        list("one")
        for (id in listOf("a", "b", "c", "d")) assertTrue(shortcuts().remove("one", id))
        assertFalse(shortcuts().remove("one", "e"))
        assertEquals("efg", list("one"))
    }

    @Test fun `holds at most seven, each once`() {
        list("one"); assertFalse(shortcuts().add("one", "h"))
        shortcuts().remove("one", "a")
        assertFalse(shortcuts().add("one", "b"))
        assertTrue(shortcuts().add("one", "h"))
        assertEquals("bcdefgh", list("one"))
    }

    @Test fun `an uninstalled app is skipped and comes back to its place`() {
        list("one")
        assertEquals("acdefg", list("one", everything - "b"))
        assertEquals("abcdefg", list("one"))
    }

    @Test fun `moving steps over an app that is not installed`() {
        list("one"); shortcuts(everything - "b").move("one", "a", 1)
        assertEquals("cadefg", list("one", everything - "b"))
    }

    @Test fun `still shows seven when an app comes back to a full list`() {
        list("one"); val without = everything - "b"
        assertTrue(shortcuts(without).add("one", "h"))
        assertEquals(7, list("one").length)
    }

    @Test fun `use everywhere copies the list to every theme`() {
        list("one"); list("two"); shortcuts().remove("one", "a"); shortcuts().useEverywhere("one")
        assertEquals("bcdefg", list("two"))
        assertEquals("bcdefg", list("three"))
    }

    @Test fun `remembers hidden apps`() {
        shortcuts().hide("c", true); assertEquals(setOf("c"), shortcuts().hidden)
        shortcuts().hide("c", false); assertTrue(shortcuts().hidden.isEmpty())
    }

    @Test fun `damaged saved text starts again`() { saved = "{ nope"; assertEquals("abcdefg", list("one")) }

    @Test fun `selection follows its app, or moves to the neighbour`() {
        val old = listOf("a", "b", "c", "d")
        assertEquals(0, keepSelection(old, 1, listOf("b", "a", "c", "d")))
        assertEquals(1, keepSelection(old, 1, listOf("a", "c", "d")))
        assertEquals(2, keepSelection(old, 3, listOf("a", "b", "c")))
        assertEquals(0, keepSelection(old, 2, listOf("x")))
        assertEquals(0, keepSelection(emptyList(), 0, old))
    }
}

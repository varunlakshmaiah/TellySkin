package io.github.tellyskin.shows

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShowsTest {
    private fun show(app: String, title: String, channel: Long? = 1, visible: Boolean = true, weight: Int = 0, time: Long = 0, position: Long = 0, length: Long = 0) =
        Show(app, title, "", null, "intent:#Intent;end", channel, visible, weight, time, position, length)
    private val names = mapOf("nf" to "Netflix", "yt" to "YouTube")
    private val channels = listOf(Channel(1, "nf", "Top picks"), Channel(2, "yt", "Recommended"))
    private fun titles(shelves: List<Shelf>) = shelves.map { it.title to it.shows.map(Show::title) }

    @Test fun `what someone was watching comes first, the latest at the front`() = assertEquals(
        listOf("Go on" to listOf("New", "Old"), "Netflix: Top picks" to listOf("A")),
        titles(shelves(channels, listOf(show("nf", "A")), listOf(show("nf", "Old", null, time = 1), show("yt", "New", null, time = 2)), emptySet(), names, "Go on")),
    )

    @Test fun `shows are under their channel, the most important first`() = assertEquals(
        listOf("Netflix: Top picks" to listOf("B", "A"), "YouTube: Recommended" to listOf("C")),
        titles(shelves(channels, listOf(show("nf", "A", weight = 1), show("yt", "C", 2), show("nf", "B", weight = 9)), emptyList(), emptySet(), names, "Go on")),
    )

    @Test fun `an app that is turned off shows nothing anywhere`() = assertEquals(
        listOf("YouTube: Recommended" to listOf("C")),
        titles(shelves(channels, listOf(show("nf", "A"), show("yt", "C", 2)), listOf(show("nf", "Old", null)), setOf("nf"), names, "Go on")),
    )

    @Test fun `left out are shows the app took back, without a title, of a removed app, or in a channel of another app`() = assertEquals(
        emptyList<Any>(),
        shelves(channels, listOf(show("nf", "A", visible = false), show("nf", " "), show("gone", "B"), show("yt", "C", 1)), listOf(show("nf", "D", null, visible = false)), emptySet(), names, "Go on"),
    )

    @Test fun `a channel named like its app is not named twice`() = assertEquals(
        listOf("YouTube"), shelves(listOf(Channel(2, "yt", "youtube")), listOf(show("yt", "C", 2)), emptyList(), emptySet(), names, "Go on").map { it.title },
    )

    @Test fun `long lists end, so a slow TV can show them`() {
        val many = (1L..40).map { Channel(it, "nf", "$it") }
        val result = shelves(many, many.flatMap { c -> (1..50).map { show("nf", "$it", c.id) } }, emptyList(), emptySet(), names, "Go on")
        assertEquals(12, result.size)
        assertTrue(result.all { it.shows.size == 15 })
    }

    @Test fun `how far someone got`() {
        assertEquals(.25f, show("nf", "A", position = 15, length = 60).progress)
        assertEquals(null, show("nf", "A").progress)
        assertEquals(1f, show("nf", "A", position = 90, length = 60).progress)
    }

    @Test fun `pictures come only from safe places`() {
        listOf("https://a.com/x.jpg", "content://com.nf/x", "android.resource://com.nf/1").forEach { assertTrue(it, isPicture(it, "com.nf")) }
        listOf("http://a.com/x.jpg", "file:///data/x", "content://io.github.tellyskin/x", "content://contacts/1", "x", "").forEach { assertFalse(it, isPicture(it, "com.nf")) }
    }
}

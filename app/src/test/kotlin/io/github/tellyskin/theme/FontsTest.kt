package io.github.tellyskin.theme

import org.junit.Assert.assertEquals
import org.junit.Test

class FontsTest {
    private val saved = mutableMapOf<String, String?>()
    private val fonts = Fonts(saved::get) { id, font -> saved[id] = font }
    private val fire = theme("a.fire", "condensed")
    private val ink = theme("a.ink", "serif")

    @Test fun `a theme has its own font until someone chooses`() = assertEquals("condensed", fonts.of(fire))

    @Test fun `every theme can use every font, and other themes do not change`() = ThemeSpec.FONTS.forEach {
        fonts.choose(fire.id, it)
        assertEquals(it, fonts.of(fire))
        assertEquals("serif", fonts.of(ink))
    }

    @Test fun `going back to the theme's own font`() {
        fonts.choose(fire.id, "comic")
        fonts.choose(fire.id, null)
        assertEquals("condensed", fonts.of(fire))
        assertEquals(null, fonts.chosen(fire))
    }

    @Test fun `a font this version does not have is ignored`() {
        saved[fire.id] = "gothic"
        assertEquals("condensed", fonts.of(fire))
        assertEquals(null, fonts.chosen(fire))
    }

    @Test fun `one font in every theme, also in a theme added later`() {
        fonts.choose(fire.id, "comic")
        fonts.useEverywhere(fire, true)
        assertEquals(true, fonts.everywhere)
        assertEquals(listOf("comic", "comic", "comic"), listOf(fire, ink, theme("a.new", "wide")).map(fonts::of))
    }

    @Test fun `choosing another font then changes it in every theme`() {
        fonts.useEverywhere(fire, true)
        fonts.choose(ink.id, "heavy")
        assertEquals(listOf("heavy", "heavy"), listOf(fire, ink).map(fonts::of))
    }

    @Test fun `turning it off gives each theme its earlier font back`() {
        fonts.choose(ink.id, "wide")
        fonts.useEverywhere(fire, true)
        fonts.choose(fire.id, "heavy")
        fonts.useEverywhere(fire, false)
        assertEquals(listOf("condensed", "wide"), listOf(fire, ink).map(fonts::of))
    }

    @Test fun `the theme's own font ends it`() {
        fonts.useEverywhere(ink, true)
        fonts.choose(fire.id, null)
        assertEquals(false, fonts.everywhere)
        assertEquals(listOf("condensed", "serif"), listOf(fire, ink).map(fonts::of))
    }

    @Test fun `removing a theme does not end it`() {
        fonts.useEverywhere(ink, true)
        fonts.forget(fire.id)
        assertEquals("serif", fonts.of(fire))
    }

    private fun theme(id: String, font: String) = ThemeSpec(id, id, "", 1, ThemeSpec.PLAIN.colors, font, emptyList())
}

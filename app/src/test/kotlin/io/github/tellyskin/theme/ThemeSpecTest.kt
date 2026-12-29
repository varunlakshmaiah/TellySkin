package io.github.tellyskin.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The example shown to theme designers, so the guide and the app cannot drift apart. */
val example: String =
    File("../docs/theme-format.md").readText().substringAfter("```json\n").substringBefore("\n```")

class ThemeSpecTest {
    private fun refusal(json: String) = assertThrows(ThemeError::class.java) { ThemeSpec.parse(json) }.message!!
    private val apps = example.lines().dropWhile { "\"apps\"" !in it }.take(2).joinToString("\n")

    @Test fun `reads the example from the guide`() {
        val theme = ThemeSpec.parse(example)
        assertEquals("io.github.asha.midnight", theme.id)
        assertEquals("Midnight", theme.name)
        assertEquals(0xFFF0BF5A.toInt(), theme.colors.accent)
        assertEquals(5, theme.layers.size)
        assertEquals(Layer.Clock(x = 96f, y = 50f, size = 104f), theme.layers[1])
        val apps = theme.layers.last() as Layer.Apps
        assertEquals("row", apps.layout)
        assertEquals(Box(96f, 850f, 1728f, 132f), apps.box)
        assertEquals(Focus(scale = 1.12f, lift = 18f, ring = theme.colors.accent), apps.focus)
    }

    @Test fun `asks for an update when the format is newer`() =
        assertEquals("This theme needs a newer version of the app", refusal(example.replace("\"format\": 1", "\"format\": 2")))

    @Test fun `refuses a theme without apps`() =
        assertEquals("A theme needs exactly one \"apps\" layer, this one has 0", refusal(example.replace("\"type\": \"apps\"", "\"type\": \"glow\"")))

    @Test fun `refuses a theme with two apps layers`() =
        assertEquals("A theme needs exactly one \"apps\" layer, this one has 2", refusal(example.replace(apps, "$apps,\n$apps")))

    @Test fun `refuses more than 24 particles`() {
        ThemeSpec.parse(example.replace("\"count\": 8", "\"count\": 24"))
        assertEquals("\"count\" is 25, it must be from 0 to 24", refusal(example.replace("\"count\": 8", "\"count\": 25")))
    }

    @Test fun `counts particles across all layers`() {
        val leaves = example.lines().first { "particles" in it }.replace("8", "13")
        assertEquals("This theme has 26 particles, limit 24", refusal(example.replace(apps, "$leaves\n$leaves\n$apps").replace("\"count\": 8", "\"count\": 0")))
    }

    @Test fun `ignores settings and layers it does not know`() {
        val theme = ThemeSpec.parse(example.replace("\"font\":", "\"future\": [1], \"font\":").replace("\"type\": \"particles\"", "\"type\": \"aurora\""))
        assertEquals(4, theme.layers.size)
    }

    @Test fun `refuses an unsafe id`() {
        for (id in listOf("midnight", "../evil", "io.github/asha", "Io.Github.Asha", "a..b", ""))
            assertTrue(id, "\"id\"" in refusal(example.replace("io.github.asha.midnight", id)))
    }

    @Test fun `refuses pictures outside the images folder`() {
        for (src in listOf("../secret.png", "/etc/hosts", "images/../theme.json", "https://a.b/c.png"))
            assertTrue(src, refusal(example.replace("images/back.webp", src)).startsWith("Pictures must be"))
    }

    @Test fun `refuses impossible numbers`() {
        assertEquals("\"depth\" is 21, it must be from -20 to 20", refusal(example.replace("\"depth\": 7", "\"depth\": 21")))
        assertTrue("\"box\"" in refusal(example.replace("[96, 850, 1728, 132]", "[96, 850, 0, 132]")))
        assertTrue("\"box\"" in refusal(example.replace("[96, 850, 1728, 132]", "[96, 1000, 1728, 132]")))
        assertTrue("\"box\"" in refusal(example.replace("[96, 850, 1728, 132]", "[96, 850]")))
    }

    @Test fun `explains a layout this version cannot draw`() =
        assertEquals("This version of the app cannot draw the \"spiral\" layout", refusal(example.replace("\"row\"", "\"spiral\"")))

    @Test fun `refuses broken text`() {
        assertEquals("theme.json is damaged", refusal("{ nope"))
        assertEquals("theme.json is damaged", refusal("[".repeat(200_000)))
        assertEquals("\"accent\" is not a colour: gold", refusal(example.replace("#F0BF5A", "gold")))
    }

    @Test fun `reads both ways a picture can follow the selected app's colour`() {
        val main = ThemeSpec.parse(example.replace("\"depth\": -5", "\"tint\": \"app\"")).layers[0] as Layer.Image
        val second = ThemeSpec.parse(example.replace("\"depth\": -5", "\"tint\": \"app2\"")).layers[0] as Layer.Image
        assertEquals(Tint.App, main.tint)
        assertEquals(Tint.App2, second.tint)
    }

    @Test fun `a fixed tint can be one of the theme's colours`() {
        val image = ThemeSpec.parse(example.replace("\"depth\": -5", "\"tint\": \"accent\"")).layers[0] as Layer.Image
        assertEquals(Tint.Fixed(0xFFF0BF5A.toInt()), image.tint)
    }

    @Test fun `reads the colours and settings of the other layouts`() {
        val theme = ThemeSpec.parse(example.replace("\"layout\": \"row\"", "\"layout\": \"hanging\", \"sag\": 30, \"tilt\": 1, \"rope\": \"#1A1413\", \"fill\": \"#F4F0E6\", \"color\": \"onAccent\"")
            .replace("\"ring\": \"accent\"", "\"fill\": \"accent\", \"color\": \"text\""))
        val apps = theme.layers.last() as Layer.Apps
        assertEquals(listOf(30f, 1f, 0xFF1A1413.toInt(), 0xFFF4F0E6.toInt(), theme.colors.onAccent), listOf(apps.sag, apps.tilt, apps.rope, apps.fill, apps.color))
        assertEquals(Focus(1.12f, 18f, null, theme.colors.text, theme.colors.accent), apps.focus)
        assertEquals(34f, apps.size)
    }

    private fun first(json: String) = ThemeSpec.parse(example.replace("""{ "type": "image", "src": "images/back.webp", "depth": -5 }""", json)).layers[0]

    @Test fun `reads the glow, the name and the selected app's picture`() {
        val box = Box(0f, 60f, 1920f, 1200f)
        assertEquals(Layer.Glow(box, .6f, follow = true), first("""{ "type": "glow", "box": [0, 60, 1920, 1200], "strength": 0.6, "follow": true }"""))
        assertEquals(Layer.Name(box, 150f, "center"), first("""{ "type": "name", "box": [0, 60, 1920, 1200], "size": 150, "align": "center" }"""))
        assertEquals(Layer.Selected(box), first("""{ "type": "app", "box": [0, 60, 1920, 1200] }"""))
        assertTrue("\"strength\"" in assertThrows(ThemeError::class.java) { first("""{ "type": "glow", "box": [0, 60, 1920, 1200], "strength": 2 }""") }.message!!)
    }

    @Test fun `reads pictures that turn, stretch and move up`() = assertEquals(
        Layer.Image("images/back.webp", depthY = 7f, spin = 24f, pivot = listOf(960f, 400f), stretch = .1f, time = 1000),
        first("""{ "type": "image", "src": "images/back.webp", "depthY": 7, "spin": 24, "pivot": [960, 400], "stretch": 0.1, "time": 1000 }"""))

    @Test fun `reads the settings of a centred row`() {
        val apps = ThemeSpec.parse(example.replace("\"show\": \"banner\"", """"align": "center", "corner": 24, "dim": 0.3, "reflect": true, "spring": true, "time": 350, "shelf": { "fill": "#22FFFFFF", "pad": 32, "corner": 44 }""")
            .replace("\"ring\": \"accent\"", "\"ring\": \"app\", \"halo\": true")).layers.last() as Layer.Apps
        assertEquals(listOf("center", 24f, .3f, true, true, 350), listOf(apps.align, apps.corner, apps.dim, apps.reflect, apps.spring, apps.time))
        assertEquals(Shelf(0x22FFFFFF, pad = 32f, corner = 44f), apps.shelf)
        assertEquals(Focus(1.12f, 18f, appRing = true, halo = true), apps.focus)
    }

    private val heroes = example.replace("\"layers\":", "\"wallpapers\": [{ \"name\": \"Night\", \"src\": \"images/back.webp\" }, { \"name\": \"Day\", \"src\": \"images/day.webp\" }], \"layers\":")
    private fun ThemeSpec.images() = layers.filterIsInstance<Layer.Image>().map { it.src }

    @Test fun `a theme can bring several wallpapers`() {
        assertEquals(listOf(Wallpaper("images/back.webp", "Night"), Wallpaper("images/day.webp", "Day")), ThemeSpec.parse(heroes).wallpapers)
        assertEquals(emptyList<Wallpaper>(), ThemeSpec.parse(example).wallpapers)
        for (bad in listOf("\"images/day.webp\"" to "\"../day.webp\"", "\"Day\"" to "\"\"")) refusal(heroes.replace(bad.first, bad.second))
        refusal(example.replace("\"layers\":", "\"wallpapers\": {}, \"layers\":"))
    }

    @Test fun `a wallpaper takes the place of all pictures, and everything else stays`() {
        val theme = ThemeSpec.parse(heroes)
        val day = theme.with("images/day.webp")
        assertEquals(listOf("images/day.webp"), day.images())
        assertEquals("behind everything", Layer.Image("images/day.webp"), day.layers.first())
        assertEquals(theme.layers.filter { it !is Layer.Image }, day.layers.drop(1))
        assertEquals("the theme's first picture is its own look", theme.layers, theme.with("images/back.webp").layers)
    }

    @Test fun `with a marked picture only that one changes, where it is and as it moves`() {
        val theme = ThemeSpec.parse(heroes.replace("\"depth\": -5", "\"depth\": -5, \"wallpaper\": true"))
        val day = theme.with("images/day.webp")
        assertEquals(listOf("images/day.webp", "images/hero.webp"), day.images())
        assertEquals(-5f, (day.layers.first() as Layer.Image).depth)
    }

    @Test fun `a photo is darkened a little so the names can be read`() {
        val layers = ThemeSpec.parse(example).with("/data/photo.jpg", darken = true).layers
        assertEquals("/data/photo.jpg", (layers[0] as Layer.Image).src)
        assertTrue(layers[1] is Layer.Shade)
    }
}

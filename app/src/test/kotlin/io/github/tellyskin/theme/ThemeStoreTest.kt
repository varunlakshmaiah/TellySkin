package io.github.tellyskin.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
class ThemeStoreTest {
    @get:Rule val temp = TemporaryFolder()
    private val library = File("../themes")
    private val names = listOf("Abyss", "Black silk", "City Rain", "Deep Field", "Dot Matrix", "Eclipse", "High Ridge", "Peacock", "Ribbons", "Stage")
    private var chosen: String? = null
    private val papers = mutableMapOf<String, String?>()
    private fun make(size: () -> Size?) = ThemeStore(temp.root, { chosen }, { chosen = it }, { papers[it] }, { id, key -> papers[id] = key }) { size() }
    /** Packed as the build does it. */
    private fun packed(id: String): File = temp.newFile().apply {
        val folder = File(library, id.substringAfterLast('.'))
        ZipOutputStream(outputStream()).use { zip ->
            folder.walk().filter { it.isFile && it.name != "README.md" }.forEach { zip.putNextEntry(ZipEntry(it.relativeTo(folder).path)); zip.write(it.readBytes()); zip.closeEntry() }
        }
    }
    private fun store(build: String = "1") = make { Size(960, 540) }
        .apply { addBuiltIn(build, ThemeStore.BUILT_IN.map { id -> { packed(id).inputStream() } }) }

    private fun addMidnight() = File(temp.root, "io.github.asha.midnight").apply { mkdir(); File(this, "theme.json").writeText(example) }

    @Test fun `comes with ten themes, and starts with Black silk`() {
        assertEquals(names, store().all().map { it.name })
        assertEquals("Black silk", store().current().name)
    }

    @Test fun `the app holds exactly these themes`() {
        val inApp = RuntimeEnvironment.getApplication().assets.list("themes")!!.map { "io.github.tellyskin." + it.removeSuffix(".tvtheme") }
        assertEquals(ThemeStore.BUILT_IN, inApp.toSet())
    }

    @Test fun `an update brings its own copy of a theme, also over one added by hand, and keeps the choice`() {
        val silk = File(temp.root, "io.github.tellyskin.silk/theme.json")
        store("1").choose("io.github.tellyskin.silk")
        silk.writeText(silk.readText().replace("Ribbons", "Silk"))
        assertEquals("nothing is unpacked again without an update", "Silk", store("1").current().name)
        assertEquals("Ribbons", store("2").current().name)
        assertEquals(names, store("2").all().map { it.name })
    }

    @Test fun `Horizon from an earlier version stays, and can now be removed`() {
        File(temp.root, "io.github.tellyskin.horizon").apply { mkdir(); File(library, "horizon/theme.json").copyTo(File(this, "theme.json")) }
        store().choose("io.github.tellyskin.horizon")
        assertEquals("Horizon", store("2").current().name)
        assertTrue(store("2").remove("io.github.tellyskin.horizon"))
    }

    @Test fun `remembers the chosen theme`() {
        store().choose("io.github.tellyskin.peacock")
        assertEquals("Peacock", store().current().name)
    }

    @Test fun `next goes round all themes`() {
        val seen = List(names.size) { store().let { it.choose(it.next().id); it.current().name } }
        assertEquals(names.drop(2) + names.take(2), seen)
    }

    @Test fun `goes back to Black silk when the chosen theme is removed`() {
        addMidnight()
        store().choose("io.github.asha.midnight")
        assertTrue(store().remove("io.github.asha.midnight"))
        assertEquals("Black silk", store().current().name)
        assertEquals(names.size, store().all().size)
    }

    @Test fun `the themes that come with the app cannot be removed`() {
        assertFalse(store().remove(ThemeStore.DEFAULT))
        assertEquals(names.size, store().all().size)
    }

    @Test fun `remove only touches installed themes`() {
        temp.newFile("keep.txt")
        for (id in listOf("..", "", "../..", "keep.txt")) assertFalse(id, store().remove(id))
        assertTrue(File(temp.root, "keep.txt").exists())
    }

    private fun file(json: String) = temp.newFile().apply {
        ZipOutputStream(outputStream()).use { zip ->
            for ((name, text) in mapOf("theme.json" to json, "preview.webp" to "", "images/back.webp" to "", "images/hero.webp" to "", "images/leaf.webp" to "")) {
                zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()); zip.closeEntry()
            }
        }
    }

    private fun small() = make { Size(100, 100) }

    @Test fun `a checked theme is added only after yes`() {
        val store = small()
        val no = store.check(file(example))
        assertEquals("Midnight", no.spec.name)
        assertTrue(store.all().isEmpty())
        no.discard()
        store.add(store.check(file(example)))
        assertEquals(listOf("Midnight"), store.all().map { it.name })
        assertTrue(temp.root.list()!!.none { it.startsWith(".new") })
    }

    @Test fun `an imported theme cannot take the place of one that comes with the app`() {
        val error = assertThrows(ThemeError::class.java) { small().check(file(example.replace("io.github.asha.midnight", ThemeStore.DEFAULT))) }
        assertEquals("This file uses the name of a theme that comes with TellySkin", error.message)
        assertTrue(temp.root.list()!!.none { it.startsWith(".new") })
    }

    @Test fun `skips a damaged theme and unfinished folders`() {
        addMidnight().resolve("theme.json").writeText("{ nope")
        File(temp.root, ".new-1").mkdir()
        assertEquals(names.size, store().all().size)
    }

    // --- wallpapers

    private val midnight = "io.github.asha.midnight"
    private fun withWallpapers() = small().apply {
        addMidnight().resolve("theme.json").writeText(example.replace("\"layers\":", "\"wallpapers\": [{ \"name\": \"Day\", \"src\": \"images/day.webp\" }], \"layers\":"))
        choose(midnight)
    }
    private fun photo(text: String = "photo") = temp.newFile().apply { writeText(text) }
    private fun ThemeStore.shown() = (current().layers.first { it is Layer.Image } as Layer.Image).src

    @Test fun `offers the theme's own look, then its wallpapers, then mine`() {
        val store = withWallpapers()
        val mine = store.addWallpaper(midnight, photo())
        assertEquals(listOf(null to null, "images/day.webp" to "Day", mine to null), store.wallpapers(midnight).map { it.key to it.name })
        assertEquals(listOf(false, false, true), store.wallpapers(midnight).map { it.mine })
    }

    @Test fun `each theme remembers its own wallpaper`() {
        val store = withWallpapers()
        store.chooseWallpaper(midnight, "images/day.webp")
        assertEquals("images/day.webp", store.wallpaper(midnight))
        assertEquals("images/day.webp", store.shown())
        assertEquals("images/day.webp", small().shown())
        store.chooseWallpaper(midnight, null)
        assertEquals("images/back.webp", store.shown())
    }

    @Test fun `my photo is copied, and stays when the app brings a new version of the theme`() {
        val store = store("1")
        val deep = "io.github.tellyskin.deep-field"
        store.choose(deep)
        store.chooseWallpaper(deep, store.addWallpaper(deep, photo()))
        assertEquals("photo", File(store("2").shown()).readText())
        assertEquals("not on the list of themes", names, store("2").all().map { it.name })
    }

    @Test fun `removing my photo brings the theme's own look back`() {
        val store = withWallpapers()
        val mine = store.addWallpaper(midnight, photo())
        store.chooseWallpaper(midnight, mine)
        store.removeWallpaper(midnight, mine)
        assertEquals(null, store.wallpaper(midnight))
        assertEquals("images/back.webp", store.shown())
        assertEquals(2, store.wallpapers(midnight).size)
    }

    @Test fun `only my own photos can be removed`() {
        val store = withWallpapers()
        temp.newFile("keep.txt")
        for (key in listOf("images/day.webp", "own/../../../keep.txt", "own/", "")) store.removeWallpaper(midnight, key)
        assertTrue(File(temp.root, "keep.txt").exists())
        assertEquals(2, store.wallpapers(midnight).size)
    }

    @Test fun `a wallpaper that is gone after an update gives the theme's own look`() {
        val store = withWallpapers()
        store.chooseWallpaper(midnight, "images/day.webp")
        addMidnight()
        assertEquals(null, store.wallpaper(midnight))
        assertEquals("images/back.webp", store.shown())
    }

    @Test fun `removing a theme removes its photos and its choice`() {
        val store = withWallpapers()
        store.chooseWallpaper(midnight, store.addWallpaper(midnight, photo()))
        store.remove(midnight)
        assertTrue(temp.root.walk().none { it.name.endsWith(".jpg") })
        addMidnight()
        assertEquals("images/back.webp", store.shown())
    }

    @Test fun `refuses what is not a picture or is too large, and keeps nothing`() {
        withWallpapers()
        fun refused(size: Size?) = assertThrows(ThemeError::class.java) { make { size }.addWallpaper(midnight, photo()) }.message
        assertEquals("This is not a picture the app can read", refused(null))
        assertEquals("This picture is too large: 4000x3000, limit 1920x1080", refused(Size(4000, 3000)))
        assertEquals(2, small().wallpapers(midnight).size)
    }

    @Test fun `the wall of lamps has no room for a wallpaper`() =
        assertEquals(emptyList<Any>(), store().wallpapers("io.github.tellyskin.dot-matrix"))
}

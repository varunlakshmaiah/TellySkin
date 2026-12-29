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
    /** Packed as the build does it. */
    private fun packed(id: String): File = temp.newFile().apply {
        val folder = File(library, id.substringAfterLast('.'))
        ZipOutputStream(outputStream()).use { zip ->
            folder.walk().filter { it.isFile && it.name != "README.md" }.forEach { zip.putNextEntry(ZipEntry(it.relativeTo(folder).path)); zip.write(it.readBytes()); zip.closeEntry() }
        }
    }
    private fun store(build: String = "1") = ThemeStore(temp.root, { chosen }, { chosen = it }) { Size(960, 540) }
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

    private fun small() = ThemeStore(temp.root, { chosen }, { chosen = it }) { Size(100, 100) }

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
}

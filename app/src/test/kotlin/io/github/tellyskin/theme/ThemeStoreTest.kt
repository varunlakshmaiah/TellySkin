package io.github.tellyskin.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ThemeStoreTest {
    @get:Rule val temp = TemporaryFolder()
    private val builtIn = File("src/main/assets/themes").listFiles()!!.sorted()
    private var chosen: String? = null
    private fun store() = ThemeStore(temp.root, { chosen }, { chosen = it }) { Size(1920, 1080) }
        .apply { addBuiltIn(builtIn.map { file -> { file.inputStream() } }) }

    private fun addMidnight() = File(temp.root, "io.github.asha.midnight").apply { mkdir(); File(this, "theme.json").writeText(example) }

    @Test fun `comes with Horizon and Black silk, and starts with Horizon`() {
        assertEquals(listOf("Black silk", "Horizon"), store().all().map { it.name })
        assertEquals("Horizon", store().current().name)
    }

    @Test fun `remembers the chosen theme`() {
        store().choose("io.github.tellyskin.black-silk")
        assertEquals("Black silk", store().current().name)
    }

    @Test fun `next goes round all themes`() {
        val seen = List(3) { store().let { it.choose(it.next().id); it.current().name } }
        assertEquals(listOf("Black silk", "Horizon", "Black silk"), seen)
    }

    @Test fun `goes back to Horizon when the chosen theme is removed`() {
        addMidnight()
        store().choose("io.github.asha.midnight")
        assertTrue(store().remove("io.github.asha.midnight"))
        assertEquals("Horizon", store().current().name)
        assertEquals(2, store().all().size)
    }

    @Test fun `the two themes that come with the app cannot be removed`() {
        assertFalse(store().remove(ThemeStore.HORIZON))
        assertEquals(2, store().all().size)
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
        val error = assertThrows(ThemeError::class.java) { small().check(file(example.replace("io.github.asha.midnight", ThemeStore.HORIZON))) }
        assertEquals("This file uses the name of a theme that comes with TellySkin", error.message)
        assertTrue(temp.root.list()!!.none { it.startsWith(".new") })
    }

    @Test fun `skips a damaged theme and unfinished folders`() {
        addMidnight().resolve("theme.json").writeText("{ nope")
        File(temp.root, ".new-1").mkdir()
        assertEquals(2, store().all().size)
    }
}

package io.github.tellyskin.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random

class ThemePackageTest {
    @get:Rule val temp = TemporaryFolder()
    private lateinit var into: File

    /** Pictures here are text such as "100x50", so sizes can be tested without real pictures. */
    private val good = mapOf(
        "theme.json" to example.toByteArray(),
        "preview.webp" to "960x540".toByteArray(),
        "images/back.webp" to "1920x1080".toByteArray(),
        "images/hero.webp" to "1200x1080".toByteArray(),
        "images/leaf.webp" to "64x64".toByteArray(),
    )

    @Before fun existingTheme() {
        into = temp.newFolder("themes")
        File(into, "io.github.asha.midnight").mkdir()
        File(into, "io.github.asha.midnight/theme.json").writeText("the old one")
    }

    private fun zip(files: Map<String, ByteArray>) = temp.newFile().apply {
        ZipOutputStream(outputStream()).use { out ->
            for ((name, bytes) in files) { out.putNextEntry(ZipEntry(name)); out.write(bytes); out.closeEntry() }
        }
    }

    private fun install(file: File) = ThemePackage.install(file, into) { stream ->
        Regex("(\\d+)x(\\d+)").matchEntire(stream.readBytes().decodeToString())
            ?.destructured?.let { (w, h) -> Size(w.toInt(), h.toInt()) }
    }

    /** Every refusal must also leave the installed themes exactly as they were. */
    private fun refusal(file: File): String {
        val message = assertThrows(ThemeError::class.java) { install(file) }.message!!
        assertEquals(listOf("io.github.asha.midnight"), into.list()!!.toList())
        assertEquals("the old one", File(into, "io.github.asha.midnight/theme.json").readText())
        return message
    }

    @Test fun `installs a good theme over an older one`() {
        assertEquals("Midnight", install(zip(good)).name)
        assertEquals(listOf("io.github.asha.midnight"), into.list()!!.toList())
        assertEquals(example, File(into, "io.github.asha.midnight/theme.json").readText())
        assertTrue(File(into, "io.github.asha.midnight/images/hero.webp").exists())
    }

    @Test fun `leaves out files a theme does not need`() {
        install(zip(good + ("__MACOSX/junk" to ByteArray(9)) + ("run.sh" to ByteArray(9))))
        assertEquals(setOf("theme.json", "preview.webp", "images"), File(into, "io.github.asha.midnight").list()!!.toSet())
    }

    @Test fun `refuses paths that point outside the theme`() {
        for (path in listOf("../evil.png", "/etc/x", "images/../../x", "images\\..\\x"))
            assertEquals("This file contains an unsafe path", refusal(zip(good + (path to ByteArray(1)))))
        assertTrue(!File(temp.root, "evil.png").exists())
    }

    @Test fun `refuses a file over 12 MB`() =
        assertEquals("This file is too large, limit 12 MB", refusal(zip(good + ("images/x.png" to Random(1).nextBytes(12 * MB + 1)))))

    @Test fun `refuses a small file that unpacks to more than 24 MB`() {
        val bomb = zip(good + ("junk" to ByteArray(24 * MB + 1)))
        assertTrue(bomb.length() < MB)
        assertEquals("This theme is too large when unpacked, limit 24 MB", refusal(bomb))
    }

    @Test fun `refuses more than 40 files`() =
        assertEquals("This theme has too many files, limit 40", refusal(zip(good + (1..36).associate { "images/$it.png" to ByteArray(1) })))

    @Test fun `refuses a picture that is too large`() =
        assertEquals("back.webp is too large: 3840x2160, limit 1920x1080", refusal(zip(good + ("images/back.webp" to "3840x2160".toByteArray()))))

    @Test fun `refuses pictures that need too much memory together`() {
        val full = "1920x1080".toByteArray()
        val fourth = example.replace("\"font\":", "\"font\":").replace("    { \"type\": \"clock\"", "    { \"type\": \"image\", \"src\": \"images/more.webp\" },\n    { \"type\": \"clock\"")
        val files = good + ("theme.json" to fourth.toByteArray()) + ("images/hero.webp" to full) + ("images/leaf.webp" to full) + ("images/more.webp" to full)
        assertEquals("The pictures need 32 MB of memory, limit 24 MB", refusal(zip(files)))
    }

    @Test fun `counts a picture used twice only once`() {
        val twice = example.replace("images/hero.webp", "images/back.webp").replace("images/leaf.webp", "images/back.webp")
        install(zip(good + ("theme.json" to twice.toByteArray())))
    }

    @Test fun `refuses a missing or unreadable picture`() {
        assertEquals("hero.webp is missing", refusal(zip(good - "images/hero.webp")))
        assertEquals("preview.webp is missing", refusal(zip(good - "preview.webp")))
        assertEquals("hero.webp is not a picture the app can read", refusal(zip(good + ("images/hero.webp" to ByteArray(9)))))
    }

    @Test fun `refuses files that are not whole themes`() {
        assertEquals("theme.json is missing", refusal(zip(good - "theme.json")))
        val whole = zip(good).readBytes()
        for (part in listOf(0, 10, whole.size / 2, whole.size - 5))
            assertEquals("This file is damaged or is not a theme", refusal(temp.newFile().apply { writeBytes(whole.copyOf(part)) }))
    }

    private companion object { const val MB = 1024 * 1024 }

    private fun withWallpapers(count: Int) = good + (1..count).associate { "images/w$it.webp" to "1920x1080".toByteArray() } +
        ("theme.json" to example.replace("\"layers\":", "\"wallpapers\": [" + (1..count).joinToString { "{ \"name\": \"W$it\", \"src\": \"images/w$it.webp\" }" } + "], \"layers\":").toByteArray())

    @Test fun `thirty wallpapers are fine, because only one is loaded at a time`() {
        assertEquals(30, install(zip(withWallpapers(30))).wallpapers.size)
    }

    @Test fun `every wallpaper is checked`() {
        assertEquals("w2.webp is missing", refusal(zip(withWallpapers(3) - "images/w2.webp")))
        assertEquals("w3.webp is too large: 3840x2160, limit 1920x1080", refusal(zip(withWallpapers(3) + ("images/w3.webp" to "3840x2160".toByteArray()))))
    }
}

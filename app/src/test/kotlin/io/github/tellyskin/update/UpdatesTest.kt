package io.github.tellyskin.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.IOException
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
class UpdatesTest {
    @get:Rule val temp = TemporaryFolder()
    private val app = "pretend app".toByteArray()
    private val sha = MessageDigest.getInstance("SHA-256").digest(app).joinToString("") { "%02x".format(it) }

    private fun answer(tag: String = "v1.2.0", name: String = "TellySkin.apk", digest: String = "sha256:$sha", size: Int = app.size, more: String = "") =
        """{"tag_name":"$tag","body":"## New\n- **Faster** [themes](https://x.y)",$more"assets":[{"name":"SHA256SUMS.txt","size":1},{"name":"$name","size":$size,"digest":"$digest","browser_download_url":"https://evil.example/a.apk"}]}"""

    @Test fun `versions are compared as numbers`() {
        assertTrue(isNewer("0.10.0", "0.9.9"))
        assertTrue(isNewer("1.0.0", "0.99.99"))
        assertFalse(isNewer("0.1.0", "0.1.0"))
        assertFalse(isNewer("0.1.0", "0.2.0"))
    }

    @Test fun `a release is read, and its file always comes from our own page`() {
        val r = Release.parse(answer())!!
        assertEquals("1.2.0", r.version)
        assertEquals("https://github.com/varunlakshmaiah/TellySkin/releases/download/v1.2.0/TellySkin.apk", r.url)
        assertEquals("New\n• Faster themes", r.notes)
    }

    @Test fun `a release that cannot be checked is not offered`() {
        assertNull("no app", Release.parse(answer(name = "Other.apk")))
        assertNull("no checksum", Release.parse(answer(digest = "")))
        assertNull("a test version", Release.parse(answer(tag = "v1.2.0-beta1")))
        assertNull("a path in the version", Release.parse(answer(tag = "v1.2.0/../../x")))
        assertNull("too large", Release.parse(answer(size = 200_000_000)))
        assertNull("marked as a test", Release.parse(answer(more = "\"prerelease\":true,")))
    }

    @Test fun `the file is kept only when its checksum fits`() {
        val file = temp.newFile()
        val seen = mutableListOf<Int>()
        save(ByteArrayInputStream(app), Release.parse(answer())!!, file) { seen += it }
        assertEquals("pretend app", file.readText())
        assertEquals(100, seen.last())
        for (bad in listOf("pretend apq", "pretend", "pretend app and more")) {
            try { save(ByteArrayInputStream(bad.toByteArray()), Release.parse(answer())!!, file) {}; fail(bad) } catch (_: IOException) {}
            assertFalse("$bad is still there", file.exists())
        }
    }
}

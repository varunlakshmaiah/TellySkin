package io.github.tellyskin.share

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.net.InetAddress
import java.net.Socket

class ImportServerTest {
    @get:Rule val temp = TemporaryFolder()
    private val received = mutableListOf<ByteArray>()
    private var locked = false
    private var answer: String? = null
    private fun closeWhenDone() { server.close() }
    private val local = InetAddress.getByName("127.0.0.1")
    private val server: ImportServer by lazy {
        ImportServer(local, "123456", "the page".toByteArray(), temp.root, { received += it.readBytes(); answer }, { closeWhenDone() }, { locked = true }).apply { start() }
    }

    @After fun stop() = server.close()

    private fun ask(head: String, body: ByteArray = ByteArray(0)): String = Socket(local, server.port).use {
        it.soTimeout = 5000
        it.getOutputStream().apply { write("$head\r\n\r\n".toByteArray()); write(body); flush() }
        it.getInputStream().readBytes().decodeToString()
    }

    private fun send(body: ByteArray, code: String = "123456", length: Any = body.size) =
        ask("POST /theme HTTP/1.1\r\nX-Code: $code\r\nContent-Length: $length", body)

    private fun status(answer: String) = answer.substringAfter(' ').take(3)

    @Test fun `shows the page and nothing else`() {
        assertTrue(ask("GET / HTTP/1.1").endsWith("\r\n\r\nthe page"))
        for (path in listOf("/theme", "/../secret", "/theme.json", "//")) assertEquals(path, "404", status(ask("GET $path HTTP/1.1")))
        assertEquals("404", status(ask("OPTIONS /theme HTTP/1.1")))
    }

    @Test fun `a good file arrives whole and the server closes`() {
        val file = ByteArray(300_000) { it.toByte() }
        send(file).let { assertEquals("200", status(it)); assertTrue(it, it.endsWith("Sent. Now look at your TV.")) }
        assertArrayEquals(file, received.single())
        assertThrows(IOException::class.java) { ask("GET / HTTP/1.1") }
        assertEquals("the upload is not left behind", 0, temp.root.list()!!.size)
    }

    @Test fun `a refused file gives the reason, and another can be sent`() {
        answer = "back.webp is missing"
        send(ByteArray(9)).let { assertEquals("422", status(it)); assertTrue(it.endsWith("back.webp is missing")) }
        answer = null
        assertEquals("200", status(send(ByteArray(9))))
    }

    @Test fun `a wrong or missing code is refused before the file is read`() {
        assertEquals("403", status(send(ByteArray(0), code = "123457")))
        assertEquals("403", status(ask("POST /theme HTTP/1.1\r\nContent-Length: 0")))
        assertEquals("403", status(ask("POST /check HTTP/1.1\r\nX-Code: 1")))
        assertEquals("200", status(ask("POST /check HTTP/1.1\r\nX-Code: 123456")))
        assertTrue(received.isEmpty())
    }

    @Test fun `five wrong codes close the server`() {
        repeat(5) { assertFalse(locked); send(ByteArray(0), code = "00000$it") }
        assertThrows(IOException::class.java) { send(ByteArray(3)) }
        assertTrue(locked)
        assertTrue(received.isEmpty())
    }

    @Test fun `a file over 12 MB or without a size is not read`() {
        assertEquals("413", status(send(ByteArray(0), length = 12 * 1024 * 1024 + 1)))
        for (length in listOf("99999999999999", "-1", "x", "")) assertEquals(length, "413", status(send(ByteArray(0), length = length)))
        assertTrue(received.isEmpty())
    }

    @Test fun `a connection dropped halfway gives nothing, and the next upload works`() {
        Socket(local, server.port).use {
            it.getOutputStream().apply { write("POST /theme HTTP/1.1\r\nX-Code: 123456\r\nContent-Length: 1000\r\n\r\n".toByteArray()); write(ByteArray(500)); flush() }
        }
        assertEquals("200", status(send(ByteArray(7))))
        assertEquals(7, received.single().size)
    }

    @Test fun `a silent or endless visitor does not block the next one`() {
        Socket(local, server.port).use { _ ->
            Socket(local, server.port).use { endless ->
                try { endless.getOutputStream().write(ByteArray(100_000) { 'a'.code.toByte() }) } catch (e: IOException) { /* cut off, as it should be */ }
                assertTrue(ask("GET / HTTP/1.1").endsWith("the page"))
            }
        }
    }

    @Test fun `nothing answers after closing`() {
        val port = server.port
        server.close()
        assertThrows(IOException::class.java) { Socket(local, port) }
    }
}

package io.github.tellyskin.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import kotlin.concurrent.thread

class RtspTest {
    private val nvr = Nvr("192.168.1.10", 554, "admin", "p@ss:w/rd +1", emptyList())

    @Test fun `special characters in a login do not break the address`() =
        assertEquals("rtsp://admin:p%40ss%3Aw%2Frd%20%2B1@192.168.1.10:554/live/1/1/avm", nvr.url("/live/1/1/avm"))

    @Test fun `the login is never part of its text, so it cannot end up in a log`() = assertTrue("p@ss" !in nvr.toString())

    @Test fun `answers a digest question`() {
        // The example of RFC 2069, with the answer from its correction.
        val question = """Digest realm="testrealm@host.com", nonce="dcd98b7102dd2f0e8b11d0f600bfb0c093", stale="FALSE""""
        val answer = login(listOf(question), "Mufasa", "CircleOfLife", "GET", "/dir/index.html")!!
        assertTrue(answer, """response="1949323746fe6a43ef61f9606e7febea"""" in answer)
    }

    @Test fun `prefers digest to basic, and knows basic`() {
        assertTrue(login(listOf("""Basic realm="a"""", """Digest realm="a", nonce="b""""), "u", "p", "DESCRIBE", "x")!!.startsWith("Digest "))
        assertEquals("Basic dTpw", login(listOf("""Basic realm="a""""), "u", "p", "DESCRIBE", "x"))
    }

    @Test fun `a login type the player cannot do is not tried`() =
        assertNull(login(listOf("""Digest realm="a", nonce="b", algorithm=SHA-256"""), "u", "p", "DESCRIBE", "x"))

    /** A pretend NVR that gives the same first answer as a real VIGI one. */
    private fun ask(path: String, password: String = "secret", asked: MutableList<String> = mutableListOf()): Answer = ServerSocket(0).use { server ->
        thread {
            server.accept().use { socket ->
                val input = socket.getInputStream().bufferedReader()
                while (true) {
                    val head = generateSequence { input.readLine() }.takeWhile { it.isNotEmpty() }.toList().ifEmpty { break }
                    asked += head[0]
                    val url = head[0].split(" ")[1]
                    val right = login(listOf("""Digest realm="vigi", nonce="fccf6850""""), "admin", "secret", "DESCRIBE", url)
                    val status = if (head.none { it == "Authorization: $right" }) "401 Unauthorized" else if ("/live/1/" in url) "200 OK" else "404 Not Found"
                    val more = if (status.startsWith("401")) "WWW-Authenticate: Digest realm=\"vigi\", nonce=\"fccf6850\", stale=\"FALSE\"\r\n" else ""
                    socket.getOutputStream().write("RTSP/1.0 $status\r\nCSeq: 1\r\n${more}Content-Length: 0\r\n\r\n".toByteArray())
                }
            }
        }
        Nvr("127.0.0.1", server.localPort, "admin", password, emptyList()).ask(path)
    }

    @Test fun `finds a camera that is there`() = assertEquals(Answer.OK, ask("/live/1/1/avm"))
    @Test fun `finds that a camera is not there`() = assertEquals(Answer.MISSING, ask("/live/7/1/avm"))

    @Test fun `a wrong password is tried only once, so the NVR does not lock the account`() {
        val asked = mutableListOf<String>()
        assertEquals(Answer.DENIED, ask("/live/1/1/avm", "wrong", asked))
        assertEquals(2, asked.size) // The question without a login, then one with it.
    }

    @Test fun `the login is not sent in the address`() {
        val asked = mutableListOf<String>()
        ask("/live/1/1/avm", asked = asked)
        assertTrue(asked.toString(), asked.none { "admin" in it || "secret" in it })
    }

    @Test fun `no NVR at the address`() {
        val free = ServerSocket(0).use { it.localPort }
        assertEquals(Answer.UNREACHABLE, Nvr("127.0.0.1", free, "a", "b", emptyList()).ask("/"))
    }

    private fun find(count: Int, tried: MutableList<String> = mutableListOf(), answer: (String) -> Answer) = findCameras(count) { tried += it; answer(it) }

    @Test fun `lists the view of all cameras first, then those that answer`() {
        val (answer, cameras) = find(8) { if (it in setOf("/live/0/1/avm", "/live/1/1/avm", "/live/3/1/avm")) Answer.OK else Answer.MISSING }
        assertEquals(Answer.OK, answer)
        assertEquals(listOf(0, 1, 3), cameras.map { it.number })
    }

    @Test fun `stops at the first refusal`() {
        for (no in listOf(Answer.DENIED, Answer.UNREACHABLE, Answer.LOGIN_TYPE)) {
            val tried = mutableListOf<String>()
            assertEquals(no to emptyList<Camera>(), find(8, tried) { no })
            assertEquals(1, tried.size)
        }
    }

    @Test fun `a single camera instead of an NVR`() =
        assertEquals(Answer.OK to listOf(Camera(1, "/stream1")), find(8) { if (it == "/stream1") Answer.OK else Answer.MISSING })

    @Test fun `nothing found`() = assertEquals(Answer.MISSING to emptyList<Camera>(), find(2) { Answer.MISSING })

    @Test fun `small pictures use the lighter stream`() {
        assertEquals("/live/1/2/avm", Camera(1, "/live/1/1/avm").small)
        assertEquals("/live/11/2/avm", Camera(11, "/live/11/1/avm").small)
        assertEquals("/stream2", Camera(1, "/stream1").small)
        assertEquals("/live/0/1/avm", Camera(0, "/live/0/1/avm").small) // The view of all cameras has only one.
    }

    @Test fun `new cameras get free numbers, and known ones keep theirs`() {
        fun numbers(new: List<Camera>, old: List<Camera> = emptyList(), used: Set<Int> = emptySet()) = numbered(new, old, used).map { it.number }
        val lenses = listOf(Camera(1, "/a"), Camera(2, "/b"))
        assertEquals(listOf(1, 2), numbers(lenses))
        assertEquals(listOf(2, 5), numbers(lenses, used = setOf(1, 3, 4)))
        assertEquals(listOf(9, 1), numbers(lenses, old = listOf(Camera(9, "/a")), used = setOf(2)))
        assertEquals("a second view of all cameras", listOf(3), numbers(listOf(Camera(0, "/live/0/1/avm")), used = setOf(0, 1, 2)))
        assertEquals("no number is left", emptyList<Int>(), numbers(lenses, used = (0..64).toSet()))
    }

    @Test fun `a second view of all cameras has no lighter stream either`() = assertEquals("/live/0/1/avm", Camera(7, "/live/0/1/avm").small)

    @Test fun `goes round from the last camera to the first`() {
        assertEquals(0, turn(8, 1, 9)); assertEquals(8, turn(0, -1, 9)); assertEquals(3, turn(2, 1, 9)); assertEquals(0, turn(0, 1, 1))
    }

    @Test fun `waits longer each time, but not for ever`() =
        assertEquals(listOf(1, 2, 4, 8, 16, 30, 30, 30), (0..6).map(::waitSeconds) + waitSeconds(5000))

    @Test fun `an address is a name or number and nothing else`() {
        listOf("192.168.1.20", "nvr.local", "my-nvr").forEach { assertTrue(it, isAddress(it)) }
        listOf("", "a b", "http://1.2.3.4", "1.2.3.4/x", "a@b", "a:1", "a\r\nb").forEach { assertTrue(it, !isAddress(it)) }
    }
}

package io.github.tellyskin.camera

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.Base64
import java.util.Collections
import kotlin.concurrent.thread

/** Finding the video of any brand, with a pretend camera with two lenses that speaks ONVIF and RTSP. */
class OnvifTest {
    private val servers = mutableListOf<ServerSocket>()
    private val asked: MutableList<String> = Collections.synchronizedList(mutableListOf())
    /** ONVIF requests and video requests with a wrong password. */
    private val wrong: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private var httpLogin = false
    private var anyPathWorks = false

    @After fun close() = servers.forEach { it.close() }

    private fun serve(run: (Socket) -> Unit) = ServerSocket(0).also { server ->
        servers += server
        thread(isDaemon = true) { while (!server.isClosed) try { val s = server.accept(); thread(isDaemon = true) { try { s.use(run) } catch (e: Exception) { /* It hung up. */ } } } catch (e: Exception) { /* The test is over. */ } }
    }.localPort

    private fun Socket.line(): String { val b = StringBuilder(); while (!b.endsWith("\r\n")) { val c = getInputStream().read(); if (c < 0) break; b.append(c.toChar()) }; return b.toString().trim() }
    private fun Socket.head() = generateSequence { line() }.takeWhile { it.isNotEmpty() }.toList()

    private fun video(vararg paths: String) = serve { s ->
        while (true) {
            val head = s.head().ifEmpty { break }
            val url = head[0].split(" ")[1]
            val login = head.find { it.startsWith("Authorization") }
            val status = when {
                login != "Authorization: " + login(listOf(VIDEO), "admin", "CODE", "DESCRIBE", url) -> "401 Unauthorized".also { if (login != null) wrong += "video" }
                anyPathWorks || paths.any { url.endsWith(it) } -> "200 OK"
                else -> "404 Not Found"
            }
            s.getOutputStream().write("RTSP/1.0 $status\r\nWWW-Authenticate: $VIDEO\r\nContent-Length: 0\r\n\r\n".toByteArray())
        }
    }

    private fun profile(token: String, source: String, encoding: String, width: Int, height: Int) = """<trt:Profiles token="$token" fixed="true"><tt:Name>x</tt:Name>
        <tt:VideoSourceConfiguration token="v"><tt:SourceToken>$source</tt:SourceToken></tt:VideoSourceConfiguration>
        <tt:VideoEncoderConfiguration token="e"><tt:Encoding>$encoding</tt:Encoding><tt:Resolution><tt:Width>$width</tt:Width><tt:Height>$height</tt:Height></tt:Resolution></tt:VideoEncoderConfiguration></trt:Profiles>"""

    private fun onvif(videoPort: Int, password: String = "CODE") = serve { s ->
        val head = s.head()
        val size = head.first { it.startsWith("Content-Length", true) }.substringAfter(":").trim().toInt()
        val body = String(ByteArray(size) { s.getInputStream().read().toByte() })
        fun value(name: String) = Regex("<(?:\\w+:)?$name[^>]*>([^<]*)<").find(body)?.groupValues?.get(1).orEmpty()
        val what = Regex("<(?:\\w+:)?(Get\\w+)").find(body)!!.groupValues[1]
        asked += what
        val digest = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest(Base64.getDecoder().decode(value("Nonce")) + (value("Created") + password).toByteArray()))
        // The clock of the camera is years behind, and it refuses a login with another time.
        val allowed = what == "GetSystemDateAndTime" || if (httpLogin) head.any { it.startsWith("Authorization: Digest") && "qop=auth" in it && "nc=00000001" in it } else value("Password") == digest && value("Created").startsWith("2020-01-02T03:04:")
        val answer = if (!allowed) "<e:Fault><e:Subcode><e:Value>ter:NotAuthorized</e:Value></e:Subcode></e:Fault>" else when (what) {
            "GetSystemDateAndTime" -> "<tt:UTCDateTime><tt:Time><tt:Hour>3</tt:Hour><tt:Minute>4</tt:Minute><tt:Second>5</tt:Second></tt:Time><tt:Date><tt:Year>2020</tt:Year><tt:Month>1</tt:Month><tt:Day>2</tt:Day></tt:Date></tt:UTCDateTime>"
            // Its own idea of its address, which is wrong behind a router.
            "GetCapabilities" -> "<tt:Media><tt:XAddr>http://10.9.8.7:${s.localPort}/onvif/media</tt:XAddr></tt:Media>"
            "GetProfiles" -> profile("wide-small", "S1", "H264", 768, 432) + profile("wide", "S1", "H264", 2880, 1620) + profile("wide-photo", "S1", "JPEG", 3000, 2000) + profile("wide-tiny", "S1", "H264", 320, 180) + profile("tele", "S2", "H265", 1920, 1080)
            else -> "<tt:Uri>rtsp://user:old@10.9.8.7:$videoPort/lens?name=${value("ProfileToken")}&amp;x=1</tt:Uri>"
        }
        val text = "<?xml version=\"1.0\"?><e:Envelope xmlns:e=\"e\" xmlns:tt=\"tt\" xmlns:trt=\"trt\"><e:Body>$answer</e:Body></e:Envelope>"
        if (!allowed && (if (httpLogin) head.any { it.startsWith("Authorization") } else true)) wrong += "onvif"
        val status = if (allowed) "200 OK" else if (httpLogin) "401 Unauthorized\r\nWWW-Authenticate: Digest realm=\"cam\", qop=\"auth\", nonce=\"9\", opaque=\"o\"" else "400 Bad Request"
        s.getOutputStream().write("HTTP/1.1 $status\r\nContent-Type: application/soap+xml\r\nContent-Length: ${text.length}\r\nConnection: close\r\n\r\n$text".toByteArray())
    }

    private fun find(video: Int, onvif: Int, password: String = "CODE") = lookUp(Nvr("127.0.0.1", video, "admin", password, emptyList()), 2, listOf("http://127.0.0.1:$onvif/onvif/device_service"))
    private val lenses = listOf(Camera(1, "/lens?name=wide&x=1", "/lens?name=wide-small&x=1"), Camera(2, "/lens?name=tele&x=1"))

    @Test fun `a camera of another brand tells its streams, one for each lens`() {
        val port = video("&x=1")
        val (answer, found) = find(port, onvif(port))
        assertEquals(Answer.OK, answer)
        assertEquals(lenses, found.cameras)
        assertEquals(port, found.port)
        assertEquals(emptyList<String>(), wrong)
    }

    @Test fun `it also finds another video port`() {
        val port = video("&x=1")
        val closed = ServerSocket(0).use { it.localPort }
        val (answer, found) = find(closed, onvif(port))
        assertEquals(Answer.OK to port, answer to found.port)
    }

    @Test fun `cameras that want the login in the HTTP header`() {
        httpLogin = true
        val port = video("&x=1")
        assertEquals(lenses, find(port, onvif(port)).second.cameras)
        assertEquals(emptyList<String>(), wrong)
    }

    @Test fun `a wrong password is sent once and never on to ONVIF`() {
        val port = video("&x=1")
        assertEquals(Answer.DENIED, find(port, onvif(port), "WRONG").first)
        assertEquals(listOf("video"), wrong)
        assertTrue(asked.isEmpty())
    }

    @Test fun `TP-Link needs no ONVIF`() {
        val port = video("/live/1/1/avm", "/live/2/1/avm")
        assertEquals(listOf(1, 2), find(port, onvif(port)).second.cameras.map { it.number })
        assertTrue(asked.isEmpty())
    }

    @Test fun `a camera that shows its picture at any address is not taken for a recorder`() {
        anyPathWorks = true
        val port = video()
        assertEquals(lenses, find(port, onvif(port)).second.cameras)
        assertEquals(listOf(Camera(1, "/")), find(port, ServerSocket(0).use { it.localPort }).second.cameras)
    }

    @Test fun `without ONVIF, or with another password for it, it says that no camera answered`() {
        val port = video()
        assertEquals(Answer.MISSING, find(port, ServerSocket(0).use { it.localPort }).first)
        assertEquals(Answer.MISSING, find(port, onvif(port, "OTHER")).first)
        val closed = ServerSocket(0).use { it.localPort }
        assertEquals(Answer.DENIED, find(closed, onvif(port, "OTHER")).first)
        assertEquals(Answer.UNREACHABLE, find(closed, ServerSocket(0).use { it.localPort }).first)
    }

    private companion object { const val VIDEO = "Digest realm=\"ez\", nonce=\"1\"" }
}

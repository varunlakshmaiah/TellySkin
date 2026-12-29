package io.github.tellyskin.camera

import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Base64

/** One camera of the recorder. Number 0 is the view of all cameras. */
data class Camera(val number: Int, val path: String) {
    /** TP-Link's lighter stream of the same camera, for small pictures. The view of all cameras has none. */
    val small get() = if (number == 0) path else path.replace("/1/avm", "/2/avm").replace("/stream1", "/stream2")
}

/** What the recorder said about one stream. */
enum class Answer { OK, MISSING, DENIED, LOGIN_TYPE, UNREACHABLE }

/** A network video recorder and its login. Not a data class, so the password cannot end up in a log. */
class Nvr(val host: String, val port: Int, val user: String, val password: String, val cameras: List<Camera>) {
    fun url(path: String) = "rtsp://${encode(user)}:${encode(password)}@$host:$port$path"

    private fun encode(text: String) = URLEncoder.encode(text, "UTF-8").replace("+", "%20")

    /** What the recorder says about a camera, and the stream to play: the lighter one when it is [small] and has one. */
    fun find(camera: Camera, small: Boolean): Pair<Answer, String> {
        if (small && camera.small != camera.path) ask(camera.small).let { if (it != Answer.MISSING) return it to camera.small }
        return ask(camera.path) to camera.path
    }

    /** Asks whether a stream is there, without playing it. Never sends a refused login again: recorders lock the account. */
    fun ask(path: String): Answer = Socket().use { socket ->
        try {
            socket.connect(InetSocketAddress(host, port), TIMEOUT)
        } catch (e: IOException) {
            return Answer.UNREACHABLE
        }
        try {
            socket.soTimeout = TIMEOUT
            val address = "rtsp://$host:$port$path"
            val first = socket.describe(address, 1, null)
            if (first.status != 401) return answer(first.status)
            val login = login(first.questions, user, password, "DESCRIBE", address) ?: return Answer.LOGIN_TYPE
            answer(socket.describe(address, 2, login).status)
        } catch (e: IOException) { // It hung up or stayed silent, as some do for a camera that is not there.
            Answer.MISSING
        }
    }

    private fun answer(status: Int) = when (status) { 200 -> Answer.OK; 401, 403 -> Answer.DENIED; else -> Answer.MISSING }

    private class Reply(val status: Int, val questions: List<String>)

    private fun Socket.describe(address: String, number: Int, login: String?): Reply {
        val lines = listOfNotNull("DESCRIBE $address RTSP/1.0", "CSeq: $number", "Accept: application/sdp", login?.let { "Authorization: $it" })
        getOutputStream().write(lines.joinToString("\r\n", postfix = "\r\n\r\n").toByteArray())
        val head = readHead(getInputStream()).split("\r\n")
        fun values(name: String) = head.filter { it.startsWith("$name:", ignoreCase = true) }.map { it.substringAfter(':').trim() }
        repeat(values("Content-Length").firstOrNull()?.toIntOrNull()?.coerceIn(0, MAX) ?: 0) { getInputStream().read() }
        return Reply(head[0].split(" ").getOrNull(1)?.toIntOrNull() ?: throw IOException("Not RTSP"), values("WWW-Authenticate"))
    }

    private fun readHead(input: InputStream): String {
        val text = StringBuilder()
        while (!text.endsWith("\r\n\r\n")) {
            val next = input.read()
            if (next < 0 || text.length > MAX) throw IOException("No answer")
            text.append(next.toChar())
        }
        return text.toString()
    }

    private companion object {
        const val TIMEOUT = 3_000
        const val MAX = 64 * 1024
    }
}

/** The Authorization line for the recorder's [questions], or null when it wants a login the player cannot do. */
fun login(questions: List<String>, user: String, password: String, method: String, address: String): String? {
    for (question in questions.filter { it.startsWith("Digest", ignoreCase = true) }) {
        fun value(name: String) = Regex("""\b$name="?([^",]*)""", RegexOption.IGNORE_CASE).find(question)?.groupValues?.get(1)
        if (!(value("algorithm") ?: "MD5").equals("MD5", ignoreCase = true)) continue
        val realm = value("realm") ?: continue
        val nonce = value("nonce") ?: continue
        val response = md5(md5("$user:$realm:$password") + ":$nonce:" + md5("$method:$address"))
        return """Digest username="$user", realm="$realm", nonce="$nonce", uri="$address", response="$response""""
    }
    return if (questions.any { it.startsWith("Basic", ignoreCase = true) }) "Basic " + Base64.getEncoder().encodeToString("$user:$password".toByteArray()) else null
}

private fun md5(text: String) = MessageDigest.getInstance("MD5").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

/** The cameras that answer, the view of all cameras first. Stops when the answer will be the same for each. */
fun findCameras(count: Int, ask: (String) -> Answer): Pair<Answer, List<Camera>> {
    val found = mutableListOf<Camera>()
    // TP-Link's addresses: camera, then 1 for the main stream. "/stream1" is one of its cameras without a recorder.
    val all = (0..count).map { Camera(it, "/live/$it/1/avm") }
    for (camera in all) when (val answer = ask(camera.path)) {
        Answer.OK -> found += camera
        Answer.MISSING -> Unit
        else -> return answer to emptyList()
    }
    if (found.isEmpty()) Camera(1, "/stream1").let { if (ask(it.path) == Answer.OK) found += it }
    return (if (found.isEmpty()) Answer.MISSING else Answer.OK) to found
}

/** The place [by] steps further, going round at both ends. */
fun turn(at: Int, by: Int, size: Int) = (at + by).mod(size)

/** How long to wait before trying again: 1, 2, 4 seconds and so on, at most 30. */
fun waitSeconds(tries: Int) = (1 shl tries.coerceAtMost(5)).coerceAtMost(30)

fun isAddress(text: String) = text.matches(Regex("[A-Za-z0-9]([A-Za-z0-9.-]*[A-Za-z0-9])?"))

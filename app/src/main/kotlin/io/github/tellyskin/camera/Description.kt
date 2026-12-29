package io.github.tellyskin.camera

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Base64
import javax.net.SocketFactory

// Stand-ins for the parameter sets a camera leaves out. The real ones come with the video. 2560 x 1440, so that the player makes room for a large picture.
const val H264_SPS = "Z2QAM6zoAoALWQ=="
const val H264_PPS = "aO48gA=="
const val H265_VPS = "QAEMAf//AWAAAAMAkAAAAwAAAwCWlwJA"
const val H265_SPS = "QgEBAWAAAAMAkAAAAwAAAwCWoAFAIAWhZZeSRIrI"
const val H265_PPS = "RAHAcYES"

private const val MAX = 64 * 1024

/**
 * A camera's description of its stream, in a form the player accepts. The player gives up the whole camera when a
 * detail is missing, when it cannot take the sound, or at a line it does not know. Keeps the first picture and the first sound.
 */
fun repair(sdp: String): String {
    val parts = mutableListOf(mutableListOf<String>())
    for (line in sdp.lines().map { it.trim() }) {
        if (line.startsWith("m=")) parts += mutableListOf<String>()
        if (line.isNotEmpty()) parts.last() += line
    }
    val start = parts[0].filter { it.startsWith("a=control:") || it.startsWith("a=range:") }
    val media = parts.drop(1).mapNotNull(::repairMedia)
    val kept = listOfNotNull(media.find { it[0].startsWith("m=video") }, media.find { it[0].startsWith("m=audio") })
    return (listOf("v=0", "o=- 0 0 IN IP4 0.0.0.0", "s=-", "t=0 0") + start + kept.flatten()).joinToString("\r\n", postfix = "\r\n")
}

/** One picture or sound, or null when the player cannot take it. */
private fun repairMedia(lines: List<String>): List<String>? {
    val type = lines[0].split(Regex("\\s+")).getOrNull(3) ?: return null
    fun value(name: String) = lines.firstOrNull { it.startsWith("a=$name:", ignoreCase = true) }?.substringAfter(':')?.trim()
    val map = value("rtpmap")?.substringAfter(' ', "")?.trim().orEmpty()
    // Types below 96 have a fixed meaning and need no name.
    if (map.isEmpty() && (type.toIntOrNull() ?: 96) >= 96) return null
    val details = value("fmtp")?.substringAfter(' ', "").orEmpty().split(';').map { it.trim() }.filter { '=' in it }
        .associate { it.substringBefore('=').trim().lowercase() to it.substringAfter('=').trim() }
    val fixed = when (map.substringBefore('/').uppercase()) {
        "H264" -> h264(details)
        "H265" -> h265(details)
        "MPEG4-GENERIC" -> if (details["mode"].orEmpty().startsWith("AAC-", ignoreCase = true)) mapOf("profile-level-id" to "1") + details else return null
        "MP4A-LATM" -> if (details["cpresent"] == "0" && "config" in details) details else return null
        "", "PCMA", "PCMU", "L16", "L8", "AC3" -> emptyMap()
        "OPUS" -> details
        else -> if (lines[0].startsWith("m=video")) details else return null
    }
    return listOfNotNull(
        lines[0],
        map.ifEmpty { null }?.let { "a=rtpmap:$type $it" },
        fixed.ifEmpty { null }?.let { all -> "a=fmtp:$type " + all.entries.joinToString(";") { "${it.key}=${it.value}" } },
        "a=control:" + (value("control") ?: "*"),
    )
}

private fun h264(details: Map<String, String>): Map<String, String> {
    val sets = details["sprop-parameter-sets"].orEmpty().split(',').map { it.trim() }
    fun set(type: Int, other: String) = sets.firstOrNull { firstByte(it)?.and(31) == type } ?: other
    return mapOf("packetization-mode" to "1", "sprop-parameter-sets" to set(7, H264_SPS) + "," + set(8, H264_PPS))
}

private fun h265(details: Map<String, String>): Map<String, String> {
    fun set(name: String, type: Int, other: String) = name to (details[name]?.takeIf { firstByte(it)?.shr(1)?.and(63) == type } ?: other)
    return mapOf(set("sprop-vps", 32, H265_VPS), set("sprop-sps", 33, H265_SPS), set("sprop-pps", 34, H265_PPS))
}

/** The first byte of a parameter set, which says what it is, or null when it is not one. */
private fun firstByte(set: String) = runCatching { Base64.getDecoder().decode(set) }.getOrNull()?.takeIf { it.size > 3 }?.get(0)?.toInt()

/** Connections for the player, on which it gets the repaired description. */
object RepairingSockets : SocketFactory() {
    private class Repairing : Socket() {
        private var input: InputStream? = null
        override fun getInputStream() = input ?: RepairingInput(super.getInputStream()).also { input = it }
    }

    override fun createSocket(): Socket = Repairing()
    override fun createSocket(host: String, port: Int) = createSocket(InetAddress.getByName(host), port)
    override fun createSocket(host: String, port: Int, from: InetAddress?, fromPort: Int) = createSocket(InetAddress.getByName(host), port, from, fromPort)
    override fun createSocket(host: InetAddress, port: Int) = createSocket(host, port, null, 0)
    override fun createSocket(host: InetAddress, port: Int, from: InetAddress?, fromPort: Int): Socket {
        val socket = Repairing()
        try {
            if (from != null) socket.bind(InetSocketAddress(from, fromPort))
            socket.connect(InetSocketAddress(host, port), TIMEOUT)
        } catch (e: IOException) {
            socket.close()
            throw e
        }
        return socket
    }

    private const val TIMEOUT = 5_000
}

/** Passes everything on as it is, but repairs the first description. */
private class RepairingInput(private val from: InputStream) : InputStream() {
    private var ready = ByteArrayInputStream(ByteArray(0))
    private var done = false

    override fun read(): Int = if (fill()) ready.read() else from.read()
    override fun read(to: ByteArray, at: Int, count: Int): Int = if (count == 0) 0 else if (fill()) ready.read(to, at, count) else from.read(to, at, count)
    override fun available() = if (ready.available() > 0) ready.available() else from.available()
    override fun close() = from.close()

    /** Whether there is something of our own to hand out. */
    private fun fill(): Boolean {
        if (ready.available() == 0 && !done) ready = ByteArrayInputStream(next())
        return ready.available() > 0
    }

    /** The next whole answer. */
    private fun next(): ByteArray {
        val bytes = ByteArrayOutputStream()
        var line = 0
        while (true) {
            val next = from.read()
            if (next >= 0) bytes.write(next)
            // Video, the end, or something that is not RTSP: nothing to repair any more.
            if (next < 0 || bytes.size() > MAX || bytes.size() == 1 && next == '$'.code) return bytes.toByteArray().also { done = true }
            if (next == '\n'.code) { if (line == 0) break else line = 0 } else if (next != '\r'.code) line++
        }
        val head = bytes.toString("ISO-8859-1")
        val length = Regex("(?im)^Content-Length:\\s*(\\d+)").find(head) ?: return bytes.toByteArray()
        val body = ByteArray(length.groupValues[1].toIntOrNull()?.takeIf { it <= MAX } ?: return bytes.toByteArray().also { done = true })
        var got = 0
        while (got < body.size) got += from.read(body, got, body.size - got).also { if (it < 0) return bytes.toByteArray() + body.copyOf(got) }
        if (!head.contains("application/sdp", ignoreCase = true)) return bytes.toByteArray() + body
        done = true
        val better = repair(body.toString(Charsets.UTF_8)).toByteArray()
        return head.replaceRange(length.groups[1]!!.range, better.size.toString()).toByteArray(Charsets.ISO_8859_1) + better
    }
}

/** Why the player stopped, for the log. Without any address, because that can hold the login. */
fun reasons(error: Throwable): String = generateSequence(error) { it.cause }.take(5)
    .joinToString(" < ") { "${it.javaClass.simpleName}: ${it.message.orEmpty().replace(Regex("\\S*://\\S*"), "…").take(200)}" }

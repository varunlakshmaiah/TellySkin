package io.github.tellyskin.share

import java.io.Closeable
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import kotlin.concurrent.thread

/**
 * Takes one theme file from a phone on the same network. It runs only while the import screen is open,
 * knows three requests, and answers one visitor at a time. It never sends anything from the TV except [page].
 */
class ImportServer(
    address: InetAddress,
    private val code: String,
    private val page: ByteArray,
    private val folder: File,
    /** Looks at the file. Returns why it is refused, or null when it is good; then the server closes. */
    private val onFile: (File) -> String?,
    /** Called after a good file, once the phone has its answer. */
    private val onDone: () -> Unit,
    private val onLocked: () -> Unit,
) : Closeable {
    private val server = ServerSocket(0, 5, address)
    val port: Int = server.localPort
    @Volatile private var visitor: Socket? = null
    private var wrongCodes = 0

    fun start() {
        thread(isDaemon = true, name = "theme import") {
            while (true) {
                val socket = try { server.accept() } catch (e: IOException) { break } // Closed.
                visitor = socket
                try { socket.use(::answer) } catch (e: IOException) { /* The visitor left. Wait for the next one. */ }
            }
        }
    }

    override fun close() {
        server.close()
        visitor?.close()
    }

    private fun answer(socket: Socket) {
        val input = socket.getInputStream()
        val lines = readHead(socket, input).split("\r\n")
        val headers = lines.drop(1).associate { it.substringBefore(':').trim().lowercase() to it.substringAfter(':', "").trim() }
        when (lines[0].substringBeforeLast(' ')) {
            "GET /" -> socket.reply(200, page, "text/html")
            "POST /check" -> if (codeIsRight(socket, headers)) socket.reply(200, "ok")
            "POST /theme" -> if (codeIsRight(socket, headers)) receive(socket, input, headers["content-length"]?.toLongOrNull() ?: -1)
            else -> socket.reply(404, "Not found")
        }
    }

    /** Reads up to the empty line. Phones also open connections they never use, so this waits only a moment. */
    private fun readHead(socket: Socket, input: InputStream): String {
        val end = System.nanoTime() + HEAD_MS * 1_000_000L
        val head = StringBuilder()
        while (!head.endsWith("\r\n\r\n")) {
            val left = (end - System.nanoTime()) / 1_000_000
            if (left <= 0 || head.length > MAX_HEAD) throw IOException("No proper request")
            socket.soTimeout = left.toInt()
            val byte = input.read()
            if (byte < 0) throw EOFException()
            head.append(byte.toChar())
        }
        return head.toString().removeSuffix("\r\n\r\n")
    }

    private fun codeIsRight(socket: Socket, headers: Map<String, String>): Boolean {
        if (MessageDigest.isEqual(headers["x-code"].orEmpty().toByteArray(), code.toByteArray())) return true
        val last = ++wrongCodes >= MAX_WRONG
        if (last) server.close()
        socket.reply(403, if (last) "Too many wrong codes. Start again on the TV." else "That code is not right. Look at the TV.")
        if (last) onLocked()
        return false
    }

    private fun receive(socket: Socket, input: InputStream, length: Long) {
        if (length !in 1..MAX_FILE) return socket.reply(413, "This file is too large, limit 12 MB")
        val file = File.createTempFile("import", null, folder)
        try {
            val end = System.nanoTime() + UPLOAD_MS * 1_000_000L
            socket.soTimeout = 10_000
            file.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                var left = length
                while (left > 0) {
                    val n = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                    if (n < 0 || System.nanoTime() > end) throw EOFException()
                    out.write(buffer, 0, n)
                    left -= n
                }
            }
            val refusal = onFile(file)
            if (refusal == null) server.close()
            try {
                socket.reply(if (refusal == null) 200 else 422, refusal ?: "Sent. Now look at your TV.")
                socket.shutdownOutput()
            } finally { // The file is here, even if the phone has just left.
                if (refusal == null) onDone()
            }
        } finally {
            file.delete()
        }
    }

    private fun Socket.reply(status: Int, text: String) = reply(status, text.toByteArray(), "text/plain")

    private fun Socket.reply(status: Int, body: ByteArray, type: String) = getOutputStream().run {
        write(
            ("HTTP/1.1 $status Answer\r\nContent-Type: $type; charset=utf-8\r\nContent-Length: ${body.size}\r\nConnection: close\r\n" +
                "Cache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\n" +
                "Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; connect-src 'self'\r\n\r\n").toByteArray()
        )
        write(body)
        flush()
    }

    private companion object {
        const val MAX_FILE = 12L * 1024 * 1024
        const val MAX_HEAD = 8 * 1024
        const val MAX_WRONG = 5
        const val HEAD_MS = 2_000
        const val UPLOAD_MS = 120_000
    }
}

package io.github.tellyskin.camera

import android.content.Context
import android.net.wifi.WifiManager
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.util.UUID

/** Something on the home network that says it is a camera or a recorder. [service] is where it answers ONVIF without encryption. */
data class Device(val host: String, val name: String, val isRecorder: Boolean, val service: String? = null)

/** Reads one answer to [PROBE], or null when it says nothing about itself. */
fun device(host: String, reply: String): Device? {
    val scopes = Regex("""<[^<>]*Scopes[^>]*>([^<]*)<""").find(reply)?.groupValues?.get(1)?.trim().orEmpty().ifEmpty { return null }
    val name = scopes.split(Regex("\\s+")).firstOrNull { "/name/" in it }?.substringAfter("/name/")?.let {
        try { URLDecoder.decode(it.replace("+", "%2B"), "UTF-8") } catch (e: IllegalArgumentException) { it }
    }
    return Device(host, name?.trim()?.ifEmpty { null } ?: host, "/type/NVR" in scopes || "/type/NetworkVideoRecorder" in scopes,
        Regex("""<[^<>]*XAddrs[^>]*>([^<]*)<""").find(reply)?.groupValues?.get(1).orEmpty().split(Regex("\\s+")).firstNotNullOfOrNull { onHost(it, host) })
}

fun sorted(devices: List<Device>) = devices.distinctBy { it.host }.sortedWith(compareBy({ !it.isRecorder }, { it.name.lowercase() }))

/** Asks the home network once (ONVIF WS-Discovery) and collects the answers for a few seconds. Call it away from the main thread. */
fun discover(context: Context): List<Device> {
    val lock = context.applicationContext.getSystemService(WifiManager::class.java)?.createMulticastLock("cameras")
    val found = mutableListOf<Device>()
    try {
        lock?.acquire()
        DatagramSocket().use { socket ->
            val question = PROBE.format(UUID.randomUUID()).toByteArray()
            // Twice, because a question to everyone can get lost.
            repeat(2) { socket.send(DatagramPacket(question, question.size, InetAddress.getByName("239.255.255.250"), 3702)) }
            val end = System.nanoTime() + 4_000_000_000
            val packet = DatagramPacket(ByteArray(65_535), 65_535)
            while (true) {
                socket.soTimeout = ((end - System.nanoTime()) / 1_000_000).toInt().takeIf { it > 0 } ?: break
                packet.length = packet.data.size
                socket.receive(packet)
                device(packet.address.hostAddress ?: continue, String(packet.data, 0, packet.length))?.let(found::add)
            }
        }
    } catch (e: SocketTimeoutException) { // The time is over.
    } catch (e: IOException) { // No network. The user can still enter the address.
    } finally {
        if (lock?.isHeld == true) lock.release()
    }
    return sorted(found)
}

private const val PROBE = """<?xml version="1.0" encoding="UTF-8"?><e:Envelope xmlns:e="http://www.w3.org/2003/05/soap-envelope" xmlns:w="http://schemas.xmlsoap.org/ws/2004/08/addressing" xmlns:d="http://schemas.xmlsoap.org/ws/2005/04/discovery" xmlns:dn="http://www.onvif.org/ver10/network/wsdl"><e:Header><w:MessageID>uuid:%s</w:MessageID><w:To>urn:schemas-xmlsoap-org:ws:2005:04:discovery</w:To><w:Action>http://schemas.xmlsoap.org/ws/2005/04/discovery/Probe</w:Action></e:Header><e:Body><d:Probe><d:Types>dn:NetworkVideoTransmitter</d:Types></d:Probe></e:Body></e:Envelope>"""

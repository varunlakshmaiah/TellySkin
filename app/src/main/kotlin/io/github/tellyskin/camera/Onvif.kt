package io.github.tellyskin.camera

import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.DateTimeException
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.Base64
import javax.xml.parsers.DocumentBuilderFactory

/** An address no camera has. The answer tells whether the login is right, and whether a camera shows its picture anywhere. */
private const val NOWHERE = "/tellyskin"

/** Where cameras usually answer ONVIF, for those that were not found by themselves. 2020 is Tapo's. */
fun usualServices(host: String) = listOf(80, 2020, 8000, 8080).map { "http://$host:$it/onvif/device_service" }

/**
 * Finds the cameras behind one [login]: TP-Link's by their known addresses, all others by asking them over ONVIF at one of [services].
 * The video login goes first, so a wrong password is sent once and never on to ONVIF.
 */
fun lookUp(login: Nvr, count: Int, services: List<String>): Pair<Answer, Nvr> {
    fun with(port: Int, cameras: List<Camera>) = Nvr(login.host, port, login.user, login.password, cameras, login.name)
    val first = login.ask(NOWHERE)
    if (first == Answer.DENIED || first == Answer.LOGIN_TYPE) return first to login
    // One that shows its picture at any address would look like a recorder full of cameras.
    if (first == Answer.MISSING) findCameras(count, login::ask).let { (answer, cameras) -> if (answer != Answer.MISSING) return answer to with(login.port, cameras) }
    val refused = try {
        services.firstNotNullOfOrNull { Onvif.open(it, login.user, login.password) }?.streams()?.takeIf { it.second.isNotEmpty() }?.let { (port, cameras) -> return Answer.OK to with(port, cameras) }
        false
    } catch (e: OnvifRefused) {
        true
    } catch (e: IOException) { // It speaks something else, or hung up.
        false
    }
    return when {
        first == Answer.OK -> Answer.OK to with(login.port, listOf(Camera(1, "/")))
        first == Answer.UNREACHABLE -> (if (refused) Answer.DENIED else Answer.UNREACHABLE) to login
        else -> Answer.MISSING to login
    }
}

class OnvifRefused : Exception()

/** Asks one camera or recorder for the addresses of its video. ONVIF is the common language of most brands. */
class Onvif private constructor(private val service: URL, private val user: String, private val password: String) {
    /** How far the clock of the camera is from ours. It refuses a login with another time. */
    private var ahead = 0L

    /** The video port and the cameras, one for each lens or channel. */
    fun streams(): Pair<Int, List<Camera>> {
        val media = call(service, """<GetCapabilities xmlns="$DEVICE"><Category>Media</Category></GetCapabilities>""")
            .all("Media").firstNotNullOfOrNull { it.text("XAddr") }?.let { onHost(it, service.host) }?.let(::URL) ?: service
        val lenses = call(media, """<GetProfiles xmlns="$MEDIA"/>""").all("Profiles").mapNotNull(::profile).groupBy { it.source }.values
        val found = lenses.mapNotNull { profiles ->
            val sizes = profiles.sortedByDescending { it.size }
            val light = sizes.drop(1).let { smaller -> smaller.lastOrNull { it.size >= CLEAR } ?: smaller.firstOrNull() }
            address(media, sizes[0])?.let { it to light?.let { small -> address(media, small) } }
        }
        // shortcut: all lenses of one device on one port, as on every camera so far. Give each camera its own port when one differs.
        val port = found.firstOrNull()?.first?.first ?: return 0 to emptyList()
        return port to found.filter { it.first.first == port }.mapIndexed { i, (main, light) -> Camera(i + 1, main.second, light?.second) }
    }

    private class Profile(val token: String, val source: String, val size: Int)

    /** Null for one without video, or with single photos, which the player cannot show. */
    private fun profile(xml: Element): Profile? {
        val video = xml.all("VideoEncoderConfiguration").firstOrNull() ?: return null
        val source = xml.all("VideoSourceConfiguration").firstOrNull()?.text("SourceToken") ?: return null
        if (video.text("Encoding").equals("JPEG", ignoreCase = true)) return null
        return Profile(xml.getAttribute("token"), source, (video.text("Width")?.toIntOrNull() ?: 0) * (video.text("Height")?.toIntOrNull() ?: 0))
    }

    /** Port and path. The camera's own idea of its host is left out, because it can be wrong, and so is a login in the address. */
    private fun address(media: URL, profile: Profile): Pair<Int, String>? {
        val uri = call(media, """<GetStreamUri xmlns="$MEDIA"><StreamSetup><Stream xmlns="$SCHEMA">RTP-Unicast</Stream><Transport xmlns="$SCHEMA"><Protocol>RTSP</Protocol></Transport></StreamSetup><ProfileToken>${escape(profile.token)}</ProfileToken></GetStreamUri>""").text("Uri")
        val (port, path) = Regex("""rtsp://(?:[^/@]*@)?(?:\[[^]]*]|[^/:]+)(?::(\d{1,5}))?(/[^\s\p{Cntrl}]*)?""").matchEntire(uri.orEmpty())?.destructured ?: return null
        return (port.toIntOrNull() ?: 554) to path.ifEmpty { "/" }
    }

    private fun call(url: URL, body: String, withLogin: Boolean = true): Element {
        val text = """<?xml version="1.0" encoding="UTF-8"?><e:Envelope xmlns:e="http://www.w3.org/2003/05/soap-envelope"><e:Header>${if (withLogin) security() else ""}</e:Header><e:Body>$body</e:Body></e:Envelope>"""
        var reply = post(url, text, null)
        // Some want the login in the HTTP header instead. Only as a digest, which does not show the password.
        if (withLogin && reply.status == 401) login(reply.questions.filter { it.startsWith("Digest", ignoreCase = true) }, user, password, "POST", url.file)?.let { reply = post(url, text, it) }
        if (reply.status == 401 || reply.status == 403 || (reply.status != 200 && Regex("NotAuthorized|FailedAuthentication", RegexOption.IGNORE_CASE).containsMatchIn(reply.text))) throw OnvifRefused()
        // Without a document type there is nothing that could point to other files.
        if (reply.status != 200 || "<!DOCTYPE" in reply.text) throw IOException("No ONVIF answer: ${reply.status}")
        return try {
            DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(ByteArrayInputStream(reply.text.toByteArray())).documentElement
        } catch (e: org.xml.sax.SAXException) {
            throw IOException(e)
        }
    }

    private class Reply(val status: Int, val questions: List<String>, val text: String)

    private fun post(url: URL, text: String, login: String?): Reply {
        val to = url.openConnection() as HttpURLConnection
        try {
            to.connectTimeout = TIMEOUT
            to.readTimeout = TIMEOUT
            to.instanceFollowRedirects = false
            to.doOutput = true
            to.setRequestProperty("Content-Type", "application/soap+xml; charset=utf-8")
            login?.let { to.setRequestProperty("Authorization", it) }
            to.outputStream.use { it.write(text.toByteArray()) }
            val status = to.responseCode
            val answer = (if (status < 400) to.inputStream else to.errorStream)?.use { input ->
                val all = java.io.ByteArrayOutputStream()
                val part = ByteArray(8192)
                while (true) { val n = input.read(part); if (n < 0) break; all.write(part, 0, n); if (all.size() > MAX) throw IOException("Too long") }
                all.toString("UTF-8")
            }.orEmpty()
            return Reply(status, to.headerFields.filterKeys { it.equals("WWW-Authenticate", ignoreCase = true) }.values.flatten(), answer)
        } finally {
            to.disconnect()
        }
    }

    /** ONVIF's own login: a digest of the password with the time and a number that is used once. */
    private fun security(): String {
        val nonce = ByteArray(16).also(SecureRandom()::nextBytes)
        val created = LocalDateTime.now(ZoneOffset.UTC).plusSeconds(ahead).truncatedTo(ChronoUnit.SECONDS).atOffset(ZoneOffset.UTC).format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'"))
        val digest = MessageDigest.getInstance("SHA-1").digest(nonce + (created + password).toByteArray())
        val base = Base64.getEncoder()
        return """<s:Security xmlns:s="$WSS-wssecurity-secext-1.0.xsd" xmlns:u="$WSS-wssecurity-utility-1.0.xsd" e:mustUnderstand="1"><s:UsernameToken><s:Username>${escape(user)}</s:Username>""" +
            """<s:Password Type="$WSS-username-token-profile-1.0#PasswordDigest">${base.encodeToString(digest)}</s:Password><s:Nonce EncodingType="$WSS-soap-message-security-1.0#Base64Binary">${base.encodeToString(nonce)}</s:Nonce><u:Created>$created</u:Created></s:UsernameToken></s:Security>"""
    }

    companion object {
        private const val TIMEOUT = 3_000
        private const val MAX = 1024 * 1024
        /** A smaller stream than this looks poor on a quarter of the TV. */
        private const val CLEAR = 640 * 360
        private const val DEVICE = "http://www.onvif.org/ver10/device/wsdl"
        private const val MEDIA = "http://www.onvif.org/ver10/media/wsdl"
        private const val SCHEMA = "http://www.onvif.org/ver10/schema"
        private const val WSS = "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss"

        /** Null when nothing speaks ONVIF there. Asks only for the time, which needs no login. */
        fun open(service: String, user: String, password: String): Onvif? = try {
            Onvif(URL(service), user, password).apply {
                val time = call(this.service, """<GetSystemDateAndTime xmlns="$DEVICE"/>""", withLogin = false).all("UTCDateTime").firstOrNull()
                fun value(name: String) = time?.text(name)?.toIntOrNull()
                val there = value("Year")?.let { LocalDateTime.of(it, value("Month") ?: 1, value("Day") ?: 1, value("Hour") ?: 0, value("Minute") ?: 0, value("Second") ?: 0) }
                ahead = there?.let { ChronoUnit.SECONDS.between(LocalDateTime.now(ZoneOffset.UTC), it) } ?: 0
            }
        } catch (e: IOException) {
            null
        } catch (e: OnvifRefused) { // It is there, but tells not even the time.
            Onvif(URL(service), user, password)
        } catch (e: DateTimeException) { // A clock that was never set.
            Onvif(URL(service), user, password)
        }
    }
}

/** The same web address at [host], or null when it is not plain HTTP. */
fun onHost(url: String, host: String): String? = Regex("""http://(?:\[[^]]*]|[^/:\s]+)(:\d{1,5})?(/\S*)?""").matchEntire(url.trim())?.let { "http://$host${it.groupValues[1]}${it.groupValues[2]}" }

private fun escape(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

private fun Element.all(name: String) = getElementsByTagNameNS("*", name).let { list -> List(list.length) { list.item(it) as Element } }
private fun Element.text(name: String) = all(name).firstOrNull()?.textContent?.trim()?.ifEmpty { null }

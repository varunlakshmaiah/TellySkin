package io.github.tellyskin.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DiscoveryTest {
    private fun reply(scopes: String) = "<e:Envelope><e:Body><d:ProbeMatches><d:ProbeMatch><d:Types>tdn:NetworkVideoTransmitter</d:Types>" +
        "<d:Scopes>$scopes</d:Scopes><d:XAddrs>https://192.168.1.10:2443/onvif/device_service</d:XAddrs></d:ProbeMatch></d:ProbeMatches></e:Body></e:Envelope>"

    @Test fun `reads what a VIGI NVR really answers`() = assertEquals(
        Device("192.168.1.10", "VIGI NVR1008H(UN)", isRecorder = true),
        device("192.168.1.10", reply("onvif://www.onvif.org/name/VIGI%20NVR1008H%28UN%29 onvif://www.onvif.org/type/NetworkVideoRecorder onvif://www.onvif.org/type/NVR ")),
    )

    @Test fun `reads a single camera, also with attributes in the tag`() = assertEquals(
        Device("192.168.1.20", "Tapo C200", isRecorder = false),
        device("192.168.1.20", reply("onvif://www.onvif.org/name/Tapo%20C200").replace("<d:Scopes>", "<d:Scopes MatchBy=\"x\">")),
    )

    @Test fun `keeps where to ask for the video, at the address that answered`() = assertEquals(
        "http://192.168.1.40:8000/onvif/device_service",
        device("192.168.1.40", reply("onvif://www.onvif.org/name/CS-H9c").replace("https://192.168.1.10:2443/onvif/device_service", "https://10.0.0.1/x http://10.0.0.1:8000/onvif/device_service"))?.service,
    )

    @Test fun `an answer without a name shows the address`() =
        assertEquals("192.168.1.30", device("192.168.1.30", reply("onvif://www.onvif.org/type/ptz"))?.name)

    @Test fun `empty and damaged answers are left out`() {
        assertNull(device("1.1.1.1", reply(""))); assertNull(device("1.1.1.1", "hello"))
        assertEquals("50%", device("1.1.1.1", reply("onvif://www.onvif.org/name/50%"))?.name)
    }

    @Test fun `recorders come first and each address once`() {
        val camera = Device("1.1.1.2", "A", false); val nvr = Device("1.1.1.1", "Z", true)
        assertEquals(listOf(nvr, camera), sorted(listOf(camera, nvr, camera)))
    }
}

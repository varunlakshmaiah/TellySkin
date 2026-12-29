package io.github.tellyskin.camera

import androidx.media3.common.Format
import androidx.media3.exoplayer.rtsp.playerTracks
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.ServerSocket
import java.util.Base64
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class DescriptionTest {
    private val start = "v=0\r\no=- 1 1 IN IP4 0.0.0.0\r\ns=Media\r\nt=0 0\r\n"
    private val h264 = "m=video 0 RTP/AVP 96\r\na=rtpmap:96 H264/90000\r\n"
    private val h265 = "m=video 0 RTP/AVP 96\r\na=rtpmap:96 H265/90000\r\n"
    private val control = "a=control:track1\r\n"
    /** A real 640x360 camera's sets. */
    private val sets = "Z0LAHtkAoC/5cBEAAAMAAQAAAwAyDxYuSA==,aMuDyyA="

    private fun refused(sdp: String) = assertTrue(sdp, runCatching { playerTracks(sdp) }.isFailure)
    private fun types(tracks: List<Format>) = tracks.map { it.sampleMimeType }

    /** The player refuses [sdp] as it is, and takes it once repaired. */
    private fun repaired(sdp: String, vararg types: String): List<Format> {
        refused(sdp)
        return playerTracks(repair(sdp)).also { assertEquals(types.toList(), types(it)) }
    }

    @Test fun `H264 without its parameter sets plays`() {
        repaired(start + h264 + control, "video/avc")
        val format = repaired(start + h264 + "a=fmtp:96 packetization-mode=1;profile-level-id=64001F\r\n" + control, "video/avc")[0]
        assertEquals(2560 to 1440, format.width to format.height)
        repaired(start + h264 + "a=fmtp:96 packetization-mode=1;sprop-parameter-sets=\r\n" + control, "video/avc")
    }

    @Test fun `H265 without some or all of its parameter sets plays`() {
        repaired(start + h265 + control, "video/hevc")
        val format = repaired(start + h265 + "a=fmtp:96 sprop-sps=$H265_SPS; sprop-pps=$H265_PPS\r\n" + control, "video/hevc")[0]
        assertEquals(2560 to 1440, format.width to format.height)
        repaired(start + h265 + "a=fmtp:96 sprop-max-don-diff=2;sprop-vps=$H265_VPS;sprop-sps=$H265_SPS;sprop-pps=$H265_PPS\r\n" + control, "video/hevc")
    }

    @Test fun `sound the player cannot take does not cost the picture`() {
        val video = start + h264 + "a=fmtp:96 packetization-mode=1;sprop-parameter-sets=$sets\r\n" + control
        repaired(video + "m=audio 0 RTP/AVP 97\r\na=rtpmap:97 MPEG4-GENERIC/16000/1\r\na=control:track2\r\n", "video/avc")
        repaired(video + "m=audio 0 RTP/AVP 97\r\na=rtpmap:97 MP4A-LATM/16000/1\r\na=fmtp:97 cpresent=1\r\na=control:track2\r\n", "video/avc")
        repaired(video + "m=audio 0 RTP/AVP 97\r\na=control:track2\r\n", "video/avc")
    }

    @Test fun `lines the player does not know do no harm`() {
        val good = h264 + "a=fmtp:96 packetization-mode=1;sprop-parameter-sets=$sets\r\n" + control
        repaired(start + "a=Media (info)\r\n" + good, "video/avc")
        repaired(start + good + "nonsense\r\n", "video/avc")
        repaired(start + h264 + "a=fmtp:96 packetization-mode=1;sprop-parameter-sets=$sets\r\n", "video/avc")
    }

    @Test fun `a description the player likes keeps its picture and sound`() {
        val good = start + "a=control:*\r\na=range:npt=now-\r\n" + h264 + "a=fmtp:96 packetization-mode=1;profile-level-id=42C01E;sprop-parameter-sets=$sets\r\n" + control
        for (sound in listOf(
            "m=audio 0 RTP/AVP 8\r\na=control:track2\r\n",
            "m=audio 0 RTP/AVP 8\r\na=rtpmap:8 PCMA/8000\r\na=control:track2\r\n",
            "m=audio 0 RTP/AVP 97\r\na=rtpmap:97 mpeg4-generic/16000/1\r\na=fmtp:97 streamtype=5;profile-level-id=1;mode=AAC-hbr;sizelength=13;indexlength=3;indexdeltalength=3;config=1408\r\na=control:track2\r\n",
        )) {
            val (before, after) = playerTracks(good + sound) to playerTracks(repair(good + sound))
            assertEquals(types(before), types(after))
            assertEquals(2, after.size)
            assertEquals(before[0].width to before[0].height, after[0].width to after[0].height)
            for ((one, other) in before[0].initializationData.zip(after[0].initializationData)) assertArrayEquals(one, other)
        }
    }

    @Test fun `only the description is changed on its way to the player`() {
        val sdp = start + h265 + control
        val asking = "RTSP/1.0 401 Unauthorized\r\nCSeq: 1\r\n\r\n"
        val rest = "RTSP/1.0 200 OK\r\nCSeq: 3\r\n\r\n$" + "\u0000\u0000\u0004abcd" + "RTSP/1.0 200 OK\r\nContent-Type: application/sdp\r\n\r\n"
        val got = ServerSocket(0).use { server ->
            thread {
                server.accept().use {
                    it.getOutputStream().write((asking + "RTSP/1.0 200 OK\r\nCSeq: 2\r\nContent-Type: application/sdp\r\nContent-Length: ${sdp.length}\r\n\r\n$sdp$rest").toByteArray(Charsets.ISO_8859_1))
                }
            }
            RepairingSockets.createSocket("127.0.0.1", server.localPort).use { it.getInputStream().readBytes().toString(Charsets.ISO_8859_1) }
        }
        val better = repair(sdp)
        assertEquals("${asking}RTSP/1.0 200 OK\r\nCSeq: 2\r\nContent-Type: application/sdp\r\nContent-Length: ${better.length}\r\n\r\n$better$rest", got)
    }

    @Test fun `the reason of an error is told without any address or login`() {
        val error = Exception("Source error", Exception("rtsp://admin:secret@1.2.3.4/live failed", IllegalArgumentException("missing sprop-vps parameter")))
        assertEquals("Exception: Source error < Exception: … failed < IllegalArgumentException: missing sprop-vps parameter", reasons(error))
    }

    @Test fun `the stand-in sets are whole`() {
        for (set in listOf(H264_SPS, H264_PPS, H265_VPS, H265_SPS, H265_PPS)) assertTrue(Base64.getDecoder().decode(set).size > 3)
    }
}

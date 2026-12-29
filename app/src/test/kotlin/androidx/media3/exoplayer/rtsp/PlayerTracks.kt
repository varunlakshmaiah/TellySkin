package androidx.media3.exoplayer.rtsp

import android.net.Uri
import androidx.media3.common.Format

/** What the real player makes of a camera's description, or the error it stops with. In its package, because these classes are hidden. */
fun playerTracks(description: String): List<Format> = SessionDescriptionParser.parse(description).mediaDescriptionList
    .filter { RtpPayloadFormat.isFormatSupported(it) }
    .map { RtspMediaTrack(RtspHeaders.Builder().build(), it, Uri.parse("rtsp://camera/live")).payloadFormat.format }

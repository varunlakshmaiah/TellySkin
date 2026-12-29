package io.github.tellyskin.shows

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.tv.TvContract
import android.media.tv.TvContract.PreviewPrograms
import android.media.tv.TvContract.WatchNextPrograms
import android.net.Uri
import android.net.http.HttpResponseCache
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URISyntaxException
import java.net.URL

/** A list of shows that an app keeps for home screens. */
data class Channel(val id: Long, val app: String, val name: String)

/** One show from an app. [channel] is null for something that was being watched. [shape] is the picture's width divided by its height. */
data class Show(
    val app: String, val title: String, val note: String, val picture: String?, val link: String, val channel: Long?, val visible: Boolean,
    val weight: Int, val time: Long, val position: Long, val length: Long, val shape: Float = 16 / 9f,
) {
    val progress get() = if (position > 0 && length > 0) minOf(1f, position / length.toFloat()) else null
}

/** One line on the screen. */
data class Shelf(val title: String, val shows: List<Show>)

/** Puts shows in lines: first what was being watched, then each channel. [names] has every app that can be opened. */
fun shelves(channels: List<Channel>, shows: List<Show>, watching: List<Show>, hidden: Set<String>, names: Map<String, String>, watchingTitle: String): List<Shelf> {
    fun List<Show>.usable() = filter { it.visible && it.title.isNotBlank() && it.app in names && it.app !in hidden }
    val first = Shelf(watchingTitle, watching.usable().sortedByDescending { it.time })
    // An app can only fill its own channels.
    val byChannel = shows.usable().groupBy { it.channel to it.app }
    val rest = channels.map { channel ->
        val app = names[channel.app].orEmpty()
        val title = if (channel.name.isBlank() || channel.name.equals(app, ignoreCase = true)) app else "$app: ${channel.name}"
        Shelf(title, byChannel[channel.id to channel.app].orEmpty().sortedByDescending { it.weight })
    }
    return (listOf(first) + rest).filter { it.shows.isNotEmpty() }.take(12).map { it.copy(shows = it.shows.take(15)) }
}

/** Another app wrote this address, so it may only lead to the internet or to that app's own files. */
fun isPicture(address: String, app: String) =
    address.startsWith("https://") || listOf("content://$app", "android.resource://$app/").any(address::startsWith)

/** Reads the shows that other apps give to home screens. Off until the user turns it on. */
class Shows(private val context: Context, private val saved: SharedPreferences) {
    var on: Boolean
        get() = saved.getBoolean("shows", false) && allowed
        set(value) = saved.edit().putBoolean("shows", value).apply()

    val allowed get() = context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED

    /** Apps whose shows the user does not want to see. */
    val hidden: Set<String> get() = saved.getStringSet("shows.hidden", null).orEmpty()

    fun hide(app: String, hide: Boolean) = saved.edit().putStringSet("shows.hidden", if (hide) hidden + app else hidden - app).apply()

    private class Found(val channels: List<Channel>, val shows: List<Show>, val watching: List<Show>)

    /** Call this away from the main thread. */
    fun shelves(names: Map<String, String>, watchingTitle: String): List<Shelf> = read().run { shelves(channels, shows, watching, hidden, names, watchingTitle) }

    /** Every app that has something to show, also the hidden ones. Call this away from the main thread. */
    fun apps(): Set<String> = read().run { (shows + watching).filter { it.visible }.map { it.app }.toSet() }

    private fun read() = Found(
        rows(TvContract.Channels.CONTENT_URI, "_id", TvContract.Channels.COLUMN_TYPE, "package_name", TvContract.Channels.COLUMN_DISPLAY_NAME) {
            if (text(1) == TvContract.Channels.TYPE_PREVIEW) Channel(getLong(0), text(2), text(3)) else null
        },
        rows(PreviewPrograms.CONTENT_URI, *COMMON, PreviewPrograms.COLUMN_CHANNEL_ID, PreviewPrograms.COLUMN_WEIGHT) { show(channel = getLong(COMMON.size), weight = getInt(COMMON.size + 1)) },
        rows(WatchNextPrograms.CONTENT_URI, *COMMON, WatchNextPrograms.COLUMN_LAST_ENGAGEMENT_TIME_UTC_MILLIS) { show(time = getLong(COMMON.size)) },
    )

    private fun Cursor.show(channel: Long? = null, weight: Int = 0, time: Long = 0) = text(4).ifEmpty { null }?.let { link ->
        Show(text(0), text(1), text(2), text(3).ifEmpty { null }, link, channel, isNull(5) || getInt(5) != 0, weight, time, getLong(6), getLong(7), SHAPES.getOrElse(getInt(8)) { SHAPES[0] })
    }

    private fun Cursor.text(column: Int) = getString(column).orEmpty()

    private fun <T> rows(from: Uri, vararg columns: String, read: Cursor.() -> T?): List<T> = try {
        context.contentResolver.query(from, columns, null, null, null)?.use { cursor -> generateSequence { cursor.takeIf { it.moveToNext() } }.mapNotNull(read).toList() }.orEmpty()
    } catch (e: RuntimeException) { // Some TVs do not have these lists, or do not give them to other home screens.
        Log.w(TAG, "Cannot read $from", e)
        emptyList()
    }

    /** Opens the show in the app that offered it, and nowhere else. Null when the link leads to another app. */
    fun intent(show: Show): Intent? = try {
        val kind = if (show.link.startsWith("intent:")) Intent.URI_INTENT_SCHEME else if (show.link.startsWith("android-app:")) Intent.URI_ANDROID_APP_SCHEME else 0
        Intent.parseUri(show.link, kind).takeIf { it.component == null || it.component?.packageName == show.app }?.apply {
            selector = null
            clipData = null
            setPackage(show.app)
            // Replaces its flags, so it cannot use our permissions for files.
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
    } catch (e: URISyntaxException) {
        null
    }

    /** The show's picture, about [height] high. Null when there is none. Call this away from the main thread. */
    fun picture(show: Show, height: Int): Bitmap? = try {
        show.picture?.takeIf { isPicture(it, show.app) }?.let { address ->
            val bytes = open(address)?.use(::readAll) ?: return null
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            options.inSampleSize = maxOf(1, options.outHeight / height)
            options.inJustDecodeBounds = false
            options.inPreferredConfig = Bitmap.Config.HARDWARE
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        }
    } catch (e: Exception) { // No network, or a file the app does not share. The title is shown instead.
        null
    } catch (e: OutOfMemoryError) {
        null
    }

    private fun open(address: String): InputStream? {
        if (!address.startsWith("https://")) return context.contentResolver.openInputStream(Uri.parse(address))
        if (HttpResponseCache.getInstalled() == null) HttpResponseCache.install(File(context.cacheDir, "pictures"), 20L * 1024 * 1024)
        return URL(address).openConnection().apply { connectTimeout = 8_000; readTimeout = 8_000 }.getInputStream()
    }

    private fun readAll(input: InputStream): ByteArray {
        val all = ByteArrayOutputStream()
        val part = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(part)
            if (n < 0) return all.toByteArray()
            all.write(part, 0, n)
            if (all.size() > 6 * 1024 * 1024) throw IOException("Too big")
        }
    }

    companion object {
        const val PERMISSION = "android.permission.READ_TV_LISTINGS"
        private const val TAG = "TellySkin"
        /** In the order that [show] reads them. The same names are used in both lists. */
        private val COMMON = arrayOf(
            "package_name", PreviewPrograms.COLUMN_TITLE, PreviewPrograms.COLUMN_SHORT_DESCRIPTION, PreviewPrograms.COLUMN_POSTER_ART_URI, PreviewPrograms.COLUMN_INTENT_URI,
            PreviewPrograms.COLUMN_BROWSABLE, PreviewPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS, PreviewPrograms.COLUMN_DURATION_MILLIS, PreviewPrograms.COLUMN_POSTER_ART_ASPECT_RATIO,
        )
        /** Android's numbers for a picture's shape: 16:9, 3:2, 4:3, 1:1, 2:3 and a film poster. */
        private val SHAPES = listOf(16 / 9f, 3 / 2f, 4 / 3f, 1f, 2 / 3f, 1 / 1.441f)
    }
}

package io.github.tellyskin.home

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.util.Log
import io.github.tellyskin.R
import io.github.tellyskin.camera.CameraActivity

/** One tile: an app, or "All apps", which has nothing to [open]. */
class HomeItem(
    val id: String, val label: String, val banner: Drawable?, val color: Int? = null,
    val open: Intent? = null, val isTvTool: Boolean = false,
    /** The colour at the edge of the banner, to go on around it. */
    val edge: Int? = null,
)

object AppCatalog {
    /** Our own camera screen, shown between the apps. */
    private const val CAMERAS = "cameras"

    fun open(context: Context, id: String): Intent? =
        if (id == CAMERAS) CameraActivity.intent(context)
        else context.packageManager.run { getLeanbackLaunchIntentForPackage(id) ?: getLaunchIntentForPackage(id) }

    /** First choices for a new home screen, when they are installed. Everything can be changed later. */
    private val POPULAR = listOf(
        "com.tcl.tv", "com.google.android.tv", "com.netflix.ninja", "com.google.android.youtube.tv", "com.amazon.firetv.youtube",
        "com.amazon.amazonvideo.livingroom", "com.amazon.firebat", "in.startv.hotstar", "com.graymatrix.did", "com.htlabs.ottplay",
        "com.disney.disneyplus", "com.spotify.tv.android",
    )

    /** The best first choices at the front: popular apps, then other apps, then TV tools. */
    fun firstChoices(apps: List<HomeItem>): List<String> {
        val ids = apps.map { it.id }
        return (POPULAR.filter { it in ids } + apps.sortedBy { it.isTvTool }.map { it.id }).distinct()
    }

    /** Came with the TV, and is not an app people know by name. */
    private fun isTvTool(info: ApplicationInfo) = info.flags and ApplicationInfo.FLAG_SYSTEM != 0 &&
        info.packageName !in POPULAR && !info.packageName.startsWith("com.google.") && info.packageName != "com.android.vending"

    /** Every app that can be opened except this one, by name. Reads pictures, so call it away from the main thread. */
    fun load(context: Context): List<HomeItem> {
        val pm = context.packageManager
        // TV entries come first, so an app with both uses its TV one.
        return listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)
            .flatMap { pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(it), 0) }
            .map { it.activityInfo }
            .filter { it.packageName != context.packageName }
            .distinctBy { it.packageName }
            .mapNotNull { info ->
                try {
                    val open = open(context, info.packageName) ?: return@mapNotNull null
                    val picture = info.loadBanner(pm) ?: info.loadIcon(pm)
                    val pixels = pixels(picture)
                    HomeItem(info.packageName, info.loadLabel(pm).toString(), picture, AppColor.of(pixels), open, isTvTool(info.applicationInfo), AppColor.edge(pixels, 32))
                } catch (e: RuntimeException) { // One broken app must not take the home screen away.
                    Log.w("TellySkin", "Cannot show ${info.packageName}", e)
                    null
                }
            }
            .plus(HomeItem(CAMERAS, context.getString(R.string.cameras), context.getDrawable(R.drawable.cameras), 0xFF1D3B4A.toInt(), open(context, CAMERAS), isTvTool = true))
            .sortedBy { it.label.lowercase() }
    }

    private fun pixels(picture: Drawable): IntArray {
        val small = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val old = picture.copyBounds()
        picture.setBounds(0, 0, 32, 18)
        picture.draw(Canvas(small))
        picture.bounds = old
        return IntArray(32 * 18).also { small.getPixels(it, 0, 32, 0, 0, 32, 18) }
    }
}

package io.github.tellyskin.tv

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import android.net.Uri
import android.os.Build
import java.io.FileNotFoundException

/** Opens the TV's own screens, using [TvAdapter] to find them. */
class TvScreens(private val context: Context) {
    private val adapter = TvAdapter { brand ->
        try {
            context.assets.open("adapters/$brand.json").bufferedReader().use { it.readText() }
        } catch (e: FileNotFoundException) {
            null
        }
    }

    fun buttonNames() = adapter.buttonNames(Build.MANUFACTURER)

    fun appButtons() = adapter.appButtons(Build.MANUFACTURER)

    fun actions(): Map<Kind, Intent> = adapter.actions(Build.MANUFACTURER) { canOpen(intent(it)) }.mapValues { intent(it.value) }

    /** The name and screen of each HDMI socket. */
    fun hdmi(): List<Pair<String, Intent>> {
        val tv = context.getSystemService(TvInputManager::class.java) ?: return emptyList()
        return tv.tvInputList
            .filter { it.type == TvInputInfo.TYPE_HDMI && it.isPassthroughInput && it.parentId == null }
            .map { (it.loadCustomLabel(context) ?: it.loadLabel(context) ?: it.id).toString() to channel(TvContract.buildChannelUriForPassthroughInput(it.id), TvContract.Channels.CONTENT_ITEM_TYPE) }
            .filter { canOpen(it.second) }
            .sortedBy { it.first }
    }

    private fun tuner() = context.getSystemService(TvInputManager::class.java)?.tvInputList
        ?.filter { it.type == TvInputInfo.TYPE_TUNER }?.let { inputs -> builtInTuner(inputs.map { it.id }) }

    private fun intent(target: Target) = when {
        target.component != null -> Intent(Intent.ACTION_MAIN).setComponent(ComponentName.unflattenFromString(target.component))
        // Without the tuner's name, TCL opens a set-up page for streaming channels instead of live TV.
        target.uri != null -> channel(tuner()?.let(TvContract::buildChannelsUriForInput) ?: Uri.parse(target.uri), TvContract.Channels.CONTENT_TYPE)
        else -> Intent(target.action)
    }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** The type is stated because some TVs otherwise open these addresses in a web browser. */
    private fun channel(uri: Uri, type: String) = Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun canOpen(intent: Intent): Boolean {
        val flags = if (intent.component == null) PackageManager.MATCH_DEFAULT_ONLY else 0
        val screen = context.packageManager.resolveActivity(intent, flags)?.activityInfo ?: return false
        // "android" is the "open with" question. The stubs answer requests a TV does not support, and show nothing.
        return screen.packageName !in setOf("android", "com.android.tv.frameworkpackagestubs") && screen.exported &&
            (screen.permission == null || context.checkSelfPermission(screen.permission) == PackageManager.PERMISSION_GRANTED)
    }
}

package io.github.tellyskin.home

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.provider.Settings
import io.github.tellyskin.remote.Job

/** What the Home button opens now. WAITING: TellySkin was chosen, but may not catch the button yet. */
enum class HomeState { OURS, WAITING, SYSTEM, OTHER }

/** Android opens the home screen with the highest rank, whatever the user chose. Only the TV's maker can rank above 0. */
fun androidCanChoose(others: List<Int>) = others.none { it > 0 }

/** A caught Home button never reaches Android, so its job comes before Android's default. */
fun homeState(isDefault: Boolean, homeButton: Job?, serviceOn: Boolean) = when {
    homeButton != null && serviceOn -> if (homeButton == Job.GoHome) HomeState.OURS else HomeState.OTHER
    isDefault -> HomeState.OURS
    homeButton == Job.GoHome -> HomeState.WAITING
    else -> HomeState.SYSTEM
}

/** The home screens on this TV, read from Android. */
class HomeScreens(context: Context) {
    private val packages = context.packageManager
    private val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    private val others = packages.queryIntentActivities(home, 0).filter { it.activityInfo.packageName != context.packageName }

    /** The TV's own home screen. Android's stand-in for a missing one ranks below 0 and does not count. */
    private val system: ActivityInfo? = others.filter { it.priority >= 0 && it.activityInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0 }
        .maxByOrNull { it.priority }?.activityInfo

    val systemName = system?.applicationInfo?.loadLabel(packages)?.toString()
    val openSystem = system?.let { Intent(home).setComponent(ComponentName(it.packageName, it.name)) }
    val isDefault = packages.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == context.packageName

    /** Android's own "Home app" screen, or null when this TV has none or does not follow it. */
    val chooser = Intent(Settings.ACTION_HOME_SETTINGS).takeIf { androidCanChoose(others.map { o -> o.priority }) && it.resolveActivity(packages) != null }
}

package io.github.tellyskin.remote

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import io.github.tellyskin.home.HomeActivity
import io.github.tellyskin.home.HomeScreens
import io.github.tellyskin.home.saved
import io.github.tellyskin.update.Updates

/** Lets changed buttons work in every app. It only compares each press with the user's short list, and on Fire TV it brings TellySkin back for Home. */
class ButtonService : AccessibilityService() {
    private var runner: ButtonRunner? = null

    /** Fire TV opens its own home screen before a service sees the Home button. Null on every other TV. */
    private val fireTvHome by lazy { HomeScreens(this).openSystem?.component?.takeIf { packageManager.hasSystemFeature("amazon.hardware.fire_tv") } }

    override fun onServiceConnected() {
        runner = ButtonRunner(this, fromService = true)
        Buttons.turnOff = ::disableSelf
        // Android tells us only when a screen of this one app opens.
        fireTvHome?.let { home ->
            serviceInfo = serviceInfo.apply {
                eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                packageNames = arrayOf(home.packageName)
            }
        }
        afterStart()
    }

    /** Fire TV's home screen opens before this service when the TV starts, and pressing Home there opens nothing new. */
    internal fun afterStart() {
        // Android closes an app that it updates. The user was looking at TellySkin, so open it again.
        if (Updates.justInstalled(saved(), System.currentTimeMillis())) open()
        else if (fireTvHome != null && SystemClock.elapsedRealtime() < 3 * 60_000) comeForward()
    }

    private fun comeForward() {
        if (Buttons.map(this).find(Buttons.HOME)?.press != Job.GoHome) return
        open()
    }

    private fun open() {
        startActivity(Intent(this, HomeActivity::class.java).putExtra(HomeActivity.JOB, Job.GoHome.text).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override fun onKeyEvent(event: KeyEvent) = runner?.onKey(event) ?: false

    override fun onUnbind(intent: Intent): Boolean {
        runner?.stop()
        runner = null
        Buttons.turnOff = null
        return super.onUnbind(intent)
    }

    /** Fire TV's settings and app store belong to the same app as its home screen, so the exact screen counts. */
    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val home = fireTvHome ?: return
        if (event.packageName != home.packageName || event.className != home.className) return
        if (!Buttons.visitingSystemHome()) comeForward()
    }

    override fun onInterrupt() = Unit
}

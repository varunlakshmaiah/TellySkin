package io.github.tellyskin.remote

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/** Lets changed buttons work in every app. It only compares each press with the user's short list. */
class ButtonService : AccessibilityService() {
    private var runner: ButtonRunner? = null

    override fun onServiceConnected() {
        runner = ButtonRunner(this, fromService = true)
        Buttons.turnOff = ::disableSelf
    }

    override fun onKeyEvent(event: KeyEvent) = runner?.onKey(event) ?: false

    override fun onUnbind(intent: Intent): Boolean {
        runner?.stop()
        runner = null
        Buttons.turnOff = null
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) = Unit

    override fun onInterrupt() = Unit
}

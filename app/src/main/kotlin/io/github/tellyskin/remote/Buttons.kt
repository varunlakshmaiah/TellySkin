package io.github.tellyskin.remote

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.KeyEvent
import android.view.accessibility.AccessibilityManager
import android.widget.Toast
import io.github.tellyskin.R
import io.github.tellyskin.camera.CameraActivity
import io.github.tellyskin.home.AppCatalog
import io.github.tellyskin.home.HomeActivity
import io.github.tellyskin.tv.TvScreens

/** What the home screen and the button service share. They run in one process, on the main thread. */
object Buttons {
    /** Turns the service off. Null while the service is not running. */
    var turnOff: (() -> Unit)? = null
    var homeInFront = false

    /** Long enough for a slow TV to open its home screen. */
    private const val VISIT_MS = 5_000L
    private var visit = -VISIT_MS

    /** The user is opening the TV's own home screen on purpose, so it may stay. */
    fun visitSystemHome() { visit = SystemClock.elapsedRealtime() }

    /** Ends a second after the home screen opened, which Fire TV tells twice. Going back to it later counts as Home again. */
    fun visitingSystemHome(): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (now - visit !in 0 until VISIT_MS) return false
        visit = minOf(visit, now - VISIT_MS + 1_000)
        return true
    }

    /** The open wizard sees every press first. It returns true for a press that must go no further. */
    var wizard: ((KeyEvent, Boolean) -> Boolean)? = null

    private var map: ButtonMap? = null
    private var names: Map<Int, String>? = null
    private var seen: SeenButtons? = null

    fun seen(context: Context) = seen ?: context.applicationContext.getSharedPreferences("buttons", Context.MODE_PRIVATE).let { saved ->
        SeenButtons({ saved.getString("seen", "")!! }, { saved.edit().putString("seen", it).apply() })
    }.also { seen = it }

    fun map(context: Context) = map ?: context.applicationContext.getSharedPreferences("buttons", Context.MODE_PRIVATE).let { saved ->
        ButtonMap({ saved.getString("buttons", "")!! }, { saved.edit().putString("buttons", it).apply() }, SystemClock::elapsedRealtime)
    }.also { map = it }

    fun idOf(event: KeyEvent) = ButtonId(event.device?.vendorId ?: 0, event.device?.productId ?: 0, event.scanCode, event.keyCode)

    private fun names(context: Context) = names ?: TvScreens(context).buttonNames().also { names = it }

    /** Null when neither the TV's maker nor Android has a name for it. */
    fun knownName(context: Context, id: ButtonId) = names(context)[id.scanCode] ?: buttonName(KeyEvent.keyCodeToString(id.keyCode), Build.MANUFACTURER)

    /** Every button to show in the wizard. */
    fun list(context: Context) = buttonList(map(context).all, seen(context).ids, names(context), TvScreens(context).appButtons(), turnOff != null) { key ->
        InputDevice.getDeviceIds().any { id -> InputDevice.getDevice(id)?.let { !it.isVirtual && it.hasKeys(key)[0] } == true }
    }

    fun name(context: Context, id: ButtonId) = seen(context).name(id)
        ?: knownName(context, id)
        ?: context.getString(R.string.button_number, id.scanCode)

    /** Home on any remote: it has the same Android name on all of them. */
    val HOME = ButtonId(0, 0, 0, KeyEvent.KEYCODE_HOME)

    /** Makes Home open TellySkin, keeping what holding it does, or gives Home back to the TV. */
    fun catchHome(context: Context, on: Boolean) = map(context).run {
        if (!on) return@run clear(HOME)
        tryOut((find(HOME) ?: Button(HOME, Job.GoHome)).copy(press = Job.GoHome, everywhere = true, needsService = true), confirmed = true)
        keep()
        Unit
    }
}

/** Runs the job of a pressed button. Used by the service, and by the home screen for buttons the TV passes on. */
class ButtonRunner(private val context: Context, private val fromService: Boolean) {
    private val map = Buttons.map(context)
    private val tracker = PressTracker()
    private val main = Handler(Looper.getMainLooper())
    private var button: Button? = null
    private val holding = Runnable { run(tracker.held(SystemClock.uptimeMillis())) }

    /** True when the press was ours and must go no further. */
    fun onKey(event: KeyEvent): Boolean {
        if (Buttons.wizard?.invoke(event, fromService) == true) return true
        val id = Buttons.idOf(event)
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            val found = map.find(id)?.takeIf { it.everywhere || Buttons.homeInFront } ?: return false
            if (fromService && screenReaderOn()) return false
            button = found
            tracker.down(id, event.eventTime)
            main.removeCallbacks(holding)
            // Android does not tell the service that a button is still down, so look again later.
            if (found.hold != null) main.postDelayed(holding, PressTracker.HOLD_MS)
            return true
        }
        if (!tracker.isDown(id)) return false
        if (event.action == KeyEvent.ACTION_UP) {
            main.removeCallbacks(holding)
            run(tracker.up(id, event.eventTime))
        }
        return true
    }

    fun stop() = main.removeCallbacks(holding)

    private fun screenReaderOn() = context.getSystemService(AccessibilityManager::class.java)
        .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).isNotEmpty()

    private fun run(press: Press?) {
        val button = button ?: return
        val job = when (press) {
            null -> return
            Press.SHORT -> button.press
            Press.LONG -> button.hold ?: button.press
        }
        val intent = when (job) {
            Job.Nothing -> return
            is Job.OpenApp -> AppCatalog.open(context, job.id)
            is Job.Cameras -> CameraActivity.intent(context, job)
            else -> Intent(context, HomeActivity::class.java).putExtra(HomeActivity.JOB, job.text)
        }
        try {
            context.startActivity(intent!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) { // The app was removed, or does not allow being opened.
            Log.w("TellySkin", "Cannot run ${job.text}", e)
            Toast.makeText(context, R.string.job_failed, Toast.LENGTH_LONG).show()
        }
    }
}

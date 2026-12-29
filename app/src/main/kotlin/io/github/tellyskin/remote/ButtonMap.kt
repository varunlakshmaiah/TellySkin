package io.github.tellyskin.remote

import android.view.KeyEvent
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** One button on one remote. [keyCode] is 0 when Android has no name for it. */
data class ButtonId(val vendor: Int, val product: Int, val scanCode: Int, val keyCode: Int) {
    /** From the list of a brand's buttons, so it stands for that signal on any of its remotes. */
    private val isListed get() = vendor == 0 && product == 0 && keyCode == 0 && scanCode != 0

    /** The same button, or one with the same name: a remote can send another signal over infrared than over Bluetooth. */
    fun isSame(other: ButtonId) = this == other || keyCode != 0 && keyCode == other.keyCode || (isListed || other.isListed) && scanCode == other.scanCode
}

/** What a button does. [text] is how it is saved. */
sealed class Job(val text: String) {
    data class OpenApp(val id: String) : Job("app:$id")
    /** One camera, or up to [MOST] at once. Number 0 is the recorder's own view of all cameras. */
    data class Cameras(val numbers: List<Int>) : Job("cameras:" + numbers.joinToString(","))
    data object AllApps : Job("allApps")
    data object NextTheme : Job("nextTheme")
    data object Themes : Job("themes")
    data object Inputs : Job("inputs")
    data object Settings : Job("settings")
    data object GoHome : Job("home")
    data object Nothing : Job("nothing")

    companion object {
        val SIMPLE get() = listOf(GoHome, AllApps, Inputs, Settings, Themes, NextTheme, Nothing)

        fun parse(text: String?): Job? = text?.let {
            when {
                it.startsWith("app:") -> it.drop(4).ifEmpty { null }?.let(::OpenApp)
                it.startsWith("cameras:") -> it.drop(8).split(",").map { n -> n.toIntOrNull()?.takeIf { it in 0..64 } ?: return null }
                    .takeIf { all -> all.size <= MOST && all.distinct() == all }?.let(::Cameras)
                else -> SIMPLE.find { job -> job.text == it }
            }
        }

        /** More pictures at once would be too much for a slow TV. */
        const val MOST = 6
    }
}

/**
 * The jobs of one button. Without a [hold] job, holding does the same as pressing.
 * [everywhere] is false when it only works on our home screen. [needsService] is true when only the service has seen it.
 */
data class Button(val id: ButtonId, val press: Job, val hold: Job? = null, val everywhere: Boolean = false, val needsService: Boolean = false)

/** The buttons the user changed. A change is saved only after [keep], so a bad one goes away by itself. */
class ButtonMap(load: () -> String, private val save: (String) -> Unit, private val clock: () -> Long) {
    private var saved = read(load())
    private var trying: Button? = null
    private var until = 0L

    val all: List<Button> get() = active()?.let { new -> saved.filter { it.id != new.id } + new } ?: saved

    fun find(id: ButtonId): Button? = all.let { list ->
        list.find { it.id == id } ?: list.find { it.id.isSame(id) }
    }

    /** Uses [button] for 15 seconds. Returns false for buttons that must keep their normal job. */
    fun tryOut(button: Button, confirmed: Boolean = false): Boolean {
        if (isProtected(button.id.keyCode) || button.id.keyCode == KeyEvent.KEYCODE_HOME && !confirmed) return false
        trying = button
        extend()
        return true
    }

    /** Starts the 15 seconds again. */
    fun extend() { until = clock() + TRY_MS }

    fun undo() { trying = null }

    /** Returns false when the 15 seconds were over. */
    fun keep(): Boolean {
        val kept = active() != null
        if (kept) write(all)
        undo()
        return kept
    }

    fun clear(id: ButtonId) {
        undo()
        while (true) write(saved - (find(id) ?: return))
    }

    fun reset() { undo(); write(emptyList()) }

    fun needsService() = saved.any { it.everywhere || it.needsService }

    private fun active() = trying?.takeIf { clock() < until }

    private fun write(list: List<Button>) {
        saved = list
        save(JSONArray(list.map {
            JSONObject().put("id", JSONArray(listOf(it.id.vendor, it.id.product, it.id.scanCode, it.id.keyCode)))
                .put("press", it.press.text).put("hold", it.hold?.text).put("everywhere", it.everywhere).put("needsService", it.needsService)
        }).toString())
    }

    private fun read(text: String): List<Button> {
        val list = try { JSONArray(text) } catch (e: JSONException) { return emptyList() }
        return (0 until list.length()).mapNotNull { i ->
            try {
                val o = list.getJSONObject(i)
                val id = o.getJSONArray("id").let { ButtonId(it.getInt(0), it.getInt(1), it.getInt(2), it.getInt(3)) }
                Button(id, Job.parse(o.getString("press"))!!, Job.parse(o.optString("hold")), o.optBoolean("everywhere"), o.optBoolean("needsService"))
                    .takeUnless { isProtected(id.keyCode) }
            } catch (e: Exception) { // One bad line must not lose the others.
                null
            }
        }
    }

    companion object {
        const val TRY_MS = 15_000L

        /** Arrows, OK, Back, Power and the microphone always keep their normal job. */
        fun isProtected(keyCode: Int) = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE,
            KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_TV_POWER, KeyEvent.KEYCODE_STB_POWER, KeyEvent.KEYCODE_AVR_POWER,
            KeyEvent.KEYCODE_SLEEP, KeyEvent.KEYCODE_SOFT_SLEEP, KeyEvent.KEYCODE_WAKEUP,
            KeyEvent.KEYCODE_VOICE_ASSIST, KeyEvent.KEYCODE_ASSIST, KeyEvent.KEYCODE_SEARCH -> true
            else -> false
        }

        /** Buttons that TV channels and players use themselves, so a new job starts on our home screen only. */
        fun appsUse(keyCode: Int) = when (keyCode) {
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9, in KeyEvent.KEYCODE_PROG_RED..KeyEvent.KEYCODE_PROG_BLUE,
            KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_CAPTIONS, KeyEvent.KEYCODE_INFO, KeyEvent.KEYCODE_GUIDE,
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_MENU,
            in KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE..KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
            KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_RECORD -> true
            else -> false
        }
    }
}

enum class Press { SHORT, LONG }

/** Tells a short press from a long one. Times are in milliseconds. */
class PressTracker {
    private var id: ButtonId? = null
    private var start = 0L
    private var fired = false

    fun isDown(id: ButtonId) = this.id == id

    fun down(id: ButtonId, time: Long) {
        this.id = id
        start = time
        fired = false
    }

    /** Call while the button may still be down. Gives LONG once. */
    fun held(time: Long): Press? {
        if (id == null || fired || time - start < HOLD_MS) return null
        fired = true
        return Press.LONG
    }

    fun up(id: ButtonId, time: Long): Press? {
        if (!isDown(id)) return null
        val press = held(time) ?: Press.SHORT.takeUnless { fired }
        this.id = null
        return press
    }

    companion object { const val HOLD_MS = 500L }
}

/** "KEYCODE_TCL_NETFLIX" becomes "Netflix". Null when Android has no name for the button. */
fun buttonName(code: String, brand: String): String? {
    if (!code.startsWith("KEYCODE_") || code == "KEYCODE_UNKNOWN") return null
    return code.removePrefix("KEYCODE_").removePrefix("${brand.uppercase()}_").removePrefix("PROG_")
        .replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }
}

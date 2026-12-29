package io.github.tellyskin.remote

import android.view.KeyEvent
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** The parts of the button list, in the order they are shown. */
enum class Group { CHANGED, APPS, TV, OTHER, COLOURS, NUMBERS, CHANNEL_VOLUME }

private val COLOURS = (KeyEvent.KEYCODE_PROG_RED..KeyEvent.KEYCODE_PROG_BLUE).toList()
private val NUMBERS = (KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_9) + KeyEvent.KEYCODE_0
private val CHANNEL_VOLUME = listOf(KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN)
private val TV = listOf(
    KeyEvent.KEYCODE_TV_INPUT, KeyEvent.KEYCODE_TV, KeyEvent.KEYCODE_GUIDE, KeyEvent.KEYCODE_INFO, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_SETTINGS,
    KeyEvent.KEYCODE_CAPTIONS, KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
)

private fun groupOf(keyCode: Int) = when (keyCode) {
    in COLOURS -> Group.COLOURS
    in NUMBERS -> Group.NUMBERS
    in CHANNEL_VOLUME -> Group.CHANNEL_VOLUME
    in TV -> Group.TV
    else -> Group.OTHER
}

/**
 * Every button to show, each once. [names] and [apps] come from the brand file, by signal number.
 * For a brand without a file, [has] tells which common buttons the remote says it has.
 */
fun buttonList(changed: List<Button>, seen: List<ButtonId>, names: Map<Int, String>, apps: Set<Int>, serviceOn: Boolean, has: (Int) -> Boolean): List<Pair<Group, Button>> {
    val common = COLOURS + NUMBERS + CHANNEL_VOLUME
    val list = mutableListOf<Pair<Group, Button>>()
    fun add(group: Group, button: Button) { if (list.none { it.second.id.isSame(button.id) }) list += group to button }
    changed.forEach { add(Group.CHANGED, it) }
    // The TV opens these apps itself, so only the service can catch the button.
    names.keys.forEach { scan -> (scan in apps).let { app -> add(if (app) Group.APPS else Group.TV, Button(ButtonId(0, 0, scan, 0), Job.Nothing, everywhere = app, needsService = app)) } }
    (if (names.isNotEmpty()) common else (TV + common).filter(has)).forEach { add(groupOf(it), Button(ButtonId(0, 0, 0, it), Job.Nothing)) }
    seen.forEach { add(groupOf(it.keyCode), Button(it, Job.Nothing, everywhere = serviceOn && !ButtonMap.appsUse(it.keyCode), needsService = serviceOn)) }
    return list.sortedBy { it.first }
}

/** Buttons the user pressed in the wizard that no list knew, and the names they gave them. */
class SeenButtons(load: () -> String, private val save: (String) -> Unit) {
    private val names = linkedMapOf<ButtonId, String?>()

    init {
        try {
            val list = JSONArray(load())
            for (i in 0 until list.length()) list.getJSONObject(i).let { o ->
                val id = o.getJSONArray("id")
                names[ButtonId(id.getInt(0), id.getInt(1), id.getInt(2), id.getInt(3))] = o.optString("name").ifEmpty { null }
            }
        } catch (e: JSONException) { // Nothing saved yet, or damaged: pressing a button again adds it.
        }
    }

    val ids get() = names.keys.toList()

    fun name(id: ButtonId) = names[id]

    fun add(id: ButtonId) { if (id !in names) { names[id] = null; store() } }

    fun rename(id: ButtonId, name: String) { names[id] = name.trim().ifEmpty { null }; store() }

    private fun store() = save(JSONArray(names.map { (id, name) ->
        JSONObject().put("id", JSONArray(listOf(id.vendor, id.product, id.scanCode, id.keyCode))).put("name", name)
    }).toString())
}

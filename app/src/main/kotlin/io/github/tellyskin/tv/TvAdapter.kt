package io.github.tellyskin.tv

import android.media.tv.TvInputInfo
import org.json.JSONException
import org.json.JSONObject

enum class Kind(val key: String) {
    LIVE_TV("liveTv"), INPUTS("inputs"), PICTURE("picture"), SOUND("sound"), NETWORK("network"), ALL_SETTINGS("allSettings"),
}

/** One way to open a screen: an Android request, or an exact screen of one brand. */
data class Target(val action: String? = null, val component: String? = null, val uri: String? = null)

/** Android ends the id of every input that is part of the TV itself with HW and a number. */
fun builtInTuner(tunerIds: List<String>): String? = tunerIds.firstOrNull { Regex("/HW\\d+$").containsMatchIn(it) }

/** Amazon's live TV app is on every Fire TV, also on a stick that has no antenna, and shows an empty page there. [inputs] are the type and id of each. */
fun hasLiveTv(fireTv: Boolean, inputs: List<Pair<Int, String>>) = !fireTv ||
    inputs.any { it.first == TvInputInfo.TYPE_HDMI } || builtInTuner(inputs.filter { it.first == TvInputInfo.TYPE_TUNER }.map { it.second }) != null

/** Finds how this TV opens its own screens. [brandFile] returns the data file for a brand, if there is one. */
class TvAdapter(private val brandFile: (String) -> String?) {
    /** Only the actions that open on this TV, so no button does nothing. */
    fun actions(brand: String, canOpen: (Target) -> Boolean): Map<Kind, Target> {
        val data = data(brand)
        return Kind.entries.mapNotNull { kind ->
            val own = data.optJSONObject(kind.key)?.optString("component")?.ifEmpty { null }?.let { Target(component = it) }
            listOfNotNull(STANDARD[kind], own).firstOrNull(canOpen)?.let { kind to it }
        }.toMap()
    }

    /** What is printed on this brand's buttons, by signal number. Android has no useful name for them. */
    fun buttonNames(brand: String): Map<Int, String> {
        val names = data(brand).optJSONObject("buttons") ?: return emptyMap()
        return names.keys().asSequence().mapNotNull { key -> key.toIntOrNull()?.let { it to names.optString(key) } }.toMap()
    }

    /** The signal numbers of buttons that open an app. */
    fun appButtons(brand: String): Set<Int> = data(brand).optJSONArray("appButtons")?.let { list -> List(list.length(), list::optInt).toSet() }.orEmpty()

    private fun data(brand: String): JSONObject {
        val name = brand.lowercase().filter { it in 'a'..'z' || it in '0'..'9' }
        return try { JSONObject(brandFile(name) ?: "{}") } catch (e: JSONException) { JSONObject() }
    }

    private companion object {
        val STANDARD = mapOf(
            Kind.LIVE_TV to Target(action = "android.intent.action.VIEW", uri = "content://android.media.tv/channel"),
            Kind.INPUTS to Target(action = "com.android.tv.action.VIEW_INPUTS"),
            Kind.PICTURE to Target(action = "android.settings.DISPLAY_SETTINGS"),
            Kind.SOUND to Target(action = "android.settings.SOUND_SETTINGS"),
            Kind.NETWORK to Target(action = "android.settings.WIFI_SETTINGS"),
            Kind.ALL_SETTINGS to Target(action = "android.settings.SETTINGS"),
        )
    }
}

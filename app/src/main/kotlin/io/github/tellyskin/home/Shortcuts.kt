package io.github.tellyskin.home

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Which apps each theme shows. "All apps" is added when drawing, so it can never be lost. */
class Shortcuts(private val load: () -> String, private val save: (String) -> Unit) {
    /** Apps that can be opened now, the best first choices at the front. */
    var installed: List<String> = emptyList()

    private val data = try { JSONObject(load()) } catch (e: JSONException) { JSONObject() }
    private val lists = data.optJSONObject("lists") ?: JSONObject().also { data.put("lists", it) }

    val hidden: Set<String> get() = strings(data.optJSONArray("hidden")).toSet()

    fun forTheme(theme: String): List<String> {
        val last = data.optString("last")
        if (!lists.has(theme)) put(theme, if (lists.has(last)) stored(last) else installed.take(MAX))
        if (last != theme) { data.put("last", theme); store() }
        return visible(theme)
    }

    fun replace(theme: String, old: String, new: String) =
        put(theme, stored(theme).map { if (it == old) new else if (it == new) old else it })

    /** Moves one place left (-1) or right (1), past apps that are not installed. */
    fun move(theme: String, id: String, by: Int) {
        val neighbour = visible(theme).let { it.getOrNull(it.indexOf(id) + by) } ?: return
        val list = stored(theme).toMutableList()
        val from = list.indexOf(id)
        val to = list.indexOf(neighbour)
        list.removeAt(from)
        list.add(to, id)
        put(theme, list)
    }

    fun remove(theme: String, id: String): Boolean {
        if (visible(theme).size <= MIN) return false
        put(theme, stored(theme) - id)
        return true
    }

    fun add(theme: String, id: String): Boolean {
        if (isFull(theme) || id in visible(theme)) return false
        put(theme, stored(theme) - id + id)
        return true
    }

    fun isFull(theme: String) = visible(theme).size >= MAX

    fun useEverywhere(theme: String) {
        val list = stored(theme)
        lists.keys().asSequence().toList().forEach { lists.put(it, JSONArray(list)) }
        data.put("last", theme)
        store()
    }

    fun hide(id: String, hide: Boolean) {
        data.put("hidden", JSONArray(if (hide) hidden + id else hidden - id))
        store()
    }

    private fun visible(theme: String) = stored(theme).filter { it in installed }.take(MAX)
    private fun stored(theme: String) = strings(lists.optJSONArray(theme))
    private fun strings(list: JSONArray?) = List(list?.length() ?: 0) { list!!.optString(it) }
    private fun put(theme: String, list: List<String>) { lists.put(theme, JSONArray(list)); store() }
    private fun store() = save(data.toString())

    companion object {
        const val MIN = 3
        const val MAX = 7
    }
}

/** Where the selection goes when the list changes: with its app, or to the nearest one still there. */
fun keepSelection(old: List<String>, selected: Int, new: List<String>): Int {
    val nearby = old.drop(selected) + old.take(selected).reversed()
    return nearby.firstNotNullOfOrNull { id -> new.indexOf(id).takeIf { it >= 0 } } ?: 0
}

package io.github.tellyskin.home

/** Switches to the plain look when a theme keeps crashing, so the home screen always comes back. */
class SafeStart(private val load: () -> String, private val save: (String) -> Unit, private val clock: () -> Long) {
    // Saved as "crashes:time of the last start".
    private fun read() = load().split(":").let { (it[0].toIntOrNull() ?: 0) to (it.getOrNull(1)?.toLongOrNull() ?: 0L) }

    fun shouldUsePlain() = read().first >= 2
    fun started() = save("${read().first}:${clock()}")
    fun runningWell() = save("0:${read().second}")
    fun reset() = save("")

    fun crashed() {
        val (crashes, start) = read()
        save("${if (clock() - start <= 30_000) crashes + 1 else 0}:$start")
    }
}

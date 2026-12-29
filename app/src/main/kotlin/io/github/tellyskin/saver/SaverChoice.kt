package io.github.tellyskin.saver

import kotlin.math.floor

enum class Saver { OURS, SYSTEM, OFF }

/** Which screensaver the TV starts. [read] and [write] are Android's own settings, [saved] remembers the one from before ours. */
class SaverChoice(
    private val ours: String, private val read: (String) -> String?, private val write: (String, String?) -> Unit,
    private val saved: () -> String?, private val save: (String?) -> Unit,
) {
    val now: Saver get() = when {
        read(ENABLED) == "0" -> Saver.OFF
        isOurs() -> Saver.OURS
        else -> Saver.SYSTEM
    }

    fun use(choice: Saver) {
        when (choice) {
            Saver.OURS -> if (!isOurs()) { save(read(CHOSEN)); write(CHOSEN, ours) }
            // Null lets Android use the one that came with the TV.
            Saver.SYSTEM -> if (isOurs()) write(CHOSEN, saved())
            Saver.OFF -> Unit
        }
        write(ENABLED, if (choice == Saver.OFF) "0" else "1")
    }

    /** Android accepts a class name with or without the app's name in front. */
    private fun isOurs() = read(CHOSEN)?.let(::full) == full(ours)

    private fun full(name: String) = name.substringBefore("/").let { app -> name.replace("/.", "/$app.") }

    private companion object {
        const val CHOSEN = "screensaver_components"
        const val ENABLED = "screensaver_enabled"
    }
}

/** Where the clock is in this minute, as a part of the free space. It goes from side to side, so it never stays near its last place. */
fun clockSpot(minute: Long): Pair<Float, Float> {
    fun part(by: Double) = (minute * by).let { it - floor(it) }.toFloat()
    return (if (minute % 2 == 0L) 0f else .6f) + .4f * part(.618034) to part(.7548777)
}

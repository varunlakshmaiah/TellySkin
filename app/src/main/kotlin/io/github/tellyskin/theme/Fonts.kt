package io.github.tellyskin.theme

import android.content.Context
import android.content.res.Resources
import android.graphics.Typeface
import io.github.tellyskin.R

/** The font each theme uses: its own, or the one chosen on this TV. */
class Fonts(private val load: (String) -> String?, private val save: (String, String?) -> Unit) {
    /** Null when the theme uses its own font. */
    fun chosen(theme: ThemeSpec): String? = read(ALL) ?: read(theme.id)

    /** One font for all themes. What was chosen for each stays saved, for when this is turned off. */
    val everywhere get() = read(ALL) != null

    fun useEverywhere(theme: ThemeSpec, on: Boolean) = save(ALL, if (on) of(theme) else null)

    fun of(theme: ThemeSpec): String = chosen(theme) ?: theme.font

    /** Null goes back to the theme's own font, so one font for all themes ends too. */
    fun choose(id: String, font: String?) {
        if (everywhere) save(ALL, font)
        if (!everywhere) save(id, font)
    }

    fun forget(id: String) = save(id, null)

    private fun read(id: String) = load(id)?.takeIf { it in ThemeSpec.FONTS }

    private companion object {
        /** No theme can have this id. */
        const val ALL = "*"
    }
}

/** For Settings, menus and hints. Always easy to read, whatever the theme uses. */
val CLEAN: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

/** Letters a font does not have, such as Hindi, come from the TV's own fonts. */
fun Context.typeface(name: String): Typeface = try {
    when (name) {
        "poster" -> R.font.font_poster
        "wide" -> R.font.font_wide
        "serif" -> R.font.font_serif
        "geometric" -> R.font.font_geometric
        "comic" -> R.font.font_comic
        "heavy" -> R.font.font_heavy
        "condensed" -> R.font.font_condensed
        "light" -> R.font.font_light
        "round" -> R.font.font_round
        "sleek" -> R.font.font_sleek
        "modern" -> R.font.font_modern
        "sharp" -> R.font.font_sharp
        "tech" -> R.font.font_tech
        else -> null
    }?.let(resources::getFont) ?: CLEAN
} catch (e: Resources.NotFoundException) {
    CLEAN
}

package io.github.tellyskin.theme

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** A reason a theme cannot be used, in words for the person importing it. */
class ThemeError(message: String) : Exception(message)

const val SCREEN_W = 1920
const val SCREEN_H = 1080
const val MAX_PARTICLES = 24

/** Positions are always on a 1920x1080 screen. */
data class Box(val x: Float, val y: Float, val w: Float, val h: Float)
data class Colors(val text: Int, val accent: Int, val onAccent: Int, val panel: Int)
/** How the selected app looks. [fill] is its tag or bar, [color] its name, [halo] a light behind it. */
data class Focus(
    val scale: Float = 1f, val lift: Float = 0f, val ring: Int? = null, val color: Int? = null, val fill: Int? = null,
    /** The ring has the app's own colour. */
    val appRing: Boolean = false, val ringWidth: Float? = null, val halo: Boolean = false,
)

/** A panel behind all apps, just as large as they need. [top] makes it begin higher up, to hold a clock too. */
data class Shelf(val fill: Int, val line: Int? = null, val pad: Float = 0f, val corner: Float = 0f, val top: Float? = null)

/** Colours a picture: always the same, or following the selected app's main or second colour. */
sealed interface Tint {
    data class Fixed(val color: Int) : Tint
    data object App : Tint
    data object App2 : Tint
}

sealed interface Layer {
    data class Image(
        val src: String, val depth: Float = 0f, val box: Box? = null,
        val tint: Tint? = null, val sweep: Boolean = false,
        /** How far it moves up or down, turns (in degrees, around [pivot]) and stretches with each app. */
        val depthY: Float = 0f, val spin: Float = 0f, val pivot: List<Float>? = null, val stretch: Float = 0f, val time: Int = 260,
        /** Another wallpaper takes the place of this picture. Without any marked picture, it takes the place of all. */
        val wallpaper: Boolean = false,
    ) : Layer

    /** A soft oval light in the selected app's colour. With [follow] it moves along with the selection. */
    data class Glow(val box: Box, val strength: Float = .5f, val follow: Boolean = false, val color: Int? = null) : Layer

    /** The selected app's name. */
    data class Name(val box: Box, val size: Float, val align: String = "left", val color: Int? = null) : Layer

    /** The selected app's own picture. */
    data class Selected(val box: Box, val corner: Float = 18f) : Layer

    data class Shade(val from: Int, val to: Int, val direction: String = "down", val box: Box? = null) : Layer

    data class Clock(
        val x: Float, val y: Float, val size: Float, val gap: Float = 0f,
        val date: Boolean = false, val background: Int? = null, val depth: Float = 0f,
        val color: Int? = null, val dateColor: Int? = null, val dateAt: List<Float>? = null,
        val align: String = "left", val dateSize: Float = 32f,
    ) : Layer

    data class Particles(val src: String, val count: Int, val move: String = "fall") : Layer

    data class Apps(
        val layout: String, val box: Box, val show: String = "banner", val focus: Focus = Focus(),
        val plate: String? = null, val spacing: Float = 24f, val size: Float = 200f,
        /** The names, and what is behind them: a tag, a frame or the ruled scale. */
        val color: Int? = null, val fill: Int? = null,
        val columns: Int = 4, val gap: Float = 0f, val wideFirst: Boolean = false, val tilt: Float = 0f,
        val radius: Float = 900f, val side: String = "right", val sag: Float = 0f, val rope: Int? = null,
        val align: String = "left", val corner: Float = 18f, val dim: Float = .18f, val reflect: Boolean = false,
        val shelf: Shelf? = null, val spring: Boolean = false, val time: Int = 260,
    ) : Layer
}

/** A picture that can be chosen instead of the theme's first one. */
data class Wallpaper(val src: String, val name: String)

class ThemeSpec internal constructor(
    val id: String, val name: String, val author: String, val version: Int,
    val colors: Colors, val font: String, val layers: List<Layer>, val wallpapers: List<Wallpaper> = emptyList(),
) {
    /** Every picture the theme draws, each listed once. */
    val pictures: Set<String>
        get() = layers.flatMapTo(mutableSetOf()) {
            when (it) {
                is Layer.Image -> listOf(it.src)
                is Layer.Particles -> listOf(it.src)
                is Layer.Apps -> listOfNotNull(it.plate)
                else -> emptyList()
            }
        }

    /** The pictures that make room for another wallpaper. The first one is the theme's own. */
    private val art get() = layers.filterIsInstance<Layer.Image>().let { all -> all.filter { it.wallpaper }.ifEmpty { all } }
    val ownWallpaper get() = art.firstOrNull()?.src

    /** A wall of lamps covers the whole screen. */
    val takesWallpaper get() = layers.none { it is Layer.Apps && it.layout == "dots" }

    /** The same theme with the wallpaper [src]. [darken] is for photos, which nobody made with clocks and names in mind. */
    fun with(src: String, darken: Boolean = false): ThemeSpec {
        if (src == ownWallpaper) return this
        val art = art
        val place = art.firstOrNull()?.takeIf { it.wallpaper }
        val at = place?.let(layers::indexOf) ?: 0
        val new = listOfNotNull(place?.copy(src = src) ?: Layer.Image(src), Layer.Shade(0x59000000, 0x8C000000.toInt()).takeIf { darken })
        return ThemeSpec(id, name, author, version, colors, font, layers.take(at) + new + layers.drop(at).filter { it !in art }, wallpapers)
    }

    companion object {
        private val ID = Regex("[a-z0-9]+(\\.[a-z0-9-]+)+")
        private val PICTURE = Regex("images/[A-Za-z0-9_-][A-Za-z0-9._-]*\\.(webp|png|jpg|jpeg)")
        val FONTS = listOf("clean", "poster", "wide", "serif", "geometric", "comic", "heavy", "condensed",
            "light", "round", "sleek", "modern", "sharp", "tech")
        private val LAYOUTS = listOf("row", "list", "grid", "wheel", "hanging", "scale", "title", "mosaic", "strip", "dots")

        /** Needs no files, so it works when nothing else does. */
        val PLAIN = ThemeSpec(
            "io.github.tellyskin.plain", "Plain", "TellySkin", 1,
            Colors(text = -1, accent = -1, onAccent = 0xFF0A0A0C.toInt(), panel = 0xFF050609.toInt()), "clean",
            listOf(
                Layer.Clock(96f, 52f, 120f, date = true),
                Layer.Apps("row", Box(96f, 806f, 1728f, 136f), focus = Focus(1.16f, 16f, -1)),
            ),
        )

        fun parse(json: String): ThemeSpec = try {
            read(JSONObject(json))
        } catch (e: JSONException) {
            throw ThemeError("theme.json is damaged")
        } catch (e: StackOverflowError) {
            // Android's reader calls itself for every nested bracket.
            throw ThemeError("theme.json is damaged")
        }

        private fun read(o: JSONObject): ThemeSpec {
            if (o.number("format", 1f, 1f..9999f) > 1) throw ThemeError("This theme needs a newer version of the app")
            val id = o.text("id")
            if (id.length > 100 || !ID.matches(id)) throw ThemeError("\"id\" must look like io.github.yourname.theme")
            val c = o.optJSONObject("colors") ?: throw ThemeError("\"colors\" is missing")
            val colors = Colors(
                c.color("text") ?: missing("text"), c.color("accent") ?: missing("accent"),
                c.color("onAccent") ?: missing("onAccent"), c.color("panel") ?: missing("panel"),
            )
            val list = o.optJSONArray("layers") ?: throw ThemeError("\"layers\" is missing")
            val layers = list.objects().mapNotNull { layer(it, colors) }
            val apps = layers.count { it is Layer.Apps }
            if (apps != 1) throw ThemeError("A theme needs exactly one \"apps\" layer, this one has $apps")
            val particles = layers.sumOf { (it as? Layer.Particles)?.count ?: 0 }
            if (particles > MAX_PARTICLES) throw ThemeError("This theme has $particles particles, limit $MAX_PARTICLES")
            if (o.has("wallpapers") && o.optJSONArray("wallpapers") == null) throw ThemeError("\"wallpapers\" must be a list")
            val wallpapers = o.optJSONArray("wallpapers")?.objects().orEmpty()
                .map { Wallpaper(it.picture("src") ?: missing("src"), it.text("name").take(40)) }.distinctBy { it.src }
            return ThemeSpec(
                id, o.text("name").take(60), o.text("author").take(60), o.number("version", 1f, 1f..999999f).toInt(),
                colors, o.choice("font", "clean", FONTS), layers, wallpapers,
            )
        }

        private fun layer(o: JSONObject, colors: Colors): Layer? = when (o.optString("type")) {
            "image" -> Layer.Image(
                o.picture("src") ?: missing("src"), o.number("depth", 0f, -20f..20f), o.box(),
                when (o.optString("tint")) {
                    "app" -> Tint.App
                    "app2" -> Tint.App2
                    else -> o.color("tint", colors)?.let(Tint::Fixed)
                },
                o.optBoolean("sweep"), o.number("depthY", 0f, -20f..20f), o.number("spin", 0f, -90f..90f), o.numbers("pivot", 2),
                o.number("stretch", 0f, 0f..0.3f), o.time(), o.optBoolean("wallpaper"),
            )
            "glow" -> Layer.Glow(o.box() ?: missing("box"), o.number("strength", .5f, 0f..1f), o.optBoolean("follow"), o.color("color", colors))
            "name" -> Layer.Name(o.box() ?: missing("box"), o.number("size", 64f, 16f..400f), o.align("left", "center", "right"), o.color("color", colors))
            "app" -> Layer.Selected(o.box() ?: missing("box"), o.number("corner", 18f, 0f..200f))
            "shade" -> Layer.Shade(
                o.color("from", colors) ?: missing("from"), o.color("to", colors) ?: missing("to"),
                o.choice("direction", "down", listOf("down", "up", "left", "right")), o.box(),
            )
            "clock" -> {
                val at = o.numbers("at", 2) ?: missing("at")
                Layer.Clock(
                    at[0], at[1], o.number("size", 104f, 16f..600f), o.number("gap", 0f, 0f..1200f),
                    o.optBoolean("date"), o.color("background", colors), o.number("depth", 0f, -20f..20f),
                    o.color("color", colors), o.color("dateColor", colors), o.numbers("dateAt", 2),
                    o.align("left", "center"), o.number("dateSize", 32f, 16f..100f),
                )
            }
            "particles" -> Layer.Particles(
                o.picture("src") ?: missing("src"), o.number("count", 8f, 0f..MAX_PARTICLES.toFloat()).toInt(),
                o.choice("move", "fall", listOf("fall", "rise", "drift")),
            )
            "apps" -> {
                val layout = o.optString("layout")
                if (layout !in LAYOUTS) throw ThemeError("This version of the app cannot draw the \"$layout\" layout")
                val box = o.box() ?: missing("box")
                if (box.x < 0 || box.y < 0 || box.x + box.w > SCREEN_W || box.y + box.h > SCREEN_H) badBox()
                val f = o.optJSONObject("focus") ?: JSONObject()
                val ofApp = f.optString("ring") == "app"
                val shelf = o.optJSONObject("shelf")?.let {
                    Shelf(it.color("fill", colors) ?: missing("fill"), it.color("line", colors), it.number("pad", 0f, 0f..200f), it.number("corner", 0f, 0f..200f),
                        if (it.has("top")) it.number("top", 0f, 0f..SCREEN_H.toFloat()) else null)
                }
                Layer.Apps(
                    layout, box, o.choice("show", "banner", listOf("banner", "name", "name-then-banner")),
                    Focus(f.number("scale", 1f, 1f..1.5f), f.number("lift", 0f, 0f..60f), if (ofApp) null else f.color("ring", colors), f.color("color", colors), f.color("fill", colors),
                        ofApp, if (f.has("ringWidth")) f.number("ringWidth", 4f, 1f..20f) else null, f.optBoolean("halo")),
                    o.picture("plate"), o.number("spacing", 24f, 0f..200f), o.number("size", if (layout == "title") 200f else 34f, 20f..400f),
                    o.color("color", colors), o.color("fill", colors),
                    o.number("columns", 4f, 1f..6f).toInt(), o.number("gap", 0f, 0f..1200f), o.optBoolean("wideFirst"), o.number("tilt", 0f, 0f..10f),
                    o.number("radius", 900f, 300f..3000f), o.choice("side", "right", listOf("left", "right")), o.number("sag", 0f, 0f..200f), o.color("rope", colors),
                    o.align("left", "center"), o.number("corner", 18f, 0f..200f), o.number("dim", .18f, 0f..1f), o.optBoolean("reflect"),
                    shelf, o.optBoolean("spring"), o.time(),
                )
            }
            else -> null
        }

        private fun missing(name: String): Nothing = throw ThemeError("\"$name\" is missing")
        private fun badBox(): Nothing = throw ThemeError("\"box\" must be four numbers that fit on a 1920x1080 screen")

        private fun JSONArray.objects() = (0 until length()).mapNotNull { optJSONObject(it) }

        private fun JSONObject.text(name: String) =
            (opt(name) as? String)?.trim()?.ifEmpty { null } ?: missing(name)

        private fun JSONObject.choice(name: String, default: String, options: List<String>): String {
            val value = if (has(name)) optString(name) else default
            return if (value in options) value else throw ThemeError("\"$name\" is \"$value\", it must be one of: ${options.joinToString()}")
        }

        private fun JSONObject.align(vararg options: String) = choice("align", "left", options.toList())

        private fun JSONObject.time() = number("time", 260f, 100f..2000f).toInt()

        private fun JSONObject.number(name: String, default: Float, range: ClosedFloatingPointRange<Float>): Float {
            if (!has(name)) return default
            val value = (opt(name) as? Number)?.toFloat() ?: throw ThemeError("\"$name\" must be a number")
            if (value !in range) throw ThemeError("\"$name\" is ${value.plain()}, it must be from ${range.start.plain()} to ${range.endInclusive.plain()}")
            return value
        }

        private fun Float.plain() = if (this % 1f == 0f) toInt().toString() else toString()

        private fun JSONObject.numbers(name: String, count: Int): List<Float>? {
            if (!has(name)) return null
            val list = optJSONArray(name)
            val values = (0 until (list?.length() ?: 0)).mapNotNull { (list!!.opt(it) as? Number)?.toFloat() }
            if (list?.length() != count || values.size != count || values.any { it !in -SCREEN_W.toFloat()..2f * SCREEN_W })
                throw ThemeError("\"$name\" must be $count numbers that fit on a 1920x1080 screen")
            return values
        }

        private fun JSONObject.box(): Box? {
            val (x, y, w, h) = numbers("box", 4) ?: return null
            return if (w > 0 && h > 0) Box(x, y, w, h) else badBox()
        }

        private fun JSONObject.picture(name: String): String? {
            if (!has(name)) return null
            val src = optString(name)
            return if (PICTURE.matches(src)) src else throw ThemeError("Pictures must be WebP, PNG or JPEG files in the images folder, not \"${src.take(60)}\"")
        }

        /** Accepts #RRGGBB, #AARRGGBB, or the name of one of the theme's own colours. */
        private fun JSONObject.color(name: String, named: Colors? = null): Int? {
            if (!has(name)) return null
            val value = optString(name)
            when (if (named == null) "" else value) {
                "text" -> return named!!.text
                "accent" -> return named!!.accent
                "onAccent" -> return named!!.onAccent
                "panel" -> return named!!.panel
            }
            if (!Regex("#([0-9A-Fa-f]{6}|[0-9A-Fa-f]{8})").matches(value)) throw ThemeError("\"$name\" is not a colour: ${value.take(30)}")
            val hex = value.drop(1).toLong(16)
            return (if (value.length == 7) hex or 0xFF000000 else hex).toInt()
        }
    }
}

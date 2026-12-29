package io.github.tellyskin.theme

import java.io.File
import java.io.IOException
import java.io.InputStream

/** A wallpaper of a theme. [key] is what is remembered: null is the theme's own. [mine] is a photo without a [name], added on this TV. */
class WallpaperChoice(val key: String?, val name: String?, val look: ThemeSpec, val mine: Boolean = false)

/** The themes on this TV. Each is a folder named after its id inside [root]. */
class ThemeStore(
    private val root: File,
    private val loadChoice: () -> String?,
    private val saveChoice: (String) -> Unit,
    /** The chosen wallpaper of the theme with this id. */
    private val loadWallpaper: (String) -> String?,
    private val saveWallpaper: (String, String?) -> Unit,
    private val imageSize: (InputStream) -> Size?,
) {
    /** Unpacks the themes that come with this [build] of the app, unless they are already here. */
    fun addBuiltIn(build: String, files: List<() -> InputStream>) {
        root.mkdirs()
        val unpacked = File(root, ".built-in")
        if (unpacked.exists() && unpacked.readText() == build && BUILT_IN.all { read(File(root, it)) != null }) return
        for (open in files) {
            val copy = File.createTempFile("builtin", null)
            try {
                open().use { input -> copy.outputStream().use { input.copyTo(it) } }
                ThemePackage.install(copy, root, imageSize)
            } finally {
                copy.delete()
            }
        }
        unpacked.writeText(build)
    }

    /** Checks a file from someone else. It is on the list only after [add]. */
    fun check(file: File): ThemePackage.Checked {
        root.mkdirs()
        // Left behind when the app was closed while asking.
        root.listFiles().orEmpty().filter { it.name.startsWith(".new-") }.forEach { it.deleteRecursively() }
        val checked = ThemePackage.open(file, root, imageSize)
        if (checked.spec.id in BUILT_IN) {
            checked.discard()
            throw ThemeError("This file uses the name of a theme that comes with TellySkin")
        }
        return checked
    }

    fun add(checked: ThemePackage.Checked) = checked.install()

    fun isBuiltIn(id: String) = id in BUILT_IN

    /** Every theme, each with its chosen wallpaper. */
    fun all(): List<ThemeSpec> = root.listFiles().orEmpty().mapNotNull(::read).map { looks(it).find { look -> look.key == loadWallpaper(it.id) }?.look ?: it }
        .sortedBy { it.name.lowercase() }

    fun current(): ThemeSpec = all().let { themes ->
        val choice = loadChoice()
        themes.find { it.id == choice } ?: themes.find { it.id == DEFAULT } ?: ThemeSpec.PLAIN
    }

    fun next(): ThemeSpec = all().let { themes ->
        themes.getOrNull((themes.indexOfFirst { it.id == current().id } + 1) % maxOf(themes.size, 1)) ?: ThemeSpec.PLAIN
    }

    fun choose(id: String) = saveChoice(id)

    fun remove(id: String): Boolean {
        if (id in BUILT_IN || all().none { it.id == id }) return false
        photos(id).deleteRecursively()
        saveWallpaper(id, null)
        return File(root, id).deleteRecursively()
    }

    fun wallpapers(id: String): List<WallpaperChoice> = read(File(root, id))?.let(::looks).orEmpty()

    /** The chosen wallpaper, or null for the theme's own, also when the chosen one is gone. */
    fun wallpaper(id: String): String? = loadWallpaper(id).takeIf { key -> wallpapers(id).any { it.key == key } }

    fun chooseWallpaper(id: String, key: String?) = saveWallpaper(id, key)

    /** Copies a photo from the phone, and returns its key. */
    fun addWallpaper(id: String, file: File): String {
        val size = file.inputStream().use(imageSize) ?: throw ThemeError("This is not a picture the app can read")
        if (size.w > SCREEN_W || size.h > SCREEN_H) throw ThemeError("This picture is too large: ${size.w}x${size.h}, limit ${SCREEN_W}x$SCREEN_H")
        val folder = photos(id).apply { mkdirs() }
        // The names keep the photos in the order they came.
        val target = generateSequence(System.currentTimeMillis()) { it + 1 }.map { File(folder, "$it.jpg") }.first { !it.exists() }
        try {
            file.copyTo(target)
        } catch (e: IOException) {
            target.delete()
            throw e
        }
        return OWN + target.name
    }

    fun removeWallpaper(id: String, key: String) {
        if (wallpapers(id).none { it.mine && it.key == key }) return
        if (loadWallpaper(id) == key) saveWallpaper(id, null)
        File(photos(id), key.removePrefix(OWN)).delete()
    }

    private fun looks(theme: ThemeSpec): List<WallpaperChoice> {
        if (!theme.takesWallpaper) return emptyList()
        val own = theme.ownWallpaper
        val bundled = theme.wallpapers.map { WallpaperChoice(it.src.takeUnless { src -> src == own }, it.name, theme.with(it.src)) }
        val mine = photos(theme.id).listFiles().orEmpty().sortedBy { it.name }.map { WallpaperChoice(OWN + it.name, null, theme.with(it.path, darken = true), mine = true) }
        return listOfNotNull(WallpaperChoice(null, null, theme).takeIf { bundled.none { it.key == null } }) + bundled + mine
    }

    /** Not inside the theme's folder, which a new version of the theme replaces. */
    private fun photos(id: String) = File(root, ".wallpapers/$id")

    fun folder(theme: ThemeSpec) = File(root, theme.id)

    private fun read(folder: File): ThemeSpec? = try {
        ThemeSpec.parse(File(folder, "theme.json").readText()).takeIf { it.id == folder.name }
    } catch (e: Exception) {
        null // A damaged theme is left out of the list; the others still work.
    }

    companion object {
        private const val OWN = "own/"
        const val DEFAULT = "io.github.tellyskin.black-silk"
        /** The same as in app/build.gradle.kts, which packs them. */
        val BUILT_IN = listOf("abyss", "black-silk", "city-rain", "deep-field", "dot-matrix", "eclipse", "high-ridge", "peacock", "silk", "stage").map { "io.github.tellyskin.$it" }.toSet()
    }
}

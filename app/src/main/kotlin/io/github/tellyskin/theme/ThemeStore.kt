package io.github.tellyskin.theme

import java.io.File
import java.io.InputStream

/** The themes on this TV. Each is a folder named after its id inside [root]. */
class ThemeStore(
    private val root: File,
    private val loadChoice: () -> String?,
    private val saveChoice: (String) -> Unit,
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

    fun all(): List<ThemeSpec> = root.listFiles().orEmpty().mapNotNull(::read).sortedBy { it.name.lowercase() }

    fun current(): ThemeSpec = all().let { themes ->
        val choice = loadChoice()
        themes.find { it.id == choice } ?: themes.find { it.id == DEFAULT } ?: ThemeSpec.PLAIN
    }

    fun next(): ThemeSpec = all().let { themes ->
        themes.getOrNull((themes.indexOfFirst { it.id == current().id } + 1) % maxOf(themes.size, 1)) ?: ThemeSpec.PLAIN
    }

    fun choose(id: String) = saveChoice(id)

    fun remove(id: String): Boolean =
        id !in BUILT_IN && all().any { it.id == id } && File(root, id).deleteRecursively()

    fun folder(theme: ThemeSpec) = File(root, theme.id)

    private fun read(folder: File): ThemeSpec? = try {
        ThemeSpec.parse(File(folder, "theme.json").readText()).takeIf { it.id == folder.name }
    } catch (e: Exception) {
        null // A damaged theme is left out of the list; the others still work.
    }

    companion object {
        const val DEFAULT = "io.github.tellyskin.black-silk"
        /** The same as in app/build.gradle.kts, which packs them. */
        val BUILT_IN = listOf("abyss", "black-silk", "city-rain", "deep-field", "dot-matrix", "eclipse", "high-ridge", "peacock", "silk", "stage").map { "io.github.tellyskin.$it" }.toSet()
    }
}

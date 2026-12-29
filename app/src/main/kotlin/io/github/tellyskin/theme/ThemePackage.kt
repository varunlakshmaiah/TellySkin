package io.github.tellyskin.theme

import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipException
import java.util.zip.ZipFile

data class Size(val w: Int, val h: Int)

/** Opens `.tvtheme` files. They come from strangers, so nothing is kept until every check has passed. */
object ThemePackage {
    private const val MB = 1024 * 1024
    private const val MAX_FILE = 12 * MB
    private const val MAX_UNPACKED = 24 * MB
    private const val MAX_FILES = 40
    private const val MAX_PICTURE_MEMORY = 24L * MB
    private const val MAX_JSON = 256 * 1024

    /** A theme that passed every check but is not installed yet. */
    class Checked internal constructor(val spec: ThemeSpec, val folder: File) {
        /** Puts it in a folder named after the theme's id, replacing an older version. */
        fun install() = try { replace(File(folder.parentFile, spec.id), folder) } finally { discard() }

        fun discard() { folder.deleteRecursively() }
    }

    fun install(file: File, into: File, imageSize: (InputStream) -> Size?): ThemeSpec =
        open(file, into, imageSize).run { install(); spec }

    /**
     * Unpacks [file] next to the other themes in [into] and checks it.
     * [imageSize] reads a picture's size without opening the whole picture, or returns null if it cannot.
     */
    fun open(file: File, into: File, imageSize: (InputStream) -> Size?): Checked {
        if (file.length() > MAX_FILE) throw ThemeError("This file is too large, limit 12 MB")
        val fresh = File(into, ".new-${System.nanoTime()}")
        try {
            unpack(file, fresh)
            return Checked(check(fresh, imageSize), fresh)
        } catch (e: Throwable) {
            fresh.deleteRecursively()
            throw e
        }
    }

    private fun unpack(file: File, folder: File) = try {
        ZipFile(file).use { zip ->
            val entries = zip.entries().toList()
            if (entries.size > MAX_FILES) throw ThemeError("This theme has too many files, limit $MAX_FILES")
            var total = 0L
            val buffer = ByteArray(64 * 1024)
            for (entry in entries) {
                val name = entry.name
                if (name.startsWith("/") || '\\' in name || ':' in name || ".." in name.split("/"))
                    throw ThemeError("This file contains an unsafe path")
                if (entry.isDirectory) continue
                val wanted = name == "theme.json" || name == "preview.webp" || Regex("images/[^/]+").matches(name)
                val target = if (wanted) File(folder, name).apply { parentFile!!.mkdirs() } else null
                val out = target?.outputStream()
                try {
                    zip.getInputStream(entry).use { input ->
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            // The sizes written in a zip can lie, so count what really comes out.
                            total += n
                            if (total > MAX_UNPACKED) throw ThemeError("This theme is too large when unpacked, limit 24 MB")
                            out?.write(buffer, 0, n)
                        }
                    }
                } finally {
                    out?.close()
                }
            }
        }
    } catch (e: EOFException) {
        throw ThemeError("This file is damaged or is not a theme")
    } catch (e: ZipException) {
        throw ThemeError("This file is damaged or is not a theme")
    }

    private fun check(folder: File, imageSize: (InputStream) -> Size?): ThemeSpec {
        val json = File(folder, "theme.json")
        if (!json.exists()) throw ThemeError("theme.json is missing")
        if (json.length() > MAX_JSON) throw ThemeError("theme.json is damaged")
        val spec = ThemeSpec.parse(json.readText())
        size(folder, "preview.webp", imageSize)
        val sizes = (spec.pictures + spec.wallpapers.map { it.src }).associateWith { size(folder, it, imageSize).run { 4L * w * h } }
        // Only one wallpaper is loaded at a time.
        val memory = (listOf(spec) + spec.wallpapers.map { spec.with(it.src) }).maxOf { look -> look.pictures.sumOf(sizes::getValue) }
        if (memory > MAX_PICTURE_MEMORY)
            throw ThemeError("The pictures need ${(memory + MB - 1) / MB} MB of memory, limit 24 MB")
        return spec
    }

    private fun size(folder: File, src: String, imageSize: (InputStream) -> Size?): Size {
        val name = src.substringAfterLast('/')
        val picture = File(folder, src)
        if (!picture.exists()) throw ThemeError("$name is missing")
        val size = picture.inputStream().use(imageSize) ?: throw ThemeError("$name is not a picture the app can read")
        if (size.w > SCREEN_W || size.h > SCREEN_H)
            throw ThemeError("$name is too large: ${size.w}x${size.h}, limit ${SCREEN_W}x$SCREEN_H")
        return size
    }

    /** The old version is moved aside first, and put back if the new one cannot take its place. */
    private fun replace(target: File, fresh: File) {
        val old = File(target.parentFile, ".old-${System.nanoTime()}")
        val hadOld = target.exists()
        if (hadOld && !target.renameTo(old)) throw IOException("Cannot replace ${target.name}")
        if (!fresh.renameTo(target)) {
            if (hadOld) old.renameTo(target)
            throw IOException("Cannot save ${target.name}")
        }
        old.deleteRecursively()
    }
}

package io.github.tellyskin.saver

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.service.dreams.DreamService
import android.util.Log
import io.github.tellyskin.home.fonts
import io.github.tellyskin.home.motion
import io.github.tellyskin.home.themeStore
import io.github.tellyskin.theme.ThemeSpec
import io.github.tellyskin.theme.ThemeView
import kotlin.concurrent.thread

/** The screensaver. Android starts it, and any button ends it. */
class ThemeSaver : DreamService() {
    private var pictures = emptyMap<String, Bitmap>()
    private var gone = false

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        isScreenBright = false
        thread {
            var theme = ThemeSpec.PLAIN
            var images = emptyMap<String, Bitmap>()
            try {
                val themes = themeStore()
                val chosen = themes.current()
                images = ThemeView.loadPictures(chosen, themes.folder(chosen))
                theme = chosen
            } catch (e: OutOfMemoryError) {
                Log.w("TellySkin", "Not enough memory for the screensaver's pictures, showing only a clock")
            } catch (e: Exception) {
                Log.w("TellySkin", "Cannot open the theme, showing only a clock", e)
            }
            Handler(Looper.getMainLooper()).post {
                if (gone) return@post images.values.forEach(Bitmap::recycle)
                pictures = images
                setContentView(SaverView(this, theme, fonts().of(theme), images, motion()))
            }
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        gone = true
        pictures.values.forEach(Bitmap::recycle)
        pictures = emptyMap()
    }
}

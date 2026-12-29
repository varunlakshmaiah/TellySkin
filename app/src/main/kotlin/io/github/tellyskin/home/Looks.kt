package io.github.tellyskin.home

import android.animation.ValueAnimator
import android.app.ActivityManager
import android.content.Context
import android.graphics.BitmapFactory
import io.github.tellyskin.theme.Fonts
import io.github.tellyskin.theme.Motion
import io.github.tellyskin.theme.Size
import io.github.tellyskin.theme.ThemeStore
import java.io.File

// What the home screen and the screensaver both need to draw the chosen theme.

fun Context.saved() = getSharedPreferences("home", Context.MODE_PRIVATE)!!

fun Context.themeStore() = saved().let { saved ->
    ThemeStore(File(filesDir, "themes"), { saved.getString("theme", null) }, { saved.edit().putString("theme", it).apply() },
        { saved.getString("wallpaper.$it", null) }, { id, key -> saved.edit().putString("wallpaper.$id", key).apply() }) {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeStream(it, null, o)
        if (o.outWidth > 0) Size(o.outWidth, o.outHeight) else null
    }
}

fun Context.fonts() = saved().let { saved -> Fonts({ saved.getString("font.$it", null) }) { id, font -> saved.edit().putString("font.$id", font).apply() } }

fun Context.motion() = when {
    !ValueAnimator.areAnimatorsEnabled() -> Motion.STILL
    getSystemService(ActivityManager::class.java).isLowRamDevice -> Motion.LIGHT
    else -> Motion.FULL
}

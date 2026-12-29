package io.github.tellyskin.saver

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.view.View
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import io.github.tellyskin.theme.Box
import io.github.tellyskin.theme.DotsView
import io.github.tellyskin.theme.Layer
import io.github.tellyskin.theme.Motion
import io.github.tellyskin.theme.SCREEN_H
import io.github.tellyskin.theme.SCREEN_W
import io.github.tellyskin.theme.StageView
import io.github.tellyskin.theme.ThemeSpec
import io.github.tellyskin.theme.ThemeView
import io.github.tellyskin.theme.style
import io.github.tellyskin.theme.typeface

/** The theme's own pictures, dark and slowly moving, and a clock that changes its place every minute. */
@SuppressLint("ViewConstructor")
class SaverView(context: Context, theme: ThemeSpec, font: String, pictures: Map<String, Bitmap>, private val motion: Motion) : StageView(context) {
    private val art = theme.backdrop()?.let { ThemeView(context, it, font, pictures, emptyList(), motion, 0, {}, {}, {}, {}) }
    private val dots = if (theme.layers.any { it is Layer.Apps && it.layout == "dots" }) DotsView(context, emptyList(), theme.colors.accent, false) else null
    private val clock = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        for ((h12, h24, size) in listOf(Triple("h:mm", "H:mm", 168f), Triple("EEEE, d MMMM", "EEEE, d MMMM", 36f))) addView(TextClock(context).apply {
            format12Hour = h12
            format24Hour = h24
            style(size, 0xFFB4B6C0.toInt(), context.typeface(font))
            maxLines = 1
        } as TextView)
    }
    private val tick = Runnable { move(true); waitForMinute() }

    init {
        setBackgroundColor(Color.BLACK)
        art?.let {
            addView(it, 0, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            addView(View(context).apply { setBackgroundColor(0x99000000.toInt()) }, 1, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }
        if (dots != null) stage.addView(dots, params(Box(0f, 0f, SCREEN_W.toFloat(), SCREEN_H.toFloat())))
        else stage.addView(clock, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        // Only now is the clock's size known, and it differs between fonts and languages.
        clock.addOnLayoutChangeListener { _, l, _, r, _, oldL, _, oldR, _ -> if (r - l != oldR - oldL) place() }
        move(false)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (motion == Motion.FULL) art?.drift()
        waitForMinute()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        removeCallbacks(tick)
    }

    private fun waitForMinute() { postDelayed(tick, 60_000 - System.currentTimeMillis() % 60_000) }

    private fun move(fade: Boolean) {
        val minute = System.currentTimeMillis() / 60_000
        art?.light(COLORS[(minute % COLORS.size).toInt()])
        dots?.clockAt = clockSpot(minute).let { (x, y) -> (4 + x * 62).toInt() to (4 + y * 38).toInt() }
        if (fade && motion != Motion.STILL) clock.animate().alpha(0f).setDuration(600).withEndAction { place(); clock.animate().alpha(1f).setDuration(600).start() }.start() else place()
    }

    private fun place() {
        val (x, y) = clockSpot(System.currentTimeMillis() / 60_000)
        clock.translationX = 96 + x * (SCREEN_W - 192 - clock.width)
        clock.translationY = 64 + y * (SCREEN_H - 128 - clock.height)
    }

    private companion object {
        /** Pictures that follow the app's colour on the home screen go through these instead. */
        val COLORS = intArrayOf(0xFF4C8DFF.toInt(), 0xFF8F6BFF.toInt(), 0xFFFF5C8A.toInt(), 0xFFFF9A3D.toInt(), 0xFF2BD98F.toInt(), 0xFF25C4E0.toInt())
    }
}

/** Only what makes a calm background: no apps, no clock, nothing that flies, no lines of light. Null when nothing is left. */
internal fun ThemeSpec.backdrop(): ThemeSpec? {
    val calm = layers.filter { it is Layer.Image || it is Layer.Shade || it is Layer.Glow && it.color == null && it.box.h > 100 }
        .map { if (it is Layer.Image) it.copy(sweep = false) else it }
    if (calm.none { it !is Layer.Shade }) return null
    return ThemeSpec(id, name, author, version, colors, font, calm + Layer.Apps("row", Box(0f, 0f, 100f, 100f)))
}

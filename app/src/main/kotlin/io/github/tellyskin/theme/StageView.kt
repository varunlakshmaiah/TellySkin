package io.github.tellyskin.theme

import android.content.Context
import android.graphics.Typeface
import android.text.TextUtils
import android.util.TypedValue
import android.widget.FrameLayout
import android.widget.TextView

/** A 1920x1080 [stage] scaled to fit whatever screen the TV has. */
open class StageView(context: Context) : FrameLayout(context) {
    protected val stage = FrameLayout(context).apply { clipChildren = false; pivotX = 0f; pivotY = 0f }

    init {
        clipChildren = false
        super.addView(stage, LayoutParams(SCREEN_W, SCREEN_H))
    }

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
        val scale = minOf(w / SCREEN_W.toFloat(), h / SCREEN_H.toFloat())
        stage.scaleX = scale
        stage.scaleY = scale
        stage.translationX = (w - SCREEN_W * scale) / 2
        stage.translationY = (h - SCREEN_H * scale) / 2
    }

    protected fun params(box: Box) = LayoutParams(box.w.toInt(), box.h.toInt()).apply {
        leftMargin = box.x.toInt()
        topMargin = box.y.toInt()
    }
}

fun TextView.style(size: Float, color: Int, font: Typeface) {
    setTextSize(TypedValue.COMPLEX_UNIT_PX, size)
    setTextColor(color)
    typeface = font
    includeFontPadding = false
}

fun TextView.oneLine() { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }

/** Long names, and names in a wide font, shrink to fit their place instead of being cut off. */
fun TextView.fit(size: Float) {
    oneLine()
    setAutoSizeTextTypeUniformWithConfiguration((size * .55f).toInt(), size.toInt(), 1, TypedValue.COMPLEX_UNIT_PX)
}

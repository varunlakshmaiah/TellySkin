package io.github.tellyskin.camera

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import kotlin.math.abs

/** Where a picture goes, as parts of the screen. */
data class Place(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val x get() = (left + right) / 2
    val y get() = (top + bottom) / 2
}

/** One picture fills the screen. Six are one large picture with five small ones around it, which leaves no gaps. */
fun places(count: Int): List<Place> {
    fun row(n: Int, top: Float, bottom: Float, width: Float = 1f / n) = List(n) { i -> ((1 - n * width) / 2 + i * width).let { Place(it, top, it + width, bottom) } }
    val third = 1f / 3
    return when (count) {
        1, 2 -> row(count, 0f, 1f)
        3 -> row(2, 0f, .5f) + row(1, .5f, 1f, .5f)
        4 -> row(2, 0f, .5f) + row(2, .5f, 1f)
        5 -> row(2, 0f, .5f) + row(3, .5f, 1f)
        else -> listOf(Place(0f, 0f, 2 * third, 2 * third), Place(2 * third, 0f, 1f, third), Place(2 * third, third, 1f, 2 * third)) + row(3, 2 * third, 1f)
    }
}

/** The picture that an arrow leads to, or null at the edge. */
fun neighbour(all: List<Place>, from: Int, x: Int, y: Int): Int? {
    val me = all[from]
    val gap = .01f
    return all.indices.filter { i ->
        val it = all[i]
        if (x != 0) it.top < me.bottom - gap && it.bottom > me.top + gap && (it.x - me.x) * x > gap
        else it.left < me.right - gap && it.right > me.left + gap && (it.y - me.y) * y > gap
    }.minByOrNull { i -> all[i].let { if (x != 0) abs(it.x - me.x) * 10 + abs(it.y - me.y) else abs(it.y - me.y) * 10 + abs(it.x - me.x) } }
}

/** Lays out its pictures by [places], in their [order]. Another order only moves them, so their videos go on. */
class Mosaic(context: Context) : ViewGroup(context) {
    var order = emptyList<View>()
        set(value) { field = value; requestLayout() }

    private fun each(width: Int, height: Int, run: (View, Int, Int, Int, Int) -> Unit) = places(order.size.coerceAtLeast(1)).zip(order).forEach { (p, view) ->
        run(view, (p.left * width).toInt(), (p.top * height).toInt(), (p.right * width).toInt(), (p.bottom * height).toInt())
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val (width, height) = MeasureSpec.getSize(widthSpec) to MeasureSpec.getSize(heightSpec)
        each(width, height) { view, l, t, r, b -> view.measure(MeasureSpec.makeMeasureSpec(r - l, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(b - t, MeasureSpec.EXACTLY)) }
        setMeasuredDimension(width, height)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) = each(right - left, bottom - top) { view, l, t, r, b -> view.layout(l, t, r, b) }
}

/** A small drawing of the layout for [count] pictures. */
class MosaicIcon(private val count: Int) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f }

    init { setBounds(0, 0, 58, 34) }

    override fun draw(canvas: Canvas) = places(count).forEach {
        val w = bounds.width(); val h = bounds.height()
        canvas.drawRoundRect(bounds.left + it.left * w + 2, bounds.top + it.top * h + 2, bounds.left + it.right * w - 2, bounds.top + it.bottom * h - 2, 3f, 3f, paint)
    }

    fun color(color: Int) { paint.color = color; invalidateSelf() }
    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

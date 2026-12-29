package io.github.tellyskin.theme

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import io.github.tellyskin.home.HomeItem

/** One app's tile of [w] by [h]: its TV banner, or its icon and name on its own colour when it has no banner. */
@SuppressLint("ViewConstructor")
class TileView(context: Context, item: HomeItem, w: Float, h: Float, corner: Float, font: Typeface, text: Int, named: Boolean, plate: Bitmap?) : FrameLayout(context) {
    init {
        setBackgroundColor(0xFF15151D.toInt())
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, corner)
        }
        plate?.let { addView(ImageView(context).apply { setImageBitmap(it); scaleType = ImageView.ScaleType.FIT_XY }) }
        // A copy, because the same app may be drawn at two sizes at once. The picture itself is shared.
        val banner = item.banner?.let { it.constantState?.newDrawable(resources) ?: it }
        if (named || banner == null) addView(TextView(context).apply {
            this.text = item.label
            style(30f, text, font)
            gravity = Gravity.CENTER
        }) else if (banner is ColorDrawable || banner.intrinsicWidth > banner.intrinsicHeight * 1.3f) {
            // In a tile of another shape the whole banner stays visible, on the colour of its own edge.
            val fits = w / h in 1.45f..2.1f || item.edge == null
            if (!fits && plate == null) setBackgroundColor(item.edge!!)
            addView(ImageView(context).apply { setImageDrawable(banner); scaleType = if (fits) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER })
        } else {
            val color = item.color ?: 0xFF8A93A6.toInt()
            if (plate == null) background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(dark(color, .42f), dark(color, .1f)))
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER
                val u = minOf(h, w * 9 / 16)
                addView(ImageView(context).apply { setImageDrawable(banner) }, LinearLayout.LayoutParams((u * .46f).toInt(), (u * .46f).toInt()).apply { rightMargin = (u * .09f).toInt() })
                addView(TextView(context).apply {
                    this.text = twoLines(item.label)
                    style(u * .2f, Color.WHITE, font)
                    val widest = this.text.split('\n').maxOf(paint::measureText)
                    val room = w - u * .75f
                    if (widest > room) setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, maxOf(u * .2f * room / widest, u * .1f))
                    oneLine()
                    maxLines = 2
                })
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
}

/** Breaks a long name at the space nearest its middle. */
internal fun twoLines(name: String): String {
    val at = name.indices.filter { name[it] == ' ' }.minByOrNull { kotlin.math.abs(it - name.length / 2) }
    return if (at == null || name.length < 10) name else name.substring(0, at) + "\n" + name.substring(at + 1)
}

private fun dark(color: Int, part: Float) =
    Color.rgb((12 + (Color.red(color) - 12) * part).toInt(), (13 + (Color.green(color) - 13) * part).toInt(), (16 + (Color.blue(color) - 16) * part).toInt())

package io.github.tellyskin.theme

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import kotlin.math.roundToInt

/**
 * A round light that fades out before its edges. Its shape is one small picture for all lights: a large gradient drawn anew
 * for every frame takes a Fire TV Stick more time than a frame has.
 */
class SoftLight(color: Int, private val strength: Float) : Drawable() {
    private val shader = BitmapShader(SHAPE, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    // Not dithered: on a large light that alone takes a Fire TV Stick half of its time for a frame.
    private val paint = Paint().apply { flags = Paint.FILTER_BITMAP_FLAG; shader = this@SoftLight.shader }

    var color = color
        set(value) { field = value; paint.color = shade(); invalidateSelf() }

    init { paint.color = shade() }

    private fun shade() = (255 * strength).roundToInt() shl 24 or (color and 0xFFFFFF)

    override fun onBoundsChange(bounds: Rect) =
        shader.setLocalMatrix(Matrix().apply { setScale(bounds.width() / SIZE.toFloat(), bounds.height() / SIZE.toFloat()); postTranslate(bounds.left.toFloat(), bounds.top.toFloat()) })

    override fun draw(canvas: Canvas) = canvas.drawRect(bounds, paint)
    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit
    @Deprecated("Needed below Android 10") override fun getOpacity() = PixelFormat.TRANSLUCENT

    private companion object {
        const val SIZE = 256
        /** How a light gets weaker from its middle to its edge. */
        val FADE = listOf(1f, .72f, .42f, .2f, .07f, 0f).map { Color.argb((255 * it).roundToInt(), 0, 0, 0) }.toIntArray()
        val SHAPE: Bitmap by lazy {
            Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ALPHA_8).also {
                val middle = SIZE / 2f
                Canvas(it).drawPaint(Paint().apply { shader = RadialGradient(middle, middle, middle, FADE, null, Shader.TileMode.CLAMP) })
            }
        }
    }
}

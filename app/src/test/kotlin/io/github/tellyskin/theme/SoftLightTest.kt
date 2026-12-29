package io.github.tellyskin.theme

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SoftLightTest {
    private fun SoftLight.draw(): Bitmap = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888).also { setBounds(0, 0, 256, 256); draw(Canvas(it)) }

    @Test fun `it is strong in the middle, weaker outwards and gone before every edge`() {
        val light = SoftLight(Color.RED, .5f).draw()
        val row = (128 until 256).map { Color.alpha(light.getPixel(it, 128)) }
        assertEquals(128f, row.first().toFloat(), 4f)
        // The same steps as before: 72 % after a fifth of the way, 20 % after three fifths.
        assertEquals(128 * .72f, row[26].toFloat(), 4f)
        assertEquals(128 * .2f, row[77].toFloat(), 4f)
        assertTrue(row.zipWithNext().all { (near, far) -> far <= near + 1 })
        assertEquals(0, row.last())
        assertEquals(0, light.getPixel(2, 2))
    }

    @Test fun `it takes the colour of another app`() {
        val light = SoftLight(Color.RED, 1f).apply { color = Color.BLUE }.draw().getPixel(128, 128)
        assertTrue(Color.blue(light) > 245 && Color.red(light) == 0)
    }
}

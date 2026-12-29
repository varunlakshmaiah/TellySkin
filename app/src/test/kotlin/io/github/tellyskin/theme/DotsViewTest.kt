package io.github.tellyskin.theme

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import io.github.tellyskin.home.HomeItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class DotsViewTest {
    /** The colours of the lamps in [rows], read in the middle of each lamp. */
    private fun lit(name: String, rows: IntRange, columns: IntRange): Int {
        val view = DotsView(RuntimeEnvironment.getApplication(), listOf(HomeItem("a", name, ColorDrawable(Color.BLACK), Color.RED)), Color.WHITE, moves = false)
        view.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, 1920, 1080)
        val b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        return rows.sumOf { y -> columns.count { x -> b.getPixel(x * 15 + 7, y * 15 + 7) and 0xFFFFFF != 0 } }
    }

    @Test fun `an app with a black icon shows its first letter`() = assertTrue(lit("Telly", 5..52, 42..86) > 300)

    @Test fun `names in other alphabets are written too`() = assertTrue(lit("टीवी चैनल", 54..66, 0..127) > 30)

    @Test fun `a very long name stays on the wall`() = assertEquals(0, lit("An extremely long name for one small app", 54..66, 126..127))
}

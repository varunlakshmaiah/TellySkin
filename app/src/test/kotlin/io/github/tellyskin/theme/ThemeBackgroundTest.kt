package io.github.tellyskin.theme

import android.graphics.Bitmap
import android.view.View
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Black below a picture that hides it costs a slow TV time. Black that can be seen must stay. */
@RunWith(RobolectricTestRunner::class)
class ThemeBackgroundTest {
    private fun background(layer: String, solid: Boolean = true, width: Int = SCREEN_W) = ThemeView(
        RuntimeEnvironment.getApplication(),
        ThemeSpec.parse("""{"format":1,"id":"a.b","name":"A","author":"A","version":1,"license":"CC0-1.0","colors":{"text":"#FFFFFF","accent":"#FFFFFF","onAccent":"#000000","panel":"#000000"},"font":"clean",
            "layers":[$layer,{"type":"apps","layout":"row","box":[96,846,1728,110],"focus":{"scale":1.1}}]}"""),
        "clean", mapOf("images/a.webp" to Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888).apply { setHasAlpha(!solid) }),
        emptyList(), Motion.FULL, 0, {}, {}, {}, {},
    ).apply {
        measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(SCREEN_H, View.MeasureSpec.EXACTLY))
        layout(0, 0, width, SCREEN_H)
    }.background

    private val whole = """{"type":"image","src":"images/a.webp"}"""

    @Test fun `a solid picture on the whole screen needs no black below it`() {
        assertNull(background(whole))
        assertNull(background("""{"type":"image","src":"images/a.webp","box":[0,0,1920,1080],"depth":8}"""))
    }

    @Test fun `black stays wherever it could be seen`() {
        assertNotNull("a clear picture", background(whole, solid = false))
        assertNotNull("a smaller picture", background("""{"type":"image","src":"images/a.webp","box":[60,0,1800,1080]}"""))
        assertNotNull("a turning picture", background("""{"type":"image","src":"images/a.webp","spin":20}"""))
        assertNotNull("a light", background("""{"type":"glow","box":[0,0,1920,1080],"strength":0.5}"""))
        assertNotNull("a wider screen", background(whole, width = 2400))
    }
}

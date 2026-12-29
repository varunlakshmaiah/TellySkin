package io.github.tellyskin.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppColorTest {
    private fun r(c: Int) = c shr 16 and 255
    private fun g(c: Int) = c shr 8 and 255
    private fun b(c: Int) = c and 255
    private fun picture(vararg parts: Pair<Long, Int>) = parts.flatMap { (c, n) -> List(n) { c.toInt() } }.toIntArray()

    @Test fun `finds the red letters on a black banner`() {
        val c = AppColor.of(picture(0xFF050505 to 900, 0xFFE50914 to 100))!!
        assertTrue(Integer.toHexString(c), r(c) > 220 && g(c) < 60 && b(c) < 60)
    }

    @Test fun `finds the main colour around white letters`() {
        val c = AppColor.of(picture(0xFF0578FF to 600, 0xFFFFFFFF to 400))!!
        assertTrue(Integer.toHexString(c), b(c) > 220 && r(c) < 60)
    }

    @Test fun `brightens a very dark colour so it lights the screen`() {
        val c = AppColor.of(picture(0xFF1A0636 to 1000))!!
        assertTrue(Integer.toHexString(c), maxOf(r(c), g(c), b(c)) > 220)
    }

    @Test fun `gives nothing for black, white, grey or see-through pictures`() {
        assertNull(AppColor.of(picture(0xFF000000 to 500, 0xFFFFFFFF to 300, 0xFF808080 to 200)))
        assertNull(AppColor.of(picture(0x00FF0000L to 1000)))
        assertNull(AppColor.of(IntArray(0)))
    }

    @Test fun `second colour differs but keeps black and white as they are`() {
        assertTrue(AppColor.second(0xFFE50914.toInt()) != 0xFFE50914.toInt())
        assertEquals(0xFFFFFFFF.toInt(), AppColor.second(-1))
    }

    @Test fun `the edge of a banner is the average of its rim, and nothing when it is see-through`() {
        val red = 0xFFC00000.toInt()
        val banner = IntArray(8 * 4) { if (it / 8 in 1..2 && it % 8 in 1..6) -1 else red }
        assertEquals(red, AppColor.edge(banner, 8))
        assertEquals(null, AppColor.edge(banner.also { it[0] = 0 }, 8))
    }
}

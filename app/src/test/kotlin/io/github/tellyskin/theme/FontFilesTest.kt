package io.github.tellyskin.theme

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class FontFilesTest {
    @Test fun `every font a theme can name is in the app`() =
        assertEquals(listOf("clean"), ThemeSpec.FONTS.filter { RuntimeEnvironment.getApplication().typeface(it) == CLEAN })
}

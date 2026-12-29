package io.github.tellyskin.home

import org.junit.Assert.assertEquals
import org.junit.Test

class FirstChoicesTest {
    private fun app(id: String, tool: Boolean = false) = HomeItem(id, id, null, isTvTool = tool)

    /** Amazon has its own YouTube and Prime Video, with other ids. */
    @Test fun `a Fire TV starts with the same popular apps as other TVs`() = assertEquals(
        listOf("com.netflix.ninja", "com.amazon.firetv.youtube", "com.amazon.firebat", "in.startv.hotstar", "org.videolan.vlc", "com.amazon.gamehub"),
        AppCatalog.firstChoices(listOf(
            app("com.amazon.gamehub", tool = true), app("com.amazon.firebat"), app("com.amazon.firetv.youtube"),
            app("in.startv.hotstar"), app("com.netflix.ninja"), app("org.videolan.vlc"),
        )),
    )
}

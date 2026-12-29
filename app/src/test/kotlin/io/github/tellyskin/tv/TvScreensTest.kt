package io.github.tellyskin.tv

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.media.tv.TvInputInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** The same app on Android TV and on Fire TV. What helps one must not change the other. */
@RunWith(RobolectricTestRunner::class)
class TvScreensTest {
    private val app = RuntimeEnvironment.getApplication()

    /** A TV with an app for live TV, picture settings and its own list of inputs. */
    private fun kinds(fireTv: Boolean): Set<Kind> {
        val packages = shadowOf(app.packageManager)
        packages.setSystemFeature("amazon.hardware.fire_tv", fireTv)
        val screen = ComponentName("com.example.tv", "com.example.tv.Screen")
        packages.addOrUpdateActivity(ActivityInfo().apply {
            packageName = screen.packageName
            name = screen.className
            exported = true
            applicationInfo = ApplicationInfo().apply { packageName = screen.packageName }
        })
        fun answers(action: String, set: IntentFilter.() -> Unit = {}) =
            packages.addIntentFilterForActivity(screen, IntentFilter(action).apply { addCategory(Intent.CATEGORY_DEFAULT); set() })
        answers(Intent.ACTION_VIEW) { addDataScheme("content"); addDataType("vnd.android.cursor.dir/channel") }
        answers("com.android.tv.action.VIEW_INPUTS")
        answers("android.settings.DISPLAY_SETTINGS")
        return TvScreens(app).actions().keys
    }

    @Test fun `Android TV keeps live TV, inputs and picture, also without a tuner`() =
        assertEquals(setOf(Kind.LIVE_TV, Kind.INPUTS, Kind.PICTURE), kinds(fireTv = false))

    @Test fun `a Fire TV Stick leaves out only live TV`() =
        assertEquals(setOf(Kind.INPUTS, Kind.PICTURE), kinds(fireTv = true))

    @Test fun `only a Fire TV without a tuner and sockets has no live TV`() {
        val apps = listOf(TvInputInfo.TYPE_TUNER to "org.videolan.vlc/.PreviewVideoInputService", TvInputInfo.TYPE_TUNER to "com.amazon.franktvinput/.FrankTvInputService")
        val sound = TvInputInfo.TYPE_OTHER to "com.mediatek.tvinput/.ARCInputService/HW1"
        val tuner = TvInputInfo.TYPE_TUNER to "com.mediatek.tvinput/.TunerInputService/HW0"
        val socket = TvInputInfo.TYPE_HDMI to "com.mediatek.tvinput/.HDMIInputService/HW5"
        assertFalse("the stick that was tested", hasLiveTv(true, apps + sound))
        assertTrue("a Fire TV television with an antenna", hasLiveTv(true, apps + tuner))
        assertTrue("a Fire TV television with sockets", hasLiveTv(true, apps + socket))
        for (inputs in listOf(emptyList(), apps, apps + sound, apps + tuner, apps + socket)) assertTrue("Android TV", hasLiveTv(false, inputs))
    }
}

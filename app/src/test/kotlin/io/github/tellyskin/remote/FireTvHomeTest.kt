package io.github.tellyskin.remote

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import io.github.tellyskin.home.HomeActivity
import io.github.tellyskin.home.saved
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/** Fire TV opens its own home screen before any app sees the Home button. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FireTvHomeTest {
    private val app = RuntimeEnvironment.getApplication()
    private val launcher = "com.amazon.tv.launcher"
    private val home = "$launcher.ui.HomeActivity"

    @Before fun fireTv() {
        ShadowSystemClock.advanceBy(Duration.ofMinutes(1))
        val packages = shadowOf(app.packageManager)
        packages.setSystemFeature("amazon.hardware.fire_tv", true)
        packages.addOrUpdateActivity(ActivityInfo().apply {
            packageName = launcher
            name = home
            exported = true
            applicationInfo = ApplicationInfo().apply { packageName = launcher; flags = ApplicationInfo.FLAG_SYSTEM }
        })
        packages.addIntentFilterForActivity(ComponentName(launcher, home), IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_HOME); addCategory(Intent.CATEGORY_DEFAULT) })
        Buttons.catchHome(app, true)
    }

    @After fun forget() {
        Buttons.catchHome(app, false)
        // The clock starts again for each test, but Buttons does not: a visit in the future counts for nothing.
        ShadowSystemClock.advanceBy(Duration.ofHours(1))
        Buttons.visitSystemHome()
    }

    private fun opened(screen: String): Intent? {
        val event = AccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply { packageName = launcher; className = screen }
        Robolectric.buildService(ButtonService::class.java).create().get().onAccessibilityEvent(event)
        return shadowOf(app).nextStartedActivity
    }

    @Test fun `TellySkin comes forward when the TV's own home screen opens`() {
        val started = opened(home)
        assertEquals(HomeActivity::class.java.name, started?.component?.className)
        assertEquals(Job.GoHome.text, started?.getStringExtra(HomeActivity.JOB))
    }

    @Test fun `TellySkin opens again once after its own update`() {
        ShadowSystemClock.advanceBy(Duration.ofHours(1)) // Long after the TV started.
        app.saved().edit().putLong("updateStarted", System.currentTimeMillis() - 30_000).commit()
        val service = Robolectric.buildService(ButtonService::class.java).create().get()
        service.afterStart()
        assertEquals(HomeActivity::class.java.name, shadowOf(app).nextStartedActivity?.component?.className)
        service.afterStart()
        assertNull(shadowOf(app).nextStartedActivity)
    }

    /** Fire TV's home screen is there before the service, so nothing tells that it opened. */
    @Test fun `TellySkin comes forward when the TV has just started`() {
        val service = Robolectric.buildService(ButtonService::class.java).create().get()
        service.afterStart()
        assertEquals(HomeActivity::class.java.name, shadowOf(app).nextStartedActivity?.component?.className)
        ShadowSystemClock.advanceBy(Duration.ofMinutes(10)) // The service can also start again while someone watches a film.
        service.afterStart()
        assertNull(shadowOf(app).nextStartedActivity)
    }

    @Test fun `after a start nothing opens on other TVs, or when Home was not changed`() {
        val service = { Robolectric.buildService(ButtonService::class.java).create().get().afterStart() }
        Buttons.catchHome(app, false)
        service()
        Buttons.catchHome(app, true)
        shadowOf(app.packageManager).setSystemFeature("amazon.hardware.fire_tv", false)
        service()
        assertNull(shadowOf(app).nextStartedActivity)
    }

    @Test fun `the TV's settings and app store stay open`() = assertNull(opened("$launcher.ui.SettingsActivity"))

    @Test fun `nothing happens unless TellySkin was chosen for Home`() {
        Buttons.catchHome(app, false)
        assertNull(opened(home))
    }

    @Test fun `other TVs are left alone`() {
        shadowOf(app.packageManager).setSystemFeature("amazon.hardware.fire_tv", false)
        assertNull(opened(home))
    }

    @Test fun `the TV's own home screen stays when TellySkin opened it on purpose`() {
        val settings = Robolectric.buildActivity(HomeActivity::class.java).get()
        // Fire TV shows its home screen for a moment before its settings.
        for (screen in listOf(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setClassName(launcher, home), Intent(Settings.ACTION_SETTINGS))) {
            settings.start(screen)
            shadowOf(app).nextStartedActivity
            assertNull(opened(home))
            ShadowSystemClock.advanceBy(Duration.ofMillis(300))
            assertNull("Fire TV tells it twice", opened(home))
            ShadowSystemClock.advanceBy(Duration.ofMillis(1_500))
            assertEquals("the next time it is Home again", HomeActivity::class.java.name, opened(home)?.component?.className)
        }
    }

    @Test fun `a home screen that never opened is forgotten`() {
        Buttons.visitSystemHome()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
        assertEquals(HomeActivity::class.java.name, opened(home)?.component?.className)
    }
}

package io.github.tellyskin.remote

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import io.github.tellyskin.R
import io.github.tellyskin.camera.CameraActivity
import io.github.tellyskin.camera.cameraName
import io.github.tellyskin.camera.cameraNumbers
import io.github.tellyskin.camera.multiCam
import io.github.tellyskin.home.HomeActivity
import io.github.tellyskin.home.PanelView
import io.github.tellyskin.home.Row
import io.github.tellyskin.home.askText

/** Settings > Remote buttons: press a button, then choose what it does. Its screens are the home screen's own panels. */
class ButtonWizard(private val home: HomeActivity) {
    private val map = Buttons.map(home)
    private val main = Handler(Looper.getMainLooper())
    private var list: PanelView? = null
    private val seen = Buttons.seen(home)
    /** The remote's number buttons must type while a button gets a name. */
    private var naming = false
    private var trying: Button? = null
    private var question: PanelView? = null
    private val timeUp = Runnable { map.undo(); backToList(trying?.id) }
    private var leftAt = 0L

    val serviceOn get() = Buttons.turnOff != null

    fun open(focusOn: ButtonId? = null, animate: Boolean = true) {
        val buttons = Buttons.list(home)
        val rows = buttons.mapIndexed { i, (group, b) ->
            Row(name(b.id), summary(b), heading = text(GROUPS.getValue(group)).takeIf { i == 0 || buttons[i - 1].first != group }) { edit(b) }
        } + listOfNotNull(
            permissionRow { backToList(null) },
            Row(text(R.string.change_home), text(R.string.change_home_hint)) { confirmHome() }.takeIf { map.find(Buttons.HOME) == null },
            Row(text(R.string.reset_buttons), text(R.string.reset_buttons_hint)) { confirmReset() }.takeIf { map.all.isNotEmpty() },
        )
        list = home.panel(text(R.string.remote_buttons), rows, text(R.string.press_a_button), animate, focusOn?.let { on -> buttons.indexOfFirst { it.second.id.isSame(on) } } ?: 0)
    }

    fun permissionRow(done: () -> Unit) = Row(text(R.string.every_app), text(when {
        serviceOn && !map.needsService() -> R.string.every_app_unused
        serviceOn -> R.string.every_app_on
        allowed() -> R.string.every_app_blocked
        else -> R.string.every_app_off
    })) { permission(done) }

    /** Opens the wizard again after the user came back from the TV's settings, or from an app the TV opened instead. */
    fun reopenIfLeft() {
        if (leftAt != 0L && SystemClock.elapsedRealtime() - leftAt < 5 * 60_000) { home.settingsBelow(); open() }
        leftAt = 0
    }

    /** A button asked for something else, so the wizard stays closed. */
    fun forget() { leftAt = 0 }

    fun onStop() {
        leftAt = if (isOpen()) SystemClock.elapsedRealtime() else 0
        main.removeCallbacks(timeUp)
        map.undo()
        trying = null
        question = null
        list = null
    }

    /** While the wizard is open no press does its normal job, so Netflix does not open when its button is being set up. */
    fun onKey(event: KeyEvent, fromService: Boolean): Boolean {
        if (naming || !isOpen() || ButtonMap.isProtected(event.keyCode)) return false
        val id = Buttons.idOf(event)
        val isTried = trying != null && map.find(id)?.id == trying?.id
        // Home always leads out of here, unless it is the button being tried.
        if (event.keyCode == KeyEvent.KEYCODE_HOME && !isTried) return false
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) return true
        when {
            isTried -> itWorks()
            home.isOnTop(list) -> {
                if (Buttons.list(home).none { it.second.id.isSame(id) }) seen.add(id)
                backToList(id)
            }
        }
        return true
    }

    private fun isOpen() = list?.isAttachedToWindow == true

    private fun backToList(focusOn: ButtonId?) {
        main.removeCallbacks(timeUp)
        trying = null
        question = null
        home.closeDownTo(list)
        home.pop()
        open(focusOn, animate = false)
    }

    private fun name(id: ButtonId) = Buttons.name(home, id)
    private fun text(id: Int, vararg with: Any) = home.getString(id, *with)
    private fun isSet(b: Button) = map.find(b.id) != null

    private fun jobName(job: Job) = when (job) {
        is Job.OpenApp -> text(R.string.opens, home.appName(job.id))
        is Job.Cameras -> cameraName(home, job.numbers)
        Job.AllApps -> text(R.string.all_apps)
        Job.NextTheme -> text(R.string.next_theme)
        Job.Themes -> text(R.string.themes_list)
        Job.Inputs -> text(R.string.inputs)
        Job.Settings -> text(R.string.settings)
        Job.GoHome -> text(R.string.go_home)
        Job.Nothing -> text(R.string.do_nothing)
    }

    private fun summary(b: Button) = when {
        !isSet(b) -> text(R.string.normal_job)
        (b.everywhere || b.needsService) && !serviceOn -> text(R.string.job_paused, jobName(b.press))
        else -> jobName(b.press)
    }

    private fun edit(b: Button) {
        val set = isSet(b)
        home.panel(name(b.id), listOfNotNull(
            Row(text(R.string.when_pressed), if (set) jobName(b.press) else text(R.string.normal_job)) { chooseJob(R.string.when_pressed) { tryOut(b.copy(press = it)) } },
            Row(text(R.string.when_held), when {
                !set -> text(R.string.press_first)
                b.hold == null -> text(R.string.same_as_press)
                else -> jobName(b.hold)
            }, run = { chooseJob(R.string.when_held) { tryOut(b.copy(hold = it)) } }.takeIf { set }),
            Row(text(R.string.where_it_works), text(if (b.everywhere) R.string.in_every_app else R.string.only_home)) {
                tryOut(b.copy(everywhere = !b.everywhere), now = true)
            }.takeIf { set && b.id.keyCode != KeyEvent.KEYCODE_HOME },
            Row(text(R.string.button_name), text(R.string.button_name_hint)) { rename(b.id) }.takeIf { Buttons.knownName(home, b.id) == null },
            Row(text(R.string.back_to_normal), text(R.string.back_to_normal_hint)) { map.clear(b.id); backToList(b.id) }.takeIf { set },
        ))
    }

    private fun rename(id: ButtonId) {
        naming = true
        askText(home, R.string.button_name, seen.name(id), 20, closed = { naming = false }) { seen.rename(id, it); backToList(id) }
    }

    private fun chooseJob(title: Int, choose: (Job) -> Unit) {
        val app = Row(text(R.string.open_app), text(R.string.open_app_hint)) { home.chooseApp { choose(Job.OpenApp(it)) } }
        val cameras = Row(text(R.string.cameras), text(if (cameraNumbers(home).isEmpty()) R.string.cameras_first else R.string.cameras_hint)) {
            if (cameraNumbers(home).isEmpty()) home.start(CameraActivity.intent(home)) else chooseCameras(choose)
        }
        home.panel(text(title), listOf(app, cameras) + Job.SIMPLE.map { job -> Row(jobName(job)) { choose(job) } })
    }

    private fun chooseCameras(choose: (Job) -> Unit) { home.panel(text(R.string.cameras), cameraRows(choose = choose)) }

    /** Each camera, and several at once. With [now], the camera that is chosen already is marked. */
    fun cameraRows(now: List<Int>? = null, choose: (Job.Cameras) -> Unit): List<Row> {
        val all = cameraNumbers(home)
        val last = multiCam(home).filter { it in all }
        val several = Row(text(R.string.several_cameras), last.ifEmpty { null }?.let { cameraName(home, it) } ?: text(R.string.several_cameras_hint, Job.MOST)) { chooseGroup(all - 0, last, choose) }
        return all.map { n -> Row(cameraName(home, listOf(n)), on = now?.let { it == listOf(n) }) { choose(Job.Cameras(listOf(n))) } } + listOfNotNull(several.takeIf { (all - 0).size > 1 })
    }

    private fun chooseGroup(all: List<Int>, chosen: List<Int>, choose: (Job.Cameras) -> Unit, focusAt: Int = -1) {
        val rows = all.mapIndexed { i, n ->
            val on = n in chosen
            Row(cameraName(home, listOf(n)), on = on, run = {
                home.pop()
                chooseGroup(all, if (on) chosen - n else chosen + n, choose, i)
            }.takeIf { on || chosen.size < Job.MOST })
        }
        val done = Row(text(R.string.use_cameras), if (chosen.size < 2) text(R.string.choose_two) else cameraName(home, chosen), run = { choose(Job.Cameras(chosen)) }.takeIf { chosen.size > 1 })
        home.panel(text(R.string.several_cameras), rows + done, text(R.string.several_cameras_hint, Job.MOST), animate = focusAt < 0, focusAt = focusAt.coerceAtLeast(0))
    }

    /** Uses the change for 15 seconds and asks. With [now] it is kept without asking, for changes that cannot be tried here. */
    private fun tryOut(b: Button, now: Boolean = false) {
        map.tryOut(b, confirmed = true)
        home.closeDownTo(list)
        if (now) { map.keep(); return backToList(b.id) }
        trying = b
        val works = serviceOn || !b.needsService
        question = home.panel(text(R.string.keep_this), listOf(
            Row(text(R.string.keep)) { map.keep(); backToList(b.id) },
            Row(text(R.string.undo)) { map.undo(); backToList(b.id) },
        ), text(if (works) R.string.try_it else R.string.try_it_later, name(b.id)), onClose = { map.undo(); backToList(b.id) })
        main.postDelayed(timeUp, ButtonMap.TRY_MS)
    }

    private fun itWorks() {
        question?.note(text(R.string.it_works, name(trying!!.id)))
        map.extend()
        main.removeCallbacks(timeUp)
        main.postDelayed(timeUp, ButtonMap.TRY_MS)
    }

    private fun confirmHome() = home.panel(text(R.string.change_home_title), listOf(
        Row(text(R.string.no_keep_home)) { home.pop() },
        Row(text(R.string.yes_change_home)) {
            val button = Button(Buttons.HOME, Job.GoHome, everywhere = true, needsService = true)
            home.pop()
            chooseJob(R.string.when_pressed) { tryOut(button.copy(press = it)) }
        },
    ), text(R.string.change_home_note))

    private fun confirmReset() = home.panel(text(R.string.reset_buttons), listOf(
        Row(text(R.string.no_keep_buttons)) { home.pop() },
        Row(text(R.string.yes_reset)) { map.reset(); backToList(null) },
    ), text(R.string.reset_note))

    /** Asks for the button permission, or offers to turn it off and then runs [done]. */
    fun permission(done: () -> Unit) = if (serviceOn) home.panel(text(R.string.every_app), listOf(
        Row(text(R.string.leave_on)) { home.pop() },
        Row(text(R.string.turn_off)) { Buttons.turnOff?.invoke(); Buttons.turnOff = null; done() },
    ), text(R.string.turn_off_note)) else home.panel(text(R.string.every_app), listOfNotNull(
        Row(text(R.string.open_tv_settings), text(R.string.open_tv_settings_hint)) { home.start(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
        // Android 13 and newer do not let an app from a file have this permission until the user allows it there.
        Row(text(R.string.restricted), text(R.string.restricted_hint)) {
            home.start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", home.packageName, null)))
        }.takeIf { Build.VERSION.SDK_INT >= 33 && !allowed() },
        Row(text(R.string.not_now)) { home.pop() },
    ), text(if (allowed()) R.string.permission_blocked else R.string.permission_note))

    /** The user said yes in the TV's settings. If the service still does not run, this TV blocks it. */
    private fun allowed() = Settings.Secure.getString(home.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        ?.split(':')?.any { ComponentName.unflattenFromString(it) == ComponentName(home, ButtonService::class.java) } == true

    private companion object {
        val GROUPS = mapOf(
            Group.CHANGED to R.string.group_changed, Group.APPS to R.string.group_apps, Group.TV to R.string.group_tv, Group.OTHER to R.string.group_other,
            Group.COLOURS to R.string.group_colours, Group.NUMBERS to R.string.group_numbers, Group.CHANNEL_VOLUME to R.string.group_channel_volume,
        )
    }
}

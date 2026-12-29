package io.github.tellyskin.home

import android.Manifest
import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.HardwareRenderer
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.media.ImageReader
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.format.Formatter
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import io.github.tellyskin.R
import io.github.tellyskin.camera.CameraActivity
import io.github.tellyskin.camera.cameraName
import io.github.tellyskin.camera.cameraNames
import io.github.tellyskin.camera.cameraNumbers
import io.github.tellyskin.camera.defaultView
import io.github.tellyskin.camera.nameCamera
import io.github.tellyskin.camera.saveDefaultView
import io.github.tellyskin.camera.saveMultiCam
import io.github.tellyskin.remote.ButtonRunner
import io.github.tellyskin.remote.ButtonWizard
import io.github.tellyskin.remote.Buttons
import io.github.tellyskin.remote.Job
import io.github.tellyskin.saver.Saver
import io.github.tellyskin.saver.SaverChoice
import io.github.tellyskin.saver.SaverView
import io.github.tellyskin.saver.ThemeSaver
import io.github.tellyskin.share.ThemeImport
import io.github.tellyskin.shows.Shows
import io.github.tellyskin.shows.ShowsView
import io.github.tellyskin.theme.Motion
import io.github.tellyskin.theme.ThemeSpec
import io.github.tellyskin.theme.ThemeStore
import io.github.tellyskin.update.Updates
import io.github.tellyskin.theme.ThemeView
import io.github.tellyskin.theme.WallpaperChoice
import io.github.tellyskin.tv.Kind
import io.github.tellyskin.tv.TvScreens
import java.io.File
import java.util.concurrent.Executors

/** The home screen. It draws the chosen theme, and lets go of its pictures when another app is in front. */
class HomeActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val saved by lazy { saved() }
    private val safeStart by lazy {
        // commit, not apply: the app may be gone a moment later.
        SafeStart({ saved.getString("crashes", "")!! }, { saved.edit().putString("crashes", it).commit() }, System::currentTimeMillis)
    }
    val themes by lazy { themeStore() }
    private val fonts by lazy { fonts() }
    private val shortcuts by lazy { Shortcuts({ saved.getString("shortcuts", "")!! }, { saved.edit().putString("shortcuts", it).apply() }) }
    private val allApps by lazy { HomeItem(ALL_APPS, getString(R.string.all_apps), getDrawable(R.drawable.all_apps)) }

    private lateinit var root: FrameLayout
    private var view: ThemeView? = null
    private var bar: TopBar? = null
    /** What is open on top of the home screen, each with the view to go back to. */
    private val overlays = mutableListOf<Pair<View, View?>>()
    private val tv by lazy { TvScreens(this) }
    private var screens = emptyMap<Kind, Intent>()
    private var hdmi = emptyList<Pair<String, Intent>>()
    private var apps = emptyList<HomeItem>()
    private var theme = ThemeSpec.PLAIN
    private var pictures = emptyMap<String, Bitmap>()
    private var shown = emptyList<String>()
    private var selected = 0
    private var visible = false
    /** True after [release], until the screen is drawn again. */
    private var empty = false
    private var drawing = 0
    private var moving: String? = null
    /** The part and row of Settings that were open when another app came in front, and when that was. */
    private var left: Triple<Part, Int, Long>? = null
    private var beforeUs: Thread.UncaughtExceptionHandler? = null
    private lateinit var wizard: ButtonWizard
    private lateinit var buttons: ButtonRunner
    private lateinit var importer: ThemeImport
    private lateinit var setup: Setup
    private val shows by lazy { Shows(this, saved) }
    private val updates by lazy { Updates(this, saved) { if ((overlays.lastOrNull()?.first as? ControlView)?.section == Part.UPDATES.ordinal) refreshSettings() } }
    /** Apps that share shows, for the switches in Settings. */
    private var showApps = emptySet<String>()
    /** A theme file opened from another app. */
    private var nextFile: Uri? = null
    /** Asked for by a button before the home screen was ready. */
    private var nextJob: Job? = null

    private val appsChanged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = load()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = FrameLayout(this)
        setContentView(root)
        wizard = ButtonWizard(this)
        buttons = ButtonRunner(this, fromService = false)
        importer = ThemeImport(this)
        setup = Setup(this, saved)
        nextJob = Job.parse(intent.getStringExtra(JOB))
        // Not again when Android brings the screen back later.
        if (savedInstanceState == null) nextFile = fileIn(intent)
        beforeUs = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            safeStart.crashed()
            beforeUs?.uncaughtException(thread, error)
        }
        safeStart.started()
        main.postDelayed({ safeStart.runningWell() }, 60_000)
    }

    override fun onStart() {
        super.onStart()
        visible = true
        registerReceiver(appsChanged, IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply {
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        })
        load()
        lookForUpdate()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val asked = Job.parse(intent.getStringExtra(JOB))
        if (asked != null) wizard.forget()
        nextJob = asked ?: Job.GoHome
        nextFile = fileIn(intent)
        if (visible && view != null) runNextJob()
    }

    override fun onResume() {
        super.onResume()
        if (empty) { visible = true; load() }
        Buttons.homeInFront = true
        Buttons.wizard = wizard::onKey
    }

    override fun onPause() {
        super.onPause()
        Buttons.homeInFront = false
        Buttons.wizard = null
    }

    private fun fileIn(intent: Intent) = intent.data?.takeIf { intent.action == Intent.ACTION_VIEW && it.scheme == "content" }

    private fun runNextJob() {
        nextFile?.let { file -> worker.execute { importer.openFile(file) } }
        nextFile = null
        val job = nextJob ?: return
        nextJob = null
        stopMoving()
        while (overlays.isNotEmpty()) pop()
        when (job) {
            Job.AllApps -> open(allApps)
            Job.NextTheme -> useTheme(themes.next().id)
            Job.Themes -> settings(Part.THEMES)
            Job.Inputs -> if (inputRows().isNotEmpty()) inputs()
            Job.Settings -> settings()
            else -> { view?.focusSelected(); setup.show() }
        }
    }

    /** Android frees graphics memory right after this signal, which comes just before [onStop]. Later is too late. */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level == TRIM_MEMORY_UI_HIDDEN) release()
    }

    override fun onStop() {
        super.onStop()
        unregisterReceiver(appsChanged)
        release()
    }

    /** Lets go of everything on the screen while another app is open. */
    private fun release() {
        if (empty) return
        empty = true
        visible = false
        wizard.onStop()
        importer.onStop()
        moving = null
        left = overlays.firstNotNullOfOrNull { it.first as? ControlView }?.let { Triple(Part.entries[it.section], it.row, SystemClock.elapsedRealtime()) }
        overlays.clear()
        trying = null
        tried = null
        selected = view?.selected ?: selected
        view = null
        bar = null
        hint = null
        root.removeAllViews()
        apps = emptyList()
        usePictures(emptyMap())
        if (Build.VERSION.SDK_INT >= 29) try {
            drawNothing()
        } catch (e: RuntimeException) { // It only saves memory, so a TV that cannot do it must not lose its home screen.
            Log.w(TAG, "Cannot free the pictures early", e)
        }
        main.postDelayed(cleanUp, 2_000)
    }

    /**
     * Android keeps a recycled picture until something is drawn again. Its "hidden" signal frees it too, but that
     * never comes while the button service runs. So this draws one empty frame that nobody sees.
     */
    @TargetApi(29)
    private fun drawNothing() {
        val nowhere = ImageReader.newInstance(1, 1, PixelFormat.RGBA_8888, 2)
        val renderer = HardwareRenderer()
        renderer.setContentRoot(RenderNode("empty").apply { setPosition(0, 0, 1, 1) })
        renderer.setSurface(nowhere.surface)
        renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
        renderer.destroy()
        nowhere.close()
    }

    /** Gives the old pictures back at once. Call it only when no view on the screen still shows them. */
    private fun usePictures(new: Map<String, Bitmap>) {
        pictures.values.forEach(Bitmap::recycle)
        pictures = new
    }

    /** An app that does nothing is hardly ever cleaned up by Android, so the app icons would stay in memory. */
    private val cleanUp = Runnable { Runtime.getRuntime().gc() }

    override fun onDestroy() {
        super.onDestroy()
        // Otherwise the next screen would count each crash twice.
        Thread.setDefaultUncaughtExceptionHandler(beforeUs)
        buttons.stop()
        main.removeCallbacksAndMessages(null)
        worker.shutdown()
    }

    /** Reads the apps and the theme away from the main thread, then draws them. */
    private fun load() {
        empty = false
        main.removeCallbacks(cleanUp)
        val turn = ++drawing
        worker.execute {
            val found = AppCatalog.load(this)
            val tvScreens = tv.actions()
            val sockets = tv.hdmi()
            var spec = ThemeSpec.PLAIN
            var images = emptyMap<String, Bitmap>()
            if (!safeStart.shouldUsePlain()) try {
                themes.addBuiltIn("${packageManager.getPackageInfo(packageName, 0).lastUpdateTime}", assets.list("themes")!!.map { { assets.open("themes/$it") } })
                val chosen = themes.current()
                images = ThemeView.loadPictures(chosen, themes.folder(chosen))
                spec = chosen
            } catch (e: OutOfMemoryError) {
                Log.w(TAG, "Not enough memory for the theme, using the plain look")
            } catch (e: Exception) {
                Log.w(TAG, "Cannot open the theme, using the plain look", e)
            }
            main.post {
                if (!visible || turn != drawing) return@post images.values.forEach(Bitmap::recycle)
                apps = found
                screens = tvScreens
                hdmi = sockets
                theme = spec
                view?.let(root::removeView)
                // It shows the pictures that go now.
                if (overlays.lastOrNull()?.first is SaverView) pop()
                usePictures(images)
                shortcuts.installed = AppCatalog.firstChoices(found)
                tried = null
                drawBar(spec)
                draw()
                val asked = nextJob != null
                runNextJob()
                // Back from the TV's own screens leads to where the user was. The Home button does not.
                left?.let { (part, row, time) -> if (!asked && SystemClock.elapsedRealtime() - time < 5 * 60_000) settings(part, row) }
                left = null
                if (!asked) setup.show()
                wizard.reopenIfLeft()
            }
        }
    }

    private fun drawBar(look: ThemeSpec) {
        bar?.let(root::removeView)
        bar = TopBar(this, look.colors, (::inputs).takeIf { inputRows().isNotEmpty() }, { settings() }) { view?.focusSelected() }.also { root.addView(it, 0) }
    }

    /** Draws the theme in use, or another [look] with the same apps, so that trying a theme saves nothing. */
    private fun draw(look: ThemeSpec = theme) {
        val old = view
        val items = (if (look === theme) shortcuts.forTheme(theme.id) else shown).mapNotNull { id -> apps.find { it.id == id } } + allApps
        val ids = items.map { it.id }
        selected = moving?.let(ids::indexOf)?.takeIf { it >= 0 } ?: keepSelection(shown, old?.selected ?: selected, ids)
        shown = ids
        view = ThemeView(this, look, fonts.of(look), pictures, items, motion(), selected, ::open, ::shortcutMenu, { bar?.focusFirst() }, ::openShows).also {
            root.addView(it, 0)
            if (overlays.isEmpty()) it.focusSelected() else listOfNotNull(it, bar).forEach { v -> v.hideFromFocus() }
        }
        old?.let(root::removeView)
        // The theme covers it from now on, and a slow TV would still paint it for every frame.
        window.setBackgroundDrawable(null)
        refreshSettings()
    }

    // --- trying a theme

    /** The look that is drawn now without being chosen, and the panel it belongs to. */
    private var tried: Pair<File, Set<String>>? = null
    private var trying: View? = null
    private var next: Runnable? = null
    /** The last [drawing] that belongs to a theme being tried. */
    private var opening = 0

    /** Draws a theme on the whole screen, behind the panel. The earlier pictures go as soon as the new ones are drawn. */
    fun tryTheme(spec: ThemeSpec, folder: File) {
        next?.let(main::removeCallbacks)
        // Going quickly past themes must not open each of them.
        next = Runnable { showTried(spec, folder) }.also { main.postDelayed(it, 250) }
    }

    private fun showTried(spec: ThemeSpec, folder: File) {
        if (trying == null) return
        val look = folder to spec.pictures
        if (look == (tried ?: (themes.folder(theme) to theme.pictures))) {
            // Back on the theme that is drawn: one that is still being opened must not come after it.
            if (opening == drawing) drawing++
            return
        }
        val turn = ++drawing
        opening = turn
        worker.execute {
            val images = try { ThemeView.loadPictures(spec, folder) } catch (e: OutOfMemoryError) { null }
            main.post {
                if (!visible || turn != drawing || trying == null) return@post images?.values?.forEach(Bitmap::recycle) ?: Unit
                if (images == null) return@post message(R.string.cannot_preview)
                val before = pictures
                pictures = images
                tried = look
                drawBar(spec)
                draw(spec)
                view?.rest(false)
                before.values.forEach(Bitmap::recycle)
            }
        }
    }

    /** A panel over a theme that is only being tried. Closing it in any way brings the theme in use back. */
    fun tryPanel(title: String, rows: List<Row>, note: String, focusAt: Int = 0, onClose: () -> Unit): PanelView {
        closeDownTo(null)
        val panel = PanelView(this, theme.colors, title, rows, note, null, motion() != Motion.STILL, dim = false, fades = true, onClose = onClose)
        trying = panel
        push(panel)
        view?.rest(false)
        panel.focusAt(focusAt)
        return panel
    }

    fun useTried(id: String) {
        trying = null // The new theme is loaded once, and not the old one before it.
        closeDownTo(null)
        useTheme(id)
    }

    private fun chooseTheme(at: ThemeSpec) {
        val all = themes.all()
        fun back() { pop(); settings(Part.THEMES, all.indexOfFirst { it.id == at.id }) }
        tryPanel(getString(R.string.choose_theme), all.map { choice ->
            val used = choice.id == theme.id
            Row(choice.name, if (used) getString(R.string.in_use) else choice.author, on = used, focus = { tryTheme(choice, themes.folder(choice)) }) {
                if (used) back() else useTried(choice.id)
            }
        }, getString(R.string.choose_theme_note), all.indexOfFirst { it.id == at.id }, ::back)
    }

    /** Shows each wallpaper of the theme in use on the whole screen, starting with the one called [at]. */
    fun chooseWallpaper(at: String?) {
        val all = themes.wallpapers(theme.id)
        val start = all.indexOfFirst { it.key == at }
        val used = themes.wallpaper(theme.id)
        fun back() { pop(); settings(Part.WALLPAPER, start) }
        tryPanel(getString(R.string.choose_wallpaper), all.mapIndexed { i, choice ->
            Row(wallpaperName(all, i), if (choice.key == used) getString(R.string.in_use) else null, on = choice.key == used, focus = { tryTheme(choice.look, themes.folder(theme)) }) {
                if (choice.key == used) back() else {
                    themes.chooseWallpaper(theme.id, choice.key)
                    useTried(theme.id)
                }
            }
        }, getString(R.string.choose_wallpaper_note), start, ::back)
    }

    private fun wallpaperName(all: List<WallpaperChoice>, i: Int) =
        all[i].name ?: if (all[i].mine) getString(R.string.my_picture, all.take(i + 1).count { it.mine }) else getString(R.string.own_wallpaper)

    // --- screens on top of the home screen

    private fun View.hideFromFocus() {
        (this as? ViewGroup)?.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        (this as? ThemeView)?.rest(true)
    }

    /** The views the remote can reach now: the top overlay, or the home screen and its two buttons. */
    private fun top() = overlays.lastOrNull()?.let { listOf(it.first) } ?: listOfNotNull(view, bar)

    private fun push(overlay: View) {
        val from = currentFocus
        top().forEach { it.hideFromFocus() }
        overlays += overlay to from
        root.addView(overlay)
    }

    fun pop() {
        val (overlay, from) = overlays.removeLastOrNull() ?: return
        importer.closed(overlay)
        if (overlay == trying) stopTrying()
        top().forEach {
            (it as ViewGroup).descendantFocusability = ViewGroup.FOCUS_BEFORE_DESCENDANTS
            it.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
            (it as? ThemeView)?.rest(false)
        }
        if (top().first() is ControlView) refreshSettings()
        else if (from?.isAttachedToWindow != true || !from.requestFocus()) when (val top = top().firstOrNull()) {
            is ThemeView -> top.focusSelected()
            is DrawerView -> top.focusOn(drawerAt)
            is PanelView -> top.focusFirst()
        }
        root.removeView(overlay)
    }

    private fun stopTrying() {
        trying = null
        next?.let(main::removeCallbacks)
        // Also when nothing is drawn yet: a theme may still be on its way.
        drawing++
        if (tried != null) load()
    }

    fun panel(title: String, rows: List<Row>, note: String? = null, animate: Boolean = true, focusAt: Int = 0, picture: Bitmap? = null, onClose: () -> Unit = ::pop): PanelView {
        val panel = PanelView(this, theme.colors, title, rows, note, picture, animate && motion() != Motion.STILL, overlays.none { it.first is PanelView }, onClose = onClose)
        push(panel)
        panel.focusAt(focusAt)
        return panel
    }

    // --- for the button wizard and theme import

    val ready get() = visible && view != null

    /** Something is open on top of the home screen. */
    val isBusy get() = overlays.isNotEmpty()

    fun setupNote(step: Step): String = when (step) {
        Step.LOOK -> getString(R.string.setup_look_note)
        Step.HOME -> HomeScreens(this).let { getString(when {
            homeState(it) == HomeState.OURS -> R.string.setup_home_done
            it.chooser != null -> R.string.home_choose_note
            else -> R.string.setup_home_note
        }) }
        Step.BUTTONS -> getString(R.string.setup_buttons_note)
        Step.READY -> getString(R.string.setup_ready_note)
    }

    fun setupRows(step: Step): List<Row> = when (step) {
        Step.LOOK -> themes.all().map { choice ->
            Row(choice.name, if (choice.id == theme.id) getString(R.string.in_use) else choice.author, on = choice.id == theme.id) { useTheme(choice.id) }
        }
        Step.HOME -> HomeScreens(this).let { screens ->
            val state = homeState(screens)
            listOf(Row(getString(R.string.setup_use), getString(if (state == HomeState.OURS) R.string.in_use else if (state == HomeState.WAITING) R.string.home_waiting else R.string.setup_use_hint), on = state == HomeState.OURS) {
                if (state != HomeState.OURS) useOurHome(screens)
                if (wizard.serviceOn) setup.show(next = true)
            })
        }
        Step.BUTTONS -> listOf(row(R.string.set_up_buttons, R.string.remote_buttons_hint) { wizard.open() }, wizard.permissionRow { pop(); setup.show() })
        Step.READY -> emptyList()
    }

    fun message(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    fun message(text: Int) = message(getString(text))

    fun isOnTop(overlay: View?) = overlay != null && overlays.lastOrNull()?.first == overlay

    fun closeDownTo(overlay: View?) { while (overlays.isNotEmpty() && !isOnTop(overlay)) pop() }

    fun appName(id: String) = apps.find { it.id == id }?.label ?: id

    fun chooseApp(chosen: (String) -> Unit) {
        drawerAt = null
        drawer(getString(R.string.choose_app)) { chosen(it.id) }
    }

    // --- Inputs and Settings

    private fun inputs() { panel(getString(R.string.inputs), inputRows()) }

    private fun inputRows() = listOfNotNull(
        screen(Kind.LIVE_TV, R.string.live_tv, R.string.live_tv_hint),
        *hdmi.map { (name, intent) -> Row(name) { start(intent) } }.toTypedArray(),
        screen(Kind.INPUTS, R.string.all_inputs, R.string.all_inputs_hint),
    )

    /** The parts of Settings, in the order they are shown. */
    enum class Part { HOME, THEMES, WALLPAPER, FONT, SHORTCUTS, SHOWS, CAMERAS, SAVER, REMOTE, TV, UPDATES }

    fun settings(part: Part = Part.HOME, row: Int = -1) {
        push(ControlView(this, theme.colors, Part.entries.map(::section), part.ordinal, row, motion() != Motion.STILL))
        refreshSettings()
        findShowApps()
    }

    /** Opens Settings under the button wizard, unless it is there already. */
    fun settingsBelow() { if (!setup.isOpen && overlays.none { it.first is ControlView }) settings(Part.REMOTE) }

    private fun section(part: Part) = when (part) {
        Part.HOME -> Section(getString(R.string.home_screen), R.drawable.ic_home, ::homeNote, ::homeRows)
        Part.THEMES -> Section(getString(R.string.theme), R.drawable.ic_theme, { getString(R.string.themes_note) }, ::themeRows)
        Part.WALLPAPER -> Section(getString(R.string.wallpaper), R.drawable.ic_wallpaper, { getString(R.string.wallpaper_note, theme.name) }, ::wallpaperRows)
        Part.FONT -> Section(getString(R.string.font), R.drawable.ic_font, { if (fonts.everywhere) getString(R.string.font_note_everywhere) else getString(R.string.font_note, theme.name) }, ::fontRows)
        Part.SHORTCUTS -> Section(getString(R.string.shortcuts), R.drawable.ic_apps, { getString(R.string.shortcuts_note) }) {
            shown.mapNotNull { id -> apps.find { it.id == id } }.map { item -> Row(item.label) { shortcutMenu(item) } }
        }
        Part.SHOWS -> Section(getString(R.string.shows), R.drawable.ic_shows, { getString(R.string.shows_note) }, ::showRows)
        Part.CAMERAS -> Section(getString(R.string.cameras), R.drawable.ic_cameras, { getString(R.string.cameras_note) }, ::cameraRows)
        Part.SAVER -> Section(getString(R.string.saver), R.drawable.ic_saver, { getString(R.string.saver_note) }, ::saverRows)
        Part.REMOTE -> Section(getString(R.string.remote_buttons), R.drawable.ic_remote) {
            listOf(row(R.string.set_up_buttons, R.string.remote_buttons_hint) { wizard.open() }, wizard.permissionRow { pop() })
        }
        Part.TV -> Section(getString(R.string.tv_settings), R.drawable.ic_tv) {
            listOfNotNull(
                screen(Kind.PICTURE, R.string.picture, R.string.picture_hint),
                screen(Kind.SOUND, R.string.sound, R.string.sound_hint),
                screen(Kind.NETWORK, R.string.network, R.string.network_hint),
                screen(Kind.ALL_SETTINGS, R.string.all_settings, R.string.all_settings_hint),
            )
        }
        Part.UPDATES -> Section(getString(R.string.updates), R.drawable.ic_updates, ::updateNote, ::updateRows)
    }

    private fun updateNote() = listOfNotNull(
        getString(R.string.update_installed, updates.installed),
        updates.release?.let { getString(R.string.update_new, it.version) + "\n" + it.notes.lines().take(6).joinToString("\n") },
        updates.state,
    ).joinToString("\n\n")

    private fun updateRows(): List<Row> {
        val new = updates.release
        return listOfNotNull(
            // Android's installer would only say no. This says where to allow it.
            when {
                new == null -> null
                packageManager.canRequestPackageInstalls() -> Row(getString(R.string.update_to, new.version), Formatter.formatShortFileSize(this, new.size), run = { updates.install(new) }.takeIf { !updates.busy })
                else -> row(R.string.update_allow, R.string.update_allow_hint) { allowUpdates() }
            },
            row(R.string.update_check, enabled = !updates.busy) { updates.check() },
            Row(getString(R.string.update_daily), getString(R.string.update_daily_hint), on = updates.daily) { updates.daily = !updates.daily; refreshSettings() },
        )
    }

    private fun allowUpdates() {
        val ours = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))
        val all = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
        start(listOf(ours, all).find { it.resolveActivity(packageManager) != null } ?: Intent(Settings.ACTION_SETTINGS))
    }

    /** Not in a test build, which a release cannot replace anyway. */
    private fun lookForUpdate() {
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0 && updates.due(System.currentTimeMillis())) updates.check { message(getString(R.string.update_found, it)) }
    }

    /** The recorder's login stays with the camera screen. Here are only the numbers of its cameras. */
    private fun cameraRows(): List<Row> {
        val setUp = { start(CameraActivity.intent(this, setup = true)) }
        val all = cameraNumbers(this)
        if (all.isEmpty()) return listOf(row(R.string.cameras_set_up, R.string.cameras_set_up_hint, run = setUp))
        val settings = overlays.lastOrNull()?.first
        val icon = defaultView(this).filter { it in all }.ifEmpty { all.take(1) }
        val default = Row(getString(R.string.default_view), getString(R.string.default_view_hint, cameraName(this, icon))) { chooseDefaultView(icon) }
        return wizard.cameraRows { job ->
            if (job.numbers.size > 1) { closeDownTo(settings); saveMultiCam(this, job.numbers); refreshSettings() }
            start(CameraActivity.intent(this, job))
        } + listOfNotNull(default.takeIf { all.size > 1 }) + row(R.string.name_cameras, R.string.name_cameras_hint) { chooseCameraToName() } + row(R.string.nvr_setup, R.string.nvr_setup_hint, run = setUp)
    }

    private fun chooseDefaultView(now: List<Int>) {
        val settings = overlays.last().first
        panel(getString(R.string.default_view), wizard.cameraRows(now) { saveDefaultView(this, it.numbers); closeDownTo(settings) }, getString(R.string.default_view_note))
    }

    private fun chooseCameraToName(at: Int = 0, animate: Boolean = true) {
        panel(getString(R.string.name_cameras), cameraNumbers(this).mapIndexed { i, n ->
            Row(cameraName(this, listOf(n))) { askText(this, R.string.camera_name, cameraNames(this)[n], CameraActivity.NAME) { nameCamera(this, n, it); pop(); chooseCameraToName(i, animate = false) } }
        }, animate = animate, focusAt = at)
    }

    // --- shows from the user's apps

    private fun showRows(): List<Row> {
        val on = shows.on
        return listOf(Row(getString(R.string.shows_use), getString(if (on) R.string.shows_on else R.string.shows_off), on = on) {
            shows.on = !on
            if (!on && !shows.allowed) requestPermissions(arrayOf(Shows.PERMISSION), 0) else { refreshSettings(); findShowApps() }
        }) + apps.filter { on && it.id in showApps }.map { app ->
            val hidden = app.id in shows.hidden
            Row(app.label, getString(if (hidden) R.string.shows_app_off else R.string.shows_app_on), on = !hidden) { shows.hide(app.id, !hidden); refreshSettings() }
        }
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        // Empty when the question was interrupted. Then nothing was refused.
        if (results.isNotEmpty() && !shows.allowed) { shows.on = false; message(R.string.shows_refused) }
        refreshSettings()
        findShowApps()
    }

    private fun findShowApps() {
        if (shows.on) worker.execute { shows.apps().let { found -> main.post { if (found != showApps) { showApps = found; refreshSettings() } } } }
    }

    private fun openShows() {
        if (!shows.on) return
        val names = apps.associate { it.id to it.label }
        worker.execute {
            val shelves = shows.shelves(names, getString(R.string.shows_watching))
            main.post {
                if (!ready || isBusy) return@post
                if (shelves.isEmpty()) return@post message(R.string.shows_none)
                ShowsView(this, theme.colors, getString(R.string.shows), shelves, shows::picture,
                    { show -> shows.intent(show)?.let(::start) ?: message(R.string.cannot_open) }, ::pop).also { push(it); it.focusFirst() }
            }
        }
    }

    // --- the screensaver

    private val saver by lazy {
        SaverChoice(ComponentName(this, ThemeSaver::class.java).flattenToString(), { Settings.Secure.getString(contentResolver, it) },
            { name, value -> Settings.Secure.putString(contentResolver, name, value) },
            { saved.getString("saver.before", null) }, { saved.edit().putString("saver.before", it).apply() })
    }

    private fun saverRows(): List<Row> {
        val now = try { saver.now } catch (e: SecurityException) { null } // Some TVs keep it to themselves.
        fun choice(which: Saver, label: Int, hint: Int) =
            Row(getString(label), getString(if (now == which) R.string.in_use else hint), on = now == which) { if (now != which) useSaver(which) }
        return listOf(
            choice(Saver.OURS, R.string.app_name, R.string.saver_ours),
            choice(Saver.SYSTEM, R.string.saver_system, R.string.saver_system_hint),
            choice(Saver.OFF, R.string.saver_off, R.string.saver_off_hint),
            row(R.string.saver_try, R.string.saver_try_hint) { trySaver() },
        )
    }

    private fun useSaver(which: Saver) {
        if (checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED) try {
            saver.use(which)
            return refreshSettings()
        } catch (e: RuntimeException) {
            Log.w(TAG, "This TV does not let the screensaver be changed", e)
            return message(R.string.saver_refused)
        }
        // Many TVs have no screen for this, so the permission from a computer is the other way.
        val screen = Intent(Settings.ACTION_DREAM_SETTINGS).takeIf { it.resolveActivity(packageManager) != null }
        panel(getString(R.string.saver), listOfNotNull(
            screen?.let { row(R.string.open_tv_settings, R.string.saver_choose) { pop(); start(it) } },
            row(R.string.not_now) { pop() },
        ), getString(R.string.saver_permission, "adb shell pm grant $packageName ${Manifest.permission.WRITE_SECURE_SETTINGS}"))
    }

    /** Shows it over Settings. Any button closes it. */
    private fun trySaver() = push(SaverView(this, theme, fonts.of(theme), pictures, motion()).also { view ->
        view.isFocusable = true
        view.defaultFocusHighlightEnabled = false
        view.setOnKeyListener { _, _, event -> if (event.action == KeyEvent.ACTION_DOWN && isOnTop(view)) pop(); true }
        view.post { view.requestFocus() }
    })

    // --- which home screen opens

    private fun homeState(screens: HomeScreens) = homeState(screens.isDefault, Buttons.map(this).find(Buttons.HOME)?.press, wizard.serviceOn)

    private fun homeNote(): String = HomeScreens(this).let { screens ->
        getString(when (homeState(screens)) {
            HomeState.WAITING -> R.string.home_waiting_note
            HomeState.OTHER -> R.string.home_other_note
            else -> if (screens.chooser != null) R.string.home_choose_note else R.string.home_button_note
        })
    }

    private fun homeRows(): List<Row> {
        val screens = HomeScreens(this)
        val state = homeState(screens)
        val system = screens.systemName ?: getString(R.string.system_home)
        return listOfNotNull(
            Row(getString(R.string.app_name), getString(when (state) {
                HomeState.OURS -> R.string.in_use
                HomeState.WAITING -> R.string.home_waiting
                else -> R.string.home_use
            }), on = state == HomeState.OURS) { if (state != HomeState.OURS) useOurHome(screens) },
            Row(system, getString(if (state == HomeState.SYSTEM) R.string.in_use else R.string.home_use), on = state == HomeState.SYSTEM) {
                if (state != HomeState.SYSTEM) useSystemHome(screens)
            },
            screens.openSystem?.let { Row(getString(R.string.open_now, system), getString(R.string.open_now_hint)) { start(it) } },
            wizard.permissionRow { pop() }.takeIf { screens.chooser == null || wizard.serviceOn },
            row(R.string.setup_again, R.string.setup_again_hint) { closeDownTo(null); setup.startAgain() },
        )
    }

    private fun useOurHome(screens: HomeScreens) {
        if (screens.chooser != null) {
            Buttons.catchHome(this, false)
            return if (screens.isDefault) refreshSettings() else start(screens.chooser)
        }
        Buttons.catchHome(this, true)
        refreshSettings()
        if (!wizard.serviceOn) wizard.permission { pop() }
    }

    private fun useSystemHome(screens: HomeScreens) {
        Buttons.catchHome(this, false)
        // Only the user can take Android's default away from an app.
        if (screens.isDefault && screens.chooser != null) start(screens.chooser) else refreshSettings()
    }

    private fun refreshSettings() { (overlays.lastOrNull()?.first as? ControlView)?.refresh() }

    private fun screen(kind: Kind, label: Int, hint: Int) = screens[kind]?.let { row(label, hint) { start(it) } }

    fun start(intent: Intent) = try {
        // Fire TV shows its home screen for a moment before its settings.
        if (intent.hasCategory(Intent.CATEGORY_HOME) || intent.action == Settings.ACTION_SETTINGS) Buttons.visitSystemHome()
        startActivity(intent)
    } catch (e: Exception) { // Not there any more, or not allowed: both can differ between TVs.
        Log.w(TAG, "Cannot open $intent", e)
        Toast.makeText(this, R.string.cannot_open, Toast.LENGTH_LONG).show()
    }

    private fun themeRows() = themes.all().map { choice ->
        val mine = !themes.isBuiltIn(choice.id)
        val used = choice.id == theme.id
        val about = if (used) getString(R.string.in_use) else choice.author
        Row(choice.name, if (mine) getString(R.string.hold_to_remove, about) else about, hold = { removeTheme(choice) }.takeIf { mine }, on = used) { chooseTheme(choice) }
    } + row(R.string.add_theme, R.string.add_theme_hint) { importer.open() }

    private fun wallpaperRows(): List<Row> {
        val all = themes.wallpapers(theme.id)
        if (all.isEmpty()) return listOf(row(R.string.no_wallpaper, R.string.no_wallpaper_hint, enabled = false) {})
        val used = themes.wallpaper(theme.id)
        return all.mapIndexed { i, choice ->
            val about = if (choice.key == used) getString(R.string.in_use) else getString(if (choice.mine) R.string.from_you else R.string.from_theme)
            Row(wallpaperName(all, i), if (choice.mine) getString(R.string.hold_to_remove, about) else about,
                hold = { removeWallpaper(choice.key!!, wallpaperName(all, i)) }.takeIf { choice.mine }, on = choice.key == used) { chooseWallpaper(choice.key) }
        } + row(R.string.add_wallpaper, R.string.add_wallpaper_hint) { importer.openForPicture(theme.id) }
    }

    private fun removeWallpaper(key: String, name: String) {
        panel(getString(R.string.remove_theme, name), listOf(
            row(R.string.keep_theme) { pop() },
            row(R.string.yes_remove) {
                val used = themes.wallpaper(theme.id) == key
                themes.removeWallpaper(theme.id, key)
                pop()
                if (used) load()
            },
        ))
    }

    private fun fontRows() = (listOf(null) + ThemeSpec.FONTS).map { font ->
        val (label, hint) = FONT_NAMES.getValue(font ?: theme.font)
        val used = font == fonts.chosen(theme)
        Row(if (font == null) getString(R.string.own_font) else getString(label), if (used) getString(R.string.in_use) else if (font == null) getString(label) else hint,
            on = used, font = font ?: theme.font) {
            fonts.choose(theme.id, font)
            draw()
        }
    } + fonts.everywhere.let { on ->
        Row(getString(R.string.font_everywhere), getString(if (on) R.string.font_everywhere_on else R.string.font_everywhere_off), on = on) {
            fonts.useEverywhere(theme, !on)
            draw()
        }
    }

    private fun removeTheme(choice: ThemeSpec) {
        panel(getString(R.string.remove_theme, choice.name), listOf(
            row(R.string.keep_theme) { pop() },
            row(R.string.yes_remove) {
                themes.remove(choice.id)
                fonts.forget(choice.id)
                pop()
                if (choice.id == theme.id) load()
            },
        ))
    }

    fun useTheme(id: String) {
        themes.choose(id)
        safeStart.reset()
        load()
    }

    // --- hold OK

    fun row(label: Int, hint: Int? = null, enabled: Boolean = true, run: () -> Unit) =
        Row(getString(label), hint?.let(::getString), run = run.takeIf { enabled })

    private fun shortcutMenu(item: HomeItem) {
        if (item.id == ALL_APPS) return
        val canRemove = shown.size - 1 > Shortcuts.MIN
        panel(item.label, listOf(
            row(R.string.replace, R.string.replace_hint) {
                pop()
                drawerAt = null
                drawer(getString(R.string.choose_app)) { new ->
                    shortcuts.replace(theme.id, item.id, new.id)
                    shown = shown.map { if (it == item.id) new.id else if (it == new.id) item.id else it }
                    pop()
                    draw()
                }
            },
            row(R.string.move, R.string.move_hint) { while (overlays.isNotEmpty()) pop(); startMoving(item.id) },
            row(R.string.remove, if (canRemove) R.string.remove_hint else R.string.remove_min, canRemove) {
                shortcuts.remove(theme.id, item.id); pop(); draw()
            },
            row(R.string.everywhere, R.string.everywhere_hint) { shortcuts.useEverywhere(theme.id); pop() },
        ))
    }

    private var drawerAt: String? = null

    /** Shows every app. With [choose], picking one gives it back instead of opening it. */
    private fun drawer(title: String, withHidden: Boolean = false, choose: ((HomeItem) -> Unit)? = null) {
        val hidden = shortcuts.hidden
        val list = apps.filter { withHidden || it.id !in hidden }
        val count = apps.count { it.id in hidden }
        val more = if (count == 0) null else {
            (if (withHidden) getString(R.string.hide_hidden) else getString(R.string.show_hidden, count)) to {
                pop(); drawerAt = DrawerView.MORE; drawer(title, !withHidden, choose)
            }
        }
        val drawer = DrawerView(this, theme.colors, title, list, hidden, more, choose ?: ::open,
            if (choose != null) null else { item -> drawerAt = item.id; drawerMenu(item, title, withHidden) })
        push(drawer)
        drawer.focusOn(drawerAt)
        drawerAt = null
    }

    private fun drawerMenu(item: HomeItem, title: String, withHidden: Boolean) {
        val hidden = item.id in shortcuts.hidden
        val there = item.id in shown
        val canRemove = shown.size - 1 > Shortcuts.MIN
        panel(item.label, listOf(
            if (there) row(R.string.remove, if (canRemove) R.string.remove_hint else R.string.remove_min, canRemove) {
                shortcuts.remove(theme.id, item.id); draw(); pop()
            } else shortcuts.isFull(theme.id).let { full ->
                row(R.string.add, if (full) R.string.add_full else null, !full) { shortcuts.add(theme.id, item.id); draw(); pop() }
            },
            row(if (hidden) R.string.unhide else R.string.hide, if (hidden) null else R.string.hide_hint) {
                shortcuts.hide(item.id, !hidden)
                // The app may be gone from the list now, so go to the one beside it.
                val near = apps.map { it.id }.filter { it == item.id || withHidden || it !in shortcuts.hidden }
                val next = keepSelection(near, near.indexOf(item.id), near.filter { withHidden || it !in shortcuts.hidden })
                pop(); pop()
                drawerAt = near.filter { withHidden || it !in shortcuts.hidden }.getOrNull(next)
                drawer(title, withHidden)
            },
        ))
    }

    // --- moving a shortcut

    private var hint: View? = null

    private fun startMoving(id: String) {
        moving = id
        hint = HintView(this, theme.colors, getString(R.string.moving)).also(root::addView)
        draw() // Goes to the app that moves, also when this was chosen in Settings.
    }

    private fun stopMoving() {
        moving = null
        hint?.let(root::removeView)
        hint = null
    }

    @SuppressLint("GestureBackNavigation")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val id = moving ?: return buttons.onKey(event) || super.dispatchKeyEvent(event)
        val by = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> -1
            KeyEvent.KEYCODE_DPAD_RIGHT -> 1
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> return true
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BACK -> {
                // On release, so the same press does not also open the app.
                if (event.action == KeyEvent.ACTION_UP && !event.isCanceled && moveArmed) stopMoving()
                moveArmed = event.action == KeyEvent.ACTION_DOWN && moving != null
                return true
            }
            else -> return super.dispatchKeyEvent(event)
        }
        if (event.action == KeyEvent.ACTION_DOWN) { shortcuts.move(theme.id, id, by); draw() }
        return true
    }

    /** True once OK has been pressed again; the release of the press that chose "Move" does not count. */
    private var moveArmed = false

    private fun open(item: HomeItem) = when (val intent = item.open?.let { AppCatalog.open(this, item.id) ?: it }) {
        null -> { drawerAt = null; drawer(getString(R.string.all_apps)) }
        else -> try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            load() // The app has just been removed, so read the list again.
        } catch (e: SecurityException) { // Some of a TV's own tools are listed but only the TV may open them.
            Log.w(TAG, "Not allowed to open ${item.id}", e)
            message(R.string.cannot_open)
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode != KeyEvent.KEYCODE_PROG_BLUE || overlays.isNotEmpty() || moving != null) return super.onKeyDown(keyCode, event)
        useTheme(themes.next().id)
        return true
    }

    /** Back closes what is on top, and has nowhere to go from the home screen itself. The manifest keeps this working on Android 16. */
    @SuppressLint("GestureBackNavigation")
    @Deprecated("Needed while Android 8 to 12 are supported")
    override fun onBackPressed() {
        when (val top = overlays.lastOrNull()?.first) {
            is PanelView -> top.close()
            is ControlView -> if (!top.back()) pop()
            else -> pop()
        }
    }

    companion object {
        /** The job a button asked for, in the text form of [Job]. */
        const val JOB = "job"
        private const val TAG = "TellySkin"
        private const val ALL_APPS = "all-apps"
        /** What Settings calls each font, and the font's real name. */
        private val FONT_NAMES = mapOf(
            "clean" to (R.string.font_clean to "Roboto"),
            "poster" to (R.string.font_poster to "Anton"),
            "wide" to (R.string.font_wide to "Michroma"),
            "serif" to (R.string.font_serif to "Shippori Mincho"),
            "geometric" to (R.string.font_geometric to "Jost"),
            "comic" to (R.string.font_comic to "Bangers"),
            "heavy" to (R.string.font_heavy to "Archivo Black"),
            "condensed" to (R.string.font_condensed to "Teko"),
            "light" to (R.string.font_light to "Outfit"),
            "round" to (R.string.font_round to "Questrial"),
            "sleek" to (R.string.font_sleek to "Urbanist"),
            "modern" to (R.string.font_modern to "Manrope"),
            "sharp" to (R.string.font_sharp to "Instrument Sans"),
            "tech" to (R.string.font_tech to "Sora"),
        )
    }
}

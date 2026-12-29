package io.github.tellyskin.camera

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.SurfaceView
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.rtsp.RtspMediaSource
import io.github.tellyskin.R
import io.github.tellyskin.home.Row
import io.github.tellyskin.home.askText
import io.github.tellyskin.remote.ButtonMap
import io.github.tellyskin.remote.Buttons
import io.github.tellyskin.remote.Job
import io.github.tellyskin.remote.Press
import io.github.tellyskin.remote.PressTracker
import io.github.tellyskin.theme.Box
import io.github.tellyskin.theme.CLEAN
import io.github.tellyskin.theme.StageView
import io.github.tellyskin.theme.style
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/** Shows the cameras: one, or up to six at once in MultiCam. It has its own process, so the home screen stays small. */
@OptIn(UnstableApi::class)
class CameraActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val store by lazy { CameraStore(this) }
    private lateinit var root: FrameLayout
    private lateinit var grid: Mosaic
    private lateinit var bar: Bar
    private var panel: SetupView? = null
    private var nvrs = emptyList<Nvr>()
    /** The cameras of all recorders, as one list. */
    private var cameras = emptyList<Camera>()
    /** The place in the round of all cameras, with MultiCam after the last one. */
    private var at = 0
    /** The picture in MultiCam that OK opens. */
    private var chosen = 0
    /** The arrows move the chosen picture itself, until OK or Back. */
    private var moving = false
    /** The group that Back returns to, and the picture that was opened from it. */
    private var cameFrom: Pair<List<Camera>, Int>? = null
    private var tiles = emptyList<Tile>()
    /** The numbers a button asked for, or null for the default view. */
    private var wanted: List<Int>? = null
    /** The buttons the user changed, so that those for cameras also work here. */
    private var buttons = ButtonMap({ "" }, {}, SystemClock::elapsedRealtime)
    private val presses = PressTracker()
    /** The recorders that refused the login. Nothing sends it to them again while this screen stays open. */
    private val refused = ConcurrentHashMap<Nvr, Answer>()
    private var visible = false
    /** Settings asked for the setup, so Back returns there and not to the cameras. */
    private var settingUp = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The player's own messages could hold the address with the login.
        androidx.media3.common.util.Log.setLogLevel(androidx.media3.common.util.Log.LOG_LEVEL_OFF)
        grid = Mosaic(this)
        bar = Bar()
        root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(grid, FrameLayout.LayoutParams(-1, -1))
            addView(bar)
        }
        setContentView(root)
        read(intent)
        store.load().ifEmpty { null }?.let(::watch)
        if (settingUp || nvrs.isEmpty()) search()
    }

    private fun read(intent: Intent) {
        wanted = (Job.parse(intent.getStringExtra(VIEW)) as? Job.Cameras)?.numbers
        settingUp = intent.getBooleanExtra(SETUP, false)
        val saved = intent.getStringExtra(BUTTONS).orEmpty()
        buttons = ButtonMap({ saved }, {}, SystemClock::elapsedRealtime)
    }

    /** Another button, or the Cameras tile, while this screen is already there. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        read(intent)
        if (settingUp) return search()
        if (nvrs.isEmpty()) return
        show(null)
        showWanted()
    }

    override fun onStart() {
        super.onStart()
        visible = true
        if (panel == null) start()
    }

    /** A camera must not keep playing behind another app. */
    override fun onStop() {
        super.onStop()
        visible = false
        stop()
        // Coming back is a new try, for a login that was put right in the recorder.
        refused.clear()
    }

    override fun onDestroy() {
        super.onDestroy()
        main.removeCallbacksAndMessages(null)
        worker.shutdownNow()
    }

    // --- playing

    private fun watch(all: List<Nvr>) {
        use(all)
        show(null)
        showWanted()
    }

    private fun use(all: List<Nvr>) {
        nvrs = all
        cameras = all.flatMap { it.cameras }.sortedBy { it.number }
        refused.clear()
        saveCameraNumbers(this, cameras)
    }

    private fun pick(numbers: List<Int>) = numbers.mapNotNull { n -> cameras.find { it.number == n } }

    /** Not the recorder's own view of all cameras. */
    private val single get() = cameras.filter { it.number != 0 }

    private fun multi() = pick(multiCam(this)).takeIf { it.size > 1 } ?: single.take(4)

    /** All cameras, and MultiCam when there are several. */
    private val round get() = cameras.size + if (single.size > 1) 1 else 0

    /** What the button asked for, without the cameras that are gone. Otherwise the first one. */
    private fun showWanted() {
        if (cameras.isEmpty()) return
        display((wanted ?: defaultView(this)).let(::pick).ifEmpty { cameras.take(1) })
        if (visible) start()
    }

    private fun name(camera: Camera) = cameraName(this, listOf(camera.number))

    private fun go(to: Int) {
        display(if (to < cameras.size) listOf(cameras[to]) else multi())
        // Going quickly past cameras must not open a stream for each.
        later(NEXT, 300, ::start)
    }

    /** Makes room for these cameras. */
    private fun display(shown: List<Camera>) {
        stop()
        // MultiCam has its own choices.
        if (shown.size > 1 != tiles.size > 1) bar.close()
        at = if (shown.size > 1) cameras.size else cameras.indexOf(shown[0])
        chosen = 0
        cameFrom = null
        tiles = shown.map { camera -> Tile(nvrs.first { camera in it.cameras }, camera, small = shown.size > 1) }
        grid.removeAllViews()
        tiles.forEach(grid::addView)
        grid.order = tiles
        moving = false
        choose(0)
        if (shown.size > 1) bar.group() else bar.status(name(shown[0]), R.string.connecting)
    }

    // --- MultiCam

    /** Marks a picture, which is then the one that is heard. */
    private fun choose(index: Int) {
        chosen = index
        if (tiles.size < 2) return
        // First the old one lets go of the sound.
        tiles.forEachIndexed { i, tile -> if (i != index) tile.mark(false) }
        tiles[index].mark(true)
    }

    private fun move(on: Boolean) {
        moving = on
        bar.close()
        tiles[chosen].showMoving(on)
    }

    /** Changes places with the next picture in that direction. */
    private fun moveChosen(x: Int, y: Int) {
        val to = neighbour(places(tiles.size), chosen, x, y) ?: return
        tiles = tiles.toMutableList().also { it[chosen] = tiles[to]; it[to] = tiles[chosen] }
        chosen = to
        grid.order = tiles
        saveMultiCam(this, tiles.map { it.camera.number })
    }

    private fun openChosen() {
        val from = tiles.map { it.camera } to chosen
        display(listOf(from.first[chosen]))
        cameFrom = from
        start()
    }

    private fun closeOpened(): Unit? = cameFrom?.let { (group, index) -> display(group); choose(index); start() }

    private fun changeMulti(shown: List<Camera>) {
        saveMultiCam(this, shown.map { it.number })
        display(shown)
        // Going quickly past the numbers must not open the streams for each.
        later(NEXT, 300, ::start)
    }

    /** Fewer leaves out the last ones, more adds the next ones. */
    private fun changeCount(count: Int) {
        val now = tiles.map { it.camera }
        changeMulti((now + (single - now.toSet())).take(count))
        bar.open()
    }

    private fun chooseMulti(now: List<Int>, row: Int = 0) {
        page(getString(R.string.several_cameras), getString(R.string.multicam_note, Job.MOST), single.map { it.number }.map { n ->
            Row(cameraName(this, listOf(n)), on = n in now, run = { chooseMulti(if (n in now) now - n else now + n, single.indexOfFirst { it.number == n }) }.takeIf { n in now || now.size < Job.MOST })
        } + Row(getString(R.string.use_cameras), if (now.size < 2) getString(R.string.choose_two) else cameraName(this, now), run = { show(null); changeMulti(pick(now)) }.takeIf { now.size > 1 }), back = ::leaveSetup).focusRow(row)
    }

    private fun start() {
        main.removeCallbacksAndMessages(NEXT)
        tiles.forEach { it.start() }
    }

    private fun stop() {
        main.removeCallbacksAndMessages(NEXT)
        tiles.forEach { it.stop() }
    }

    private fun later(kind: Any, ms: Long, run: () -> Unit) = main.postAtTime(run, kind, SystemClock.uptimeMillis() + ms)

    /** The picture of one camera. A [small] one shares the screen: it has its own label, a lighter stream, and sound only while it is chosen. */
    private inner class Tile(val nvr: Nvr, val camera: Camera, val small: Boolean) : FrameLayout(this@CameraActivity) {
        private val video = SurfaceView(context)
        private val label = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(Color.WHITE)
            typeface = CLEAN
            setShadowLayer(6f, 0f, 1f, Color.BLACK)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        private val edgeWidth = (3 * resources.displayMetrics.density).toInt()
        private val edge = GradientDrawable().apply { setStroke(edgeWidth, Color.WHITE) }
        /** A view of its own, because the video would cut holes into a foreground. */
        private val frame = View(context).apply {
            background = edge
            visibility = View.GONE
        }
        private var player: ExoPlayer? = null
        private var path = camera.path
        private var tries = 0
        /** Goes up with every stop, so that late answers for an earlier start are ignored. */
        @Volatile private var turn = 0
        /** Width by height of the video, or 0 when it is not known yet. */
        private var shape = 0f

        /** The video fills this picture as far as its shape allows, also after it moved to a place of another size. */
        override fun onMeasure(widthSpec: Int, heightSpec: Int) {
            val (width, height) = MeasureSpec.getSize(widthSpec) to MeasureSpec.getSize(heightSpec)
            if (shape > 0) video.layoutParams.let { it.width = minOf(width, (height * shape).toInt()); it.height = minOf(height, (width / shape).toInt()) }
            super.onMeasure(widthSpec, heightSpec)
        }

        val hasPicture get() = video.alpha == 1f

        init {
            video.alpha = 0f
            addView(video, LayoutParams(-1, -1, Gravity.CENTER))
            val margin = (20 * resources.displayMetrics.density).toInt()
            contentDescription = name(camera)
            if (small) addView(label, LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START).apply { setMargins(margin, margin, margin, margin) })
            addView(frame, LayoutParams(-1, -1))
            if (small) state(R.string.connecting)
        }

        /** Shows and lets hear that this picture is the chosen one. */
        fun mark(on: Boolean) {
            heard = on
            player?.listen(on)
            frame.visibility = if (on) View.VISIBLE else View.GONE
            if (on) sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_FOCUSED)
        }

        /** What the label says below the name. */
        private var line = ""

        private fun state(text: Int, seconds: Int? = null) {
            if (!small) return bar.status(name(camera), text, seconds)
            line = if (text == R.string.live) "" else stateText(text, seconds)
            if (!moved) label.text = listOf(name(camera), line).filter { it.isNotEmpty() }.joinToString("\n")
        }

        private var moved = false

        fun showMoving(on: Boolean) {
            moved = on
            edge.setStroke(edgeWidth * if (on) 2 else 1, if (on) MOVING else Color.WHITE)
            label.text = listOf(name(camera), if (on) getString(R.string.multicam_moving) else line).filter { it.isNotEmpty() }.joinToString("\n")
        }

        fun start() {
            stop()
            refused[nvr]?.let { return state(reason(it)) }
            state(R.string.connecting)
            // Asking first sends a changed password once. Each player would send it again, and that can lock the account.
            ask()
        }

        fun stop() {
            turn++
            main.removeCallbacksAndMessages(this)
            player?.release()
            player = null
            video.alpha = 0f
            video.keepScreenOn = false
        }

        /** Every picture has its sound ready, but only one is heard. Turning the sound itself on and off would restart the stream. */
        private var heard = !small

        private fun ExoPlayer.listen(on: Boolean) {
            volume = if (on) 1f else 0f
            // Only the one that is heard asks for the sound, or the others would pause it.
            setAudioAttributes(AudioAttributes.DEFAULT, on)
        }

        private fun play() {
            player = ExoPlayer.Builder(context)
                .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(500, 1_500, 250, 500).build())
                .build().apply {
                    listen(heard)
                    setVideoSurfaceView(video)
                    addListener(Watcher(this))
                    // Over TCP, because lost packets on Wi-Fi would break the picture.
                    setMediaSource(RtspMediaSource.Factory().setForceUseRtpTcp(true).setSocketFactory(RepairingSockets).createMediaSource(MediaItem.fromUri(nvr.url(path))))
                    playWhenReady = true
                    prepare()
                }
            later(this, STUCK_MS) { retry() }
        }

        private inner class Watcher(private val from: ExoPlayer) : Player.Listener {
            override fun onRenderedFirstFrame() {
                if (from !== player) return
                tries = 0
                video.alpha = 1f
                if (from.playbackState == Player.STATE_READY) main.removeCallbacksAndMessages(this@Tile)
                state(R.string.live)
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (from !== player) return
                // Ready without a picture means that this TV cannot show the video. The time limit then goes on and says so.
                if (state != Player.STATE_READY || hasPicture) main.removeCallbacksAndMessages(this@Tile)
                // A recorder that disappears without a word leaves the player waiting for ever.
                if (state == Player.STATE_BUFFERING) later(this@Tile, STUCK_MS) { retry() }
                if (state == Player.STATE_ENDED) retry()
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                if (playing && from === player) video.keepScreenOn = true
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.w("TellySkin", "Camera ${camera.number} stopped: ${reasons(error)}")
                if (from === player) retry()
            }

            override fun onVideoSizeChanged(size: VideoSize) {
                if (size.width == 0 || size.height == 0 || from !== player) return
                shape = size.width * size.pixelWidthHeightRatio / size.height
                requestLayout()
            }
        }

        /** Waits, asks the recorder what is wrong, and plays again when it says the camera is there. */
        private fun retry(why: Int = R.string.no_picture) {
            stop()
            val wait = waitSeconds(tries++)
            state(why, wait)
            later(this, wait * 1_000L, ::ask)
        }

        private fun ask() {
            val mine = turn
            worker.execute {
                if (mine != turn) return@execute
                val (answer, found) = refused[nvr]?.let { it to path } ?: nvr.find(camera, small)
                // Trying a refused login again would lock the account.
                if (answer == Answer.DENIED || answer == Answer.LOGIN_TYPE) refused[nvr] = answer
                main.post {
                    if (mine != turn || !visible) return@post
                    when (answer) {
                        Answer.OK -> { path = found; play() }
                        Answer.DENIED, Answer.LOGIN_TYPE -> state(reason(answer))
                        else -> retry(reason(answer))
                    }
                }
            }
        }
    }

    private fun stateText(state: Int, seconds: Int?) = if (seconds == null) getString(state) else getString(R.string.try_again_in, getString(state), seconds)

    private fun reason(answer: Answer) = when (answer) {
        Answer.DENIED -> R.string.nvr_denied
        Answer.LOGIN_TYPE -> R.string.nvr_login_type
        Answer.UNREACHABLE -> R.string.nvr_unreachable
        else -> R.string.no_picture
    }

    // --- remote

    @Suppress("OVERRIDE_DEPRECATION")
    @SuppressLint("GestureBackNavigation")
    override fun onBackPressed() = panel?.close() ?: closeOpened() ?: finish()

    @SuppressLint("GestureBackNavigation")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (panel != null || cameras.isEmpty()) return super.dispatchKeyEvent(event)
        if (onCameraButton(event)) return true
        if (bar.isOpen) bar.open()
        fun step(by: Int): () -> Unit = { go(turn(at, by, round)) }
        // In MultiCam the arrows go from picture to picture. Up from the top row opens the choices.
        fun arrow(x: Int, y: Int): (() -> Unit)? = when {
            bar.isOpen -> if (y < 0) bar::close else null
            tiles.size > 1 -> neighbour(places(tiles.size), chosen, x, y).let { to -> if (to != null) ({ choose(to) }) else if (y < 0) bar::open else ({}) }
            y < 0 -> bar::open
            x != 0 -> step(x)
            else -> null
        }
        val run: (() -> Unit)? = if (moving) when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_RIGHT -> ({ moveChosen(1, 0) })
            KeyEvent.KEYCODE_DPAD_LEFT -> ({ moveChosen(-1, 0) })
            KeyEvent.KEYCODE_DPAD_DOWN -> ({ moveChosen(0, 1) })
            KeyEvent.KEYCODE_DPAD_UP -> ({ moveChosen(0, -1) })
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_MENU -> ({ move(false) })
            KeyEvent.KEYCODE_CHANNEL_UP -> step(1)
            KeyEvent.KEYCODE_CHANNEL_DOWN -> step(-1)
            else -> null
        } else when (event.keyCode) {
            KeyEvent.KEYCODE_CHANNEL_UP -> step(1)
            KeyEvent.KEYCODE_CHANNEL_DOWN -> step(-1)
            KeyEvent.KEYCODE_DPAD_RIGHT -> arrow(1, 0)
            KeyEvent.KEYCODE_DPAD_LEFT -> arrow(-1, 0)
            KeyEvent.KEYCODE_DPAD_UP -> arrow(0, -1)
            KeyEvent.KEYCODE_DPAD_DOWN -> arrow(0, 1)
            KeyEvent.KEYCODE_MENU -> if (bar.isOpen) bar::close else bar::open
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (opening) ({}) else if (bar.isOpen) null else if (tiles.size > 1) ::openChosen else bar::open
            KeyEvent.KEYCODE_BACK -> if (bar.isOpen || closing) bar::close else null
            else -> null
        }
        if (run == null) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            opening = event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || event.keyCode == KeyEvent.KEYCODE_ENTER
            closing = event.keyCode == KeyEvent.KEYCODE_BACK
            run()
        }
        if (event.action == KeyEvent.ACTION_UP) { opening = false; closing = false }
        return true
    }

    /** Buttons that show cameras go straight to the other view, also when they are for the home screen only. */
    private fun onCameraButton(event: KeyEvent): Boolean {
        val id = Buttons.idOf(event)
        val button = buttons.find(id)?.takeIf { it.press is Job.Cameras || it.hold is Job.Cameras } ?: return false
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) presses.down(id, event.eventTime)
        if (event.action == KeyEvent.ACTION_UP) {
            val job = when (presses.up(id, event.eventTime)) { null -> null; Press.SHORT -> button.press; Press.LONG -> button.hold ?: button.press }
            if (job is Job.Cameras) { wanted = job.numbers; showWanted() }
        }
        return true
    }

    /** True until OK or Back is let go, so one press does not also choose something or leave. */
    private var opening = false
    private var closing = false

    /** The camera's name and state, and when open the list of cameras. */
    private inner class Bar : StageView(this) {
        private val title = TextView(context).apply { style(44f, Color.WHITE, CLEAN) }
        private val note = TextView(context).apply { style(28f, Color.WHITE, CLEAN); alpha = .85f; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        private val list = LinearLayout(context).apply { setPadding(76, 0, 76, 0) }
        private val pills = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; isFocusable = false; clipToPadding = false; addView(list); visibility = View.GONE }
        private val hide = Runnable { close(); visibility = View.INVISIBLE }
        val isOpen get() = pills.visibility == View.VISIBLE

        init {
            stage.addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.BOTTOM
                background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(0xE6000000.toInt(), 0x99000000.toInt(), 0))
                setPadding(0, 0, 0, 54)
                addView(title, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = 96 })
                addView(note, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = 96; topMargin = 12; bottomMargin = 28 })
                addView(pills)
            }, params(Box(0f, 700f, 1920f, 380f)))
        }

        /** Best done while looking at the picture, because then it is clear which camera it is. */
        private fun nameThis() = cameras[at].number.let { number ->
            askText(this@CameraActivity, R.string.camera_name, cameraNames(context)[number], NAME) {
                nameCamera(context, number, it)
                title.text = cameraName(context, listOf(number))
                close()
            }
        }

        /** In MultiCam how many pictures to show and which, otherwise the cameras. Returns the one in use. */
        private fun fill(): View? {
            list.removeAllViews()
            if (tiles.size > 1) {
                val counts = (2..minOf(Job.MOST, single.size)).associateWith { n -> pill("$n", getString(R.string.multicam_count, n), MosaicIcon(n)) { changeCount(n) } }
                pill(getString(R.string.multicam_choose)) { chooseMulti(tiles.map { it.camera.number }) }
                pill(getString(R.string.multicam_move)) { move(true) }
                return counts[tiles.size]
            }
            val all = cameras.mapIndexed { i, camera -> pill(name(camera)) { go(i) } }
            if (round > cameras.size) pill(getString(R.string.several_cameras)) { go(cameras.size) }
            pill(getString(R.string.name_camera), run = ::nameThis)
            pill(getString(R.string.nvr_setup)) { search() }
            return all[at]
        }

        private fun pill(name: String, about: String = name, icon: MosaicIcon? = null, run: () -> Unit): View = TextView(context).apply {
            text = name
            contentDescription = about
            gravity = Gravity.CENTER_VERTICAL
            compoundDrawablePadding = 20
            setCompoundDrawables(icon, null, null, null)
            style(30f, Color.WHITE, CLEAN)
            setPadding(36, 22, 36, 22)
            isFocusable = true
            defaultFocusHighlightEnabled = false
            fun paint(on: Boolean) {
                background = GradientDrawable().apply { cornerRadius = 40f; setColor(if (on) Color.WHITE else 0x33FFFFFF) }
                setTextColor(if (on) Color.BLACK else Color.WHITE)
                icon?.color(if (on) Color.BLACK else Color.WHITE)
            }
            paint(false)
            setOnFocusChangeListener { _, on -> paint(on) }
            setOnClickListener { run() }
            list.addView(this, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = 10; rightMargin = 10 })
        }

        fun status(name: String, state: Int, seconds: Int? = null) {
            title.text = name
            note.text = stateText(state, seconds)
            visibility = View.VISIBLE
            main.removeCallbacks(hide)
            // While there is no picture, the reason stays.
            if (state == R.string.live) main.postDelayed(hide, SHOW_MS)
        }

        /** Every picture of a group has its own label, so this stays away until it is opened. */
        fun group() {
            title.text = getString(R.string.several_cameras)
            note.text = getString(R.string.multicam_how)
            close()
        }

        fun open() {
            visibility = View.VISIBLE
            if (!isOpen) { pills.visibility = View.VISIBLE; fill()?.requestFocus() }
            main.removeCallbacks(hide)
            main.postDelayed(hide, SHOW_MS)
        }

        fun close() {
            pills.visibility = View.GONE
            // The reason why there is no picture stays.
            main.removeCallbacks(hide)
            if (tiles.all { it.small || it.hasPicture }) visibility = View.INVISIBLE
        }
    }

    // --- setup

    private fun show(new: SetupView?) {
        panel?.closeKeyboard()
        panel?.let(root::removeView)
        panel = new?.also { root.addView(it); it.focusRow(0) }
        bar.close()
        if (new != null) { stop(); bar.visibility = View.INVISIBLE }
    }

    private fun page(title: String, note: Int, rows: List<Row>, fields: List<Field> = emptyList(), problem: Int? = null, busy: Boolean = false, done: Int = 0, back: () -> Unit) =
        page(title, getString(note), rows, fields, problem, busy, done, back)

    private fun page(title: String, note: String, rows: List<Row>, fields: List<Field> = emptyList(), problem: Int? = null, busy: Boolean = false, done: Int = 0, back: () -> Unit) =
        SetupView(this, title, note, problem?.let(::getString), busy, fields, rows, done, back).also(::show)

    /** Back from the first setup screen: to the cameras, or out when there are none yet or Settings asked. */
    private fun leaveSetup() {
        if (settingUp || cameras.isEmpty()) return finish()
        show(null)
        // The one that was shown may have been removed.
        if (tiles.all { it.nvr in nvrs }) start() else showWanted()
    }

    /** What the last search found, so that Back from the login does not search again. */
    private var found = emptyList<Device>()

    private fun search() {
        found = emptyList()
        list(R.string.nvr_searching, busy = true)
        val mine = panel
        worker.execute {
            val new = discover(this)
            main.post { if (panel === mine && !isDestroyed) { found = new; list() } }
        }
    }

    private fun list(note: Int = if (found.isEmpty()) R.string.nvr_none else R.string.nvr_choose, busy: Boolean = false) {
        val again = Row(getString(R.string.nvr_search_again)) { search() }
        page(getString(R.string.nvr_find), note, nvrs.map { nvr ->
            Row(nvr.name.ifEmpty { nvr.host }, getString(R.string.nvr_added, nvr.host, nvr.cameras.joinToString(", ", transform = ::name))) {
                login(forms.getOrPut("${nvr.host}:${nvr.port}") { Form(nvr.host, nvr.name.ifEmpty { null }, "${nvr.port}", user = nvr.user) })
            }
        } + found.filter { device -> nvrs.none { it.host == device.host } }.map { device ->
            Row(device.name, getString(if (device.isRecorder) R.string.nvr_is_recorder else R.string.nvr_is_camera, device.host)) { login(forms.getOrPut(device.host) { Form(device.host, device.name) }) }
        } + listOfNotNull(
            Row(getString(R.string.nvr_by_hand), getString(R.string.nvr_by_hand_hint)) { forms.getOrPut("") { Form("") }.let { address(it, type = it.host.isEmpty(), back = ::list) } },
            again.takeUnless { busy },
        ), busy = busy, back = ::leaveSetup)
    }

    /** What was typed so far. It lives only while this screen is open. */
    private class Form(var host: String, var name: String? = null, var port: String = "554", var count: String = "8", var user: String = "admin", var password: String = "", var visible: Boolean = false)

    /** By the address that was found, or "" for the one entered by hand. So going back and forth loses nothing. */
    private val forms = mutableMapOf<String, Form>()

    /** Where the recorder is. */
    private fun address(form: Form, problem: Int? = null, at: Int = 0, type: Boolean = false, back: () -> Unit) {
        val number = InputType.TYPE_CLASS_NUMBER
        fun next() {
            val wrong = when {
                !isAddress(form.host) -> 0 to R.string.nvr_bad_address
                form.port.toIntOrNull() !in 1..65535 -> 1 to R.string.nvr_bad_port
                form.count.toIntOrNull() !in 1..64 -> 2 to R.string.nvr_bad_count
                else -> return login(form)
            }
            address(form, wrong.second, wrong.first, back = back)
        }
        page(getString(R.string.nvr_where), R.string.nvr_where_note, listOf(Row(getString(R.string.nvr_next)) { next() }), listOf(
            Field(getString(R.string.nvr_address), form.host, 100, PLAIN_TEXT or InputType.TYPE_TEXT_VARIATION_URI) { form.host = it.trim(); form.name = null },
            Field(getString(R.string.nvr_port), form.port, 5, number) { form.port = it },
            Field(getString(R.string.nvr_count), form.count, 2, number) { form.count = it },
        ), problem, back = back).focusField(at, type)
    }

    /** The saved one that this form is about. */
    private fun saved(form: Form) = nvrs.find { it.host == form.host && "${it.port}" == form.port }

    private fun remove(nvr: Nvr, back: () -> Unit) {
        page(getString(R.string.nvr_remove_this, nvr.name.ifEmpty { nvr.host }), R.string.nvr_remove_note, listOf(
            Row(getString(R.string.nvr_remove)) { keep(nvrs - nvr); forms.clear(); list() },
            Row(getString(R.string.nvr_cancel)) { back() },
        ), back = back)
    }

    private fun keep(all: List<Nvr>) {
        try { store.save(all) } catch (e: Exception) { Log.w("TellySkin", "Cannot save the cameras: ${e.javaClass.simpleName}") }
        use(all)
        keepNames(this, cameras.map { it.number }.toSet())
    }

    private fun login(form: Form, problem: Int? = null) {
        val page = page(getString(R.string.nvr_login, form.name ?: form.host), R.string.nvr_login_note, listOfNotNull(
            Row(getString(if (form.visible) R.string.nvr_hide_password else R.string.nvr_show_password)) { form.visible = !form.visible; login(form); panel?.focusRow(0) },
            Row(getString(R.string.nvr_connect)) {
                when {
                    form.user.isEmpty() -> { login(form, R.string.nvr_no_user); panel?.focusField(0, type = false) }
                    form.password.isEmpty() -> login(form, R.string.nvr_no_password)
                    else -> connect(form)
                }
            },
            Row(getString(R.string.nvr_more), getString(R.string.nvr_more_hint, form.host, form.port, form.count)) { address(form) { login(form) } },
            saved(form)?.let { nvr -> Row(getString(R.string.nvr_remove), nvr.cameras.joinToString(", ", transform = ::name)) { remove(nvr) { login(form) } } },
        ), listOf(
            Field(getString(R.string.nvr_user), form.user, 64, PLAIN_TEXT) { form.user = it.trim() },
            Field(getString(R.string.nvr_password), form.password, 64, PLAIN_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, hidden = !form.visible) { form.password = it },
        ), problem, done = 1, back = ::list)
        // A message must be readable first, so then the keyboard waits for OK.
        page.focusField(1, type = form.password.isEmpty() && problem == null)
    }

    private fun connect(form: Form) {
        val port = form.port.toInt()
        page(getString(R.string.nvr_login, form.name ?: form.host), R.string.nvr_connecting, listOf(Row(getString(R.string.nvr_cancel)) { login(form) }), busy = true) { login(form) }
        val mine = panel
        val device = found.find { it.host == form.host }
        val service = device?.service
        worker.execute {
            val (answer, new) = lookUp(Nvr(form.host, port, form.user, form.password, emptyList(), form.name.orEmpty()), form.count.toInt(), service?.let(::listOf) ?: usualServices(form.host))
            main.post {
                if (panel !== mine || isDestroyed) return@post
                if (answer != Answer.OK) return@post login(form, when (answer) { Answer.MISSING -> R.string.nvr_empty; Answer.DENIED -> R.string.nvr_denied_check; else -> reason(answer) })
                val old = saved(form) ?: nvrs.find { it.host == new.host && it.port == new.port }
                val others = nvrs - setOfNotNull(old)
                val added = numbered(new.cameras, old?.cameras.orEmpty(), others.flatMap { it.cameras }.map { it.number }.toSet())
                if (added.isEmpty()) return@post login(form, R.string.nvr_full)
                keep(others + Nvr(new.host, new.port, new.user, new.password, added, new.name))
                // "Tapo C200" says more than "Camera 7". A recorder's cameras have only their numbers.
                if (device?.isRecorder == false) added.forEachIndexed { i, camera -> if (camera.number !in cameraNames(this)) nameCamera(this, camera.number, if (added.size == 1) device.name else "${device.name} ${i + 1}") }
                settingUp = false
                wanted = listOf(added[0].number)
                watch(nvrs)
            }
        }
    }

    companion object {
        private const val STUCK_MS = 10_000L
        /** The longest name of a camera. */
        const val NAME = 24
        private const val SHOW_MS = 5_000L
        private val NEXT = Any()
        private const val MOVING = 0xFFFFC107.toInt()
        private const val VIEW = "view"
        private const val BUTTONS = "buttons"
        private const val SETUP = "setup"
        private const val PLAIN_TEXT = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS

        /** Opens the cameras of [view], or the default view. With [setup] it asks for the recorder first. This screen has its own process, so it gets the changed buttons along. */
        fun intent(context: Context, view: Job.Cameras? = null, setup: Boolean = false) = Intent(context, CameraActivity::class.java).putExtra(VIEW, view?.text).putExtra(SETUP, setup)
            .putExtra(BUTTONS, context.getSharedPreferences("buttons", Context.MODE_PRIVATE).getString("buttons", ""))
    }
}

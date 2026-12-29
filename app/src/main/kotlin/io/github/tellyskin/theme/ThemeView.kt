package io.github.tellyskin.theme

import android.animation.ArgbEvaluator
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextClock
import android.widget.TextView
import io.github.tellyskin.home.AppColor
import io.github.tellyskin.home.HomeItem
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

/** How much a theme may move. Slower TVs start at LIGHT; "remove animations" in Android gives STILL. */
enum class Motion { FULL, LIGHT, STILL }

/**
 * Draws one theme with ordinary Android views. Everything is placed on a 1920x1080 stage, which is
 * then scaled to the screen. [pictures] comes from [loadPictures], away from the main thread.
 */
@SuppressLint("ViewConstructor")
class ThemeView(
    context: Context,
    private val theme: ThemeSpec,
    fontName: String,
    private val pictures: Map<String, Bitmap>,
    private val items: List<HomeItem>,
    private val motion: Motion,
    start: Int,
    private val onOpen: (HomeItem) -> Unit,
    private val onHold: (HomeItem) -> Unit,
    private val onLeaveUp: () -> Unit,
    private val onLeaveDown: () -> Unit,
) : StageView(context) {
    var selected = start.coerceIn(0, maxOf(items.size - 1, 0))
        private set

    private val font = context.typeface(fontName)
    private val apps = theme.layers.first { it is Layer.Apps } as Layer.Apps
    private val ringWidth = apps.focus.ringWidth?.toInt() ?: if (apps.layout == "grid") 9 else 4
    private val focusables = mutableListOf<View>()
    private val names = mutableListOf<View>()
    private val glows = mutableListOf<View>()
    private val deep = mutableListOf<Pair<View, Layer.Image>>()
    /** Lights in the selected app's colour. */
    private val lights = mutableListOf<SoftLight>()
    private val followers = mutableListOf<View>()
    private val labels = mutableListOf<TextView>()
    /** Large pictures of the selected app: for each layer one of every app. */
    private val large = mutableListOf<List<View>>()
    private val mirrors = mutableListOf<View>()
    private var halo: View? = null
    private var dots: DotsView? = null
    private val tinted = mutableListOf<Pair<ImageView, Tint>>()
    private val sweeps = mutableListOf<Pair<View, Float>>()
    /** Where the apps' views were put. Every move starts from here. */
    private val base = Layouts.place(apps, items.size, -1)
    private var bar: View? = null
    /** False while the remote is on Inputs or Settings, so only one thing looks selected. */
    private var active = true
    private val endless = mutableListOf<ObjectAnimator>()
    private var shownColor = colorOf(selected)
    private var tinting: ValueAnimator? = null

    init {
        for (layer in theme.layers) when (layer) {
            is Layer.Image -> addImage(layer)
            is Layer.Shade -> stage.addView(View(context).apply { background = gradient(layer) }, params(layer.box ?: FULL_SCREEN))
            is Layer.Clock -> addClock(layer)
            is Layer.Particles -> if (motion == Motion.FULL) addParticles(layer)
            is Layer.Glow -> addGlow(layer)
            is Layer.Name -> addName(layer)
            is Layer.Selected -> large += items.map { item ->
                tile(item, layer.box.w, layer.box.h, layer.corner).also { it.alpha = 0f; stage.addView(it, params(layer.box)) }
            }
            is Layer.Apps -> when (layer.layout) {
                "title" -> addTitle()
                "list", "scale" -> addNames()
                "hanging" -> addTags()
                "dots" -> addDots()
                else -> addTiles()
            }
        }
        tint(shownColor)
        show(animate = false)
    }

    fun focusSelected() = focusables.getOrNull(selected)?.requestFocus() ?: false

    /** Leaves and embers stand still behind Settings and menus, so a slow TV does not draw them for nothing. */
    fun rest(on: Boolean) = endless.forEach { if (on) it.pause() else it.resume() }

    /** For the screensaver: moves the pictures without end, so slowly that it is hardly seen. */
    fun drift() {
        val turning = deep.filter { it.second.spin != 0f }
        for ((view, _) in turning) endless += ObjectAnimator.ofFloat(view, ROTATION, 0f, 360f).apply { duration = 360_000 }
        if (turning.isEmpty()) for ((view, move) in deep) {
            // The first drawing sets the size once more a moment later, unless it is stopped.
            view.animate().cancel()
            view.scaleX = 1.06f
            view.scaleY = 1.06f
            val far = (if (move.depth < 0) -1 else 1) * view.layoutParams.width * .028f
            endless += ObjectAnimator.ofFloat(view, TRANSLATION_X, -far, far).apply { duration = 90_000; repeatMode = ValueAnimator.REVERSE }
        }
        endless.forEach { it.interpolator = LinearInterpolator(); it.repeatCount = ValueAnimator.INFINITE; it.start() }
    }

    /** Gives the lights and pictures that follow an app this colour instead. */
    fun light(color: Int) = tint(color)

    /** The lowest picture when it is solid and always covers the whole stage, so nothing below it can be seen. */
    private fun solidPicture() = (theme.layers.first() as? Layer.Image)
        ?.takeIf { (it.box == null || it.box == FULL_SCREEN) && it.spin == 0f && it.stretch >= 0f && pictures[it.src]?.hasAlpha() == false }
        ?.let { (stage.getChildAt(0) as ImageView).drawable as? BitmapDrawable }

    /** Every time the whole screen is painted counts on a slow TV, so there is no black below a picture that hides it. */
    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
        super.onSizeChanged(w, h, oldW, oldH)
        val solid = solidPicture()?.takeIf { w * SCREEN_H == h * SCREEN_W }
        solid?.paint?.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC)
        background = if (solid != null) null else ColorDrawable(Color.BLACK)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        endless.forEach { it.cancel() }
        tinting?.cancel()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val dir = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> Dir.LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> Dir.RIGHT
            KeyEvent.KEYCODE_DPAD_UP -> Dir.UP
            KeyEvent.KEYCODE_DPAD_DOWN -> Dir.DOWN
            else -> null
        }
        if (dir == null || items.isEmpty() || focusables.none { it.isFocused }) return super.dispatchKeyEvent(event)
        val to = Layouts.next(apps, items.size, selected, dir)
        if (event.action == KeyEvent.ACTION_DOWN) if (dir == Dir.DOWN && to == selected) { if (event.repeatCount == 0) onLeaveDown() } else if (to != null) focusables[to].requestFocus() else {
            active = false
            show(motion != Motion.STILL)
            onLeaveUp()
        }
        return true
    }

    private fun select(index: Int) {
        if (index == selected) return
        selected = index
        show(animate = motion != Motion.STILL)
        val from = shownColor
        val to = colorOf(index)
        tinting?.cancel()
        if (motion == Motion.STILL || tinted.isEmpty() && lights.isEmpty()) {
            tint(to)
            return
        }
        tinting = ValueAnimator.ofObject(ArgbEvaluator(), from, to).apply {
            duration = 500
            addUpdateListener { tint(it.animatedValue as Int) }
            start()
        }
    }

    private fun colorOf(index: Int) = items.getOrNull(index)?.color ?: theme.colors.accent

    private fun tint(color: Int) {
        shownColor = color
        // A list's bar and a scale's needle have the theme's colour, so the name on them can be read.
        if (apps.layout == "title") (bar?.background as? GradientDrawable)?.setColor(color)
        for (light in lights) light.color = color
        for ((view, tint) in tinted) {
            val c = when (tint) {
                Tint.App -> color
                Tint.App2 -> AppColor.second(color)
                is Tint.Fixed -> tint.color
            }
            view.setColorFilter(c, PorterDuff.Mode.MULTIPLY)
        }
    }

    /** Moves everything to where it belongs for the selected app. */
    private fun show(animate: Boolean) {
        fun View.go(x: Float = 0f, y: Float = 0f, scale: Float = 1f, alpha: Float = 1f, turn: Float = 0f, scaleX: Float = scale, slow: Int = apps.time, spring: Boolean = false) {
            val time = if (animate) slow.toLong() else 0L
            animate().translationX(x).translationY(y).scaleX(scaleX).scaleY(scale).alpha(alpha).rotation(turn)
                .setDuration(time).setInterpolator(if (spring) SPRING else EASE).start()
        }
        dots?.show(selected, active, animate)
        val slots = Layouts.place(apps, items.size, if (active || apps.layout in STAYS) selected else -1)
        slots.forEachIndexed { i, slot ->
            val on = i == selected
            val lit = on && active
            val color = (if (lit) apps.focus.color else null) ?: apps.color ?: theme.colors.text
            when (apps.layout) {
                "title" -> {
                    names[i].go(x = if (on) 0f else if (i < selected) -90f else 90f, alpha = slot.alpha)
                    (focusables[i] as TextView).setTextColor(if (on) theme.colors.text else theme.colors.text and 0xC0FFFFFF.toInt())
                }
                "dots" -> Unit
                "list", "scale" -> {
                    (focusables[i] as TextView).setTextColor(color)
                    val grow = if (lit) apps.focus.scale else 1f
                    if (apps.layout == "list") focusables[i].go(x = if (lit) 14f else 0f) else focusables[i].go(scale = grow)
                }
                "hanging" -> {
                    focusables[i].go(slot.x - base[i].x, slot.y - base[i].y, slot.scale, turn = slot.turn)
                    focusables[i].z = slot.z * 10
                    (focusables[i].background as GradientDrawable).setColor((if (lit) apps.focus.fill else null) ?: apps.fill ?: theme.colors.panel)
                    (names[i] as TextView).setTextColor(color)
                }
                else -> focusables[i].apply {
                    val named = apps.show == "name-then-banner"
                    go(slot.x - base[i].x, slot.y - base[i].y, slot.scale, if (named && !lit) 0f else slot.alpha, slot.turn, spring = apps.spring)
                    z = slot.z * 10
                    foreground = if (lit) (if (apps.focus.appRing) appRing(colorOf(i)) else apps.focus.ring?.let(::ring)) else apps.fill?.let(::ring) ?: GradientDrawable().apply { setColor((apps.dim * 255).roundToInt() shl 24) }
                    if (named) names[i].go(alpha = if (lit) 0f else 1f)
                    else names.getOrNull(i)?.go(alpha = if (!on) 0f else if (active) 1f else .55f)
                    mirrors.getOrNull(i)?.go(slot.x - base[i].x, slot.h * (slot.scale - 1) / 2, -slot.scale, scaleX = slot.scale, spring = apps.spring)
                    glows.getOrNull(i)?.go(scaleX = glowWidth(base[i]), alpha = if (lit) 1f else 0f)
                }
            }
        }
        slots.getOrNull(selected)?.let { s ->
            val cx = s.x + s.w / 2
            halo?.go(cx - HALO / 2, s.y + s.h / 2 - HALO / 2, s.h * s.scale * 2.2f / HALO, if (active) 1f else 0f, scaleX = s.w * s.scale * 1.7f / HALO)
            for (view in followers) view.animate().translationX(cx - SCREEN_W / 2).setDuration(if (animate) 600 else 0).setInterpolator(EASE).start()
        }
        for (label in labels) items.getOrNull(selected)?.label?.let { name ->
            if (label.text == name) return@let
            label.text = name
            if (animate) { label.alpha = 0f; label.go() }
        }
        for (pictures in large) pictures.forEachIndexed { i, view -> view.go(scale = if (i == selected) 1f else .8f, alpha = if (i == selected) 1f else 0f) }
        when (apps.layout) {
            "list" -> bar?.go(y = selected * base[0].h, alpha = if (active) 1f else .35f)
            "scale" -> bar?.go(x = selected * base[0].w, alpha = if (active) 1f else .35f)
            else -> bar?.go(x = selected * tabWidth())
        }
        for ((sweep, width) in sweeps) sweep.animate().translationX((selected / maxOf(items.size - 1f, 1f) - .5f) * width).setDuration(if (animate) 700 else 0).setInterpolator(EASE).start()
        if (motion == Motion.FULL) for ((view, move) in deep) {
            val step = selected - (items.size - 1) / 2f
            // Turning needs no spare room, because such a picture never fills the screen.
            val room = if (move.spin != 0f) 1f else maxOf(roomFor(move.depth, SCREEN_W), roomFor(move.depthY, SCREEN_H))
            view.go(-move.depth * step, -move.depthY * step, room * (1 + move.stretch * (selected % 2)), turn = move.spin * selected, scaleX = room, slow = move.time)
        }
    }

    // --- layers

    private fun addImage(layer: Layer.Image) {
        val view = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageBitmap(pictures[layer.src])
        }
        stage.addView(view, params(layer.box ?: FULL_SCREEN))
        if (layer.sweep && motion == Motion.FULL) pictures[layer.src]?.let { val box = layer.box ?: FULL_SCREEN; stage.addView(Sweep(it, box.w), params(box)) }
        layer.tint?.let { tinted += view to it }
        layer.pivot?.let { (x, y) -> view.pivotX = x - (layer.box?.x ?: 0f); view.pivotY = y - (layer.box?.y ?: 0f) }
        if (layer.depth != 0f || layer.depthY != 0f || layer.spin != 0f || layer.stretch != 0f) deep += view to layer
    }

    /** Enlarges a moving picture just enough that its edges never show. */
    private fun roomFor(depth: Float, screen: Int) = 1 + abs(depth) * maxOf(items.size - 1, 0) / screen

    /** A circle stretched to its box, so the light fades out before every edge. */
    private fun addLight(box: Box, light: SoftLight) = View(context).apply {
        background = light
        scaleX = box.w / HALO
        scaleY = box.h / HALO
        stage.addView(this, params(Box(box.x + (box.w - HALO) / 2, box.y + (box.h - HALO) / 2, HALO, HALO)))
    }

    private fun addGlow(layer: Layer.Glow) {
        val light = SoftLight(layer.color ?: shownColor, layer.strength)
        val view = addLight(layer.box, light)
        if (layer.color == null) lights += light
        if (layer.follow) followers += view
    }

    private fun addName(layer: Layer.Name) {
        labels += TextView(context).apply {
            style(layer.size, layer.color ?: theme.colors.text, font)
            gravity = Gravity.CENTER_VERTICAL or when (layer.align) { "center" -> Gravity.CENTER_HORIZONTAL; "right" -> Gravity.RIGHT; else -> Gravity.LEFT }
            letterSpacing = -.02f
            setShadowLayer(layer.size * .3f, 0f, 0f, 0xB0000000.toInt())
            fit(layer.size)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            stage.addView(this, params(layer.box))
        }
    }

    private fun addClock(layer: Layer.Clock) {
        val color = layer.color ?: theme.colors.text
        fun clock(h12: String, h24: String, size: Float, color: Int) = TextClock(context).apply {
            format12Hour = h12
            format24Hour = h24
            style(size, color, font)
            maxLines = 1
            fontFeatureSettings = "tnum"
            letterSpacing = if (size > 60) -.04f else 0f
        }
        val middle = layer.align == "center"
        val group = FrameLayout(context).apply {
            clipChildren = false
            clipToPadding = false
            if (layer.background != null) { setBackgroundColor(layer.background); setPadding(28, 18, 28, 20) }
        }
        // Fonts leave different room above and below their letters. This gives them all the same place as the clean font.
        fun place(view: TextView, x: Float, y: Float, width: Int = LayoutParams.WRAP_CONTENT) = LayoutParams(width, LayoutParams.WRAP_CONTENT).apply {
            if (middle && x == 0f) gravity = Gravity.CENTER_HORIZONTAL
            val metrics = view.paint.fontMetrics
            val up = view.textSize * .927f + metrics.ascent
            leftMargin = x.toInt()
            topMargin = (y + up).roundToInt()
            bottomMargin = (view.textSize * 1.172f - up - (metrics.descent - metrics.ascent)).roundToInt()
        }
        fun add(view: TextView, x: Float = 0f, y: Float = 0f, width: Int = LayoutParams.WRAP_CONTENT) = group.addView(view, place(view, x, y, width))
        if (layer.gap > 0) {
            // The hour ends where the gap begins, with one digit or two.
            val hour = layer.size * 1.2f
            // A wide or tall font gets smaller, so no digit is lost or runs into the date.
            val paint = Paint().apply { typeface = font; textSize = layer.size; fontFeatureSettings = "tnum" }
            val digit = Rect().also { paint.getTextBounds("0", 0, 1, it) }
            val size = layer.size * minOf(1f, hour / paint.measureText("00"), layer.size * .76f / digit.height())
            val y = (layer.size - size) / 2
            add(clock("h", "H", size, color).apply { gravity = Gravity.END }, y = y, width = hour.toInt())
            add(clock("mm", "mm", size, color), hour + layer.gap, y)
        } else add(clock("h:mm", "H:mm", layer.size, color))
        if (layer.date) {
            val date = clock("EEEE, d MMMM", "EEEE, d MMMM", layer.dateSize, layer.dateColor ?: color)
            val at = layer.dateAt
            if (at == null) add(date, y = layer.size + 10)
            else stage.addView(date, place(date, at[0], at[1]))
        }
        stage.addView(group, LayoutParams(if (middle) SCREEN_W else LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { leftMargin = layer.x.toInt() - if (middle) SCREEN_W / 2 else 0; topMargin = layer.y.toInt() })
        if (layer.depth != 0f) deep += group to Layer.Image("", layer.depth)
    }

    private fun addParticles(layer: Layer.Particles) {
        val random = Random(layer.src.hashCode())
        repeat(layer.count) {
            val size = random.nextInt(24, 72)
            val view = ImageView(context).apply { setImageBitmap(pictures[layer.src]); alpha = .4f + random.nextFloat() * .5f }
            stage.addView(view, LayoutParams(size, size).apply { leftMargin = random.nextInt(SCREEN_W) })
            val (from, to) = if (layer.move == "rise") SCREEN_H + 80f to -80f else -80f to SCREEN_H + 80f
            endless += ObjectAnimator.ofFloat(view, if (layer.move == "drift") TRANSLATION_X else TRANSLATION_Y, from, to).apply {
                duration = random.nextLong(9_000, 20_000)
                interpolator = LinearInterpolator()
                repeatCount = ValueAnimator.INFINITE
                start()
                currentPlayTime = random.nextLong(duration)
            }
        }
    }

    // --- apps

    private fun View.asButton(index: Int) {
        val item = items[index]
        isFocusable = true
        defaultFocusHighlightEnabled = false
        contentDescription = item.label
        setOnFocusChangeListener { _, has ->
            if (has && !active) { active = true; show(motion != Motion.STILL) }
            if (has) select(index)
        }
        setOnClickListener { onOpen(item) }
        setOnLongClickListener { onHold(item); true }
        focusables += this
    }

    private fun glowWidth(s: Slot) = s.w * 1.2f / 140

    private fun tile(item: HomeItem, w: Float, h: Float, corner: Float = apps.corner) =
        TileView(context, item, w, h, corner, font, theme.colors.text, apps.show == "name", apps.plate?.let(pictures::get))

    /** Tiles with the apps' own pictures: row, grid, wheel, mosaic and strip. */
    private fun addTiles() {
        val slots = base
        if (slots.isNotEmpty()) apps.shelf?.let { shelf ->
            stage.addView(View(context).apply {
                background = GradientDrawable().apply { setColor(shelf.fill); cornerRadius = shelf.corner; shelf.line?.let { setStroke(1, it) } }
            }, params(Layouts.shelf(shelf, slots)))
        }
        if (apps.focus.halo) halo = SoftLight(shownColor, .8f).let { lights += it; addLight(Box(0f, 0f, HALO, HALO), it) }
        if (apps.reflect) slots.forEachIndexed { i, s -> mirrors += tile(items[i], s.w, s.h).also { stage.addView(it, params(Box(s.x, s.y + s.h + 8, s.w, s.h))) } }
        if (apps.layout == "row" && apps.show == "banner" && !apps.focus.halo) slots.forEachIndexed { i, s ->
            glows += View(context).apply {
                background = GradientDrawable().apply {
                    gradientType = GradientDrawable.RADIAL_GRADIENT
                    gradientRadius = 70f
                    colors = intArrayOf(colorOf(i) and 0xD0FFFFFF.toInt(), colorOf(i) and 0x00FFFFFF)
                }
                // A circle stretched sideways, so the light fades out before every edge.
                scaleX = glowWidth(s)
                stage.addView(this, params(Box(s.x + s.w / 2 - 70, s.y + s.h * .75f, 140f, 140f)))
            }
        }
        slots.forEachIndexed { i, s ->
            val tile = tile(items[i], s.w, s.h).apply {
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
                asButton(i)
            }
            stage.addView(tile, params(Box(s.x, s.y, s.w, s.h)))
        }
        val named = apps.show == "name-then-banner"
        if (named || apps.layout == "row" && theme.layers.none { it is Layer.Name }) slots.forEachIndexed { i, s ->
            names += TextView(context).apply {
                text = items[i].label
                style(if (named) apps.size else 32f, apps.color ?: theme.colors.text, font)
                gravity = Gravity.CENTER
                fit(if (named) apps.size else 32f)
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                stage.addView(this, params(if (named) Box(s.x, s.y, s.w, s.h) else Box(s.x - 40, s.y + s.h + 30, s.w + 80, 44f)))
            }
        }
    }

    /** The lamps draw everything. The apps themselves are clear buttons, so the remote and screen readers find them. */
    private fun addDots() {
        dots = DotsView(context, items, theme.colors.accent, motion != Motion.STILL).also { stage.addView(it, params(FULL_SCREEN)) }
        base.forEachIndexed { i, s -> stage.addView(View(context).apply { asButton(i) }, params(s.run { Box(x, y, w, h) })) }
    }

    /** Names in a line, with a bar or a needle that moves to the selected one. */
    private fun addNames() {
        val list = apps.layout == "list"
        val first = base.firstOrNull() ?: return
        val mark = apps.focus.fill ?: theme.colors.accent
        if (!list) stage.addView(Lines(apps.fill ?: theme.colors.text, 3f) { paint ->
            val step = apps.box.w / 60
            for (k in 0..60) drawLine(apps.box.x + k * step, apps.box.y + 34, apps.box.x + k * step, apps.box.y + if (k % 10 == 5) 68f else 50f, paint)
        }, params(FULL_SCREEN))
        bar = View(context).apply {
            background = GradientDrawable().apply { setColor(mark); if (!list) cornerRadius = 4f }
            stage.addView(this, params(if (list) Box(first.x, first.y, first.w, first.h) else Box(first.x + first.w / 2 - 4, first.y, 8f, 80f)))
        }
        base.forEachIndexed { i, s ->
            stage.addView(TextView(context).apply {
                text = items[i].label
                style(apps.size, theme.colors.text, font)
                gravity = if (list) Gravity.CENTER_VERTICAL else Gravity.CENTER
                if (list) setPadding(28, 0, 14, 0) else setPadding(12, 0, 12, 0)
                fit(apps.size)
                asButton(i)
            }, params(if (list) Box(s.x, s.y, s.w, s.h) else Box(s.x, s.y + 82, s.w, s.h - 82)))
        }
    }

    /** Paper tags on a rope, with the names written downwards. */
    private fun addTags() {
        val rope = apps.rope ?: theme.colors.text
        stage.addView(Lines(rope, 7f) { paint ->
            // The rope runs on past the tags on both sides.
            val from = apps.box.x - apps.box.w / 4
            for (k in 0 until 60) {
                val step = apps.box.w * 1.5f / 60
                drawLine(from + k * step, Layouts.rope(apps, from + k * step), from + (k + 1) * step, Layouts.rope(apps, from + (k + 1) * step), paint)
            }
        }, params(FULL_SCREEN))
        base.forEachIndexed { i, s ->
            val tag = FrameLayout(context).apply {
                // It swings from the rope. The clear strip above the paper is where its string is.
                pivotX = s.w / 2
                pivotY = 0f
                background = GradientDrawable()
                val name = TextView(context).apply {
                    text = items[i].label
                    style(apps.size, theme.colors.text, font)
                    gravity = Gravity.CENTER
                    fit(apps.size)
                    rotation = 90f
                    importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                }
                names += name
                val long = (s.h - STRING - 70).toInt()
                addView(name, LayoutParams(long, s.w.toInt()).apply { leftMargin = (s.w / 2 - long / 2).toInt(); topMargin = (50 + long / 2 - s.w / 2).toInt() })
                clipChildren = false
                asButton(i)
            }
            stage.addView(tag, params(Box(s.x, s.y + STRING, s.w, s.h - STRING)))
            tag.foreground = Hole(rope)
        }
    }

    private fun tabWidth() = minOf(250f, apps.box.w / maxOf(items.size, 1))

    private fun addTitle() {
        Layouts.place(apps, items.size, selected).forEachIndexed { i, s ->
            names += TextView(context).apply {
                text = items[i].label
                style(apps.size, theme.colors.text, font)
                gravity = Gravity.CENTER_VERTICAL
                letterSpacing = -.015f
                maxLines = 1
                // Long names shrink to fit instead of being cut off.
                setAutoSizeTextTypeUniformWithConfiguration(40, apps.size.toInt(), 4, android.util.TypedValue.COMPLEX_UNIT_PX)
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                stage.addView(this, params(Box(s.x, s.y, s.w, s.h)))
            }
        }
        val top = apps.box.y + apps.box.h - 92
        bar = View(context).apply {
            background = GradientDrawable().apply { cornerRadius = 3f; setColor(theme.colors.accent) }
            stage.addView(this, params(Box(apps.box.x, top - 6, tabWidth() - 26, 6f)))
        }
        items.forEachIndexed { i, item ->
            stage.addView(TextView(context).apply {
                text = item.label
                style(34f, theme.colors.text, font)
                gravity = Gravity.CENTER_VERTICAL
                fit(34f)
                asButton(i)
            }, params(Box(apps.box.x + i * tabWidth(), top, tabWidth() - 14, 92f)))
        }
    }

    // --- helpers

    /** Draws a few lines on the stage's own coordinates. */
    private inner class Lines(color: Int, width: Float, private val draw: Canvas.(Paint) -> Unit) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; strokeWidth = width; strokeCap = Paint.Cap.ROUND }
        override fun onDraw(canvas: Canvas) = canvas.draw(paint)
    }

    /** The hole in a tag, and the string from there up to the rope. */
    private class Hole(color: Int) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; strokeWidth = 4f }
        override fun draw(canvas: Canvas) {
            val x = bounds.exactCenterX()
            canvas.drawLine(x, -STRING, x, 24f, paint)
            canvas.drawCircle(x, 24f, 7f, paint)
        }
        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(filter: ColorFilter?) = Unit
        @Deprecated("Needed below Android 10") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    /** A soft light that moves over a picture. It makes the picture brighter, so black and clear parts stay as they are. */
    private inner class Sweep(private val picture: Bitmap, width: Float) : FrameLayout(context) {
        private val over = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY) }
        private val add = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD) }
        private val area = Rect()
        init {
            val light = View(context).apply {
                background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(0x00FFFFFF, 0xB0FFFFFF.toInt(), 0x00FFFFFF))
                scaleX = .22f
            }
            addView(light)
            sweeps += light to width
        }
        override fun dispatchDraw(canvas: Canvas) {
            area.set(0, 0, width, height)
            val layer = canvas.saveLayer(null, add)
            super.dispatchDraw(canvas)
            canvas.drawBitmap(picture, null, area, over)
            canvas.restoreToCount(layer)
        }
    }

    private fun ring(color: Int, width: Int = ringWidth) = GradientDrawable().apply { cornerRadius = apps.corner; setStroke(width, color) }

    /** With a black line inside, because the tile often has the same colour as its ring. */
    private fun appRing(color: Int) = LayerDrawable(arrayOf(ring(Color.BLACK, ringWidth * 2), ring(color)))

    private fun gradient(layer: Layer.Shade) = GradientDrawable(
        when (layer.direction) {
            "up" -> GradientDrawable.Orientation.BOTTOM_TOP
            "left" -> GradientDrawable.Orientation.RIGHT_LEFT
            "right" -> GradientDrawable.Orientation.LEFT_RIGHT
            else -> GradientDrawable.Orientation.TOP_BOTTOM
        },
        intArrayOf(layer.from, layer.to),
        // Smoothing its steps takes a Fire TV Stick longer than drawing the picture below, which hides them.
    ).apply { setDither(false) }

    companion object {
        private val FULL_SCREEN = Box(0f, 0f, SCREEN_W.toFloat(), SCREEN_H.toFloat())
        private val EASE = PathInterpolator(.16f, 1f, .3f, 1f)
        private val SPRING = PathInterpolator(.2f, 1.3f, .4f, 1f)
        /** Layouts that keep showing the selected app while the remote is on Inputs or Settings. */
        private val STAYS = setOf("title", "strip")
        /** Lights are drawn this large and then stretched. */
        private const val HALO = 256f
        /** Between the rope and the paper of a tag. */
        private const val STRING = 40f

        /** Opens the theme's pictures. Throws OutOfMemoryError when the TV has no room for them. */
        fun loadPictures(theme: ThemeSpec, folder: File): Map<String, Bitmap> {
            // Hardware pictures live only in graphics memory, not twice.
            val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.HARDWARE }
            return theme.pictures.mapNotNull { src ->
                // A photo added on this TV has its whole path.
                BitmapFactory.decodeFile(folder.resolve(src).path, options)?.let { src to it }
            }.toMap()
        }
    }
}

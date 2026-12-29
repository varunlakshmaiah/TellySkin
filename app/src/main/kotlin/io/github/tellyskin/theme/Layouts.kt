package io.github.tellyskin.theme

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

enum class Dir { LEFT, RIGHT, UP, DOWN }

/** Where one app is drawn, on a 1920x1080 screen. Scaling and turning happen around its centre. */
data class Slot(
    val x: Float, val y: Float, val w: Float, val h: Float,
    val scale: Float = 1f, val alpha: Float = 1f, val z: Float = 0f, val turn: Float = 0f,
)

object Layouts {
    /** [selected] is -1 while the remote is somewhere else. */
    fun place(apps: Layer.Apps, count: Int, selected: Int): List<Slot> = if (count == 0) emptyList() else when (apps.layout) {
        "title" -> List(count) { i -> Slot(apps.box.x, apps.box.y, apps.box.w, apps.size * 1.25f, alpha = if (i == selected) 1f else 0f) }
        "list" -> apps.box.run { List(count) { i -> Slot(x, y + i * h / count, w, h / count) } }
        "scale", "dots" -> apps.box.run { List(count) { i -> Slot(x + i * w / count, y, w / count, h) } }
        "hanging" -> hanging(apps, count, selected)
        "grid" -> grid(apps, count, selected)
        "wheel" -> wheel(apps, count, selected)
        "mosaic" -> mosaic(apps, count, selected)
        "strip" -> strip(apps, count, maxOf(selected, 0))
        else -> row(apps, count, selected)
    }

    /** The app to select next, or null when the press leaves the apps. */
    fun next(apps: Layer.Apps, count: Int, selected: Int, key: Dir): Int? = when (apps.layout) {
        "grid", "mosaic" -> nearest(place(apps, count, -1), selected, key)
        "list", "wheel" -> when (key) {
            Dir.UP -> (selected - 1).takeIf { it >= 0 }
            Dir.DOWN -> minOf(selected + 1, count - 1)
            else -> selected
        }
        else -> when (key) {
            Dir.LEFT -> maxOf(selected - 1, 0)
            Dir.RIGHT -> minOf(selected + 1, count - 1)
            Dir.UP -> null
            Dir.DOWN -> selected
        }
    }

    private fun row(apps: Layer.Apps, count: Int, selected: Int): List<Slot> {
        val box = apps.box
        val w = minOf(box.h * 16 / 9, (box.w - apps.spacing * (count - 1)) / count)
        // A centred row keeps the shape of the tiles when there are many, and stands on the bottom of its box.
        val middle = apps.align == "center"
        val h = if (middle) w * 9 / 16 else box.h
        val left = if (middle) box.x + (box.w - count * w - (count - 1) * apps.spacing) / 2 else box.x
        val y = box.y + box.h - h
        return List(count) { i ->
            val x = left + i * (w + apps.spacing)
            if (i != selected) return@List Slot(x, y, w, h)
            val extra = w * (apps.focus.scale - 1) / 2
            val up = if (apps.reflect) h * (apps.focus.scale - 1) / 2 else apps.focus.lift
            Slot(x.coerceIn(extra, SCREEN_W - w - extra), y - up, w, h, apps.focus.scale, z = 1f)
        }
    }

    /** The first app takes four places. The others fill two lines beside it, and the last one an odd gap. */
    private fun mosaic(apps: Layer.Apps, count: Int, selected: Int): List<Slot> {
        val box = apps.box
        val gap = apps.spacing
        val columns = 2 + count / 2
        val w = (box.w - gap * (columns - 1)) / columns
        val h = minOf((box.h - gap) / 2, w * .75f)
        val top = box.y + box.h - 2 * h - gap
        return List(count) { i ->
            val k = i - 1
            val tall = i == 0 || i == count - 1 && k % 2 == 0
            Slot(if (i == 0) box.x else box.x + (2 + k / 2) * (w + gap), if (tall) top else top + k % 2 * (h + gap),
                if (i == 0) 2 * w + gap else w, if (tall) 2 * h + gap else h, if (i == selected) apps.focus.scale else 1f, z = if (i == selected) 1f else 0f)
        }
    }

    /** The selected app is a large card at the left. The next ones wait beside it, the earlier ones have gone out at the left. */
    private fun strip(apps: Layer.Apps, count: Int, selected: Int): List<Slot> {
        val h = apps.box.h
        val w = h * 16 / 9
        return List(count) { i ->
            val d = i - selected
            val scale = if (d == 0) 1f else SMALL
            val left = apps.box.x + if (d <= 0) d * w * 1.3f else w + apps.spacing * 4 / 3 + (d - 1) * (w * SMALL + apps.spacing)
            Slot(left - w * (1 - scale) / 2, apps.box.y + h * (1 - scale) / 2, w, h, scale, if (d < 0) 0f else 1f, if (d == 0) 1f else 0f)
        }
    }

    fun shelf(shelf: Shelf, slots: List<Slot>): Box {
        val x = slots.minOf { it.x } - shelf.pad
        val y = shelf.top ?: (slots.minOf { it.y } - shelf.pad)
        return Box(x, y, slots.maxOf { it.x + it.w } + shelf.pad - x, slots.maxOf { it.y + it.h } + shelf.pad - y)
    }

    /** How far the rope hangs down at [x]. It is lowest in the middle of the box. */
    fun rope(apps: Layer.Apps, x: Float): Float {
        val t = (x - apps.box.x) / apps.box.w * 2 - 1
        return apps.box.y + apps.sag * (1 - t * t)
    }

    private fun hanging(apps: Layer.Apps, count: Int, selected: Int): List<Slot> {
        val step = apps.box.w / count
        val w = minOf(120f, step - 16)
        return List(count) { i ->
            val x = apps.box.x + i * step + (step - w) / 2
            val on = i == selected
            Slot(x, rope(apps, x + w / 2), w, apps.box.h - apps.sag, if (on) apps.focus.scale else 1f, z = if (on) 1f else 0f,
                turn = apps.tilt * if (on) -3f else if (i % 2 == 0) -1f else 1f)
        }
    }

    private fun grid(apps: Layer.Apps, count: Int, selected: Int): List<Slot> {
        val box = apps.box
        val columns = apps.columns
        val rows = (count + columns - 1) / columns
        // The first panel takes two places, but never pushes an app onto a new line.
        val wide = if (apps.wideFirst && columns >= 4 && count % columns != 0) 1 else 0
        val split = apps.gap > 0
        val w = (box.w - apps.gap - apps.spacing * (columns - if (split) 2 else 1)) / columns
        val h = minOf((box.h - apps.spacing * (rows - 1)) / rows, w * .62f)
        return List(count) { i ->
            val place = if (i == 0) 0 else i + wide
            val column = place % columns
            val x = box.x + column * (w + apps.spacing) + if (split && column >= columns / 2) apps.gap - apps.spacing else 0f
            val on = i == selected
            Slot(x, box.y + place / columns * (h + apps.spacing), if (i == 0 && wide == 1) 2 * w + apps.spacing else w, h,
                if (on) apps.focus.scale else 1f, z = if (on) 1f else 0f, turn = if (on) 0f else if (i % 2 == 0) -apps.tilt else apps.tilt)
        }
    }

    private fun wheel(apps: Layer.Apps, count: Int, selected: Int): List<Slot> {
        val w = apps.box.w * .6f
        val h = w * 9 / 16
        val side = if (apps.side == "left") -1 else 1
        return List(count) { i ->
            val d = i - maxOf(selected, 0)
            val x = apps.box.x + (apps.box.w - w) / 2 + side * apps.radius * (1 - cos(d * STEP))
            val y = apps.box.y + (apps.box.h - h) / 2 + apps.radius * sin(d * STEP)
            // Only one above the selected app, so the wheel never covers Inputs and Settings.
            Slot(x, y, w, h, if (d == 0) apps.focus.scale else .82f, if (d in -1..2) 1f else 0f, if (d == 0) 1f else 0f, -7f * d * side)
        }
    }

    private fun nearest(slots: List<Slot>, selected: Int, key: Dir): Int? {
        val from = slots[selected]
        fun Slot.cx() = x + w / 2
        fun others(ok: (Slot) -> Boolean) = slots.indices.filter { it != selected && ok(slots[it]) }
        return when (key) {
            Dir.LEFT -> others { it.beside(from) && it.x + it.w <= from.x + .01f }.maxByOrNull { slots[it].x } ?: selected
            Dir.RIGHT -> others { it.beside(from) && it.x >= from.x + from.w - .01f }.minByOrNull { slots[it].x } ?: selected
            Dir.UP, Dir.DOWN -> others { if (key == Dir.UP) it.y + it.h <= from.y + .01f else it.y >= from.y + from.h - .01f }
                .minWithOrNull(compareBy({ abs(slots[it].y - from.y) }, { abs(slots[it].cx() - from.cx()) }))
                ?: if (key == Dir.UP) null else selected
        }
    }

    private fun Slot.beside(other: Slot) = y < other.y + other.h && other.y < y + h

    /** How large the waiting apps of a strip are. */
    private const val SMALL = .44f

    /** The angle between two tiles on the wheel. */
    private const val STEP = .29f
}

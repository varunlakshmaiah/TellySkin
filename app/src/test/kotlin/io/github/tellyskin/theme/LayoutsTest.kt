package io.github.tellyskin.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutsTest {
    private val row = Layer.Apps("row", Box(96f, 850f, 1728f, 132f))
    private val title = Layer.Apps("title", Box(96f, 480f, 1728f, 520f), size = 200f)

    @Test fun `row stays inside its box without overlap`() {
        for (count in 4..8) {
            val slots = Layouts.place(row, count, 0)
            assertEquals(count, slots.size)
            for (s in slots) {
                assertTrue("$count: $s", s.x >= 96f && s.x + s.w <= 1824.01f)
                assertEquals(850f, s.y)
                assertEquals(132f, s.h)
            }
            slots.zipWithNext { a, b -> assertTrue("$count overlaps", a.x + a.w < b.x) }
        }
    }

    @Test fun `row keeps banner shape and does not stretch a few tiles across the screen`() {
        val slots = Layouts.place(row, 3, 0)
        assertEquals(132f * 16 / 9, slots[0].w, 0.01f)
    }

    @Test fun `row lifts and enlarges only the selected tile`() {
        val slots = Layouts.place(row.copy(focus = Focus(scale = 1.2f, lift = 16f)), 5, 2)
        assertEquals(listOf(1f, 1f, 1.2f, 1f, 1f), slots.map { it.scale })
        assertEquals(850f - 16f, slots[2].y)
        assertTrue(slots[2].z > slots[1].z)
    }

    @Test fun `selected tile at either end stays on the screen when it grows`() {
        val wide = Layer.Apps("row", Box(0f, 850f, 1920f, 132f), focus = Focus(scale = 1.5f))
        for (end in listOf(0, 7)) {
            val s = Layouts.place(wide, 8, end)[end]
            val extra = s.w * (s.scale - 1) / 2
            assertTrue("$s", s.x - extra >= 0f && s.x + s.w + extra <= 1920f)
        }
    }

    @Test fun `title shows only the selected name`() {
        val slots = Layouts.place(title, 7, 3)
        assertEquals(listOf(3), slots.indices.filter { slots[it].alpha > 0f })
    }

    @Test fun `an empty list places nothing`() = assertTrue(Layouts.place(row, 0, 0).isEmpty())

    @Test fun `left and right move one step and stop at the ends`() {
        for (layout in listOf(row, title, scale, hanging)) {
            assertEquals(1, Layouts.next(layout, 5, 0, Dir.RIGHT))
            assertEquals(0, Layouts.next(layout, 5, 0, Dir.LEFT))
            assertEquals(4, Layouts.next(layout, 5, 4, Dir.RIGHT))
        }
    }

    @Test fun `up leaves the apps and down stays`() {
        assertNull(Layouts.next(row, 5, 2, Dir.UP))
        assertEquals(2, Layouts.next(row, 5, 2, Dir.DOWN))
    }

    private fun apps(layout: String, box: Box, edit: Layer.Apps.() -> Layer.Apps = { this }) = Layer.Apps(layout, box).edit()
    private val grid = apps("grid", Box(60f, 236f, 1778f, 388f)) { copy(columns = 4, gap = 470f, wideFirst = true, tilt = 1.2f) }
    private val list = apps("list", Box(1400f, 168f, 424f, 608f))
    private val scale = apps("scale", Box(96f, 850f, 1728f, 170f))
    private val hanging = apps("hanging", Box(790f, 485f, 1090f, 400f)) { copy(sag = 30f, tilt = 1f) }
    private val wheel = apps("wheel", Box(1340f, 200f, 520f, 680f)) { copy(radius = 900f) }

    @Test fun `every layout keeps every app inside its box`() {
        for (l in listOf(grid, list, scale, hanging)) for (count in 4..8) {
            val slots = Layouts.place(l, count, -1)
            assertEquals("${l.layout} $count", count, slots.size)
            for (s in slots) assertTrue("${l.layout} $count: $s", s.w > 0 && s.h > 0 && s.x >= l.box.x - .01f && s.y >= l.box.y - .01f &&
                s.x + s.w <= l.box.x + l.box.w + .01f && s.y + s.h <= l.box.y + l.box.h + .01f)
        }
    }

    @Test fun `no two apps overlap`() {
        for (l in listOf(grid, list, scale, hanging)) for (count in 4..8) {
            val slots = Layouts.place(l, count, -1)
            for (a in slots) for (b in slots) if (a !== b) assertTrue("${l.layout} $count: $a $b",
                a.x + a.w <= b.x + .01f || b.x + b.w <= a.x + .01f || a.y + a.h <= b.y + .01f || b.y + b.h <= a.y + .01f)
        }
    }

    @Test fun `grid leaves its middle free for a hero`() {
        for (count in 4..8) for (s in Layouts.place(grid, count, -1)) assertTrue("$count: $s", s.x + s.w <= 949f - 234f || s.x >= 949f + 234f)
    }

    @Test fun `the first panel is wide only when there is room`() {
        val seven = Layouts.place(grid, 7, -1)
        assertTrue(seven[0].w > 1.9f * seven[1].w)
        val eight = Layouts.place(grid, 8, -1)
        assertEquals(eight[1].w, eight[0].w, .01f)
    }

    @Test fun `grid moves to the panel in that direction`() {
        assertEquals(listOf(1, 0, 4, 0), listOf(Dir.RIGHT, Dir.LEFT, Dir.DOWN).map { Layouts.next(grid, 8, 0, it) } + Layouts.next(grid, 8, 4, Dir.UP))
        assertEquals(5, Layouts.next(grid, 8, 6, Dir.LEFT))
        assertEquals(6, Layouts.next(grid, 8, 6, Dir.DOWN))
        assertNull(Layouts.next(grid, 8, 2, Dir.UP))
    }

    @Test fun `every grid panel can be reached, whatever the number of apps`() {
        for (count in 1..8) {
            val seen = mutableSetOf(0)
            repeat(count) { seen += seen.flatMap { at -> Dir.entries.mapNotNull { Layouts.next(grid, count, at, it) } } }
            assertEquals(count, seen.size)
        }
    }

    @Test fun `list and wheel go up and down, and leave at the top`() {
        for (l in listOf(list, wheel)) {
            assertEquals(3, Layouts.next(l, 5, 2, Dir.DOWN))
            assertEquals(1, Layouts.next(l, 5, 2, Dir.UP))
            assertEquals(4, Layouts.next(l, 5, 4, Dir.DOWN))
            assertNull(Layouts.next(l, 5, 0, Dir.UP))
            assertEquals(2, Layouts.next(l, 5, 2, Dir.LEFT))
        }
    }

    @Test fun `wheel puts the selected app in the middle, largest, and hides far ones`() {
        val slots = Layouts.place(wheel, 8, 3)
        assertEquals(540f, slots[3].y + slots[3].h / 2, .01f)
        assertTrue(slots.all { it === slots[3] || it.scale < slots[3].scale })
        assertTrue(slots[2].y < slots[3].y && slots[4].y > slots[3].y)
        assertEquals(listOf(0f, 0f), listOf(slots[0].alpha, slots[7].alpha))
    }

    @Test fun `tags hang lowest in the middle of the rope`() {
        val slots = Layouts.place(hanging, 7, -1)
        assertTrue(slots[3].y > slots[0].y && slots[3].y > slots[6].y)
    }

    private val centred = apps("row", Box(96f, 754f, 1728f, 146f)) { copy(align = "center", spacing = 28f) }
    private val mosaic = apps("mosaic", Box(96f, 498f, 1728f, 510f)) { copy(spacing = 20f) }
    private val strip = apps("strip", Box(96f, 682f, 1728f, 315f)) { copy(spacing = 24f) }

    @Test fun `new layouts keep every app inside the box, apart from each other`() {
        for (l in listOf(centred, mosaic)) for (count in 1..8) {
            val slots = Layouts.place(l, count, -1)
            assertEquals(count, slots.size)
            for (s in slots) assertTrue("${l.layout} $count: $s", s.x >= l.box.x - .01f && s.y >= l.box.y - .01f &&
                s.x + s.w <= l.box.x + l.box.w + .01f && s.y + s.h <= l.box.y + l.box.h + .01f)
            for (a in slots) for (b in slots) if (a !== b) assertTrue("${l.layout} $count: $a $b",
                a.x + a.w <= b.x + .01f || b.x + b.w <= a.x + .01f || a.y + a.h <= b.y + .01f || b.y + b.h <= a.y + .01f)
        }
    }

    @Test fun `a centred row keeps the banner shape, stands on the bottom of its box and is in the middle`() {
        for (count in 1..8) {
            val slots = Layouts.place(centred, count, -1)
            assertEquals(16f / 9, slots[0].w / slots[0].h, .01f)
            assertEquals(900f, slots[0].y + slots[0].h, .01f)
            assertEquals(1920f, slots.first().x + slots.last().x + slots.last().w, .1f)
        }
    }

    @Test fun `on a mirror floor the selected tile grows upwards`() {
        val s = Layouts.place(centred.copy(reflect = true, focus = Focus(scale = 1.2f)), 5, 2)[2]
        assertEquals(900f, s.y + s.h / 2 + s.h * s.scale / 2, .01f)
    }

    @Test fun `the first mosaic tile is the largest and the last fills an odd gap`() {
        val slots = Layouts.place(mosaic, 8, -1)
        assertTrue(slots.drop(1).all { it.w * it.h < slots[0].w * slots[0].h / 2 })
        assertEquals(slots[0].h, slots[7].h, .01f)
    }

    @Test fun `every mosaic tile can be reached, and up from the top row leaves`() {
        for (count in 1..8) {
            val seen = mutableSetOf(0)
            repeat(count) { seen += seen.flatMap { at -> Dir.entries.mapNotNull { Layouts.next(mosaic, count, at, it) } } }
            assertEquals(count, seen.size)
        }
        assertEquals(1, Layouts.next(mosaic, 7, 0, Dir.RIGHT))
        assertEquals(1, Layouts.next(mosaic, 7, 2, Dir.UP))
        assertEquals(0, Layouts.next(mosaic, 7, 0, Dir.DOWN))
        assertNull(Layouts.next(mosaic, 7, 1, Dir.UP))
    }

    @Test fun `strip shows the selected app large at the left, the next ones small, and hides earlier ones`() {
        val slots = Layouts.place(strip, 8, 3)
        fun Slot.left() = x + w / 2 - w * scale / 2
        fun Slot.bottom() = y + h / 2 + h * scale / 2
        assertEquals(96f, slots[3].left(), .01f)
        assertTrue(slots.drop(4).all { it.scale < .5f && it.alpha == 1f })
        assertTrue(slots.all { kotlin.math.abs(it.bottom() - 997f) < .01f })
        assertTrue(slots[4].left() > 96f + 560f)
        assertEquals(listOf(0f, 0f, 0f), slots.take(3).map { it.alpha })
    }

    @Test fun `a shelf goes around the apps, from its own top when it has one`() {
        val slots = Layouts.place(centred, 4, -1)
        val shelf = Layouts.shelf(Shelf(-1, pad = 32f), slots)
        assertEquals(slots[0].x - 32, shelf.x, .01f)
        assertEquals(slots[0].h + 64, shelf.h, .01f)
        val tall = Layouts.shelf(Shelf(-1, pad = 32f, top = 40f), slots)
        assertEquals(40f, tall.y, .01f)
        assertEquals(932f, tall.y + tall.h, .01f)
    }
}

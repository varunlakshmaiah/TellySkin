package io.github.tellyskin.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MosaicTest {
    @Test fun `every number of pictures fits on the screen without overlap`() {
        for (n in 1..6) {
            val all = places(n)
            assertEquals(n, all.size)
            for (p in all) assertTrue("$n $p", p.left >= 0 && p.top >= 0 && p.right <= 1.0001f && p.bottom <= 1.0001f && p.right > p.left && p.bottom > p.top)
            for ((i, a) in all.withIndex()) for (b in all.drop(i + 1))
                assertTrue("$n $a $b", a.right <= b.left + .001f || b.right <= a.left + .001f || a.bottom <= b.top + .001f || b.bottom <= a.top + .001f)
        }
    }

    @Test fun `arrows reach every picture, and the way back exists`() {
        val ways = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
        for (n in 2..6) {
            val reached = mutableSetOf(0)
            repeat(n) { for (from in reached.toList()) ways.mapNotNullTo(reached) { (x, y) -> neighbour(places(n), from, x, y) } }
            assertEquals((0 until n).toSet(), reached)
        }
    }

    @Test fun `arrows go where they point`() {
        val four = places(4)
        assertEquals(listOf(1, 2, null, null), listOf(1 to 0, 0 to 1, -1 to 0, 0 to -1).map { (x, y) -> neighbour(four, 0, x, y) })
        assertEquals(2, neighbour(places(3), 1, 0, 1))
        assertEquals(4, neighbour(places(5), 1, 0, 1))
        assertEquals(1, neighbour(places(6), 0, 1, 0))
    }
}

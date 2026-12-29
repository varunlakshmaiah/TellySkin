package io.github.tellyskin.home

import kotlin.math.abs
import kotlin.math.roundToInt

/** Finds the colour people know an app by, from the pixels of its banner. */
object AppColor {
    /** The strongest colour in [pixels], bright enough to light a screen, or null if there is only black, white and grey. */
    fun of(pixels: IntArray): Int? {
        val weight = FloatArray(12)
        val hues = FloatArray(12)
        val sats = FloatArray(12)
        for (p in pixels) {
            if (p ushr 24 < 128) continue
            val (h, s, v) = hsv(p)
            if (s < .25f || v < .1f) continue
            val i = (h / 30).toInt().coerceAtMost(11)
            val w = s * v
            weight[i] += w; hues[i] += h * w; sats[i] += s * w
        }
        val best = weight.indices.maxBy { weight[it] }
        if (weight[best] <= pixels.size * .01f) return null
        return rgb(hues[best] / weight[best], (sats[best] / weight[best]).coerceAtLeast(.6f), 1f)
    }

    /** The average colour along the edge of a picture [w] wide, or null when any of it is see-through. */
    fun edge(pixels: IntArray, w: Int): Int? {
        val h = pixels.size / w
        val rim = pixels.filterIndexed { i, _ -> i / w == 0 || i / w == h - 1 || i % w == 0 || i % w == w - 1 }
        if (rim.any { it ushr 24 < 250 }) return null
        fun mean(shift: Int) = rim.sumOf { it shr shift and 255 } / rim.size
        return 0xFF shl 24 or (mean(16) shl 16) or (mean(8) shl 8) or mean(0)
    }

    /** A neighbour on the colour wheel, for a second light. */
    fun second(color: Int): Int = hsv(color).let { (h, s, v) -> rgb((h + 325) % 360, s, v) }

    private fun hsv(c: Int): Triple<Float, Float, Float> {
        val r = (c shr 16 and 255) / 255f; val g = (c shr 8 and 255) / 255f; val b = (c and 255) / 255f
        val max = maxOf(r, g, b); val d = max - minOf(r, g, b)
        val h = when {
            d == 0f -> 0f
            max == r -> 60 * (((g - b) / d + 6) % 6)
            max == g -> 60 * ((b - r) / d + 2)
            else -> 60 * ((r - g) / d + 4)
        }
        return Triple(h, if (max == 0f) 0f else d / max, max)
    }

    private fun rgb(h: Float, s: Float, v: Float): Int {
        val c = v * s; val x = c * (1 - abs(h / 60 % 2 - 1)); val m = v - c
        val (r, g, b) = when ((h / 60).toInt()) {
            0 -> Triple(c, x, 0f); 1 -> Triple(x, c, 0f); 2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c); 4 -> Triple(x, 0f, c); else -> Triple(c, 0f, x)
        }
        fun byte(f: Float) = ((f + m) * 255).roundToInt().coerceIn(0, 255)
        return 0xFF shl 24 or (byte(r) shl 16) or (byte(g) shl 8) or byte(b)
    }
}

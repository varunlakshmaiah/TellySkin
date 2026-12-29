package io.github.tellyskin.theme

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.text.format.DateFormat
import android.view.View
import android.view.animation.LinearInterpolator
import io.github.tellyskin.home.HomeItem
import java.util.Date
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * A wall of 128x72 lamps. The lamps are one tiny picture, enlarged behind a mask with round holes,
 * so thousands of them cost a slow TV no more than two pictures. With no apps it shows only the clock.
 */
@SuppressLint("ViewConstructor")
class DotsView(context: Context, private val items: List<HomeItem>, private val accent: Int, private val moves: Boolean) : View(context) {
    private val lamps = IntArray(W * H)
    private val wall = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
    private val mask = Paint().apply {
        val hole = Bitmap.createBitmap(30, 30, Bitmap.Config.ARGB_8888)
        Canvas(hole).run {
            drawColor(Color.BLACK)
            drawCircle(15f, 15f, 12.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) })
        }
        shader = BitmapShader(hole, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply { setLocalMatrix(Matrix().apply { setScale(.5f, .5f) }) }
        isFilterBitmap = true
    }
    private val area = RectF()
    private val sharp = Paint().apply { isFilterBitmap = false }
    private val cells = arrayOfNulls<Cells>(items.size)
    private var old = 0
    private var at = 0
    private var part = 1f
    private var lit = true
    private var run: ValueAnimator? = null
    private val tick = Runnable { paint(); waitForMinute() }

    /** Where the clock is when there are no apps, in lamps. */
    var clockAt = 6 to 5
        set(value) { field = value; paint() }

    /** Lit lamps of one picture: places in a 48x48 square, and their colours. */
    private class Cells(val xy: IntArray, val color: IntArray)

    init { paint() }

    /** [active] is false while the remote is somewhere else. */
    fun show(index: Int, active: Boolean, animate: Boolean) {
        lit = active
        if (index != at) {
            run?.cancel()
            old = at
            at = index
            if (animate && moves) run = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 650
                interpolator = LinearInterpolator()
                addUpdateListener { part = it.animatedValue as Float; paint() }
                start()
            } else part = 1f
        }
        paint()
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); waitForMinute() }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        run?.cancel()
        removeCallbacks(tick)
    }

    private fun waitForMinute() { postDelayed(tick, 60_000 - System.currentTimeMillis() % 60_000) }

    override fun onDraw(canvas: Canvas) {
        area.set(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawBitmap(wall, null, area, sharp)
        canvas.drawRect(area, mask)
    }

    private fun put(x: Int, y: Int, color: Int) { if (x in 0 until W && y in 0 until H) lamps[y * W + x] = color }

    private fun paint() {
        lamps.fill(0)
        val now = Date(System.currentTimeMillis())
        val (cx, cy) = if (items.isEmpty()) clockAt else 4 to 5
        // The time's own digits, not the phone language's, because the lamps only know these.
        val time = java.text.SimpleDateFormat(if (DateFormat.is24HourFormat(context)) "H:mm" else "h:mm", java.util.Locale.ENGLISH).format(now)
        word(time, cx, cy, if (items.isEmpty()) 2 else 1, if (items.isEmpty()) 0xFFB4B6C0.toInt() else Color.WHITE)
        val day = DateFormat.format("EEE d", now).toString()
        word(day, cx, cy + if (items.isEmpty()) 17 else 10, 1, 0xFF8C8E98.toInt())
        if (items.isNotEmpty()) apps()
        wall.setPixels(lamps, 0, W, 0, 0, W, H)
        invalidate()
    }

    private fun apps() {
        val n = items.size
        if (n > 2) for ((i, x) in listOf((at + n - 1) % n to 4, (at + 1) % n to 100)) if (i != at) cells(i).run {
            for (k in xy.indices) { val a = xy[k] and 63; val b = xy[k] shr 6; if (a % 2 == 0 && b % 2 == 0) put(x + a / 2, 28 + b / 2, dim(color[k], .4f)) }
        }
        val step = minOf(8, 116 / n)
        val left = (W - n * step) / 2
        for (i in 0 until n) for (q in 0 until step - 2) {
            val c = if (i == at) color(i) else 0xFF4C4D57.toInt()
            put(left + i * step + q, 69, c)
            if (i == at) put(left + i * step + q, 68, c)
        }
        val name = items[at].label
        val shown = (name.length * minOf(1f, part * 1.3f)).roundToInt()
        word(name, -1, 57, 1, Color.WHITE, shown)
        val to = cells(at)
        val light = if (lit) 1f else .45f
        if (part >= 1f) return to.run { for (k in xy.indices) put(40 + (xy[k] and 63), 5 + (xy[k] shr 6), dim(color[k], light)) }
        // Every lamp of the old picture flies to its place in the new one.
        val from = cells(old)
        val count = maxOf(from.xy.size, to.xy.size)
        for (j in 0 until count) {
            val a = (j.toLong() * from.xy.size / count).toInt()
            val b = (j.toLong() * to.xy.size / count).toInt()
            val p = ((part - LATE[j] * .3f) / .7f).coerceIn(0f, 1f)
            val e = p * p * (3 - 2 * p)
            val away = sin(PI.toFloat() * p)
            val ax = from.xy[a] and 63; val ay = from.xy[a] shr 6
            put((ax + ((to.xy[b] and 63) - ax) * e + 40 + OUT_X[j] * away).roundToInt(), (ay + ((to.xy[b] shr 6) - ay) * e + 5 + OUT_Y[j] * away).roundToInt(),
                if (p < .5f) from.color[a] else to.color[b])
        }
    }

    private fun color(i: Int) = items[i].color ?: accent

    private fun dim(c: Int, by: Float) = if (by == 1f) c else Color.rgb((Color.red(c) * by).toInt(), (Color.green(c) * by).toInt(), (Color.blue(c) * by).toInt())

    /** The app's own icon as lamps. Read only when it is needed, so opening the home screen stays quick. */
    private fun cells(i: Int): Cells = cells[i] ?: run {
        val item = items[i]
        val icon = try { context.packageManager.getApplicationIcon(item.id) } catch (e: Exception) { null }
        // Black on black shows nothing, so such an app gets its first letter.
        sequenceOf(icon, item.banner).filterNotNull().map(::sample).firstOrNull { it.xy.size > 120 } ?: letter(item.label, color(i))
    }.also { cells[i] = it }

    private fun sample(picture: Drawable): Cells {
        val small = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        val copy = picture.constantState?.newDrawable(resources)?.mutate() ?: picture
        val wide = copy.intrinsicWidth > copy.intrinsicHeight * 1.3f
        copy.setBounds(0, if (wide) 10 else 0, 48, if (wide) 37 else 48)
        copy.draw(Canvas(small))
        val pixels = IntArray(48 * 48).also { small.getPixels(it, 0, 48, 0, 0, 48, 48) }
        val on = pixels.indices.filter { val p = pixels[it]; Color.alpha(p) > 127 && maxOf(Color.red(p), Color.green(p), Color.blue(p)) > 56 }
        return Cells(IntArray(on.size) { on[it] % 48 or (on[it] / 48 shl 6) }, IntArray(on.size) { pixels[on[it]] or (0xFF shl 24) })
    }

    private fun letter(name: String, color: Int): Cells {
        val rows = name.trim().firstOrNull()?.let { FONT[it.uppercaseChar()] } ?: FONT.getValue('O')
        val xy = (0 until 48 * 48).filter { val x = it % 48 - 9; val y = it / 48 - 3; x in 0..29 && y in 0..41 && rows[x / 6] shr y / 6 and 1 == 1 }
        return Cells(IntArray(xy.size) { xy[it] % 48 or (xy[it] / 48 shl 6) }, IntArray(xy.size) { color })
    }

    /** Writes [text] at [x], or in the middle when it is below 0. Only its first [shown] letters are lit. */
    private fun word(text: String, x: Int, y: Int, size: Int, color: Int, shown: Int = text.length) {
        val caps = text.uppercase()
        if (caps.any { it != ' ' && it !in FONT }) return write(text, x, y, color)
        fun Char.wide() = if (this == ' ') 4 else if (this == ':') 5 else 6
        var fits = caps
        while (fits.sumOf { it.wide() } * size > W - 6) fits = fits.dropLast(1)
        var at = if (x >= 0) x else (W - fits.sumOf { it.wide() } + 1) / 2
        fits.forEachIndexed { i, ch ->
            if (i < shown) FONT[ch]?.forEachIndexed { a, bits ->
                for (b in 0 until 7 * size) if (bits shr b / size and 1 == 1) for (k in 0 until size) put(at + a * size + k, y + b, color)
            }
            at += ch.wide() * size
        }
    }

    /** Other alphabets, in the TV's own letters. */
    private fun write(text: String, x: Int, y: Int, color: Int) {
        val ink = Paint().apply { typeface = CLEAN; textSize = 12f; this.color = Color.WHITE }
        val wide = ink.measureText(text)
        if (wide > W - 6) ink.textSize = maxOf(8f, 12f * (W - 6) / wide)
        val page = Bitmap.createBitmap(W, 16, Bitmap.Config.ARGB_8888)
        Canvas(page).drawText(text, if (x >= 0) x.toFloat() else (W - ink.measureText(text)).coerceAtLeast(6f) / 2, 11f, ink)
        for (b in 0 until 16) for (a in 0 until W) if (Color.alpha(page.getPixel(a, b)) > 127) put(a, y - 3 + b, color)
    }

    companion object {
        const val W = 128
        const val H = 72
        private const val MOST = 48 * 48
        private fun chance(n: Float) = (sin(n * 127.1f) * 43758.5f).let { it - floor(it) }
        private val LATE = FloatArray(MOST) { chance(it.toFloat()) }
        private val OUT_X = FloatArray(MOST) { cos(6.283f * chance(it + 5f)) * (6 + 20 * chance(it + 9f)) }
        private val OUT_Y = FloatArray(MOST) { sin(6.283f * chance(it + 5f)) * (6 + 20 * chance(it + 9f)) }

        /** 5x7 letters: five columns, the lowest bit at the top. */
        private val FONT = ("A7E1111117E B7F49494936 C3E41414122 D7F4141221C E7F49494941 F7F09090901 G3E4149497A H7F0808087F I00417F4100 J2040413F01 K7F08142241 L7F40404040 M7F020C027F " +
            "N7F0408107F O3E4141413E P7F09090906 Q3E4151215E R7F09192946 S4649494931 T01017F0101 U3F4040403F V1F2040201F W3F4038403F X6314081463 Y0708700807 Z6151494543 03E4141413E " +
            "100427F4000 24261514946 32141454B31 41814127F10 52745454539 63C4A494930 70171090503 83649494936 9064949291E :0036360000 +08083E0808 -0808080808 .0060600000 &3649552250 '0005030000 !00005F0000")
            .split(' ').associate { it[0] to IntArray(5) { k -> it.substring(1 + 2 * k, 3 + 2 * k).toInt(16) } }
    }
}

package io.github.tellyskin.share

/**
 * Draws a QR code for a short web address.
 * shortcut: always version 3 with medium correction, which holds 42 characters; use a library for longer texts.
 */
object Qr {
    private const val SIZE = 29
    private const val DATA = 44
    private const val CORRECTION = 26
    /** Medium correction with mask 0, as the standard writes it. */
    private const val FORMAT = 0x5412

    /** True is black. The first index is the row. */
    fun encode(text: String): Array<BooleanArray> {
        val bytes = text.toByteArray()
        require(bytes.size <= DATA - 2) { "Too long for this QR code" }
        val black = Array(SIZE) { BooleanArray(SIZE) }
        val fixed = Array(SIZE) { BooleanArray(SIZE) }
        fun set(row: Int, col: Int, on: Boolean) { black[row][col] = on; fixed[row][col] = true }

        for (i in 0 until SIZE) { set(6, i, i % 2 == 0); set(i, 6, i % 2 == 0) }
        for ((r, c) in listOf(3 to 3, 3 to SIZE - 4, SIZE - 4 to 3)) for (dr in -4..4) for (dc in -4..4)
            if (r + dr in 0 until SIZE && c + dc in 0 until SIZE) set(r + dr, c + dc, maxOf(abs(dr), abs(dc)).let { it != 2 && it != 4 })
        for (dr in -2..2) for (dc in -2..2) set(22 + dr, 22 + dc, maxOf(abs(dr), abs(dc)) != 1)
        for (i in 0..14) {
            val on = FORMAT shr i and 1 == 1
            when { i < 6 -> set(i, 8, on); i < 8 -> set(i + 1, 8, on); i == 8 -> set(8, 7, on); else -> set(8, 14 - i, on) }
            if (i < 8) set(8, SIZE - 1 - i, on) else set(SIZE - 15 + i, 8, on)
        }
        set(SIZE - 8, 8, true)

        // Four bits that say "bytes", eight for the length, the text, then filler.
        val bits = StringBuilder("0100").append(bits(bytes.size))
        for (b in bytes) bits.append(bits(b.toInt() and 255))
        bits.append("0000")
        val data = bits.chunked(8).map { it.toInt(2) }.toMutableList()
        while (data.size < DATA) data += if ((data.size - bytes.size) % 2 == 0) 0xEC else 0x11
        val all = (data + correction(data, CORRECTION)).joinToString("") { bits(it) }

        // Two columns at a time from the right, going up and down in turn.
        var next = 0
        var up = true
        var right = SIZE - 1
        while (right > 0) {
            if (right == 6) right--
            for (step in 0 until SIZE) for (col in listOf(right, right - 1)) {
                val row = if (up) SIZE - 1 - step else step
                if (!fixed[row][col]) black[row][col] = (all.getOrElse(next++) { '0' } == '1') != ((row + col) % 2 == 0)
            }
            up = !up
            right -= 2
        }
        return black
    }

    /** Reed-Solomon: lets a camera read the code when part of it is unclear. */
    fun correction(data: List<Int>, count: Int): List<Int> {
        var generator = listOf(1)
        var root = 1
        repeat(count) {
            val a = generator + 0
            val b = listOf(0) + generator.map { times(it, root) }
            generator = a.zip(b) { x, y -> x xor y }
            root = times(root, 2)
        }
        val rest = (data + List(count) { 0 }).toIntArray()
        for (i in data.indices) {
            val lead = rest[i]
            generator.forEachIndexed { j, g -> rest[i + j] = rest[i + j] xor times(g, lead) }
        }
        return rest.drop(data.size)
    }

    private fun times(a: Int, b: Int): Int {
        var result = 0
        for (i in 7 downTo 0) {
            result = (result shl 1) xor ((result shr 7) * 0x11D)
            if (b shr i and 1 == 1) result = result xor a
        }
        return result
    }

    private fun abs(n: Int) = if (n < 0) -n else n
    private fun bits(n: Int) = n.toString(2).padStart(8, '0')
}

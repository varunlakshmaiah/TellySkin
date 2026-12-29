package io.github.tellyskin.share

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class QrTest {
    /** The worked example in the standard's tutorials: HELLO WORLD in version 1-M. */
    @Test fun `error correction matches the known example`() = assertEquals(
        listOf(196, 35, 39, 119, 235, 215, 231, 226, 93, 23),
        Qr.correction(listOf(32, 91, 11, 120, 209, 114, 220, 77, 67, 64, 236, 17, 236, 17, 236, 17), 10),
    )

    /** Read back correctly by Apple's Vision framework on 28 December 2026. */
    @Test fun `the longest address fits`() {
        assertEquals(29, Qr.encode("http://255.255.255.255:65535/#123456").size)
        assertThrows(IllegalArgumentException::class.java) { Qr.encode("x".repeat(43)) }
    }
}

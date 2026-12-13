package com.universalremote.core.protocol.ir

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IrProtocolEncoderTest {

    @Test
    fun `encodeNec produces 38kHz carrier and valid 32-bit frame length`() {
        val (freq, pattern) = IrProtocolEncoder.encodeNec(address = 0x04, command = 0x08)
        assertEquals(38_000, freq)
        // Leader (2) + 32 bits * 2 (64) + trailing mark (1) = 67
        assertEquals(67, pattern.size)
        assertEquals(9000, pattern[0])
        assertEquals(4500, pattern[1])
    }

    @Test
    fun `encodeSamsung32 produces 38kHz carrier and 67 intervals`() {
        val (freq, pattern) = IrProtocolEncoder.encodeSamsung32(address = 0x07, command = 0x02)
        assertEquals(38_000, freq)
        assertEquals(67, pattern.size)
        assertEquals(4500, pattern[0])
        assertEquals(4500, pattern[1])
    }

    @Test
    fun `encodeSonySirc12 produces 40kHz carrier and 26 intervals`() {
        val (freq, pattern) = IrProtocolEncoder.encodeSonySirc12(address = 0x01, command = 0x15)
        assertEquals(40_000, freq)
        assertEquals(26, pattern.size)
        assertTrue(pattern.all { it > 0 })
    }
}

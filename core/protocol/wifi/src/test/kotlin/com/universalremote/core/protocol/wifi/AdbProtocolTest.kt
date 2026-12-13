package com.universalremote.core.protocol.wifi

import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AdbProtocolTest {

    @Test
    fun `checksum sums unsigned bytes accurately`() {
        val payload = byteArrayOf(0x01, 0x02, 0xFF.toByte())
        assertEquals(258, AdbFireTvClient.checksum(payload))
    }

    @Test
    fun `buildPacketBytes writes valid 24-byte ADB header and magic`() {
        val payload = "host::UniversalRemote\u0000".toByteArray(Charsets.UTF_8)
        val packet = AdbFireTvClient.buildPacketBytes(
            command = AdbFireTvClient.CMD_CNXN,
            arg0 = 0x01000000,
            arg1 = 256 * 1024,
            payload = payload
        )

        assertEquals(24 + payload.size, packet.size)
        val buf = ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(AdbFireTvClient.CMD_CNXN, buf.int)
        assertEquals(0x01000000, buf.int)
        assertEquals(256 * 1024, buf.int)
        assertEquals(payload.size, buf.int)
        assertEquals(AdbFireTvClient.checksum(payload), buf.int)
        assertEquals(AdbFireTvClient.CMD_CNXN xor -1, buf.int)
    }
}

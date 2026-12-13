package com.universalremote.core.protocol.ir

/**
 * Encodes standard IR protocol frames into microsecond mark/space timing arrays
 * compatible with Android ConsumerIrManager.transmit(frequency, pattern).
 */
object IrProtocolEncoder {

    /**
     * Encodes a 32-bit NEC frame (address + inverse address + command + inverse command, LSB first).
     */
    fun encodeNec(address: Int, command: Int): Pair<Int, IntArray> {
        val addrLow = address and 0xFF
        val addrHigh = if (address > 0xFF) (address shr 8) and 0xFF else (addrLow.inv() and 0xFF)
        val cmdLow = command and 0xFF
        val cmdHigh = cmdLow.inv() and 0xFF

        val timings = mutableListOf(9000, 4500)
        val bytes = listOf(addrLow, addrHigh, cmdLow, cmdHigh)
        for (byte in bytes) {
            for (bit in 0 until 8) {
                timings.add(562)
                val isOne = ((byte shr bit) and 1) == 1
                timings.add(if (isOne) 1687 else 562)
            }
        }
        timings.add(562)
        return 38_000 to timings.toIntArray()
    }

    /**
     * Encodes a Samsung32 frame (16-bit address repeated + 8-bit command + inverse command).
     */
    fun encodeSamsung32(address: Int, command: Int): Pair<Int, IntArray> {
        val addrByte = address and 0xFF
        val cmdByte = command and 0xFF
        val cmdInv = cmdByte.inv() and 0xFF

        val timings = mutableListOf(4500, 4500)
        val bytes = listOf(addrByte, addrByte, cmdByte, cmdInv)
        for (byte in bytes) {
            for (bit in 0 until 8) {
                timings.add(560)
                val isOne = ((byte shr bit) and 1) == 1
                timings.add(if (isOne) 1690 else 560)
            }
        }
        timings.add(560)
        return 38_000 to timings.toIntArray()
    }

    /**
     * Encodes a 12-bit Sony SIRC frame (7-bit command + 5-bit address, LSB first).
     */
    fun encodeSonySirc12(address: Int, command: Int): Pair<Int, IntArray> {
        val timings = mutableListOf(2400, 600)
        val payload = (command and 0x7F) or ((address and 0x1F) shl 7)
        for (bit in 0 until 12) {
            val isOne = ((payload shr bit) and 1) == 1
            timings.add(if (isOne) 1200 else 600)
            timings.add(600)
        }
        return 40_000 to timings.toIntArray()
    }
}

package com.eyeshot.camera.integration.djiprotocol

/**
 * CRCs used by the DJI R SDK protocol, as published in dji-sdk/Osmo-GPS-Controller-Demo
 * (utils/crc): reflected CRC-16 (poly 0x8005) and CRC-32 (poly 0x04C11DB7), both seeded with
 * 0x3AA3 and without a final XOR.
 */
object DjiCrc {
    private const val SEED = 0x3AA3

    private val table16 = IntArray(256) { i ->
        var c = i
        repeat(8) { c = if (c and 1 != 0) (c ushr 1) xor 0xA001 else c ushr 1 }
        c
    }
    private val table32 = IntArray(256) { i ->
        var c = i
        repeat(8) { c = if (c and 1 != 0) (c ushr 1) xor 0xEDB88320.toInt() else c ushr 1 }
        c
    }

    fun crc16(data: ByteArray, offset: Int = 0, length: Int = data.size): Int {
        var crc = SEED
        for (i in offset until offset + length) crc = (table16[(crc xor data[i].toInt()) and 0xFF] xor (crc ushr 8)) and 0xFFFF
        return crc
    }

    fun crc32(data: ByteArray, offset: Int = 0, length: Int = data.size): Int {
        var crc = SEED
        for (i in offset until offset + length) crc = table32[(crc xor data[i].toInt()) and 0xFF] xor (crc ushr 8)
        return crc
    }
}

package com.eyeshot.camera.integration.djiprotocol

import java.io.ByteArrayOutputStream

/**
 * DJI R SDK frame:
 * SOF(0xAA) | Ver/Len(2, LE; bits 9:0 = total length) | CmdType | ENC | RES(3) | SEQ(2, LE) | CRC16(2) | CmdSet | CmdId | payload | CRC32(4)
 */
data class DjiFrame(
    val cmdType: Int,
    val seq: Int,
    val cmdSet: Int,
    val cmdId: Int,
    val payload: ByteArray,
) {
    val isResponse: Boolean get() = cmdType and 0x20 != 0
    val key: Int get() = (cmdSet shl 8) or cmdId

    fun encode(): ByteArray {
        val total = HEADER + 2 + payload.size + 4
        require(total <= 0x3FF) { "Frame too long" }
        val out = ByteArray(total)
        out[0] = SOF.toByte()
        out[1] = (total and 0xFF).toByte()
        out[2] = ((total shr 8) and 0x03).toByte() // version 0
        out[3] = cmdType.toByte()
        out[4] = 0 // no encryption
        out[8] = (seq and 0xFF).toByte(); out[9] = ((seq shr 8) and 0xFF).toByte()
        val c16 = DjiCrc.crc16(out, 0, 10)
        out[10] = (c16 and 0xFF).toByte(); out[11] = ((c16 shr 8) and 0xFF).toByte()
        out[12] = cmdSet.toByte(); out[13] = cmdId.toByte()
        payload.copyInto(out, 14)
        val c32 = DjiCrc.crc32(out, 0, total - 4)
        for (i in 0 until 4) out[total - 4 + i] = ((c32 ushr (8 * i)) and 0xFF).toByte()
        return out
    }

    override fun equals(other: Any?): Boolean = other is DjiFrame && cmdType == other.cmdType && seq == other.seq &&
        cmdSet == other.cmdSet && cmdId == other.cmdId && payload.contentEquals(other.payload)
    override fun hashCode(): Int = ((cmdType * 31 + seq) * 31 + key) * 31 + payload.contentHashCode()

    companion object {
        const val SOF = 0xAA
        const val HEADER = 12

        /** Command frame types (bits 4:0 response requirement, bit 5 = response frame). */
        const val CMD_NO_RESPONSE = 0x00
        const val CMD_RESPONSE_OR_NOT = 0x01
        const val CMD_WAIT_RESULT = 0x02
        const val ACK_NO_RESPONSE = 0x20

        class FrameException(msg: String) : Exception(msg)

        fun decode(bytes: ByteArray): DjiFrame {
            if (bytes.size < HEADER + 6) throw FrameException("Frame too short")
            if (bytes[0].toInt() and 0xFF != SOF) throw FrameException("Bad SOF")
            val len = (bytes[1].toInt() and 0xFF) or ((bytes[2].toInt() and 0x03) shl 8)
            if (len != bytes.size) throw FrameException("Length mismatch: header $len, actual ${bytes.size}")
            val c16 = (bytes[10].toInt() and 0xFF) or ((bytes[11].toInt() and 0xFF) shl 8)
            if (c16 != DjiCrc.crc16(bytes, 0, 10)) throw FrameException("CRC16 mismatch")
            var c32 = 0
            for (i in 0 until 4) c32 = c32 or ((bytes[len - 4 + i].toInt() and 0xFF) shl (8 * i))
            if (c32 != DjiCrc.crc32(bytes, 0, len - 4)) throw FrameException("CRC32 mismatch")
            if (bytes[4].toInt() and 0xE0 != 0) throw FrameException("Encrypted frames are not supported")
            val seq = (bytes[8].toInt() and 0xFF) or ((bytes[9].toInt() and 0xFF) shl 8)
            return DjiFrame(bytes[3].toInt() and 0xFF, seq, bytes[12].toInt() and 0xFF, bytes[13].toInt() and 0xFF, bytes.copyOfRange(14, len - 4))
        }
    }
}

/** Reassembles frames from BLE notifications (which may split or concatenate frames, or carry non-0xAA data). */
class DjiFrameAssembler {
    private val buffer = ByteArrayOutputStream()

    fun feed(chunk: ByteArray): List<DjiFrame> {
        buffer.write(chunk)
        var data = buffer.toByteArray()
        val frames = mutableListOf<DjiFrame>()
        var i = 0
        while (i < data.size) {
            if (data[i].toInt() and 0xFF != DjiFrame.SOF) { i++; continue }
            if (data.size - i < 3) break
            val len = (data[i + 1].toInt() and 0xFF) or ((data[i + 2].toInt() and 0x03) shl 8)
            if (len < DjiFrame.HEADER + 6) { i++; continue }
            if (data.size - i < len) break
            val candidate = data.copyOfRange(i, i + len)
            try {
                frames += DjiFrame.decode(candidate)
                i += len
            } catch (_: DjiFrame.Companion.FrameException) {
                i++ // resync on the next 0xAA
            }
        }
        data = data.copyOfRange(i, data.size)
        buffer.reset(); buffer.write(data)
        return frames
    }
}

internal class LeWriter {
    private val out = ByteArrayOutputStream()
    fun u8(v: Int) = apply { out.write(v and 0xFF) }
    fun u16(v: Int) = apply { u8(v); u8(v shr 8) }
    fun u32(v: Int) = apply { u16(v); u16(v ushr 16) }
    fun bytes(b: ByteArray, padTo: Int = b.size) = apply { out.write(b, 0, minOf(b.size, padTo)); repeat(padTo - minOf(b.size, padTo)) { out.write(0) } }
    fun build(): ByteArray = out.toByteArray()
}

internal class LeReader(private val b: ByteArray) {
    var pos = 0
    val remaining get() = b.size - pos
    fun u8(): Int = b[pos++].toInt() and 0xFF
    fun u16(): Int = u8() or (u8() shl 8)
    fun u32(): Long = (u16().toLong()) or (u16().toLong() shl 16)
    fun skip(n: Int) { pos += n }
}

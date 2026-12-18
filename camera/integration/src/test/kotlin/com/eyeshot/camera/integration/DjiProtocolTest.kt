package com.eyeshot.camera.integration

import com.eyeshot.camera.integration.djiprotocol.*
import org.junit.Assert.*
import org.junit.Test

class DjiProtocolTest {
    /** Official example from DJI's protocol_data_segment.md: switch to Hyperlapse, SEQ 5. */
    private val officialModeSwitch = intArrayOf(
        0xAA, 0x1B, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x05, 0x00, 0x57, 0xEE,
        0x1D, 0x04, 0x00, 0x00, 0x33, 0xFF, 0x0A, 0x01, 0x47, 0x39, 0x36,
        0xF4, 0xFA, 0xE1, 0xD0,
    ).map { it.toByte() }.toByteArray()

    @Test fun `crc16 matches the official example header`() {
        assertEquals(0xEE57, DjiCrc.crc16(officialModeSwitch, 0, 10))
    }

    @Test fun `crc32 matches the official example`() {
        assertEquals(0xD0E1FAF4.toInt(), DjiCrc.crc32(officialModeSwitch, 0, officialModeSwitch.size - 4))
    }

    @Test fun `encoder reproduces the official frame byte for byte`() {
        val frame = DjiCommands.modeSwitch(seq = 5, mode = 0x0A, deviceId = 0xFF330000.toInt(),
            reserved = byteArrayOf(0x01, 0x47, 0x39, 0x36))
        assertArrayEquals(officialModeSwitch, frame.encode())
    }

    @Test fun `decoder round trips and validates CRCs`() {
        val f = DjiFrame.decode(officialModeSwitch)
        assertEquals(0x1D, f.cmdSet); assertEquals(0x04, f.cmdId); assertEquals(5, f.seq); assertFalse(f.isResponse)
        val corrupted = officialModeSwitch.copyOf().also { it[18] = 0x05 }
        assertThrows(DjiFrame.Companion.FrameException::class.java) { DjiFrame.decode(corrupted) }
    }

    @Test fun `assembler handles split, concatenated and foreign data`() {
        val a = DjiCommands.recordControl(1, true).encode()
        val b = DjiCommands.statusSubscription(2).encode()
        val noise = byteArrayOf(0x55, 0x01, 0x02) // Action 5 Pro also sends 0x55 frames; ignore them
        val stream = noise + a + b
        val asm = DjiFrameAssembler()
        val out = asm.feed(stream.copyOfRange(0, 10)) + asm.feed(stream.copyOfRange(10, 25)) + asm.feed(stream.copyOfRange(25, stream.size))
        assertEquals(listOf(0x1D03, 0x1D05), out.map { it.key })
    }

    @Test fun `connection request has the documented 33 byte layout`() {
        val f = DjiCommands.connectionRequest(7, byteArrayOf(1, 2, 3, 4, 5, 6), firstPairing = true, verifyCode = 1234)
        assertEquals(33, f.payload.size)
        assertEquals(6, f.payload[4].toInt())
        assertEquals(1, f.payload[26].toInt())
        assertEquals(1234, (f.payload[27].toInt() and 0xFF) or ((f.payload[28].toInt() and 0xFF) shl 8))
        assertEquals(DjiFrame.CMD_WAIT_RESULT, f.cmdType)
    }

    @Test fun `parses camera approval and status push`() {
        val req = ByteArray(33).also { it[0] = 0; it[1] = 0; it[2] = 0x44; it[3] = 0xFF.toByte(); it[4] = 6; it[26] = 2 }
        val parsed = DjiCommands.parseConnectionRequest(req)!!
        assertTrue(parsed.approved)
        assertEquals("Osmo Action 5 Pro", parsed.modelName)

        val status = ByteArray(38).also { it[0] = 0x01; it[1] = 0x03; it[2] = 16; it[3] = 1; it[4] = 3; it[5] = 12; it[37] = 81 }
        val s = DjiCameraStatus.parse(status)!!
        assertTrue(s.isRecording)
        assertEquals("Video", s.modeName); assertEquals("4K 16:9", s.resolutionLabel); assertEquals(24, s.frameRate)
        assertEquals("RockSteady+", s.stabilizationName); assertEquals(12, s.recordTimeSeconds); assertEquals(81, s.batteryPercent)
    }
}

class AdvertisementFilterTest {
    @Test fun `recognises DJI manufacturer data`() {
        // flags AD + manufacturer AD (len 7, type FF, AA 08 xx xx FA xx)
        val adv = byteArrayOf(2, 1, 6, 7, 0xFF.toByte(), 0xAA.toByte(), 0x08, 0x12, 0x34, 0xFA.toByte(), 0x01)
        assertTrue(OsmoBleAdapter.isSupportedDjiCamera(adv))
        val other = adv.copyOf().also { it[9] = 0x00 }
        assertFalse(OsmoBleAdapter.isSupportedDjiCamera(other))
        assertFalse(OsmoBleAdapter.isSupportedDjiCamera(byteArrayOf(5, 0xFF.toByte(), 0x4C, 0x00)))
    }
}

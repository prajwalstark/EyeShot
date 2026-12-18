package com.eyeshot.camera.integration.djiprotocol

/**
 * Commands from DJI's published DATA-segment documentation (Osmo-GPS-Controller-Demo/docs/protocol_data_segment.md).
 * Only the subset EyeShot uses is implemented.
 */
object DjiCommands {
    /** Controller device id used by DJI's reference controller (logic/command_logic.c). */
    const val CONTROLLER_DEVICE_ID = 0x33FF0000

    const val SET_GENERAL = 0x00
    const val SET_CAMERA = 0x1D
    const val ID_CONNECT = 0x19
    const val ID_VERSION = 0x00
    const val ID_RECORD = 0x03
    const val ID_MODE_SWITCH = 0x04
    const val ID_STATUS_SUBSCRIBE = 0x05
    const val ID_STATUS_PUSH = 0x02

    /** Known camera device ids reported in the connection request. */
    val CAMERA_MODELS = mapOf(
        0xFF33 to "Osmo Action 4",
        0xFF44 to "Osmo Action 5 Pro",
        0xFF55 to "Osmo Action 6",
        0xFF66 to "Osmo 360",
    )

    fun connectionRequest(seq: Int, mac: ByteArray, firstPairing: Boolean, verifyCode: Int, deviceId: Int = CONTROLLER_DEVICE_ID): DjiFrame {
        val payload = LeWriter()
            .u32(deviceId)
            .u8(mac.size.coerceAtMost(16))
            .bytes(mac, 16)
            .u32(0) // fw_version 0: camera won't push firmware updates
            .u8(0) // conidx (reserved)
            .u8(if (firstPairing) 1 else 0)
            .u16(verifyCode)
            .bytes(ByteArray(4))
            .build()
        return DjiFrame(DjiFrame.CMD_WAIT_RESULT, seq, SET_GENERAL, ID_CONNECT, payload)
    }

    /** Reply to the camera's own connection request (step 4 of the handshake). */
    fun connectionResponse(seq: Int, deviceId: Int = CONTROLLER_DEVICE_ID): DjiFrame =
        DjiFrame(DjiFrame.ACK_NO_RESPONSE, seq, SET_GENERAL, ID_CONNECT, LeWriter().u32(deviceId).u8(0).bytes(ByteArray(4)).build())

    fun recordControl(seq: Int, start: Boolean, deviceId: Int = CONTROLLER_DEVICE_ID): DjiFrame =
        DjiFrame(DjiFrame.CMD_WAIT_RESULT, seq, SET_CAMERA, ID_RECORD, LeWriter().u32(deviceId).u8(if (start) 0 else 1).bytes(ByteArray(4)).build())

    fun modeSwitch(seq: Int, mode: Int, deviceId: Int, reserved: ByteArray = ByteArray(4)): DjiFrame =
        DjiFrame(DjiFrame.CMD_RESPONSE_OR_NOT, seq, SET_CAMERA, ID_MODE_SWITCH, LeWriter().u32(deviceId).u8(mode).bytes(reserved, 4).build())

    /** push_mode 3 = periodic + on change; frequency fixed at 20 (2 Hz) by the protocol. */
    fun statusSubscription(seq: Int): DjiFrame =
        DjiFrame(DjiFrame.CMD_NO_RESPONSE, seq, SET_CAMERA, ID_STATUS_SUBSCRIBE, LeWriter().u8(3).u8(20).bytes(ByteArray(4)).build())

    fun versionQuery(seq: Int): DjiFrame = DjiFrame(DjiFrame.CMD_WAIT_RESULT, seq, SET_GENERAL, ID_VERSION, ByteArray(0))

    data class ConnectionRequestFromCamera(val deviceId: Long, val verifyMode: Int, val verifyData: Int) {
        val modelId: Int get() = ((deviceId ushr 16) and 0xFFFF).toInt().let { if (it == 0) (deviceId and 0xFFFF).toInt() else it }
        val modelName: String get() = CAMERA_MODELS[modelId] ?: "DJI camera (id 0x%X)".format(deviceId)
        val approved: Boolean get() = verifyMode == 2 && verifyData == 0
    }

    fun parseConnectionRequest(payload: ByteArray): ConnectionRequestFromCamera? {
        if (payload.size < 29) return null
        val r = LeReader(payload)
        val id = r.u32(); val macLen = r.u8(); r.skip(16); r.u32(); r.u8()
        if (macLen > 16) return null
        val mode = r.u8(); val data = r.u16()
        return ConnectionRequestFromCamera(id, mode, data)
    }

    /** Return code of simple responses whose first byte is ret_code (record, mode switch). */
    fun returnCode(payload: ByteArray): Int? = payload.firstOrNull()?.toInt()?.and(0xFF)
}

data class DjiCameraStatus(
    val cameraMode: Int,
    val cameraStatus: Int,
    val videoResolution: Int,
    val fpsIndex: Int,
    val eisMode: Int,
    val recordTimeSeconds: Int,
    val remainCapacityMb: Long?,
    val remainTimeSeconds: Long?,
    val powerMode: Int?,
    val temperature: Int?,
    val batteryPercent: Int?,
) {
    val isRecording: Boolean get() = cameraStatus == 0x03 || cameraStatus == 0x05
    val modeName: String get() = MODES[cameraMode] ?: "Mode 0x%02X".format(cameraMode)
    val resolutionLabel: String? get() = RESOLUTIONS[videoResolution]
    val frameRate: Int? get() = FPS[fpsIndex]
    val stabilizationName: String? get() = EIS[eisMode]
    val temperatureWarning: String? get() = when (temperature) {
        1 -> "Temperature warning — recording still possible"
        2 -> "High temperature — cannot record"
        3 -> "Overheating — camera shutting down"
        else -> null
    }

    companion object {
        val MODES = mapOf(0x00 to "Slow Motion", 0x01 to "Video", 0x02 to "Timelapse", 0x05 to "Photo", 0x0A to "Hyperlapse",
            0x1A to "Live Streaming", 0x23 to "UVC Live Streaming", 0x28 to "SuperNight", 0x34 to "Subject Tracking")
        val RESOLUTIONS = mapOf(10 to "1080p", 16 to "4K 16:9", 45 to "2.7K 16:9", 66 to "1080p 9:16", 67 to "2.7K 9:16",
            95 to "2.7K 4:3", 103 to "4K 4:3", 109 to "4K 9:16")
        val FPS = mapOf(1 to 24, 2 to 25, 3 to 30, 4 to 48, 5 to 50, 6 to 60, 10 to 100, 7 to 120, 19 to 200, 8 to 240)
        val EIS = mapOf(0 to "Off", 1 to "RockSteady", 2 to "HorizonSteady", 3 to "RockSteady+", 4 to "HorizonBalancing")

        /** Parses a Camera Status Push (1D02) payload. Tolerates shorter payloads from older firmware. */
        fun parse(payload: ByteArray): DjiCameraStatus? {
            if (payload.size < 7) return null
            val r = LeReader(payload)
            val mode = r.u8(); val status = r.u8(); val res = r.u8(); val fps = r.u8(); val eis = r.u8(); val rec = r.u16()
            var capacity: Long? = null; var remain: Long? = null; var power: Int? = null; var temp: Int? = null; var battery: Int? = null
            if (payload.size >= 38) {
                r.pos = 15; capacity = r.u32()
                r.pos = 23; remain = r.u32()
                r.pos = 28; power = r.u8()
                r.pos = 30; temp = r.u8()
                r.pos = 37; battery = r.u8().takeIf { it in 0..100 }
            }
            return DjiCameraStatus(mode, status, res, fps, eis, rec, capacity, remain, power, temp, battery)
        }
    }
}

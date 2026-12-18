package com.eyeshot.domain.model

enum class DeviceCapability { CONNECTION_STATUS, CAMERA_STATUS, RECORD_CONTROL, MODE_SWITCH, LIVE_FEED, SETTINGS_WRITE }

sealed interface DeviceConnectionState {
    data object NotSupported : DeviceConnectionState
    data object Disconnected : DeviceConnectionState
    data class PermissionRequired(val permissions: List<String>) : DeviceConnectionState
    data object BluetoothOff : DeviceConnectionState
    data object Scanning : DeviceConnectionState
    data class Connecting(val deviceName: String) : DeviceConnectionState
    data class AwaitingApproval(val deviceName: String) : DeviceConnectionState
    data class Connected(val deviceName: String, val status: DeviceCameraStatus?) : DeviceConnectionState
    data class Failed(val message: String) : DeviceConnectionState
}

/** Status reported by the camera itself (only where the protocol officially supports it). */
data class DeviceCameraStatus(
    val modeName: String,
    val isRecording: Boolean,
    val resolutionLabel: String?,
    val frameRate: Int?,
    val stabilizationName: String?,
    val batteryPercent: Int?,
    val recordSeconds: Int,
    val remainingSeconds: Long?,
    val temperatureWarning: String?,
)

data class DeviceAdapterInfo(
    val id: String,
    val name: String,
    val cameraIds: List<String>,
    val capabilities: Set<DeviceCapability>,
    val experimental: Boolean,
    val description: String,
)

package com.eyeshot.camera.integration

import com.eyeshot.domain.model.DeviceAdapterInfo
import com.eyeshot.domain.model.DeviceConnectionState
import kotlinx.coroutines.flow.StateFlow

/** A transport to a physical camera. Implementations must only claim officially documented capabilities. */
interface CameraDeviceAdapter {
    val info: DeviceAdapterInfo
    val state: StateFlow<DeviceConnectionState>
    fun requiredPermissions(): List<String>
    suspend fun connect()
    suspend fun disconnect()
    suspend fun setRecording(recording: Boolean): Result<Unit>
}

package com.eyeshot.camera.integration

import android.content.Context
import com.eyeshot.domain.model.DeviceAdapterInfo
import com.eyeshot.domain.model.DeviceConnectionState
import com.eyeshot.domain.repository.DeviceIntegrationRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest

/**
 * Routes each camera to the adapter that officially supports it. Cameras without an official
 * protocol (e.g. Osmo Pocket 3) stay in guided manual mode — the app is fully usable without a connection.
 */
class DeviceIntegrationManager(context: Context) : DeviceIntegrationRepository {
    private val ble = OsmoBleAdapter(context.applicationContext)
    private val registry: List<CameraDeviceAdapter> = listOf(ble)
    private val active = MutableStateFlow<CameraDeviceAdapter?>(null)
    private val idle = MutableStateFlow<DeviceConnectionState>(DeviceConnectionState.Disconnected)

    override fun adapters(): List<DeviceAdapterInfo> = registry.map { it.info }

    override fun adapterFor(cameraId: String): DeviceAdapterInfo? = registry.firstOrNull { cameraId in it.info.cameraIds }?.info

    override val connectionState: Flow<DeviceConnectionState> = active.flatMapLatest { it?.state ?: idle }

    override fun requiredPermissions(): List<String> = ble.requiredPermissions()

    override suspend fun connect(cameraId: String) {
        val adapter = registry.firstOrNull { cameraId in it.info.cameraIds }
        if (adapter == null) {
            idle.value = DeviceConnectionState.NotSupported
            active.value = null
            return
        }
        active.value = adapter
        adapter.connect()
    }

    override suspend fun disconnect() {
        active.value?.disconnect()
        idle.value = DeviceConnectionState.Disconnected
    }

    override suspend fun setRecording(recording: Boolean): Result<Unit> =
        active.value?.setRecording(recording) ?: Result.failure(IllegalStateException("No camera connected"))
}

package com.eyeshot.camera.integration

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.eyeshot.camera.action5pro.Action5Pro
import com.eyeshot.camera.integration.djiprotocol.DjiCameraStatus
import com.eyeshot.camera.integration.djiprotocol.DjiCommands
import com.eyeshot.camera.integration.djiprotocol.DjiFrame
import com.eyeshot.camera.integration.djiprotocol.DjiFrameAssembler
import com.eyeshot.domain.model.DeviceAdapterInfo
import com.eyeshot.domain.model.DeviceCameraStatus
import com.eyeshot.domain.model.DeviceCapability
import com.eyeshot.domain.model.DeviceConnectionState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import kotlin.random.Random

/**
 * EXPERIMENTAL adapter for Osmo Action cameras using DJI's published DJI R SDK BLE protocol.
 *
 * Implemented from dji-sdk/Osmo-GPS-Controller-Demo documentation; the frame codec is verified
 * against DJI's official example frame in unit tests, but the BLE flow has not been verified on
 * hardware in this build. Capabilities: connection with on-camera approval, status push, record
 * start/stop. There is no live view and no exposure control in this protocol.
 */
@SuppressLint("MissingPermission")
class OsmoBleAdapter(private val context: Context) : CameraDeviceAdapter {

    override val info = DeviceAdapterInfo(
        id = "dji_rsdk_ble",
        name = "DJI R SDK over Bluetooth LE",
        cameraIds = listOf(Action5Pro.ID),
        capabilities = setOf(DeviceCapability.CONNECTION_STATUS, DeviceCapability.CAMERA_STATUS, DeviceCapability.RECORD_CONTROL),
        experimental = true,
        description = "Connects to Osmo Action 5 Pro using DJI's published Bluetooth protocol. Shows the camera's mode, resolution, " +
            "frame rate, stabilization and battery, and can start/stop recording. No live view or exposure control is available through this protocol.",
    )

    private val _state = MutableStateFlow<DeviceConnectionState>(DeviceConnectionState.Disconnected)
    override val state: StateFlow<DeviceConnectionState> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs = context.getSharedPreferences("eyeshot_dji_ble", Context.MODE_PRIVATE)
    private val bluetooth: BluetoothAdapter? get() = context.getSystemService(BluetoothManager::class.java)?.adapter

    private var gatt: BluetoothGatt? = null
    private var writeChar: BluetoothGattCharacteristic? = null
    private val assembler = DjiFrameAssembler()
    private val incoming = Channel<DjiFrame>(Channel.UNLIMITED)
    private val writeMutex = Mutex()
    private var pendingWrite: CompletableDeferred<Boolean>? = null
    private var servicesReady: CompletableDeferred<Boolean>? = null
    private var seq = Random.nextInt(1, 0x7FFF)
    private var deviceName = "Osmo Action"
    private var cameraDeviceId: Int = DjiCommands.CONTROLLER_DEVICE_ID
    private var lastStatus: DeviceCameraStatus? = null
    private val pendingResponses = HashMap<Int, CompletableDeferred<DjiFrame>>()

    override fun requiredPermissions(): List<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else listOf(Manifest.permission.ACCESS_FINE_LOCATION)

    private fun missingPermissions() = requiredPermissions().filter {
        ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
    }

    override suspend fun connect() {
        val missing = missingPermissions()
        if (missing.isNotEmpty()) { _state.value = DeviceConnectionState.PermissionRequired(missing); return }
        val adapter = bluetooth
        if (adapter == null) { _state.value = DeviceConnectionState.NotSupported; return }
        if (!adapter.isEnabled) { _state.value = DeviceConnectionState.BluetoothOff; return }

        _state.value = DeviceConnectionState.Scanning
        val device = scanForCamera(adapter) ?: run {
            _state.value = DeviceConnectionState.Failed("No Osmo Action found. On the camera: Settings → Wireless Connection → enable, then try again.")
            return
        }
        deviceName = runCatching { device.name }.getOrNull() ?: "Osmo Action"
        _state.value = DeviceConnectionState.Connecting(deviceName)
        if (!openGatt(device)) {
            _state.value = DeviceConnectionState.Failed("Bluetooth connection failed. Make sure the camera isn't connected to another remote.")
            closeGatt(); return
        }
        if (!handshake()) { closeGatt(); return }
        _state.value = DeviceConnectionState.Connected(deviceName, null)
        send(DjiCommands.statusSubscription(nextSeq()))
    }

    private suspend fun scanForCamera(adapter: BluetoothAdapter): BluetoothDevice? {
        val scanner = adapter.bluetoothLeScanner ?: return null
        val found = CompletableDeferred<BluetoothDevice>()
        var best: ScanResult? = null
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                if (!isSupportedDjiCamera(result.scanRecord?.bytes)) return
                if (best == null || result.rssi > best!!.rssi) best = result
            }
            override fun onScanFailed(errorCode: Int) { found.completeExceptionally(IllegalStateException("Scan failed: $errorCode")) }
        }
        scanner.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), callback)
        // Collect for a few seconds and pick the strongest signal, as DJI's reference controller does.
        withTimeoutOrNull(5_000) { found.await() }
        runCatching { scanner.stopScan(callback) }
        return best?.device
    }

    private suspend fun openGatt(device: BluetoothDevice): Boolean {
        val ready = CompletableDeferred<Boolean>().also { servicesReady = it }
        gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        return withTimeoutOrNull(15_000) { ready.await() } ?: false
    }

    private suspend fun handshake(): Boolean {
        val firstPairing = !prefs.getBoolean("paired_${deviceName}", false)
        val code = Random.nextInt(1000, 9999)
        _state.value = DeviceConnectionState.AwaitingApproval("$deviceName — confirm on the camera (code $code)")
        val requestSeq = nextSeq()
        val ack = request(DjiCommands.connectionRequest(requestSeq, pseudoMac(), firstPairing, code), 5_000)
        if (ack == null) {
            _state.value = DeviceConnectionState.Failed("The camera didn't answer the connection request.")
            return false
        }
        // Step 3: the camera sends its own connection request carrying the user's decision.
        val camReq = withTimeoutOrNull(30_000) {
            var f: DjiFrame
            do { f = incoming.receive() } while (!(f.key == 0x0019 && !f.isResponse))
            f
        }
        val parsed = camReq?.let { DjiCommands.parseConnectionRequest(it.payload) }
        if (camReq == null || parsed == null) {
            _state.value = DeviceConnectionState.Failed("Timed out waiting for approval on the camera.")
            return false
        }
        if (!parsed.approved) {
            _state.value = DeviceConnectionState.Failed("Connection was rejected on the camera.")
            return false
        }
        deviceName = parsed.modelName
        send(DjiCommands.connectionResponse(camReq.seq))
        prefs.edit().putBoolean("paired_${deviceName}", true).apply()
        return true
    }

    override suspend fun disconnect() {
        closeGatt()
        _state.value = DeviceConnectionState.Disconnected
    }

    override suspend fun setRecording(recording: Boolean): Result<Unit> {
        if (_state.value !is DeviceConnectionState.Connected) return Result.failure(IllegalStateException("Camera not connected"))
        val resp = request(DjiCommands.recordControl(nextSeq(), recording, cameraDeviceId), 3_000)
            ?: return Result.failure(IllegalStateException("No response from camera"))
        return if (DjiCommands.returnCode(resp.payload) == 0) Result.success(Unit)
        else Result.failure(IllegalStateException("Camera refused the command (code ${DjiCommands.returnCode(resp.payload)})"))
    }

    private suspend fun request(frame: DjiFrame, timeoutMs: Long): DjiFrame? {
        val deferred = CompletableDeferred<DjiFrame>()
        synchronized(pendingResponses) { pendingResponses[frame.seq] = deferred }
        if (!send(frame)) return null
        return withTimeoutOrNull(timeoutMs) { deferred.await() }.also { synchronized(pendingResponses) { pendingResponses.remove(frame.seq) } }
    }

    @Suppress("DEPRECATION")
    private suspend fun send(frame: DjiFrame): Boolean = writeMutex.withLock {
        val g = gatt ?: return false
        val c = writeChar ?: return false
        val bytes = frame.encode()
        val done = CompletableDeferred<Boolean>().also { pendingWrite = it }
        val started = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeCharacteristic(c, bytes, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == android.bluetooth.BluetoothStatusCodes.SUCCESS
        } else {
            c.value = bytes
            c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            g.writeCharacteristic(c)
        }
        if (!started) return false
        withTimeoutOrNull(2_000) { done.await() } ?: false
    }

    private fun onFrame(frame: DjiFrame) {
        if (frame.isResponse) {
            synchronized(pendingResponses) { pendingResponses[frame.seq] }?.complete(frame)
            return
        }
        if (frame.key == 0x1D02) {
            DjiCameraStatus.parse(frame.payload)?.let { s ->
                val status = DeviceCameraStatus(
                    modeName = s.modeName, isRecording = s.isRecording, resolutionLabel = s.resolutionLabel,
                    frameRate = s.frameRate, stabilizationName = s.stabilizationName, batteryPercent = s.batteryPercent,
                    recordSeconds = s.recordTimeSeconds, remainingSeconds = s.remainTimeSeconds, temperatureWarning = s.temperatureWarning,
                )
                lastStatus = status
                if (_state.value is DeviceConnectionState.Connected) _state.value = DeviceConnectionState.Connected(deviceName, status)
            }
            return
        }
        incoming.trySend(frame)
    }

    @Suppress("DEPRECATION")
    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                g.requestMtu(247)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                servicesReady?.complete(false)
                if (_state.value is DeviceConnectionState.Connected) _state.value = DeviceConnectionState.Disconnected
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) { g.discoverServices() }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val service = g.getService(SERVICE_UUID)
            val notify = service?.getCharacteristic(NOTIFY_UUID)
            writeChar = service?.getCharacteristic(WRITE_UUID)
            if (notify == null || writeChar == null) { servicesReady?.complete(false); return }
            g.setCharacteristicNotification(notify, true)
            val cccd = notify.getDescriptor(CCCD_UUID)
            if (cccd == null) { servicesReady?.complete(true); return }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            } else {
                cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                g.writeDescriptor(cccd)
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            servicesReady?.complete(status == BluetoothGatt.GATT_SUCCESS)
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            pendingWrite?.complete(status == BluetoothGatt.GATT_SUCCESS)
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            if (characteristic.uuid == NOTIFY_UUID) scope.launch { assembler.feed(value).forEach(::onFrame) }
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && characteristic.uuid == NOTIFY_UUID) {
                val v = characteristic.value ?: return
                scope.launch { assembler.feed(v).forEach(::onFrame) }
            }
        }
    }

    private fun closeGatt() {
        runCatching { gatt?.disconnect(); gatt?.close() }
        gatt = null; writeChar = null
    }

    private fun nextSeq(): Int { seq = (seq + 1) and 0xFFFF; return seq }

    /** Android hides the real Bluetooth MAC from apps; use a stable, locally administered pseudo-address. */
    private fun pseudoMac(): ByteArray {
        val stored = prefs.getString("pseudo_mac", null)
        val mac = stored?.split(":")?.map { it.toInt(16).toByte() }?.toByteArray()
        if (mac != null && mac.size == 6) return mac
        val fresh = Random.nextBytes(6).also { it[0] = ((it[0].toInt() and 0xFC) or 0x02).toByte() }
        prefs.edit().putString("pseudo_mac", fresh.joinToString(":") { "%02X".format(it) }).apply()
        return fresh
    }

    companion object {
        val SERVICE_UUID: UUID = UUID.fromString("0000fff0-0000-1000-8000-00805f9b34fb")
        val NOTIFY_UUID: UUID = UUID.fromString("0000fff4-0000-1000-8000-00805f9b34fb")
        val WRITE_UUID: UUID = UUID.fromString("0000fff5-0000-1000-8000-00805f9b34fb")
        val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

        /**
         * DJI: a supported camera advertises manufacturer data whose bytes 0, 1 and 4 are
         * 0xAA, 0x08, 0xFA. Parsed from raw advertising AD structures (type 0xFF).
         */
        fun isSupportedDjiCamera(advertisement: ByteArray?): Boolean {
            if (advertisement == null) return false
            var i = 0
            while (i < advertisement.size) {
                val len = advertisement[i].toInt() and 0xFF
                if (len == 0 || i + len >= advertisement.size) break
                val type = advertisement[i + 1].toInt() and 0xFF
                if (type == 0xFF && len >= 6) {
                    val d = i + 2
                    if ((advertisement[d].toInt() and 0xFF) == 0xAA && (advertisement[d + 1].toInt() and 0xFF) == 0x08 &&
                        (advertisement[d + 4].toInt() and 0xFF) == 0xFA) return true
                }
                i += len + 1
            }
            return false
        }
    }
}

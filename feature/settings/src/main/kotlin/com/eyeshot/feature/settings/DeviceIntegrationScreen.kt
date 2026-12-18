package com.eyeshot.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eyeshot.core.common.Format
import com.eyeshot.core.designsystem.component.*
import com.eyeshot.core.designsystem.theme.EyeColors
import com.eyeshot.core.media.ShareUtils
import com.eyeshot.core.navigation.Navigator
import com.eyeshot.domain.model.*
import com.eyeshot.domain.repository.AppGraph
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class DeviceViewModel(private val graph: AppGraph) : ViewModel() {
    val camera = graph.cameras.observeSelected().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val state = graph.devices.connectionState.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DeviceConnectionState.Disconnected)
    val message = MutableSharedFlow<String>(extraBufferCapacity = 2)
    fun permissions() = graph.devices.requiredPermissions()
    fun adapterFor(id: String) = graph.devices.adapterFor(id)
    fun connect() = viewModelScope.launch { camera.value?.let { graph.devices.connect(it.profile.id) } }
    fun disconnect() = viewModelScope.launch { graph.devices.disconnect() }
    fun record(on: Boolean) = viewModelScope.launch { graph.devices.setRecording(on).onFailure { message.emit(it.message ?: "Command failed") } }
}

@Composable
fun DeviceIntegrationScreen(vm: DeviceViewModel, navigator: Navigator) {
    val camera by vm.camera.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm) { vm.message.collect { snackbar.showSnackbar(it) } }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.all { it }) vm.connect()
    }

    Scaffold(containerColor = Color.Black, snackbarHost = { SnackbarHost(snackbar) }, topBar = { BackTopBar("Camera link", navigator::back) }) { pad ->
        val def = camera
        if (def == null) { Box(Modifier.fillMaxSize().padding(pad)) { CircularProgressIndicator(Modifier.align(Alignment.Center)) }; return@Scaffold }
        val integration = def.profile.integration
        val adapter = vm.adapterFor(def.profile.id)
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    Eyebrow(def.profile.name)
                    Text(if (integration.officialProtocolAvailable) "Official protocol available" else "No official third-party interface", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(6.dp))
                    Text(integration.summary, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    Capability("Connection & camera status", integration.supportsStatus)
                    Capability("Start / stop recording", integration.supportsRecordControl)
                    Capability("Live video feed", integration.supportsLiveFeed)
                    Capability("Change exposure settings remotely", false)
                    Spacer(Modifier.height(8.dp))
                    Text("Sources checked", style = MaterialTheme.typography.labelLarge, color = EyeColors.Muted)
                    integration.sources.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted) }
                }
            }
            item {
                MessageBanner(
                    "EyeShot is fully usable without a connected camera: every guide, setting and Shoot Mode works in manual mode. Set values on the camera itself.",
                    color = EyeColors.Info, icon = Icons.Rounded.Info,
                )
            }
            if (adapter == null) item {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text("Manual guide mode", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Because no official interface exists for ${def.profile.name}, EyeShot doesn't attempt to connect to it (reverse-engineered access could be unreliable or break with firmware updates).",
                        style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted,
                    )
                }
            } else {
                item {
                    GlassCard(Modifier.fillMaxWidth(), highlight = true) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(adapter.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            if (adapter.experimental) Tag("Experimental", color = EyeColors.Warning)
                        }
                        Text(adapter.description, style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
                        Spacer(Modifier.height(12.dp))
                        StateView(state)
                        Spacer(Modifier.height(12.dp))
                        when (state) {
                            is DeviceConnectionState.Connected -> {
                                val rec = (state as DeviceConnectionState.Connected).status?.isRecording == true
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button({ vm.record(!rec) }, colors = ButtonDefaults.buttonColors(containerColor = if (rec) EyeColors.Danger else EyeColors.Amber)) {
                                        Icon(if (rec) Icons.Rounded.Stop else Icons.Rounded.FiberManualRecord, null); Spacer(Modifier.width(6.dp)); Text(if (rec) "Stop recording" else "Start recording")
                                    }
                                    OutlinedButton(vm::disconnect) { Text("Disconnect") }
                                }
                            }
                            DeviceConnectionState.Scanning, is DeviceConnectionState.Connecting, is DeviceConnectionState.AwaitingApproval ->
                                OutlinedButton(vm::disconnect) { Text("Cancel") }
                            else -> Button({ permissionLauncher.launch(vm.permissions().toTypedArray()) }) {
                                Icon(Icons.Rounded.BluetoothSearching, null); Spacer(Modifier.width(6.dp)); Text("Find & connect")
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "First pairing: the camera asks you to approve the connection on its screen. Bluetooth is used only to talk to the camera — EyeShot doesn't use your location.",
                            style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted,
                        )
                    }
                }
            }
            item {
                TextButton({ ShareUtils.openUrl(context, "https://github.com/dji-sdk/Osmo-GPS-Controller-Demo") }) { Text("Open DJI's published protocol documentation") }
            }
        }
    }
}

@Composable
private fun Capability(label: String, supported: Boolean) {
    Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (supported) Icons.Rounded.CheckCircle else Icons.Rounded.Cancel, null, tint = if (supported) EyeColors.Success else EyeColors.Faint, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = if (supported) EyeColors.Text else EyeColors.Muted)
    }
}

@Composable
private fun StateView(state: DeviceConnectionState) {
    val (dot, text) = when (state) {
        DeviceConnectionState.NotSupported -> EyeColors.Faint to "This camera can't be connected."
        DeviceConnectionState.Disconnected -> EyeColors.Faint to "Not connected"
        is DeviceConnectionState.PermissionRequired -> EyeColors.Warning to "Bluetooth permission needed"
        DeviceConnectionState.BluetoothOff -> EyeColors.Warning to "Turn on Bluetooth and try again"
        DeviceConnectionState.Scanning -> EyeColors.Amber to "Searching for the camera… keep it on and nearby"
        is DeviceConnectionState.Connecting -> EyeColors.Amber to "Connecting to ${state.deviceName}…"
        is DeviceConnectionState.AwaitingApproval -> EyeColors.Amber to "Approve the connection on ${state.deviceName}'s screen"
        is DeviceConnectionState.Connected -> EyeColors.Success to "Connected to ${state.deviceName}"
        is DeviceConnectionState.Failed -> EyeColors.Danger to state.message
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
    if (state is DeviceConnectionState.Connected) state.status?.let { s ->
        Spacer(Modifier.height(8.dp))
        KeyValueRow("Mode", s.modeName)
        KeyValueRow("Recording", if (s.isRecording) "Yes · ${Format.duration(s.recordSeconds * 1000L)}" else "No")
        s.resolutionLabel?.let { KeyValueRow("Resolution", it) }
        s.frameRate?.let { KeyValueRow("Frame rate", "$it fps") }
        s.stabilizationName?.let { KeyValueRow("Stabilisation", it) }
        s.batteryPercent?.let { KeyValueRow("Battery", "$it%") }
        s.remainingSeconds?.let { KeyValueRow("Space left", Format.duration(it * 1000)) }
        s.temperatureWarning?.let { KeyValueRow("Temperature", it, valueColor = EyeColors.Warning) }
    }
}

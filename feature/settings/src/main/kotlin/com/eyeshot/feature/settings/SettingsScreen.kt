package com.eyeshot.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.eyeshot.core.common.Format
import com.eyeshot.core.designsystem.component.*
import com.eyeshot.core.designsystem.theme.EyeColors
import com.eyeshot.core.navigation.Navigator
import com.eyeshot.core.navigation.Route
import com.eyeshot.core.navigation.rememberAppGraph
import com.eyeshot.domain.model.*
import com.eyeshot.domain.repository.AppGraph
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class SettingsViewModel(private val graph: AppGraph) : ViewModel() {
    val prefs = graph.preferences.preferences.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val cameras = graph.cameras.definitions()
    val cacheBytes = MutableStateFlow<Long?>(null)
    val message = MutableSharedFlow<String>(extraBufferCapacity = 2)

    init { refreshCache() }
    fun update(t: (UserPreferences) -> UserPreferences) = viewModelScope.launch { graph.preferences.update(t) }
    fun refreshCache() = viewModelScope.launch { cacheBytes.value = graph.storage.cacheSizeBytes() }
    fun clearCache() = viewModelScope.launch {
        val freed = graph.storage.clearCaches()
        message.emit("Freed ${Format.fileSize(freed)}")
        refreshCache()
    }
}

fun NavGraphBuilder.settingsScreens(navigator: Navigator) {
    composable<Route.Settings> {
        val graph = rememberAppGraph()
        val vm: SettingsViewModel = viewModel { SettingsViewModel(graph) }
        SettingsScreen(vm, navigator)
    }
    composable<Route.CameraSettings> { entry ->
        val id = entry.toRoute<Route.CameraSettings>().cameraId
        val graph = rememberAppGraph()
        val vm: CameraSettingsViewModel = viewModel(key = "cam_$id") { CameraSettingsViewModel(graph, id) }
        CameraSettingsScreen(vm, navigator)
    }
    composable<Route.DeviceIntegration> {
        val graph = rememberAppGraph()
        val vm: DeviceViewModel = viewModel { DeviceViewModel(graph) }
        DeviceIntegrationScreen(vm, navigator)
    }
}

@Composable
fun SettingsScreen(vm: SettingsViewModel, navigator: Navigator) {
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val cache by vm.cacheBytes.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    LaunchedEffect(vm) { vm.message.collect { snackbar.showSnackbar(it) } }
    val p = prefs ?: return

    Scaffold(containerColor = Color.Black, snackbarHost = { SnackbarHost(snackbar) }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Eyebrow("Settings")
                Text("Your kit & preferences", style = MaterialTheme.typography.headlineMedium)
            }
            item {
                Group("Camera", Icons.Rounded.Videocam) {
                    vm.cameras.forEach { d ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { vm.update { it.copy(defaultCameraId = d.profile.id) } }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(p.defaultCameraId == d.profile.id, { vm.update { it.copy(defaultCameraId = d.profile.id) } })
                            Column(Modifier.weight(1f)) {
                                Text(d.profile.name, style = MaterialTheme.typography.bodyLarge)
                                Text("${d.profile.sensor} · f/${d.profile.fixedAperture} fixed · ${d.profile.stabilization.label}", style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
                            }
                        }
                    }
                    NavRow("Camera profile, presets & calculator", Icons.Rounded.Tune) { navigator.navigate(Route.CameraSettings(p.defaultCameraId)) }
                    NavRow("Camera link (Bluetooth, experimental)", Icons.Rounded.Bluetooth) { navigator.navigate(Route.DeviceIntegration) }
                }
            }
            item {
                Group("Shooting", Icons.Rounded.CameraRoll) {
                    Text("Mains frequency (for flicker-free shutter)", style = MaterialTheme.typography.bodyMedium)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        MainsFrequency.entries.forEachIndexed { i, m ->
                            SegmentedButton(p.mains == m, { vm.update { it.copy(mains = m) } }, SegmentedButtonDefaults.itemShape(i, 2)) { Text("${m.hz} Hz") }
                        }
                    }
                    Text("Distances", style = MaterialTheme.typography.bodyMedium)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        DistanceUnit.entries.forEachIndexed { i, u ->
                            SegmentedButton(p.distanceUnit == u, { vm.update { it.copy(distanceUnit = u) } }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(if (u == DistanceUnit.METERS) "Metres" else "Feet") }
                        }
                    }
                    SwitchRow("Voice-guided instructions", "Shoot Mode reads steps aloud and calls action/cut", p.voiceGuidance) { v -> vm.update { it.copy(voiceGuidance = v) } }
                    SwitchRow("Haptic cues", "Vibrate at the start and end of the take timer", p.haptics) { v -> vm.update { it.copy(haptics = v) } }
                    SwitchRow("Keep screen on in Shoot Mode", null, p.keepScreenOn) { v -> vm.update { it.copy(keepScreenOn = v) } }
                }
            }
            item {
                Group("Video analysis", Icons.Rounded.AutoAwesomeMotion) {
                    AnalysisQuality.entries.forEach { q ->
                        Row(Modifier.fillMaxWidth().clickable { vm.update { it.copy(analysisQuality = q) } }, verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(p.analysisQuality == q, { vm.update { it.copy(analysisQuality = q) } })
                            Column { Text(q.label); Text(q.description, style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted) }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Cut sensitivity: ${(p.cutSensitivity * 100).roundToInt()}%", style = MaterialTheme.typography.bodyMedium)
                    var s by remember(p.cutSensitivity) { mutableFloatStateOf(p.cutSensitivity) }
                    Slider(s, { s = it }, onValueChangeFinished = { vm.update { it.copy(cutSensitivity = s) } })
                    Text("Higher finds more cuts (and more false ones). Applies to the next analysis.", style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
                }
            }
            item {
                Group("Content", Icons.Rounded.Folder) {
                    SwitchRow("Show sample project", "A clearly labelled example project. It is never mixed with your analysed videos.", p.showSampleProject) { v -> vm.update { it.copy(showSampleProject = v) } }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("Cache & exports", style = MaterialTheme.typography.bodyLarge)
                            Text(cache?.let { Format.fileSize(it) } ?: "Calculating…", style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
                        }
                        OutlinedButton(vm::clearCache) { Text("Clear") }
                    }
                    Text("Clearing never deletes projects, analysed shots, thumbnails or imported videos.", style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
                }
            }
            item {
                Group("Privacy", Icons.Rounded.Shield) {
                    BulletList(listOf(
                        "Videos are analysed on this phone. EyeShot has no server and never uploads your videos.",
                        "The only network use is downloading a direct video link you paste, after you confirm.",
                        "Links to social platforms are saved as links only; EyeShot doesn't download from them.",
                        "Camera, Bluetooth and notification permissions are requested only when a feature needs them.",
                    ))
                }
            }
            item {
                Group("About", Icons.Rounded.Info) {
                    val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "" }
                    KeyValueRow("Version", version)
                    KeyValueRow("Shot library", "42 techniques · fully offline")
                    Text(
                        "EyeShot is an independent app and is not affiliated with or endorsed by DJI. DJI, Osmo, Pocket and Action are trademarks of SZ DJI Technology Co., Ltd. " +
                            "Built with OpenCV (Apache 2.0), LiteRT (Apache 2.0), AndroidX Media3 and CameraX.",
                        style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted,
                    )
                }
            }
        }
    }
}

@Composable
internal fun Group(title: String, icon: ImageVector, content: @Composable ColumnScope.() -> Unit) {
    GlassCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = EyeColors.Amber, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun NavRow(title: String, icon: ImageVector, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 12.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = EyeColors.Muted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(title, Modifier.weight(1f))
        Icon(Icons.Rounded.ChevronRight, null, tint = EyeColors.Muted)
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
        }
        Switch(checked, onChange)
    }
}

package com.eyeshot.feature.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eyeshot.core.designsystem.component.*
import com.eyeshot.core.designsystem.theme.EyeColors
import com.eyeshot.core.navigation.Navigator
import com.eyeshot.domain.model.*
import com.eyeshot.domain.repository.AppGraph
import com.eyeshot.domain.usecase.CameraSettingsEngine
import com.eyeshot.domain.usecase.PresetCatalog
import kotlinx.coroutines.flow.*

class CameraSettingsViewModel(graph: AppGraph, initialCameraId: String?) : ViewModel() {
    val definitions = graph.cameras.definitions()
    val presets = graph.presets.observePresets().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PresetCatalog.builtIn)
    val prefs = graph.preferences.preferences.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPreferences())
    val cameraId = MutableStateFlow(initialCameraId)
    private val engine = CameraSettingsEngine()
    fun recommend(def: CameraDefinition, c: ShootingConditions) = engine.recommend(def, c)
}

@Composable
fun CameraSettingsScreen(vm: CameraSettingsViewModel, navigator: Navigator) {
    val presets by vm.presets.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val cameraIdState by vm.cameraId.collectAsStateWithLifecycle()
    val def = vm.definitions.firstOrNull { it.profile.id == (cameraIdState ?: prefs.defaultCameraId) } ?: vm.definitions.first()
    var preset by remember { mutableStateOf<ShootingPreset?>(presets.firstOrNull()) }
    var lighting by remember { mutableStateOf(LightingCondition.BRIGHT_SUN) }
    var intent by remember { mutableStateOf(ShotIntent.CINEMATIC) }
    var artificial by remember { mutableStateOf(false) }
    var grade by remember { mutableStateOf(false) }
    var tab by remember { mutableIntStateOf(0) }

    val conditions = remember(preset, lighting, intent, artificial, grade, prefs.mains) {
        val base = ShootingConditions(lighting, intent, artificialLight = artificial, mains = prefs.mains, planToGrade = grade)
        preset?.let { PresetCatalog.conditionsFor(it, base) } ?: base
    }
    val settings = remember(def, conditions) { vm.recommend(def, conditions) }

    Scaffold(containerColor = Color.Black, topBar = { BackTopBar("Camera settings", navigator::back) }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(bottom = 40.dp)) {
            item {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    vm.definitions.forEachIndexed { i, d ->
                        SegmentedButton(d.profile.id == def.profile.id, { vm.cameraId.value = d.profile.id }, SegmentedButtonDefaults.itemShape(i, vm.definitions.size)) {
                            Text(d.profile.name.removePrefix("DJI ").removePrefix("Osmo "), maxLines = 1)
                        }
                    }
                }
                TabRow(tab, containerColor = Color.Black, modifier = Modifier.padding(top = 8.dp)) {
                    listOf("Calculator", "Camera profile", "Setup guide").forEachIndexed { i, t -> Tab(tab == i, { tab = i }, text = { Text(t) }) }
                }
            }
            when (tab) {
                0 -> {
                    item {
                        Text("Presets", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp))
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item { FilterChip(preset == null, { preset = null }, { Text("Custom") }) }
                            items(presets, key = { it.id }) { p -> FilterChip(preset?.id == p.id, { preset = p }, { Text(p.name) }) }
                        }
                        preset?.let { Text(it.description, style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
                    }
                    if (preset == null) item {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                ChoiceButton("Light", lighting, LightingCondition.entries, { it.label }, { lighting = it }, Modifier.weight(1f))
                                ChoiceButton("Goal", intent, ShotIntent.entries, { it.label }, { intent = it }, Modifier.weight(1f))
                            }
                        }
                    }
                    item {
                        Column(Modifier.padding(horizontal = 16.dp)) {
                            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Checkbox(artificial, { artificial = it }); Text("Under artificial (mains) lighting", style = MaterialTheme.typography.bodyMedium)
                            }
                            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Checkbox(grade, { grade = it }); Text("I'll colour-grade (log profile)", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    item { CameraSettingsCard(settings, def.profile, Modifier.padding(16.dp)) }
                    item {
                        GlassCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                            Text("How EyeShot picks these", style = MaterialTheme.typography.titleSmall)
                            BulletList(listOf(
                                "Shutter follows the 180° rule: 24 fps → 1/48 (1/50 on camera), 30 fps → 1/60, 60 fps → 1/120.",
                                "Aperture is fixed (f/${def.profile.fixedAperture}), so brightness is balanced with ND filters first, then ISO.",
                                "If even the strongest ${def.profile.ndFilterProductName} can't hold 180°, the shutter is raised and EyeShot tells you.",
                                "In low light the shutter opens to 1/frame-rate before ISO climbs past the camera's clean range (≤ ISO ${def.profile.isoComfortMax}).",
                                "Under ${prefs.mains.hz} Hz mains light, shutter speeds snap to flicker-safe values.",
                            ))
                        }
                    }
                }
                1 -> item { ProfileCard(def.profile) }
                else -> item {
                    GlassCard(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text("Set up ${def.profile.name} manually", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        def.rules.manualSetupGuide().forEachIndexed { i, step ->
                            NumberedStep(i + 1, "${step.title} — ${step.detail}")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileCard(p: CameraProfile) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassCard(Modifier.fillMaxWidth()) {
            Text(p.name, style = MaterialTheme.typography.titleLarge)
            Text(p.manufacturer, style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
            Spacer(Modifier.height(8.dp))
            KeyValueRow("Sensor", p.sensor)
            KeyValueRow("Aperture", "f/${p.fixedAperture} — fixed, not adjustable")
            p.equivalentFocalLengthMm?.let { KeyValueRow("Lens", "${it.toInt()} mm equivalent") }
            KeyValueRow("Field of view", "${p.horizontalFovDegrees.toInt()}° horizontal (16:9)")
            KeyValueRow("Focus", p.focusSystem.label + (p.minimumFocusDistanceM?.let { " · closest ≈ ${(it * 100).toInt()} cm" } ?: ""))
            KeyValueRow("Stabilisation", p.stabilization.label)
            KeyValueRow("ISO (video)", "${p.isoMin}–${p.isoMax} · clean up to ${p.isoComfortMax}")
            KeyValueRow("EV compensation", "${p.evMin}…+${p.evMax} in ${p.evStep} steps")
            KeyValueRow("White balance", "${p.whiteBalanceMinK}–${p.whiteBalanceMaxK} K")
            KeyValueRow("Colour", p.colorProfiles.joinToString())
            KeyValueRow("ND filters", p.ndFilters.joinToString { it.name } + " (${p.ndFilterProductName})")
        }
        GlassCard(Modifier.fillMaxWidth()) {
            Text("Video modes", style = MaterialTheme.typography.titleMedium)
            p.videoModes.forEach { m ->
                KeyValueRow(m.resolution.label + " " + m.resolution.aspect, m.frameRates.joinToString(" / ") + " fps" + (m.slowMotionFrom?.let { " (≥$it in Slow-Mo)" } ?: ""))
            }
        }
        GlassCard(Modifier.fillMaxWidth()) {
            Text("Stabilisation modes", style = MaterialTheme.typography.titleMedium)
            p.stabilizationModes.forEach { s ->
                Column(Modifier.padding(vertical = 6.dp)) {
                    Text(s.name, style = MaterialTheme.typography.titleSmall, color = EyeColors.Amber)
                    Text(s.description, style = MaterialTheme.typography.bodySmall)
                    s.limitation?.let { Text("Limit: $it", style = MaterialTheme.typography.bodySmall, color = EyeColors.Warning) }
                }
            }
            if (p.fovOptions.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text("Field-of-view options", style = MaterialTheme.typography.titleSmall)
                p.fovOptions.forEach { KeyValueRow(it.name, it.description) }
            }
        }
        GlassCard(Modifier.fillMaxWidth()) {
            Text("Highlights", style = MaterialTheme.typography.titleMedium)
            BulletList(p.highlights)
            Spacer(Modifier.height(6.dp))
            Text(p.specNote, style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
        }
    }
}

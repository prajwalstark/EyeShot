package com.eyeshot.feature.recreate

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eyeshot.core.common.Format
import com.eyeshot.core.designsystem.component.*
import com.eyeshot.core.designsystem.theme.EyeColors
import com.eyeshot.core.designsystem.theme.TimecodeStyle
import com.eyeshot.core.navigation.Navigator
import com.eyeshot.core.navigation.Route
import com.eyeshot.domain.model.*
import com.eyeshot.domain.repository.AppGraph
import com.eyeshot.domain.usecase.CameraSettingsEngine
import com.eyeshot.domain.usecase.ShotGuidance
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlin.math.abs

class ShotDetailViewModel(private val graph: AppGraph, shotId: Long) : ViewModel() {
    val shot = graph.shots.observeShot(shotId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val camera = graph.cameras.observeSelected().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val prefs = graph.preferences.preferences.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPreferences())
    val video = shot.filterNotNull().flatMapLatest { graph.references.observe(it.videoId) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    private val engine = CameraSettingsEngine()

    fun recommend(def: CameraDefinition, s: DetectedShot, lighting: LightingCondition, mains: MainsFrequency): CameraSettings =
        engine.recommend(def, ShotGuidance.conditionsFor(s, lighting, mains))

    /** Any manual correction marks a detected shot as user-edited so it is never mistaken for raw detection. */
    fun update(transform: (DetectedShot) -> DetectedShot) = viewModelScope.launch {
        val s = shot.value ?: return@launch
        val updated = transform(s)
        graph.shots.updateShot(updated.copy(origin = if (s.origin == DataOrigin.DETECTED) DataOrigin.USER_EDITED else s.origin))
    }
}

/** A sensible default for "the light you'll shoot in", based on the reference's tonal key. */
internal fun guessLighting(note: String?): LightingCondition = when {
    note == null -> LightingCondition.OVERCAST
    note.startsWith("Low-key") -> LightingCondition.INDOOR
    note.startsWith("High-key") -> LightingCondition.BRIGHT_SUN
    "backlit" in note -> LightingCondition.GOLDEN_HOUR
    else -> LightingCondition.OVERCAST
}

@Composable
fun ShotDetailScreen(vm: ShotDetailViewModel, navigator: Navigator) {
    val shot by vm.shot.collectAsStateWithLifecycle()
    val camera by vm.camera.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val video by vm.video.collectAsStateWithLifecycle()
    var notes by remember(shot?.id) { mutableStateOf(shot?.notes ?: "") }
    val s = shot
    var lighting by remember(s?.id) { mutableStateOf(guessLighting(s?.lightingNote)) }

    Scaffold(containerColor = Color.Black, topBar = { BackTopBar(if (s != null) "Shot ${s.index + 1}" else "Shot", navigator::back) }) { pad ->
        if (s == null) { Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return@Scaffold }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Thumbnail(s.thumbnailPath, Modifier.fillMaxWidth().aspectRatio(16f / 9f)) { Icon(Icons.Rounded.Movie, null, tint = EyeColors.Faint) }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${Format.timestamp(s.startMs)} → ${Format.timestamp(s.endMs)}", style = TimecodeStyle)
                    Spacer(Modifier.width(8.dp))
                    Text(Format.duration(s.durationMs), style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
                    Spacer(Modifier.weight(1f))
                    OriginTag(s.origin)
                }
                if (s.origin == DataOrigin.DEMO || video?.isDemo == true) { Spacer(Modifier.height(8.dp)); SampleDataBanner() }
                if (s.palette.isNotEmpty()) { Spacer(Modifier.height(10.dp)); PaletteSwatches(s.palette, Modifier.fillMaxWidth()) }
            }
            item {
                Button({ navigator.navigate(Route.ShootMode(shotId = s.id)) }, Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.CenterFocusStrong, null); Spacer(Modifier.width(8.dp)); Text("Recreate in Shoot Mode")
                }
                OutlinedButton({ navigator.navigate(Route.VideoCompare(shotId = s.id)) }, Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Compare, null); Spacer(Modifier.width(8.dp)); Text("Compare my take")
                }
            }
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text("What EyeShot found", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (s.origin == DataOrigin.DETECTED) "Estimates from on-device analysis. Tap a value to correct it."
                        else "Values you can edit. Corrections are saved and marked as yours.",
                        style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted,
                    )
                    Spacer(Modifier.height(10.dp))
                    AttributeRow("Camera movement", s.movement, CameraMovement.entries, { it.label }, s.confidence.movement, s.origin) { m -> vm.update { it.copy(movement = m) } }
                    if (s.movementAlternatives.isNotEmpty() && s.origin == DataOrigin.DETECTED) Text(
                        "Could also be: " + s.movementAlternatives.joinToString { it.label }, style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted,
                    )
                    AttributeRow("Framing", s.framing, Framing.entries, { it.label }, s.confidence.framing, s.origin) { f -> vm.update { it.copy(framing = f) } }
                    AttributeRow("Camera angle", s.angle, CameraAngle.entries, { it.label }, s.confidence.angle, s.origin) { a -> vm.update { it.copy(angle = a) } }
                    AttributeRow("Subject movement", s.subjectMovement, SubjectMovement.entries, { it.label }, null, s.origin) { m -> vm.update { it.copy(subjectMovement = m) } }
                    AttributeRow(if (s.index == 0) "Opening" else "Transition in", s.transitionIn, TransitionType.entries, { it.label }, if (s.index == 0) null else s.confidence.transition, s.origin) { t -> vm.update { it.copy(transitionIn = t) } }
                    s.lightingNote?.let { KeyValueRow("Lighting", it) }
                }
            }
            s.motion?.let { m ->
                item {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text("Measured motion", style = MaterialTheme.typography.titleMedium)
                        Text("Raw numbers behind the movement estimate (image motion, not camera position).", style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
                        KeyValueRow("Horizontal", "%.1f%% of frame / s".format(abs(m.dxPerSec) * 100) + if (m.dxPerSec > 0.005) " → content moves right" else if (m.dxPerSec < -0.005) " → content moves left" else "", mono = true)
                        KeyValueRow("Vertical", "%.1f%% of frame / s".format(abs(m.dyPerSec) * 100), mono = true)
                        KeyValueRow("Scale", "%+.1f%% / s".format(m.scalePerSec * 100), mono = true)
                        KeyValueRow("Roll", "%+.1f° / s".format(m.rotationDegPerSec), mono = true)
                        KeyValueRow("Shake", "%.2f%%".format(m.jitter * 100), mono = true)
                        KeyValueRow("Parallax", "%.3f".format(m.parallax), mono = true)
                        m.horizonTiltDeg?.let { KeyValueRow("Horizon tilt", "%.1f°".format(it), mono = true) }
                    }
                }
            }
            camera?.let { def ->
                item {
                    val guide = remember(s, def) { ShotGuidance.guide(s, def) }
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text(guide.headline, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        KeyValueRow("Camera position", guide.cameraPosition)
                        KeyValueRow("Camera height", guide.cameraHeight)
                        KeyValueRow("Subject", guide.subjectPosition)
                        guide.distance?.let { d ->
                            KeyValueRow("Distance", "≈ " + Format.distance(d.meters, prefs.distanceUnit == DistanceUnit.FEET))
                            d.warning?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = EyeColors.Warning) }
                        }
                        KeyValueRow("Speed", guide.movementSpeed)
                        KeyValueRow("Record for", "%.0f s (includes handles)".format(guide.recordSeconds))
                        Spacer(Modifier.height(6.dp))
                        guide.steps.forEachIndexed { i, st -> NumberedStep(i + 1, st) }
                    }
                }
                item {
                    ChoiceButton("Light you'll shoot in", lighting, LightingCondition.entries, { it.label }, { lighting = it })
                    Spacer(Modifier.height(8.dp))
                    val settings = remember(s, def, lighting, prefs.mains) { vm.recommend(def, s, lighting, prefs.mains) }
                    CameraSettingsCard(settings, def.profile)
                }
            }
            item {
                OutlinedTextField(
                    notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth(), minLines = 3, shape = RoundedCornerShape(14.dp),
                )
                TextButton({ vm.update { it.copy(notes = notes) } }, enabled = notes != s.notes) { Text("Save notes") }
            }
        }
    }
}

@Composable
private fun <T> AttributeRow(label: String, value: T, options: List<T>, display: (T) -> String, confidence: Float?, origin: DataOrigin, onChange: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = EyeColors.Muted, modifier = Modifier.weight(0.4f))
        Box(Modifier.weight(0.6f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton({ open = true }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                    Text(display(value), style = MaterialTheme.typography.bodyMedium, color = if (value.toString() == "UNKNOWN") EyeColors.Faint else EyeColors.Text)
                    Icon(Icons.Rounded.ArrowDropDown, null)
                }
                if (confidence != null && origin == DataOrigin.DETECTED) ConfidenceTag(confidence)
            }
            DropdownMenu(open, { open = false }) { options.forEach { o -> DropdownMenuItem({ Text(display(o)) }, { open = false; onChange(o) }) } }
        }
    }
}

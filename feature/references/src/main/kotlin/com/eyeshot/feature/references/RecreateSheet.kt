package com.eyeshot.feature.references

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eyeshot.core.designsystem.component.*
import com.eyeshot.core.designsystem.diagram.ShotPreview
import com.eyeshot.core.designsystem.theme.EyeColors
import com.eyeshot.domain.model.GearFit
import com.eyeshot.domain.model.LightingCondition
import kotlin.math.roundToInt

/**
 * Turns a reference page into a plan for the user's own camera: which technique it shows, whether the camera can do it,
 * the settings for their light, and the steps. The technique comes from the page's address and title, never from the clip.
 */
@Composable
fun RecreateSheet(vm: WebReferenceViewModel, page: PageInfo, techniqueHint: String?, onDismiss: () -> Unit) {
    val techniques by vm.techniques.collectAsStateWithLifecycle()
    val selectedCamera by vm.selectedCamera.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val matches = remember(page, techniques) { vm.matches(page) }

    var techniqueId by rememberSaveable(page.url) { mutableStateOf<String?>(null) }
    LaunchedEffect(matches, techniques) {
        if (techniqueId == null) techniqueId = matches.firstOrNull { it.confidence >= 0.6f }?.techniqueId
            ?: techniqueHint?.takeIf { id -> techniques.any { it.id == id } }
            ?: matches.firstOrNull()?.techniqueId
    }
    var cameraId by rememberSaveable { mutableStateOf(selectedCamera.profile.id) }
    var lighting by rememberSaveable { mutableStateOf(LightingCondition.OVERCAST) }
    val t = techniques.firstOrNull { it.id == techniqueId }
    val def = vm.cameras.firstOrNull { it.profile.id == cameraId } ?: selectedCamera

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF0E0E11),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column {
                Eyebrow("Recreate with your gear")
                Spacer(Modifier.height(4.dp))
                Text(page.title?.takeIf { it.isNotBlank() } ?: page.site?.displayName ?: "This page", style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(page.url, style = MaterialTheme.typography.bodySmall, color = EyeColors.Faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }

            // Which technique
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Which technique is it?", style = MaterialTheme.typography.titleSmall)
                if (matches.isEmpty()) Text(
                    "EyeShot can't tell from this page's address or title. Pick the technique you see in the clip.",
                    style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    matches.forEach { m ->
                        val name = techniques.firstOrNull { it.id == m.techniqueId }?.name ?: return@forEach
                        FilterChip(
                            selected = techniqueId == m.techniqueId, onClick = { techniqueId = m.techniqueId },
                            label = { Text("$name · ${(m.confidence * 100).roundToInt()}%") },
                        )
                    }
                }
                matches.firstOrNull { it.techniqueId == techniqueId }?.let {
                    Text("${it.reason}.", style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
                }
                ChoiceButton(
                    label = if (matches.isEmpty()) "Technique" else "Not right? Pick another",
                    value = t, options = techniques.sortedBy { it.name }, display = { it?.name ?: "Choose a technique" },
                    onSelect = { techniqueId = it?.id },
                )
            }

            MessageBanner(
                (if (matches.isEmpty()) "" else "EyeShot matched this from the page's address and title only. ") + "It hasn't analysed the clip. For a shot-by-shot match, " +
                    "download the clip where the site offers it, or import your own copy in Recreate.",
                color = EyeColors.Info, icon = Icons.Rounded.Info,
            )

            if (t != null) {
                GlassCard(Modifier.fillMaxWidth(), padding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ShotPreview(t.animation, Modifier.width(112.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.name, style = MaterialTheme.typography.titleMedium)
                            Text("${t.category.label} · ${t.difficulty.label}", style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
                            Spacer(Modifier.height(4.dp))
                            Text(t.summary, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Your camera", style = MaterialTheme.typography.titleSmall)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        vm.cameras.forEachIndexed { i, c ->
                            SegmentedButton(
                                selected = c.profile.id == cameraId, onClick = { cameraId = c.profile.id },
                                shape = SegmentedButtonDefaults.itemShape(i, vm.cameras.size),
                            ) { Text(c.profile.name.removePrefix("DJI ").removePrefix("Osmo "), maxLines = 1) }
                        }
                    }
                    val assessment = remember(t, def) { vm.assess(t, def) }
                    val fitColor = when (assessment.fit) {
                        GearFit.READY -> EyeColors.Success
                        GearFit.ADAPT -> EyeColors.Warning
                        GearFit.LIMITED -> EyeColors.Danger
                    }
                    Tag(assessment.fit.label, color = fitColor)
                    BulletList(assessment.notes, color = fitColor)
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Settings for your light", style = MaterialTheme.typography.titleSmall)
                    ChoiceButton("Light", lighting, LightingCondition.entries, { it.label }, { lighting = it })
                    val settings = remember(t, def, lighting, prefs.mains) { vm.settingsFor(def, t, lighting) }
                    CameraSettingsCard(settings, def.profile, compact = true)
                }

                Column {
                    Text("How to shoot it", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(4.dp))
                    t.instructions.take(4).forEachIndexed { i, step -> NumberedStep(i + 1, step) }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = { vm.recreate(t, page, def.profile.id) }, Modifier.fillMaxWidth().height(52.dp)) {
                        Icon(Icons.Rounded.Videocam, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Recreate with my gear")
                    }
                    Text(
                        "Adds the shot to your “${WebReferenceViewModel.RECREATIONS_PROJECT}” project with this page linked, then opens Shoot Mode " +
                            "for the ${def.profile.name}. After you record, compare your take there.",
                        style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted,
                    )
                    OutlinedButton(onClick = { vm.practise(t, def.profile.id) }, Modifier.fillMaxWidth()) { Text("Just practise in Shoot Mode") }
                }
            }

            TextButton(onClick = { vm.saveLink(page) }, Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.Link, null)
                Spacer(Modifier.width(8.dp))
                Text("Save link to my references")
            }
        }
    }
}

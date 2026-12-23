package com.eyeshot.feature.projects

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eyeshot.core.designsystem.component.*
import com.eyeshot.core.designsystem.theme.EyeColors
import com.eyeshot.core.navigation.Navigator
import com.eyeshot.core.navigation.Route
import com.eyeshot.domain.model.*
import com.eyeshot.domain.repository.AppGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ItemDetailViewModel(private val graph: AppGraph, val itemId: Long) : ViewModel() {
    val item = graph.projects.observeItem(itemId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val checklist = graph.projects.observeChecklist(itemId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val technique = item.flatMapLatest { it?.techniqueId?.let { id -> graph.techniques.observe(id) } ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val camera = graph.cameras.observeSelected().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun update(transform: (ShotListItem) -> ShotListItem) = viewModelScope.launch { item.value?.let { graph.projects.updateItem(transform(it)) } }
    fun toggleDone() = viewModelScope.launch { item.value?.let { graph.projects.setCompleted(it.id, !it.completed) } }
    fun clearSettings() = viewModelScope.launch { graph.projects.saveSettings(itemId, null) }
    fun delete(onDone: () -> Unit) = viewModelScope.launch { graph.projects.deleteItem(itemId); onDone() }
}

@Composable
fun ItemDetailScreen(vm: ItemDetailViewModel, navigator: Navigator) {
    val item by vm.item.collectAsStateWithLifecycle()
    val technique by vm.technique.collectAsStateWithLifecycle()
    val checklist by vm.checklist.collectAsStateWithLifecycle()
    val camera by vm.camera.collectAsStateWithLifecycle()
    val it = item
    var title by remember(it?.id) { mutableStateOf(it?.title ?: "") }
    var notes by remember(it?.id) { mutableStateOf(it?.notes ?: "") }
    var seconds by remember(it?.id) { mutableStateOf(it?.targetDurationMs?.div(1000)?.toString() ?: "") }

    Scaffold(containerColor = Color.Black, topBar = {
        BackTopBar(it?.title ?: "Shot", navigator::back) {
            IconButton({ vm.delete { navigator.back() } }) { Icon(Icons.Rounded.DeleteOutline, "Delete shot") }
        }
    }) { pad ->
        if (it == null) { Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return@Scaffold }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Thumbnail(it.thumbnailPath, Modifier.fillMaxWidth().aspectRatio(16f / 9f)) { Icon(Icons.Rounded.Movie, null, tint = EyeColors.Faint) }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button({ navigator.navigate(Route.ShootMode(itemId = it.id)) }, Modifier.weight(1f)) { Icon(Icons.Rounded.CenterFocusStrong, null); Spacer(Modifier.width(6.dp)); Text("Shoot Mode") }
                    OutlinedButton(vm::toggleDone, Modifier.weight(1f)) {
                        Icon(if (it.completed) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null); Spacer(Modifier.width(6.dp))
                        Text(if (it.completed) "Captured" else "Mark captured")
                    }
                }
            }
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(seconds, { s -> seconds = s.filter(Char::isDigit).take(4) }, label = { Text("Target duration (s)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(notes, { notes = it }, label = { Text("Notes (location, props, talent…)") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ChoiceButton("Movement", it.movement, listOf<CameraMovement?>(null) + CameraMovement.entries, { m -> m?.label ?: "—" }, { m -> vm.update { i -> i.copy(movement = m) } }, Modifier.weight(1f))
                        ChoiceButton("Framing", it.framing, listOf<Framing?>(null) + Framing.entries, { f -> f?.label ?: "—" }, { f -> vm.update { i -> i.copy(framing = f) } }, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(8.dp))
                    ChoiceButton("Angle", it.angle, listOf<CameraAngle?>(null) + CameraAngle.entries, { a -> a?.label ?: "—" }, { a -> vm.update { i -> i.copy(angle = a) } })
                    val dirty = title != it.title || notes != it.notes || seconds != (it.targetDurationMs?.div(1000)?.toString() ?: "")
                    TextButton({ vm.update { i -> i.copy(title = title.ifBlank { i.title }, notes = notes, targetDurationMs = seconds.toLongOrNull()?.times(1000)) } }, enabled = dirty) { Text("Save changes") }
                }
            }
            technique?.let { t ->
                item {
                    GlassCard(Modifier.fillMaxWidth(), onClick = { navigator.navigate(Route.Technique(t.id)) }) {
                        Eyebrow("Technique")
                        Text(t.name, style = MaterialTheme.typography.titleMedium)
                        Text(t.summary, style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
                    }
                }
            }
            item {
                val s = it.savedSettings
                val def = camera
                if (s != null && def != null && s.cameraId == def.profile.id) {
                    CameraSettingsCard(s, def.profile, compact = true)
                    TextButton(vm::clearSettings) { Text("Clear saved settings") }
                } else if (s != null) {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text("Saved settings (${s.cameraId})", style = MaterialTheme.typography.titleSmall)
                        Text("${s.resolution.label} · ${s.frameRate} fps · ${s.shutterLabel} · ISO ${s.iso} · ${s.whiteBalanceK}K", style = MaterialTheme.typography.bodyMedium)
                    }
                } else Text("No settings saved yet — open Shoot Mode › Settings to calculate and save them.", style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
            }
            checklist?.let { c ->
                item {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text("Checklist · ${c.items.count { it.checked }}/${c.items.size}", style = MaterialTheme.typography.titleSmall)
                        LinearProgressIndicator({ c.progress }, Modifier.fillMaxWidth().padding(vertical = 6.dp), trackColor = EyeColors.Outline)
                    }
                }
            }
            if (it.detectedShotId != null || it.techniqueId != null) item {
                GlassCard(Modifier.fillMaxWidth(), onClick = { navigator.navigate(Route.VideoCompare(itemId = it.id)) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Compare, null, tint = EyeColors.Amber)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Compare my take", style = MaterialTheme.typography.titleSmall)
                            Text("Pick the video you recorded and see what to change next time", style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
                        }
                    }
                }
            }
            it.lastTakePath?.let { take ->
                item {
                    GlassCard(Modifier.fillMaxWidth(), onClick = { navigator.navigate(Route.TakeCompare(it.id)) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Thumbnail(take, Modifier.width(110.dp).aspectRatio(16f / 9f))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Latest framing still", style = MaterialTheme.typography.titleSmall)
                                it.lastMatchScore?.takeIf { s -> s >= 0 }?.let { s -> Text("Composition match $s%", color = if (s >= 75) EyeColors.Success else EyeColors.Warning) }
                                Text("Compare with reference", style = MaterialTheme.typography.bodySmall, color = EyeColors.Amber)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Reference vs. captured take with a draggable wipe. */
@Composable
fun TakeCompareScreen(vm: ItemDetailViewModel, navigator: Navigator) {
    val item by vm.item.collectAsStateWithLifecycle()
    val ref by produceState<ImageBitmap?>(null, item?.thumbnailPath) { value = item?.thumbnailPath?.let { p -> withContext(Dispatchers.IO) { BitmapFactory.decodeFile(p)?.asImageBitmap() } } }
    val take by produceState<ImageBitmap?>(null, item?.lastTakePath) {
        value = item?.lastTakePath?.let { p -> withContext(Dispatchers.IO) { BitmapFactory.decodeFile(p, BitmapFactory.Options().apply { inSampleSize = 4 })?.asImageBitmap() } }
    }
    var wipe by remember { mutableFloatStateOf(0.5f) }
    Scaffold(containerColor = Color.Black, topBar = { BackTopBar("Take comparison", navigator::back) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(16.dp)) {
            if (ref == null || take == null) {
                EmptyState("Nothing to compare yet", if (take == null) "Capture a framing still in Shoot Mode first." else "This shot has no reference frame (it wasn't created from an analysed video).", icon = Icons.Rounded.Compare)
                return@Column
            }
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp)).background(EyeColors.Surface)) {
                Image(take!!, "Your take", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Image(
                    ref!!, "Reference", Modifier.fillMaxSize().drawWithContent { clipRect(right = size.width * wipe) { this@drawWithContent.drawContent() } },
                    contentScale = ContentScale.Crop,
                )
                Box(Modifier.fillMaxSize().drawWithContent {
                    drawContent()
                    drawLine(Color.White, Offset(size.width * wipe, 0f), Offset(size.width * wipe, size.height), 3f)
                })
                Text("REFERENCE", style = MaterialTheme.typography.labelSmall, color = EyeColors.Amber, modifier = Modifier.align(Alignment.TopStart).padding(8.dp))
                Text("YOUR TAKE", style = MaterialTheme.typography.labelSmall, color = Color.White, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp))
            }
            Slider(wipe, { wipe = it }, Modifier.padding(vertical = 12.dp))
            item?.lastMatchScore?.takeIf { it >= 0 }?.let { s ->
                Text("Composition match $s%", style = MaterialTheme.typography.titleLarge, color = if (s >= 75) EyeColors.Success else EyeColors.Warning)
                Text("Compares edge structure (55%), colour (30%) and brightness (15%) at low resolution. It measures framing similarity, not quality.", style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
            }
        }
    }
}

package com.eyeshot.feature.recreate

import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.eyeshot.core.common.Format
import com.eyeshot.core.designsystem.component.*
import com.eyeshot.core.designsystem.theme.EyeColors
import com.eyeshot.core.designsystem.theme.TimecodeStyle
import com.eyeshot.core.media.ShareUtils
import com.eyeshot.core.navigation.Navigator
import com.eyeshot.core.navigation.Route
import com.eyeshot.domain.model.*
import com.eyeshot.domain.repository.AppGraph
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class ReferenceDetailViewModel(private val graph: AppGraph, val videoId: Long) : ViewModel() {
    val video = graph.references.observe(videoId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val shots = graph.shots.observeShots(videoId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val camera = graph.cameras.observeSelected().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val toast = MutableSharedFlow<String>(extraBufferCapacity = 4)

    fun reanalyze() = viewModelScope.launch { graph.references.startAnalysis(videoId) }
    fun cancel() = viewModelScope.launch { graph.references.cancelAnalysis(videoId) }
    fun delete(onDone: () -> Unit) = viewModelScope.launch { graph.references.delete(videoId); onDone() }
    fun rename(name: String) = viewModelScope.launch { graph.references.rename(videoId, name) }
    fun split(atMs: Long) = viewModelScope.launch {
        toast.emit(if (graph.shots.splitAt(videoId, atMs)) "Shot split at ${Format.timestamp(atMs)}" else "Can't split there — too close to an existing cut")
    }
    fun merge(shotId: Long) = viewModelScope.launch { toast.emit(if (graph.shots.mergeWithNext(shotId)) "Merged with the next shot" else "Nothing to merge with") }
    fun moveEnd(shotId: Long, atMs: Long) = viewModelScope.launch {
        toast.emit(if (graph.shots.moveBoundary(shotId, atMs)) "Cut moved to ${Format.timestamp(atMs)}" else "That would make a shot too short")
    }
    fun addManual(start: Long, end: Long) = viewModelScope.launch { graph.shots.addManualShot(videoId, start, end); toast.emit("Shot added") }
    fun saveAsProject(name: String, onCreated: (Long) -> Unit) = viewModelScope.launch {
        val cam = camera.value?.profile?.id ?: return@launch
        onCreated(graph.projects.createProjectFromVideo(videoId, name, cam))
    }
}

private val movementColors = listOf(EyeColors.Amber, Color(0xFF6CB4FF), Color(0xFF5BD38C), Color(0xFFE07BFF), Color(0xFFFF8A65), Color(0xFF4DD0E1))
internal fun movementColor(m: CameraMovement): Color = if (m == CameraMovement.UNKNOWN) EyeColors.Faint else movementColors[m.ordinal % movementColors.size]

@OptIn(UnstableApi::class)
@Composable
fun ReferenceDetailScreen(vm: ReferenceDetailViewModel, navigator: Navigator) {
    val video by vm.video.collectAsStateWithLifecycle()
    val shots by vm.shots.collectAsStateWithLifecycle()
    val camera by vm.camera.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var menu by remember { mutableStateOf(false) }
    var renameDialog by remember { mutableStateOf(false) }
    var saveDialog by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var selectedShotId by remember { mutableStateOf<Long?>(null) }
    var markIn by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(vm) { vm.toast.collect { snackbar.showSnackbar(it) } }

    val v = video
    // Player
    val playable = v?.uri != null && v.status != AnalysisStatus.LINK_ONLY
    val player = remember(v?.uri) {
        if (!playable) null else ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.parse(v!!.uri))); prepare(); playWhenReady = false
        }
    }
    DisposableEffect(player) { onDispose { player?.release() } }
    var positionMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(player) { while (player != null) { positionMs = player.currentPosition; delay(80) } }
    val duration = v?.durationMs?.takeIf { it > 0 } ?: player?.duration?.takeIf { it > 0 } ?: 0L
    val currentShot = shots.firstOrNull { positionMs >= it.startMs && positionMs < it.endMs }
    val selected = shots.firstOrNull { it.id == selectedShotId } ?: currentShot

    Scaffold(
        containerColor = Color.Black,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            BackTopBar(v?.displayName ?: "Reference", navigator::back) {
                IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Rename") }, { menu = false; renameDialog = true }, leadingIcon = { Icon(Icons.Rounded.Edit, null) })
                    if (v?.sourceUrl != null) DropdownMenuItem({ Text("Open original link") }, { menu = false; ShareUtils.openUrl(context, v.sourceUrl!!) }, leadingIcon = { Icon(Icons.Rounded.OpenInNew, null) })
                    if (v != null && !v.isDemo && v.status != AnalysisStatus.LINK_ONLY) DropdownMenuItem({ Text("Analyse again") }, { menu = false; vm.reanalyze() }, leadingIcon = { Icon(Icons.Rounded.Refresh, null) })
                    DropdownMenuItem({ Text("Delete") }, { menu = false; confirmDelete = true }, leadingIcon = { Icon(Icons.Rounded.Delete, null) })
                }
            }
        },
    ) { pad ->
        if (v == null) { Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return@Scaffold }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(bottom = 40.dp)) {
            item {
                Box(Modifier.padding(horizontal = 16.dp).clip(RoundedCornerShape(18.dp)).background(EyeColors.Surface).fillMaxWidth()
                    .aspectRatio(if (v.width > 0 && v.height > 0) (v.width.toFloat() / v.height).coerceIn(0.56f, 2.4f) else 16f / 9f)) {
                    if (player != null) AndroidView({ PlayerView(it).apply { this.player = player; useController = true; setShowNextButton(false); setShowPreviousButton(false) } }, Modifier.fillMaxSize())
                    else Thumbnail(v.posterPath, Modifier.fillMaxSize()) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(if (v.status == AnalysisStatus.LINK_ONLY) Icons.Rounded.Link else Icons.Rounded.Movie, null, tint = EyeColors.Faint, modifier = Modifier.size(40.dp))
                            Text(if (v.isDemo) "Sample project — no video file" else "No playable file", style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
                        }
                    }
                }
            }
            item { StatusSection(v, vm, navigator) }
            if (shots.isNotEmpty() || v.status == AnalysisStatus.ANALYZED || v.status == AnalysisStatus.FAILED || v.isDemo) item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    if (duration > 0 && shots.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        ShotTimeline(shots, duration, positionMs, selected?.id) { ms, shot ->
                            selectedShotId = shot?.id
                            player?.seekTo(ms)
                            positionMs = ms
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                            Text(Format.timestamp(positionMs), style = TimecodeStyle, color = EyeColors.Amber)
                            Spacer(Modifier.weight(1f))
                            Text(Format.timestamp(duration), style = TimecodeStyle, color = EyeColors.Muted)
                        }
                    }
                    if (!v.isDemo && player != null) EditTools(
                        selected = selected, positionMs = positionMs, markIn = markIn, hasShots = shots.isNotEmpty(),
                        onSplit = { vm.split(positionMs) },
                        onMerge = { selected?.let { vm.merge(it.id) } },
                        onMoveEnd = { selected?.let { vm.moveEnd(it.id, positionMs) } },
                        onMarkIn = { markIn = positionMs },
                        onMarkOut = { markIn?.let { s -> if (positionMs > s) { vm.addManual(s, positionMs); markIn = null } } },
                    )
                }
            }
            if (shots.isNotEmpty()) {
                item {
                    Row(Modifier.padding(start = 20.dp, end = 12.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${shots.size} shots", style = MaterialTheme.typography.titleLarge)
                            Text(if (v.isDemo) "Hand-written sample shots" else "Tap a shot to review or correct it", style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
                        }
                        Button({ saveDialog = true }, enabled = camera != null) { Icon(Icons.Rounded.CreateNewFolder, null); Spacer(Modifier.width(6.dp)); Text("Save as project") }
                    }
                }
                items(shots, key = { it.id }) { s ->
                    ShotCard(s, highlighted = s.id == selected?.id, onClick = { navigator.navigate(Route.ShotDetail(s.id)) }, onSeek = {
                        selectedShotId = s.id; player?.seekTo(s.startMs); positionMs = s.startMs
                    })
                }
            }
        }
    }

    if (renameDialog) TextInputDialog("Rename reference", v?.displayName ?: "", "Save", { renameDialog = false }) { vm.rename(it); renameDialog = false }
    if (saveDialog) TextInputDialog("New project from ${shots.size} shots", (v?.displayName ?: "Project").substringBeforeLast('.'), "Create", { saveDialog = false }) { name ->
        saveDialog = false
        vm.saveAsProject(name) { navigator.navigate(Route.ProjectDetail(it)) }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete reference?") },
        text = { Text("Removes the analysis, thumbnails and any copy EyeShot made of the video. Your original file in the gallery is not touched. Projects keep their shot lists.") },
        confirmButton = { TextButton({ confirmDelete = false; vm.delete { navigator.back() } }) { Text("Delete", color = EyeColors.Danger) } },
        dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancel") } },
    )
}

@Composable
private fun StatusSection(v: ReferenceVideo, vm: ReferenceDetailViewModel, navigator: Navigator) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusTag(v)
            Spacer(Modifier.width(8.dp))
            val meta = buildList {
                if (v.durationMs > 0) add(Format.duration(v.durationMs))
                if (v.width > 0) add("${v.width}×${v.height} · ${v.aspectLabel}")
                v.frameRate?.let { add("%.2f fps".format(it)) }
                v.sizeBytes?.let { add(Format.fileSize(it)) }
            }.joinToString(" · ")
            Text(meta, style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(10.dp))
        when {
            v.isDemo -> SampleDataBanner()
            v.status == AnalysisStatus.QUEUED || v.status == AnalysisStatus.ANALYZING || v.status == AnalysisStatus.DOWNLOADING -> GlassCard(Modifier.fillMaxWidth()) {
                Text(v.progressMessage ?: "Working…", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                if (v.status == AnalysisStatus.QUEUED) LinearProgressIndicator(Modifier.fillMaxWidth(), trackColor = EyeColors.Outline)
                else LinearProgressIndicator({ v.progress }, Modifier.fillMaxWidth(), trackColor = EyeColors.Outline)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Runs in the background — you can leave this screen.", style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted, modifier = Modifier.weight(1f))
                    TextButton(vm::cancel) { Text("Cancel") }
                }
            }
            v.status == AnalysisStatus.FAILED -> MessageBanner(
                "Analysis failed: ${v.errorMessage ?: "unknown error"}. No shots were invented — you can retry, or mark shots by hand with the tools below.",
                color = EyeColors.Danger, action = "Retry", onAction = vm::reanalyze,
            )
            v.status == AnalysisStatus.CANCELLED -> MessageBanner("Analysis was cancelled. Results shown (if any) are from manual edits.", action = "Analyse", onAction = vm::reanalyze)
            v.status == AnalysisStatus.LINK_ONLY -> {
                // Pages from the reference sites reopen in EyeShot's browser; other links can only be replaced by a local copy.
                val site = v.sourceUrl?.let { ReferenceSite.forUrl(it) }
                MessageBanner(
                    v.errorMessage ?: "This is a saved link only. The platform doesn't allow downloading, so it hasn't been analysed. Import a local copy you're allowed to use to analyse it.",
                    color = EyeColors.Info, icon = Icons.Rounded.Link,
                    action = if (site != null) "Open page" else "Import file",
                    onAction = { navigator.navigate(if (site != null) Route.WebBrowser(site.id, v.sourceUrl) else Route.Recreate) },
                )
            }
            v.status == AnalysisStatus.IMPORTED -> MessageBanner("Not analysed yet.", action = "Analyse", onAction = vm::reanalyze)
            v.status == AnalysisStatus.ANALYZED -> Text(
                "Detected on-device · ${v.analysisEngine ?: ""}. Results are estimates — check low-confidence shots.",
                style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted,
            )
        }
    }
}

/** Proportional strip of shots with a playhead. Tap to seek. */
@Composable
private fun ShotTimeline(shots: List<DetectedShot>, durationMs: Long, positionMs: Long, selectedId: Long?, onSeek: (Long, DetectedShot?) -> Unit) {
    Canvas(
        Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(10.dp)).background(EyeColors.Surface)
            .pointerInput(shots, durationMs) {
                detectTapGestures { o ->
                    val ms = (o.x / size.width * durationMs).toLong().coerceIn(0, durationMs)
                    onSeek(ms, shots.firstOrNull { ms >= it.startMs && ms < it.endMs })
                }
            },
    ) {
        val w = size.width
        shots.forEach { s ->
            val x0 = s.startMs.toFloat() / durationMs * w
            val x1 = s.endMs.toFloat() / durationMs * w
            val c = movementColor(s.movement)
            val sel = s.id == selectedId
            drawRoundRect(c.copy(alpha = if (sel) 0.85f else 0.35f), Offset(x0 + 1.5f, 6f), Size((x1 - x0 - 3f).coerceAtLeast(2f), size.height - 12f), CornerRadius(6f))
            if (s.confidence.overall < 0.4f && s.origin == DataOrigin.DETECTED) drawCircle(EyeColors.Danger, 3.5f, Offset(x0 + 8f, 12f))
        }
        val px = positionMs.toFloat() / durationMs * w
        drawLine(Color.White, Offset(px, 0f), Offset(px, size.height), 2.5f)
    }
}

@Composable
private fun EditTools(
    selected: DetectedShot?, positionMs: Long, markIn: Long?, hasShots: Boolean,
    onSplit: () -> Unit, onMerge: () -> Unit, onMoveEnd: () -> Unit, onMarkIn: () -> Unit, onMarkOut: () -> Unit,
) {
    Spacer(Modifier.height(10.dp))
    Text("Edit cuts at the playhead", style = MaterialTheme.typography.labelLarge, color = EyeColors.Muted)
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        if (hasShots) {
            AssistChip(onSplit, { Text("Split") }, leadingIcon = { Icon(Icons.Rounded.ContentCut, null, Modifier.size(16.dp)) })
            AssistChip(onMerge, { Text("Merge next") }, enabled = selected != null, leadingIcon = { Icon(Icons.Rounded.MergeType, null, Modifier.size(16.dp)) })
            AssistChip(onMoveEnd, { Text("Move cut here") }, enabled = selected != null && positionMs > selected.startMs, leadingIcon = { Icon(Icons.Rounded.SwapHoriz, null, Modifier.size(16.dp)) })
        } else {
            AssistChip(onMarkIn, { Text(if (markIn == null) "Mark in" else "In ${Format.timestamp(markIn)}") }, leadingIcon = { Icon(Icons.Rounded.Login, null, Modifier.size(16.dp)) })
            AssistChip(onMarkOut, { Text("Mark out & add") }, enabled = markIn != null && positionMs > markIn, leadingIcon = { Icon(Icons.Rounded.Logout, null, Modifier.size(16.dp)) })
        }
    }
}

@Composable
private fun ShotCard(s: DetectedShot, highlighted: Boolean, onClick: () -> Unit, onSeek: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp).clip(RoundedCornerShape(16.dp))
            .background(if (highlighted) EyeColors.AmberDim.copy(alpha = 0.12f) else EyeColors.Surface)
            .border(1.dp, if (highlighted) EyeColors.Amber.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.06f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Thumbnail(s.thumbnailPath, Modifier.width(112.dp).aspectRatio(16f / 9f))
            Box(Modifier.align(Alignment.BottomStart).padding(4.dp).background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(6.dp)).padding(horizontal = 5.dp, vertical = 1.dp)) {
                Text("#${s.index + 1}", style = MaterialTheme.typography.labelSmall, color = Color.White)
            }
            IconButton(onSeek, Modifier.align(Alignment.Center).size(32.dp)) { Icon(Icons.Rounded.PlayCircle, "Play from here", tint = Color.White.copy(alpha = 0.85f)) }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(movementColor(s.movement)))
                Spacer(Modifier.width(6.dp))
                Text(s.movement.label, style = MaterialTheme.typography.titleSmall, maxLines = 1)
            }
            Text("${s.framing.label} · ${s.angle.label}", style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${Format.timestamp(s.startMs)} → ${Format.timestamp(s.endMs)} · ${Format.duration(s.durationMs)}", style = TimecodeStyle, color = EyeColors.Muted)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (s.origin == DataOrigin.DETECTED) ConfidenceTag(s.confidence.overall) else OriginTag(s.origin)
                if (s.index > 0 && s.transitionIn != TransitionType.CUT) Tag(s.transitionIn.label, color = EyeColors.Info)
            }
        }
    }
}

@Composable
internal fun TextInputDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(text, { text = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton({ onConfirm(text.trim()) }, enabled = text.isNotBlank()) { Text(confirm) } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

package com.eyeshot.feature.recreate

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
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
import com.eyeshot.core.designsystem.diagram.ShotPreview
import com.eyeshot.core.designsystem.theme.EyeColors
import com.eyeshot.core.media.UrlClassifier
import com.eyeshot.core.media.UrlKind
import com.eyeshot.core.navigation.Navigator
import com.eyeshot.core.navigation.Route
import com.eyeshot.core.navigation.rememberAppGraph
import com.eyeshot.domain.model.AnalysisStatus
import com.eyeshot.domain.model.AnimationKey
import com.eyeshot.domain.model.ReferenceVideo
import com.eyeshot.domain.repository.AppGraph
import com.eyeshot.domain.repository.ImportResult
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class RecreateViewModel(private val graph: AppGraph) : ViewModel() {
    val references = graph.references.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val busy = MutableStateFlow(false)
    val events = MutableSharedFlow<RecreateEvent>(extraBufferCapacity = 4)

    fun importLocal(uri: String) = viewModelScope.launch {
        busy.value = true
        val r = graph.references.importLocal(uri)
        busy.value = false
        events.emit(r.toEvent())
    }

    fun importUrl(url: String, consent: Boolean) = viewModelScope.launch {
        busy.value = true
        val r = graph.references.importUrl(url, consent)
        busy.value = false
        events.emit(r.toEvent())
    }

    private fun ImportResult.toEvent(): RecreateEvent = when (this) {
        is ImportResult.Success -> RecreateEvent.Open(videoId)
        is ImportResult.LinkSaved -> RecreateEvent.Message(message, videoId)
        is ImportResult.Failure -> RecreateEvent.Message(message, null)
    }
}

sealed interface RecreateEvent {
    data class Open(val videoId: Long) : RecreateEvent
    data class Message(val text: String, val videoId: Long?) : RecreateEvent
}

fun NavGraphBuilder.recreateScreens(navigator: Navigator) {
    composable<Route.Recreate> {
        val graph = rememberAppGraph()
        val vm: RecreateViewModel = viewModel { RecreateViewModel(graph) }
        RecreateScreen(vm, navigator)
    }
    composable<Route.ReferenceDetail> { entry ->
        val id = entry.toRoute<Route.ReferenceDetail>().videoId
        val graph = rememberAppGraph()
        val vm: ReferenceDetailViewModel = viewModel(key = "ref_$id") { ReferenceDetailViewModel(graph, id) }
        ReferenceDetailScreen(vm, navigator)
    }
    composable<Route.ShotDetail> { entry ->
        val id = entry.toRoute<Route.ShotDetail>().shotId
        val graph = rememberAppGraph()
        val vm: ShotDetailViewModel = viewModel(key = "shot_$id") { ShotDetailViewModel(graph, id) }
        ShotDetailScreen(vm, navigator)
    }
    composable<Route.VideoCompare> { entry ->
        val r = entry.toRoute<Route.VideoCompare>()
        val graph = rememberAppGraph()
        val vm: VideoCompareViewModel = viewModel { VideoCompareViewModel(graph, r.itemId, r.shotId, r.techniqueId) }
        VideoCompareScreen(vm, navigator)
    }
}

@Composable
fun RecreateScreen(vm: RecreateViewModel, navigator: Navigator) {
    val refs by vm.references.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var urlDialog by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<RecreateEvent.Message?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { vm.importLocal(it.toString()) } }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.importLocal(it.toString()) } }

    // Android 13+: ask for notifications in context, so background analysis can show its progress.
    // Analysis runs either way; the answer only decides whether the progress notification is visible.
    val context = androidx.compose.ui.platform.LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { pending?.invoke(); pending = null }
    fun withNotifications(action: () -> Unit) {
        val needs = android.os.Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.POST_NOTIFICATIONS,
        ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        if (needs) { pending = action; notifications.launch(android.Manifest.permission.POST_NOTIFICATIONS) } else action()
    }

    LaunchedEffect(vm) {
        vm.events.collect { e ->
            when (e) {
                is RecreateEvent.Open -> navigator.navigate(Route.ReferenceDetail(e.videoId))
                is RecreateEvent.Message -> message = e
            }
        }
    }

    LazyColumn(Modifier.fillMaxSize().background(Color.Black), contentPadding = PaddingValues(bottom = 32.dp)) {
        item {
            Box {
                ShotPreview(AnimationKey.TR_WHIP, Modifier.fillMaxWidth(), periodMs = 5200)
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.4f), Color.Transparent, Color.Black))))
                Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Eyebrow("Reference recreation")
                    Text("Break down any edit, shot by shot", style = MaterialTheme.typography.headlineMedium)
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 20.dp)) {
                Text(
                    "EyeShot finds the cuts, then estimates each shot's movement, framing, angle and transition — all on this phone. Nothing is uploaded.",
                    style = MaterialTheme.typography.bodyMedium, color = EyeColors.Muted,
                )
                Spacer(Modifier.height(16.dp))
                ImportButton("Choose from gallery", "Android Photo Picker · videos only", Icons.Rounded.VideoLibrary, primary = true, enabled = !busy) {
                    withNotifications { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ImportButton("Browse files", "Drive, downloads, SD card", Icons.Rounded.FolderOpen, Modifier.weight(1f), enabled = !busy) { withNotifications { files.launch(arrayOf("video/*")) } }
                    ImportButton("Paste a link", "Direct video URLs", Icons.Rounded.Link, Modifier.weight(1f), enabled = !busy) { urlDialog = true }
                }
                Spacer(Modifier.height(10.dp))
                ImportButton("Find a reference online", "EyeCannndy · Melies · Film Vibes, inside EyeShot", Icons.Rounded.TravelExplore, enabled = !busy) {
                    navigator.navigate(Route.WebReferences())
                }
                if (busy) {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Reading video…", style = MaterialTheme.typography.bodySmall)
                    }
                }
                message?.let { m ->
                    Spacer(Modifier.height(12.dp))
                    MessageBanner(m.text, action = if (m.videoId != null) "Open" else "OK", onAction = {
                        m.videoId?.let { navigator.navigate(Route.ReferenceDetail(it)) }; message = null
                    })
                }
            }
        }
        item { Box(Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp)) { SectionHeader("Your references", subtitle = refs?.let { "${it.size} saved on this device" }) } }
        val list = refs
        if (list == null) item { Box(Modifier.fillMaxWidth().padding(24.dp)) { CircularProgressIndicator(Modifier.align(Alignment.Center)) } }
        else if (list.isEmpty()) item {
            EmptyState("No references yet", "Import a video you want to learn from. Short edits (15–90 s) with clear cuts work best.", icon = Icons.Rounded.Movie)
        }
        else items(list, key = { it.id }) { v -> ReferenceRow(v) { navigator.navigate(Route.ReferenceDetail(v.id)) } }
    }

    if (urlDialog) UrlDialog(onDismiss = { urlDialog = false }, onSubmit = { url, consent -> urlDialog = false; vm.importUrl(url, consent) })
}

@Composable
private fun ImportButton(title: String, subtitle: String, icon: ImageVector, modifier: Modifier = Modifier, primary: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val bg = if (primary) Brush.linearGradient(listOf(EyeColors.Amber, EyeColors.AmberDeep)) else Brush.linearGradient(listOf(Color(0xFF17171B), Color(0xFF101013)))
    val fg = if (primary) Color.Black else EyeColors.Text
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(bg).clickable(enabled = enabled, onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (primary) Color.Black else EyeColors.Amber)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall, color = fg)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = fg.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun StatusTag(v: ReferenceVideo) = when {
    v.isDemo -> Tag("Sample data", color = EyeColors.Danger)
    else -> when (v.status) {
        AnalysisStatus.ANALYZED -> Tag("Analysed", color = EyeColors.Success)
        AnalysisStatus.QUEUED -> Tag("Queued", color = EyeColors.Amber)
        AnalysisStatus.DOWNLOADING -> Tag("Downloading ${Format.percent(v.progress)}", color = EyeColors.Amber)
        AnalysisStatus.ANALYZING -> Tag("Analysing ${Format.percent(v.progress)}", color = EyeColors.Amber)
        AnalysisStatus.FAILED -> Tag("Analysis failed", color = EyeColors.Danger)
        AnalysisStatus.CANCELLED -> Tag("Cancelled", color = EyeColors.Muted)
        AnalysisStatus.LINK_ONLY -> Tag("Link only · not analysed", color = EyeColors.Muted)
        AnalysisStatus.IMPORTED -> Tag("Not analysed", color = EyeColors.Muted)
    }
}

@Composable
private fun ReferenceRow(v: ReferenceVideo, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Thumbnail(v.posterPath, Modifier.width(120.dp).aspectRatio(16f / 9f)) {
            Icon(if (v.status == AnalysisStatus.LINK_ONLY) Icons.Rounded.Link else Icons.Rounded.Movie, null, tint = EyeColors.Faint)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(v.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val meta = buildList {
                if (v.durationMs > 0) add(Format.duration(v.durationMs))
                if (v.width > 0) add("${v.width}×${v.height}")
                v.frameRate?.let { add("%.0f fps".format(it)) }
            }.joinToString(" · ")
            if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
            Spacer(Modifier.height(6.dp))
            StatusTag(v)
            if (v.status == AnalysisStatus.ANALYZING || v.status == AnalysisStatus.DOWNLOADING) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator({ v.progress }, Modifier.fillMaxWidth().height(3.dp), trackColor = EyeColors.Outline)
            }
        }
    }
}

@Composable
private fun UrlDialog(onDismiss: () -> Unit, onSubmit: (String, Boolean) -> Unit) {
    var url by remember { mutableStateOf("") }
    var consent by remember { mutableStateOf(false) }
    val kind = remember(url) { if (url.isBlank()) null else UrlClassifier.classify(url) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a video link") },
        text = {
            Column {
                OutlinedTextField(url, { url = it.trim() }, label = { Text("https://…") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                when (kind) {
                    null -> Text("Paste a direct link to a video file (.mp4, .mov, .webm). Links to social platforms are saved as references only.", style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
                    is UrlKind.Invalid -> Text(kind.reason, style = MaterialTheme.typography.bodySmall, color = EyeColors.Danger)
                    is UrlKind.Platform -> Text(
                        "${kind.platform} doesn't permit third-party apps to download its videos. EyeShot will save the link so you can open it, " +
                            "but it can't analyse it. To analyse, import a file you're allowed to use from your gallery.",
                        style = MaterialTheme.typography.bodySmall, color = EyeColors.Warning,
                    )
                    is UrlKind.DirectMedia -> Column {
                        Text("Direct video file: ${kind.fileName}", style = MaterialTheme.typography.bodySmall)
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { consent = !consent }) {
                            Checkbox(consent, { consent = it })
                            Text("Download this file to my phone (max 500 MB) and analyse it on-device. Only use videos you have the right to use.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = {
            val enabled = when (kind) { is UrlKind.Platform -> true; is UrlKind.DirectMedia -> consent; else -> false }
            TextButton({ onSubmit(url, consent) }, enabled = enabled) { Text(if (kind is UrlKind.Platform) "Save link" else "Download & analyse") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

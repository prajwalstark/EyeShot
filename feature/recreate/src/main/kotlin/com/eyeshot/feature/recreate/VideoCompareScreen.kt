package com.eyeshot.feature.recreate

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.eyeshot.core.designsystem.component.*
import com.eyeshot.core.designsystem.diagram.ShotPreview
import com.eyeshot.core.designsystem.theme.EyeColors
import com.eyeshot.core.navigation.Navigator
import com.eyeshot.core.navigation.Route
import com.eyeshot.domain.model.*
import com.eyeshot.domain.repository.AppGraph
import com.eyeshot.domain.usecase.TakeComparator
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.Locale

/** What the take is compared with: an original shot when there is one, otherwise a library technique. */
data class CompareTarget(
    val title: String,
    val shot: DetectedShot?,
    val technique: ShotTechnique?,
    /** The original's video, playable only while the file is still on this phone. */
    val videoUri: String?,
    val isSample: Boolean,
)

class VideoCompareViewModel(
    private val graph: AppGraph,
    private val itemId: Long?,
    private val shotId: Long?,
    private val techniqueId: String?,
) : ViewModel() {
    private val key = when {
        itemId != null -> "item_$itemId"
        shotId != null -> "shot_$shotId"
        else -> "technique_$techniqueId"
    }

    val shootRoute = Route.ShootMode(itemId, shotId, techniqueId)

    /** Null while loading. */
    val target = MutableStateFlow<CompareTarget?>(null)
    val take = MutableStateFlow<MeasuredTake?>(null)
    val progress = MutableStateFlow<Pair<Float, String>?>(null)
    val error = MutableStateFlow<String?>(null)
    val camera = graph.cameras.observeSelected().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Recomputed from the measurements, so edits to the original shot or a camera change are always reflected. */
    val result: StateFlow<TakeComparison?> = combine(target, take, camera) { t, k, cam ->
        when {
            t == null || k == null || cam == null -> null
            t.shot != null -> TakeComparator.compare(k.profile, t.shot.toProfile(), cam.profile)
            t.technique != null -> TakeComparator.compareToTechnique(k.profile, t.technique, cam.profile)
            else -> null
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private var job: Job? = null

    init {
        viewModelScope.launch {
            take.value = graph.comparisons.latestTake(key)
            val item = itemId?.let { graph.projects.observeItem(it).first() }
            val technique = (techniqueId ?: item?.techniqueId)?.let { graph.techniques.observe(it).first() }
            val shots = (shotId ?: item?.detectedShotId)?.let { graph.shots.observeShot(it) } ?: flowOf(null)
            shots.collect { shot ->
                val video = shot?.let { graph.references.observe(it.videoId).first() }
                target.value = CompareTarget(
                    title = item?.title ?: shot?.let { "Shot ${it.index + 1}" } ?: technique?.name ?: "Shot",
                    shot = shot, technique = technique, videoUri = video?.uri,
                    isSample = shot?.origin == DataOrigin.DEMO || video?.isDemo == true,
                )
            }
        }
    }

    fun measure(uri: String) {
        job?.cancel()
        job = viewModelScope.launch {
            error.value = null
            progress.value = 0f to "Opening your take"
            try {
                val t = target.filterNotNull().first()
                val movement = t.shot?.movement ?: t.technique?.let { TakeComparator.expectedMovement(it) }
                graph.comparisons.measureTake(uri, TakeComparator.travels(movement), t.shot?.durationMs) { f, stage -> progress.value = f to stage }
                    .onSuccess { graph.comparisons.saveTake(key, it); take.value = it }
                    .onFailure { error.value = "Couldn't measure that take, so nothing was compared: ${it.message}" }
            } finally { progress.value = null }
        }
    }

    fun cancel() { job?.cancel() }
}

@Composable
fun VideoCompareScreen(vm: VideoCompareViewModel, navigator: Navigator) {
    val target by vm.target.collectAsStateWithLifecycle()
    val take by vm.take.collectAsStateWithLifecycle()
    val result by vm.result.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { vm.measure(it.toString()) } }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.measure(it.toString()) } }

    Scaffold(containerColor = Color.Black, topBar = { BackTopBar("Compare my take", navigator::back) }) { pad ->
        val t = target
        if (t == null) { Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return@Scaffold }
        if (t.shot == null && t.technique == null) {
            EmptyState("Nothing to compare with", "This shot isn't linked to an original clip or a technique.", Modifier.padding(pad), icon = Icons.Rounded.Compare)
            return@Scaffold
        }
        LazyColumn(
            Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Text(t.title, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                when {
                    t.isSample -> SampleDataBanner(text = "Sample data: this original was written by hand as an example, not measured from a video.")
                    t.shot == null -> MessageBanner(
                        "There's no original clip on this phone, so your take is checked against what ${t.technique?.name} calls for. " +
                            "For an exact comparison, import the original and compare from its shot.",
                        color = EyeColors.Info, icon = Icons.Rounded.Info, action = "Import", onAction = { navigator.navigate(Route.Recreate) },
                    )
                }
            }
            item { SideBySide(t, take) }
            item {
                val p = progress
                if (p != null) Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(p.second, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        TextButton(vm::cancel) { Text("Cancel") }
                    }
                    LinearProgressIndicator({ p.first }, Modifier.fillMaxWidth(), trackColor = EyeColors.Outline)
                } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (take == null) Text(
                        "Copy the clip from your camera to this phone, then pick it here. It's measured on this phone and never uploaded.",
                        style = MaterialTheme.typography.bodyMedium, color = EyeColors.Muted,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button({ picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }, Modifier.weight(1f)) {
                            Text(if (take == null) "Choose my take" else "Try another take")
                        }
                        OutlinedButton({ files.launch(arrayOf("video/*")) }, Modifier.weight(1f)) { Text("Browse files") }
                    }
                }
                error?.let { Spacer(Modifier.height(10.dp)); MessageBanner(it, color = EyeColors.Danger) }
            }
            result?.let { r ->
                item { ScoreCard(r) }
                item { MissedCard(r) }
                item { DetailsCard(r, t, take) }
                item {
                    OutlinedButton({ navigator.navigate(vm.shootRoute) }, Modifier.fillMaxWidth()) { Text("Shoot it again") }
                }
            }
        }
    }
}

@Composable
private fun ScoreCard(r: TakeComparison) {
    GlassCard(Modifier.fillMaxWidth(), highlight = true) {
        val s = r.score
        val color = when { s == null -> EyeColors.Muted; s >= 80 -> EyeColors.Success; s >= 55 -> EyeColors.Warning; else -> EyeColors.Danger }
        Text(if (s == null) "Not enough to score" else "$s% match", style = MaterialTheme.typography.headlineMedium, color = color)
        Text("${r.basis.label}.", style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
        val scored = r.metrics.count { it.verdict != MatchVerdict.UNKNOWN }
        Text("Based on the $scored of ${r.metrics.size} aspects EyeShot could measure. Treat it as a guide: these are estimates.",
            style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
    }
}

@Composable
private fun MissedCard(r: TakeComparison) {
    GlassCard(Modifier.fillMaxWidth()) {
        Text("What to change next time", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        if (r.suggestions.isEmpty()) Text(
            if (r.metrics.any { it.verdict == MatchVerdict.UNKNOWN }) "Everything EyeShot could measure matches. Check the unmeasured aspects below by eye."
            else "Everything EyeShot measured matches.",
            style = MaterialTheme.typography.bodyMedium,
        )
        r.suggestions.forEachIndexed { i, s ->
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Text("${i + 1}", style = MaterialTheme.typography.titleMedium, color = EyeColors.Amber, modifier = Modifier.width(28.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.title, style = MaterialTheme.typography.titleSmall)
                    Text(s.detail, style = MaterialTheme.typography.bodyMedium, color = EyeColors.Muted)
                }
            }
        }
    }
}

@Composable
private fun DetailsCard(r: TakeComparison, t: CompareTarget, take: MeasuredTake?) {
    GlassCard(Modifier.fillMaxWidth()) {
        Text(if (t.shot != null) "Original and your take" else "Technique and your take", style = MaterialTheme.typography.titleMedium)
        r.metrics.forEach { m ->
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(m.aspect, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Tag(m.verdict.label, color = when (m.verdict) {
                        MatchVerdict.MATCH -> EyeColors.Success; MatchVerdict.CLOSE -> EyeColors.Warning
                        MatchVerdict.OFF -> EyeColors.Danger; MatchVerdict.UNKNOWN -> EyeColors.Muted
                    })
                }
                Text("${m.original} → ${m.take}", style = MaterialTheme.typography.bodyMedium, color = EyeColors.Muted)
                m.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = EyeColors.Faint) }
            }
        }
        if (take != null) {
            Spacer(Modifier.height(4.dp))
            fun s(ms: Long) = String.format(Locale.US, "%.1f", ms / 1000.0)
            Text(
                "Measured ${s(take.windowStartMs)}–${s(take.windowEndMs)} s of your take (${take.name}) on this phone with ${take.engine}." +
                    if (t.shot != null && (t.shot.origin == DataOrigin.USER_EDITED || t.shot.origin == DataOrigin.MANUAL)) " The original includes values you set by hand." else "",
                style = MaterialTheme.typography.bodySmall, color = EyeColors.Faint,
            )
        }
    }
}

/** Original and take next to each other. Both start at the matching section, so one button plays them together. */
@Composable
private fun SideBySide(t: CompareTarget, take: MeasuredTake?) {
    val shot = t.shot
    val original = rememberClipPlayer(t.videoUri?.takeIf { shot != null }, shot?.startMs ?: 0, shot?.endMs ?: 0)
    val mine = rememberClipPlayer(take?.uri, take?.windowStartMs ?: 0, take?.windowEndMs ?: 0)
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { original?.player?.pause(); mine?.player?.pause() }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(if (shot != null) "Original" else "Technique (illustration)", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            when {
                original != null && !original.failed -> ClipView(original)
                shot == null && t.technique != null -> ShotPreview(t.technique.animation, Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)))
                else -> Thumbnail(shot?.thumbnailPath, Modifier.fillMaxWidth().aspectRatio(16f / 9f)) { Text("No video", color = EyeColors.Faint) }
            }
        }
        Column(Modifier.weight(1f)) {
            Text("Your take", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            if (mine != null && !mine.failed) ClipView(mine)
            else Thumbnail(take?.thumbnailPath, Modifier.fillMaxWidth().aspectRatio(16f / 9f)) { Text("Not picked yet", color = EyeColors.Faint) }
        }
    }
    val players = listOfNotNull(original?.takeIf { !it.failed }, mine?.takeIf { !it.failed })
    if (mine?.failed == true) Text("Your take can't be played any more; it may have been moved or deleted. Its measurements are kept.",
        style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted, modifier = Modifier.padding(top = 6.dp))
    if (players.isNotEmpty()) FilledTonalButton(
        { players.forEach { it.player.seekTo(0) }; players.forEach { it.player.play() } }, Modifier.fillMaxWidth().padding(top = 8.dp),
    ) {
        Icon(Icons.Rounded.PlayArrow, null); Spacer(Modifier.width(6.dp))
        Text(if (players.size == 2) "Play both together" else "Play")
    }
}

private class ClipPlayer(val player: ExoPlayer) { var failed by mutableStateOf(false) }

/** A muted player for one section of a video, or null when there's no video. Released with the composition. */
@Composable
private fun rememberClipPlayer(uri: String?, startMs: Long, endMs: Long): ClipPlayer? {
    val context = LocalContext.current
    val clip = remember(uri, startMs, endMs) {
        if (uri == null) null else ClipPlayer(ExoPlayer.Builder(context).build()).also { c ->
            c.player.addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) { c.failed = true }
            })
            val section = MediaItem.ClippingConfiguration.Builder().setStartPositionMs(startMs)
                .apply { if (endMs > startMs) setEndPositionMs(endMs) }.build()
            c.player.setMediaItem(MediaItem.Builder().setUri(Uri.parse(uri)).setClippingConfiguration(section).build())
            c.player.volume = 0f
            c.player.prepare()
        }
    }
    DisposableEffect(clip) { onDispose { clip?.player?.release() } }
    return clip
}

@Composable
private fun ClipView(clip: ClipPlayer) {
    key(clip) {
        AndroidView(
            { PlayerView(it).apply { player = clip.player; useController = false } },
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(EyeColors.Surface),
        )
    }
}

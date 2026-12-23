package com.eyeshot.feature.shootmode

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.eyeshot.core.common.Format
import com.eyeshot.core.designsystem.component.*
import com.eyeshot.core.designsystem.diagram.*
import com.eyeshot.core.designsystem.sensor.rememberDeviceRoll
import com.eyeshot.core.designsystem.theme.EyeColors
import com.eyeshot.core.designsystem.theme.TimecodeStyle
import com.eyeshot.core.navigation.Navigator
import com.eyeshot.core.navigation.Route
import com.eyeshot.core.navigation.rememberAppGraph
import com.eyeshot.domain.model.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

fun NavGraphBuilder.shootModeScreen(navigator: Navigator) {
    composable<Route.ShootMode> { entry ->
        val r = entry.toRoute<Route.ShootMode>()
        val graph = rememberAppGraph()
        val vm: ShootModeViewModel = viewModel(key = "shoot_${r.itemId}_${r.shotId}_${r.techniqueId}") { ShootModeViewModel(graph, r.itemId, r.shotId, r.techniqueId) }
        ShootModeScreen(vm, navigator)
    }
}

private enum class Panel(val label: String) { GUIDE("Guide"), SETTINGS("Settings"), CHECKLIST("Checklist"), OVERLAY("Overlay") }

@Composable
fun ShootModeScreen(vm: ShootModeViewModel, navigator: Navigator) {
    val context = LocalContext.current
    val target by vm.target.collectAsStateWithLifecycle()
    val camera by vm.camera.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val lighting by vm.lighting.collectAsStateWithLifecycle()
    val checklist by vm.checklist.collectAsStateWithLifecycle()
    val refBitmap by vm.referenceBitmap.collectAsStateWithLifecycle()
    val match by vm.match.collectAsStateWithLifecycle()
    val device by vm.device.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(vm) { vm.message.collect { snackbar.showSnackbar(it) } }

    // Keep the screen awake while framing.
    val view = LocalView.current
    DisposableEffect(prefs.keepScreenOn) { view.keepScreenOn = prefs.keepScreenOn; onDispose { view.keepScreenOn = false } }

    // Camera permission → live preview; without it Shoot Mode still works as a reference viewer.
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var askedOnce by rememberSaveableBool()
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it; askedOnce = true }
    var useLive by remember { mutableStateOf(true) }
    val phone = rememberPhoneCamera(granted && useLive)

    var mode by remember { mutableStateOf(ViewMode.GHOST) }
    var panel by remember { mutableStateOf(Panel.GUIDE) }
    var opacity by remember { mutableFloatStateOf(0.45f) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var fill by remember { mutableStateOf(true) }
    var grid by remember { mutableStateOf(GridType.THIRDS) }
    var showLevel by remember { mutableStateOf(true) }
    val roll by rememberDeviceRoll()

    // Text-to-speech for voice-guided instructions.
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(Unit) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context) { status -> if (status == TextToSpeech.SUCCESS) { engine?.language = Locale.getDefault(); tts = engine } }
        onDispose { engine?.stop(); engine?.shutdown() }
    }
    fun speak(text: String, flush: Boolean = true) { if (prefs.voiceGuidance) tts?.speak(text, if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, text.hashCode().toString()) }

    // Live composition matching (about once a second) when a reference frame and live preview exist.
    LaunchedEffect(phone.running, refBitmap, mode) {
        while (isActive && phone.running && refBitmap != null && mode != ViewMode.REFERENCE) {
            delay(1100)
            val bmp: Bitmap? = phone.previewView.bitmap
            if (bmp != null) { vm.compareLive(bmp); bmp.recycle() }
        }
    }

    // Record timer: counts the target duration and calls "action"/"cut".
    var timerRunning by remember { mutableStateOf(false) }
    var elapsed by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(timerRunning) {
        if (!timerRunning) return@LaunchedEffect
        elapsed = 0f
        speak("Rolling. Action.")
        if (prefs.haptics) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        val total = (target?.targetSeconds ?: 10.0).toFloat()
        val start = System.nanoTime()
        while (isActive && elapsed < total) { delay(100); elapsed = (System.nanoTime() - start) / 1e9f }
        speak("Cut.")
        if (prefs.haptics) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        timerRunning = false
    }

    Scaffold(containerColor = Color.Black, snackbarHost = { SnackbarHost(snackbar) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            // Header
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(navigator::back) { Icon(Icons.Rounded.Close, "Close") }
                Column(Modifier.weight(1f)) {
                    Text(target?.title ?: "Shoot Mode", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(target?.subtitle ?: "", style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                // After recording on the camera: compare the video with what was being recreated.
                target?.takeIf { it.shot != null || it.technique != null }?.let { t ->
                    IconButton({
                        navigator.navigate(when {
                            t.itemId != null -> Route.VideoCompare(itemId = t.itemId)
                            t.shot != null -> Route.VideoCompare(shotId = t.shot.id)
                            else -> Route.VideoCompare(techniqueId = t.technique?.id)
                        })
                    }) { Icon(Icons.Rounded.Compare, "Compare my take") }
                }
                DeviceChip(device, onRecord = vm::setRecording, onOpen = { navigator.navigate(Route.DeviceIntegration) })
            }
            if (target?.isSample == true) Box(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) { SampleDataBanner(text = "Sample data — this reference was written as an example, not detected from a video.") }
            // Mode switcher
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                ViewMode.entries.forEachIndexed { i, m ->
                    SegmentedButton(mode == m, { mode = m }, SegmentedButtonDefaults.itemShape(i, ViewMode.entries.size)) { Text(m.label, maxLines = 1) }
                }
            }

            // Viewer
            val aspect = refBitmap?.let { (it.width.toFloat() / it.height).coerceIn(0.5f, 2.4f) } ?: (16f / 9f)
            val liveAvailable = granted && useLive && phone.error == null
            val live: @Composable (Modifier) -> Unit = { m ->
                Box(m.clip(RoundedCornerShape(14.dp)).background(Color(0xFF0A0A0C))) {
                    if (liveAvailable) AndroidView({ phone.previewView }, Modifier.fillMaxSize())
                    else NoLivePreview(granted, askedOnce, phone.error, onRequest = { permission.launch(Manifest.permission.CAMERA) }, onEnable = { useLive = true }, disabled = !useLive)
                    GridOverlay(grid, Modifier.fillMaxSize())
                    if (showLevel && roll != null) HorizonLevel(roll!!, Modifier.fillMaxSize())
                }
            }
            val hasReference = target?.hasReference == true
            val reference: @Composable (Modifier) -> Unit = { m ->
                Box(m.clip(RoundedCornerShape(14.dp)).background(Color(0xFF0A0A0C))) {
                    if (hasReference) ReferenceLayer(refBitmap, target?.animation ?: AnimationKey.FRAME_WS, fill)
                    else Text(
                        "No reference — free framing",
                        style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted,
                        modifier = Modifier.align(Alignment.Center).padding(12.dp),
                    )
                    GridOverlay(grid, Modifier.fillMaxSize())
                    Text("REF", style = MaterialTheme.typography.labelSmall, color = EyeColors.Amber, modifier = Modifier.align(Alignment.TopStart).padding(8.dp))
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                when (mode) {
                    ViewMode.REFERENCE -> reference(Modifier.fillMaxWidth().aspectRatio(aspect))
                    ViewMode.GHOST -> Box(Modifier.fillMaxWidth().aspectRatio(aspect).clipToBounds()) {
                        live(Modifier.fillMaxSize())
                        if (hasReference) Box(
                            Modifier.fillMaxSize()
                                .graphicsLayer { scaleX = scale; scaleY = scale; translationX = offsetX; translationY = offsetY }
                                .alpha(opacity)
                                .pointerInput(Unit) { detectDragGestures { change, drag -> change.consume(); offsetX += drag.x; offsetY += drag.y } },
                        ) { ReferenceLayer(refBitmap, target?.animation ?: AnimationKey.FRAME_WS, fill) }
                        if (hasReference) MatchBadge(match, Modifier.align(Alignment.TopEnd).padding(8.dp))
                    }
                    ViewMode.SIDE_BY_SIDE -> {
                        if (maxWidth > 600.dp) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            reference(Modifier.weight(1f).aspectRatio(aspect)); live(Modifier.weight(1f).aspectRatio(aspect))
                        } else Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                reference(Modifier.weight(1f).aspectRatio(aspect)); live(Modifier.weight(1f).aspectRatio(aspect))
                            }
                            MatchBadge(match, Modifier.align(Alignment.End))
                        }
                    }
                }
                if (timerRunning) {
                    val total = (target?.targetSeconds ?: 10.0).toFloat()
                    Row(
                        Modifier.align(Alignment.BottomCenter).padding(10.dp).background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(EyeColors.Danger))
                        Spacer(Modifier.width(8.dp))
                        Text("%.1f / %.0f s".format(elapsed, total), style = TimecodeStyle, color = Color.White)
                    }
                }
            }

            // Action row
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton({ timerRunning = !timerRunning }, Modifier.weight(1f)) {
                    Icon(if (timerRunning) Icons.Rounded.Stop else Icons.Rounded.Timer, null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (timerRunning) "Stop" else "Take timer %.0fs".format(target?.targetSeconds ?: 10.0))
                }
                FilledTonalIconButton({ target?.steps?.let { steps -> speak(steps.joinToString(". ")) } }, enabled = tts != null && prefs.voiceGuidance) {
                    Icon(Icons.Rounded.RecordVoiceOver, "Speak instructions")
                }
                FilledIconButton(
                    onClick = {
                        val dir = File(context.filesDir, "takes").apply { mkdirs() }
                        val f = File(dir, "take_${target?.itemId ?: "free"}_${System.currentTimeMillis()}.jpg")
                        phone.capture(context, f, { vm.onTakeCaptured(it.absolutePath) }, { msg -> vm.message.tryEmit(msg) })
                    },
                    enabled = phone.running, modifier = Modifier.size(52.dp),
                ) { Icon(Icons.Rounded.CameraAlt, "Capture framing still") }
            }

            // Panels
            ScrollableTabRow(Panel.entries.indexOf(panel), edgePadding = 12.dp, containerColor = Color.Black, divider = {}) {
                Panel.entries.forEach { p -> Tab(panel == p, { panel = p }, text = { Text(p.label) }) }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (panel) {
                    Panel.GUIDE -> GuidePanel(target, prefs)
                    Panel.SETTINGS -> camera?.let { def ->
                        val settings = remember(def, lighting, prefs.mains, target) { vm.settingsFor(def, lighting, prefs.mains) }
                        LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            item { ChoiceButton("Light you're shooting in", lighting, LightingCondition.entries, { it.label }, { vm.lighting.value = it }) }
                            item { CameraSettingsCard(settings, def.profile) }
                            if (target?.itemId != null) item { OutlinedButton({ vm.saveSettings(settings) }, Modifier.fillMaxWidth()) { Text("Save these settings to the shot list") } }
                            item {
                                Text(
                                    "Set these on the ${def.profile.name} itself. EyeShot can't change camera exposure remotely — no official interface allows it.",
                                    style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted,
                                )
                            }
                        }
                    }
                    Panel.CHECKLIST -> checklist?.let { c ->
                        LazyColumn(contentPadding = PaddingValues(12.dp)) {
                            item {
                                Text("${c.items.count { it.checked }} of ${c.items.size} done", style = MaterialTheme.typography.labelLarge, color = EyeColors.Muted)
                                LinearProgressIndicator({ c.progress }, Modifier.fillMaxWidth().padding(vertical = 8.dp), trackColor = EyeColors.Outline)
                            }
                            itemsIndexed(c.items) { i, it ->
                                Row(Modifier.fillMaxWidth().clickable { vm.toggleChecklist(i) }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(it.checked, { vm.toggleChecklist(i) })
                                    Column {
                                        Text(it.text, style = MaterialTheme.typography.bodyMedium, color = if (it.checked) EyeColors.Muted else EyeColors.Text)
                                        Text(it.category, style = MaterialTheme.typography.labelSmall, color = EyeColors.Faint)
                                    }
                                }
                            }
                        }
                    }
                    Panel.OVERLAY -> LazyColumn(contentPadding = PaddingValues(12.dp)) {
                        item {
                            Text("Ghost opacity ${(opacity * 100).roundToInt()}%", style = MaterialTheme.typography.labelLarge)
                            Slider(opacity, { opacity = it }, valueRange = 0f..1f)
                            Text("Ghost scale ${"%.2f".format(scale)}×", style = MaterialTheme.typography.labelLarge)
                            Slider(scale, { scale = it }, valueRange = 0.5f..2f)
                            Text("Drag the ghost to align it. Offset ${offsetX.roundToInt()}, ${offsetY.roundToInt()} px", style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                                FilterChip(fill, { fill = true }, { Text("Crop to fill") })
                                FilterChip(!fill, { fill = false }, { Text("Fit whole frame") })
                                AssistChip({ scale = 1f; offsetX = 0f; offsetY = 0f; opacity = 0.45f }, { Text("Reset") })
                            }
                            Text("Grid", style = MaterialTheme.typography.labelLarge)
                        }
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(GridType.entries) { g -> FilterChip(grid == g, { grid = g }, { Text(g.label) }) } }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Switch(showLevel, { showLevel = it }); Spacer(Modifier.width(8.dp)); Text("Horizon level")
                                roll?.let { Spacer(Modifier.width(8.dp)); Text("%.1f°".format(it), style = TimecodeStyle, color = if (abs(it) < 0.8f) EyeColors.Success else EyeColors.Amber) }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Switch(useLive, { useLive = it }); Spacer(Modifier.width(8.dp)); Text("Phone camera preview")
                            }
                            Text(
                                "The live view is this phone's camera, used to plan framing. Neither the Osmo Pocket 3 nor the Osmo Action 5 Pro offers an official live feed to third-party apps.",
                                style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberSaveableBool(): MutableState<Boolean> = androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }

@Composable
private fun BoxScope.ReferenceLayer(bitmap: Bitmap?, animation: AnimationKey, fill: Boolean) {
    if (bitmap != null) Image(bitmap.asImageBitmap(), "Reference frame", Modifier.fillMaxSize(), contentScale = if (fill) ContentScale.Crop else ContentScale.Fit)
    else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { ShotPreview(animation, Modifier.fillMaxWidth()) }
}

@Composable
private fun NoLivePreview(granted: Boolean, askedOnce: Boolean, error: String?, disabled: Boolean, onRequest: () -> Unit, onEnable: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Rounded.VideocamOff, null, tint = EyeColors.Faint)
        Spacer(Modifier.height(6.dp))
        when {
            error != null -> Text(error, style = MaterialTheme.typography.bodySmall, color = EyeColors.Warning)
            disabled -> TextButton(onEnable) { Text("Turn on phone preview") }
            !granted -> {
                Text(
                    if (askedOnce) "Camera access denied. Shoot Mode still works with the reference, guide and settings." else "Allow the camera for a live framing preview.",
                    style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted,
                )
                TextButton(onRequest) { Text("Allow camera") }
            }
        }
    }
}

@Composable
private fun MatchBadge(match: com.eyeshot.analysis.movement.CompositionMatcher.Match?, modifier: Modifier) {
    AnimatedVisibility(match != null, modifier) {
        val m = match ?: return@AnimatedVisibility
        val color = when { m.score >= 75 -> EyeColors.Success; m.score >= 50 -> EyeColors.Warning; else -> EyeColors.Danger }
        Column(Modifier.background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(12.dp)).border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(12.dp)).padding(8.dp).widthIn(max = 220.dp)) {
            Text("Match ${m.score}%", style = MaterialTheme.typography.labelLarge, color = color)
            m.advice.take(2).forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = Color.White) }
        }
    }
}

@Composable
private fun DeviceChip(state: DeviceConnectionState, onRecord: (Boolean) -> Unit, onOpen: () -> Unit) {
    when (state) {
        is DeviceConnectionState.Connected -> {
            val rec = state.status?.isRecording == true
            AssistChip(
                { onRecord(!rec) },
                { Text(if (rec) "REC ${Format.duration(state.status!!.recordSeconds * 1000L)}" else "Start rec") },
                leadingIcon = { Box(Modifier.size(10.dp).clip(CircleShape).background(if (rec) EyeColors.Danger else EyeColors.Success)) },
            )
        }
        is DeviceConnectionState.Connecting, is DeviceConnectionState.AwaitingApproval, DeviceConnectionState.Scanning ->
            AssistChip(onOpen, { Text("Connecting…") }, leadingIcon = { CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp) })
        else -> IconButton(onOpen) { Icon(Icons.Rounded.BluetoothSearching, "Camera link", tint = EyeColors.Muted) }
    }
}

@Composable
private fun GuidePanel(target: ShootTarget?, prefs: UserPreferences) {
    if (target == null) { Box(Modifier.fillMaxSize()) { CircularProgressIndicator(Modifier.align(Alignment.Center)) }; return }
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(150.dp).clip(RoundedCornerShape(12.dp)).background(EyeColors.Surface)) { MovementDiagram(target.animation, Modifier.fillMaxWidth()) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    target.guide?.let { g ->
                        Text(g.headline, style = MaterialTheme.typography.titleSmall)
                        Text("Speed: ${g.movementSpeed}", style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
                    } ?: Text(target.subtitle, style = MaterialTheme.typography.titleSmall)
                    Text("Record ≈ %.0f s".format(target.targetSeconds), style = MaterialTheme.typography.bodySmall, color = EyeColors.Amber)
                }
            }
        }
        target.guide?.let { g ->
            item {
                GlassCard(Modifier.fillMaxWidth(), padding = 12.dp) {
                    KeyValueRow("Camera", g.cameraPosition)
                    KeyValueRow("Height", g.cameraHeight)
                    KeyValueRow("Subject", g.subjectPosition)
                    g.distance?.let { d ->
                        KeyValueRow("Distance", "≈ " + Format.distance(d.meters, prefs.distanceUnit == DistanceUnit.FEET))
                        d.warning?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = EyeColors.Warning) }
                    }
                }
            }
        }
        item { target.steps.forEachIndexed { i, s -> NumberedStep(i + 1, s) } }
        target.technique?.let { t -> if (t.commonMistakes.isNotEmpty()) item {
            Text("Avoid", style = MaterialTheme.typography.labelLarge, color = EyeColors.Danger)
            BulletList(t.commonMistakes, color = EyeColors.Danger)
        } }
    }
}

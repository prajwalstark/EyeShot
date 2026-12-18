package com.eyeshot.feature.shotlibrary

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eyeshot.core.designsystem.component.*
import com.eyeshot.core.designsystem.diagram.*
import com.eyeshot.core.designsystem.sensor.rememberDeviceRoll
import com.eyeshot.core.designsystem.theme.EyeColors
import com.eyeshot.core.designsystem.theme.TimecodeStyle
import com.eyeshot.core.navigation.Navigator
import com.eyeshot.core.navigation.Route
import com.eyeshot.core.navigation.rememberAppGraph
import com.eyeshot.domain.model.AnimationKey
import com.eyeshot.domain.model.ShotTechnique
import com.eyeshot.domain.model.TechniqueCategory
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.*

// ───────────────────────── Favourites / collections ─────────────────────────

@Composable
fun FavoritesScreen(navigator: Navigator, collectionId: Long?) {
    val graph = rememberAppGraph()
    val flow = remember(collectionId) {
        if (collectionId == null) graph.techniques.observeFavorites().map { "Favourites" to it }
        else combine(graph.techniques.observeCollections(), graph.techniques.observeAll()) { cols, all ->
            val c = cols.firstOrNull { it.id == collectionId }
            (c?.name ?: "Collection") to (c?.techniqueIds?.mapNotNull { id -> all.firstOrNull { it.id == id } } ?: emptyList())
        }
    }
    val data by flow.collectAsStateWithLifecycle("" to emptyList<ShotTechnique>())
    val scope = rememberCoroutineScope()
    Scaffold(containerColor = Color.Black, topBar = { BackTopBar(data.first, navigator::back) }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)) {
            if (data.second.isEmpty()) item {
                EmptyState("Nothing saved yet", "Tap the heart or bookmark on any technique to keep it here. Everything is stored on this device.", icon = Icons.Rounded.BookmarkBorder)
            }
            items(data.second, key = { it.id }) { t ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { TechniqueRow(t, { navigator.navigate(Route.Technique(t.id)) }) }
                    if (collectionId != null) IconButton({ scope.launch { graph.techniques.removeFromCollection(collectionId, t.id) } }) {
                        Icon(Icons.Rounded.RemoveCircleOutline, "Remove", tint = EyeColors.Muted)
                    }
                }
            }
        }
    }
}


// ───────────────────────── Movement simulator ─────────────────────────

/**
 * Rehearsal tool: scrub or play a move at real pace with a countdown, see the camera path and
 * which instruction applies at each moment.
 */
@Composable
fun SimulatorScreen(navigator: Navigator, initialTechniqueId: String?) {
    val graph = rememberAppGraph()
    val all by remember { graph.techniques.observeAll() }.collectAsStateWithLifecycle(emptyList())
    val movable = all.filter { it.category == TechniqueCategory.CAMERA_MOVEMENT || it.category == TechniqueCategory.TRANSITION || it.category == TechniqueCategory.SHOOTING_STYLE }
    var selectedId by rememberSaveableString(initialTechniqueId)
    val technique = movable.firstOrNull { it.id == selectedId } ?: movable.firstOrNull()
    var seconds by remember { mutableFloatStateOf(5f) }
    var playing by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var countdown by remember { mutableIntStateOf(0) }

    LaunchedEffect(playing, seconds) {
        if (!playing) return@LaunchedEffect
        if (progress >= 1f) progress = 0f
        for (c in 3 downTo 1) { countdown = c; kotlinx.coroutines.delay(700) }
        countdown = 0
        var last = withFrameNanos { it }
        while (isActive && progress < 1f) {
            val now = withFrameNanos { it }
            progress = (progress + (now - last) / 1e9f / seconds).coerceAtMost(1f)
            last = now
        }
        playing = false
    }

    Scaffold(containerColor = Color.Black, topBar = { BackTopBar("Movement simulator", navigator::back) }) { pad ->
        if (technique == null) { Box(Modifier.fillMaxSize().padding(pad)) { CircularProgressIndicator(Modifier.align(Alignment.Center)) }; return@Scaffold }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(movable, key = { it.id }) { t -> FilterChip(t.id == technique.id, { selectedId = t.id; progress = 0f; playing = false }, { Text(t.name) }) }
                }
            }
            item {
                Box(Modifier.padding(16.dp).clip(RoundedCornerShape(20.dp))) {
                    ShotPreviewAt(technique.animation, simT(technique.animation, progress), Modifier.fillMaxWidth())
                    if (countdown > 0) Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                        Text("$countdown", style = MaterialTheme.typography.displayLarge, color = EyeColors.Amber)
                    }
                    Text(
                        "%.1fs / %.0fs".format(progress * seconds, seconds), style = TimecodeStyle, color = Color.White,
                        modifier = Modifier.align(Alignment.TopEnd).padding(10.dp).background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                Box(Modifier.padding(horizontal = 16.dp).clip(RoundedCornerShape(16.dp)).background(EyeColors.Surface)) {
                    MovementDiagramAt(technique.animation, simT(technique.animation, progress), Modifier.fillMaxWidth())
                }
            }
            item {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                    Slider(progress, { progress = it; playing = false })
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FilledIconButton({ playing = !playing }, Modifier.size(56.dp)) {
                            Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Play")
                        }
                        Spacer(Modifier.width(12.dp))
                        IconButton({ progress = 0f; playing = false }) { Icon(Icons.Rounded.Replay, "Restart") }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Move duration: ${seconds.roundToInt()} s", style = MaterialTheme.typography.labelLarge)
                            Slider(seconds, { seconds = it }, valueRange = 2f..12f, steps = 9)
                        }
                    }
                    Text("Playback starts after a 3-second count-in so you can rehearse holding the phone or camera at the real pace.", style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
                }
            }
            item {
                val steps = technique.instructions
                val active = if (steps.isEmpty()) -1 else (progress * steps.size).toInt().coerceAtMost(steps.size - 1)
                GlassCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Text(technique.name, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    steps.forEachIndexed { i, s ->
                        Text(
                            "${i + 1}. $s", style = MaterialTheme.typography.bodyMedium,
                            color = if (i == active) EyeColors.Amber else EyeColors.Muted, modifier = Modifier.padding(vertical = 3.dp),
                        )
                    }
                    TextButton({ navigator.navigate(Route.Technique(technique.id)) }) { Text("Full technique guide") }
                }
            }
        }
    }
}

/** Simulator progress → animation phase. Looping previews ping-pong; the simulator plays the first half (start → end). */
private fun simT(key: AnimationKey, p: Float): Float = when (key) {
    AnimationKey.TRACKING, AnimationKey.STYLE_BROLL, AnimationKey.STYLE_TRAVEL, AnimationKey.STYLE_STREET, AnimationKey.STYLE_ACTION, AnimationKey.STYLE_SLOWMO,
    AnimationKey.TR_WHIP, AnimationKey.TR_MATCH, AnimationKey.TR_MOVEMENT, AnimationKey.TR_SPEED_RAMP, AnimationKey.TR_MASK, AnimationKey.TR_WIPE, AnimationKey.TR_ZOOM,
    AnimationKey.HANDHELD, AnimationKey.STYLE_LIFESTYLE, AnimationKey.ANGLE_POV -> p
    else -> p * 0.5f
}

@Composable
private fun rememberSaveableString(initial: String?): MutableState<String?> =
    androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(initial) }

// ───────────────────────── Composition & horizon ─────────────────────────

@Composable
fun CompositionGuideScreen(navigator: Navigator) {
    var grid by remember { mutableStateOf(GridType.THIRDS) }
    val roll by rememberDeviceRoll()
    val rules = listOf(
        "Rule of thirds" to "Place eyes on the top third line and the subject on a vertical third. The four intersections are the strongest points.",
        "Lead room" to "Leave more space in the direction the subject looks or moves. A subject walking right sits on the left third.",
        "Headroom" to "In close-ups, crop the top of the head slightly rather than leaving a gap above it; eyes stay on the upper third.",
        "Leading lines" to "Roads, rails and shadows that run toward the subject pull the eye there. Wide lenses (both DJI cameras) exaggerate them — get low.",
        "Symmetry" to "Use the centre cross for symmetrical architecture or one-point perspective. Make it exact or avoid it; nearly-centred looks like a mistake.",
        "Foreground layers" to "Put something close to the lens (leaves, a railing) to create depth; it is the key to parallax moves.",
        "Level horizon" to "Unless you mean a Dutch angle, keep horizons level — tilted horizons read as an error. Use the level below.",
    )
    Scaffold(containerColor = Color.Black, topBar = { BackTopBar("Composition guide", navigator::back) }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                Box(Modifier.padding(16.dp).clip(RoundedCornerShape(20.dp))) {
                    ShotPreview(AnimationKey.FRAME_MS, Modifier.fillMaxWidth(), playing = false)
                    GridOverlay(grid, Modifier.matchParentSize())
                }
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(GridType.entries) { g -> FilterChip(grid == g, { grid = g }, { Text(g.label) }) }
                }
            }
            item {
                GlassCard(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("Horizon level", style = MaterialTheme.typography.titleMedium)
                    Text("Hold the phone like the camera. The line turns green within ±0.8°.", style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
                    Spacer(Modifier.height(8.dp))
                    val r = roll
                    if (r == null) Text("No motion sensor available on this device.", color = EyeColors.Warning)
                    else {
                        HorizonLevel(r, Modifier.fillMaxWidth().height(90.dp))
                        Text("Roll %.1f°".format(r), style = TimecodeStyle, color = if (abs(r) < 0.8f) EyeColors.Success else EyeColors.Amber, modifier = Modifier.align(Alignment.CenterHorizontally))
                    }
                }
            }
            items(rules) { (title, body) ->
                Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, color = EyeColors.Amber)
                    Text(body, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

// ───────────────────────── Lighting direction ─────────────────────────

private data class LightZone(val name: String, val mood: String, val how: String)

private fun zoneFor(deg: Float): LightZone {
    val d = ((deg % 360) + 360) % 360
    val a = if (d > 180) 360 - d else d // 0 = light behind camera (front light), 180 = behind subject
    return when {
        a < 25 -> LightZone("Front light", "Flat, even, hides texture and wrinkles.", "Sun behind you. Good for product clarity; for faces, turn the subject 30–45° for shape.")
        a < 65 -> LightZone("45° / Rembrandt", "Classic portrait shape with a small triangle of light under the far eye.", "Turn the subject until the far cheek shows a light triangle. The most flattering direction for interviews and lifestyle.")
        a < 115 -> LightZone("Side / split light", "Dramatic, half the face in shadow; shows texture.", "Light 90° to the lens. Add a white bounce on the shadow side if it is too contrasty.")
        a < 155 -> LightZone("Kicker / rim-side", "Moody, edge-lit, mostly shadow facing camera.", "Expose for the highlights, keep EV at −0.3 to −0.7 to protect the edge glow.")
        else -> LightZone("Backlight / rim", "Glowing outline, silhouettes, lens flare at golden hour.", "Sun behind the subject. Expose for the face (+0.7 EV) or for the sky to get a silhouette. Watch for flare on wide lenses.")
    }
}

@Composable
fun LightingGuideScreen(navigator: Navigator) {
    var angle by remember { mutableFloatStateOf(45f) }
    var height by remember { mutableFloatStateOf(0.35f) }
    val zone = zoneFor(angle)
    Scaffold(containerColor = Color.Black, topBar = { BackTopBar("Lighting direction", navigator::back) }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp)) {
            item {
                Row(Modifier.fillMaxWidth().height(220.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    // plan view
                    Canvas(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(16.dp)).background(EyeColors.Surface)) {
                        val c = Offset(size.width / 2, size.height / 2)
                        val r = size.minDimension * 0.38f
                        drawCircle(Color.White.copy(alpha = 0.06f), r, c, style = Stroke(1.5f))
                        // camera at bottom
                        drawRect(EyeColors.Muted, Offset(c.x - 10f, c.y + r - 6f), androidx.compose.ui.geometry.Size(20f, 14f))
                        drawCircle(EyeColors.Text, 14f, c)
                        val rad = Math.toRadians((90 + angle).toDouble())
                        val lp = Offset(c.x + r * cos(rad).toFloat(), c.y + r * sin(rad).toFloat())
                        drawLine(EyeColors.Amber.copy(alpha = 0.5f), lp, c, 2f)
                        drawCircle(EyeColors.Amber, 12f, lp)
                        drawCircle(EyeColors.Amber.copy(alpha = 0.25f), 26f, lp)
                    }
                    // rendered face sphere
                    Canvas(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(16.dp)).background(Color(0xFF060608))) {
                        val c = Offset(size.width / 2, size.height / 2)
                        val r = size.minDimension * 0.34f
                        val side = sin(Math.toRadians(angle.toDouble())).toFloat()
                        val front = cos(Math.toRadians(angle.toDouble())).toFloat()
                        val hl = Offset(c.x + side * r * 0.85f, c.y - height * r * 0.9f)
                        val brightness = (0.35f + 0.65f * ((front + 1f) / 2f)).coerceIn(0.15f, 1f)
                        drawCircle(Brush.radialGradient(listOf(Color(0xFFFFD9B0).copy(alpha = brightness), Color(0xFF3A2A20).copy(alpha = brightness * 0.6f), Color(0xFF050505)), center = hl, radius = r * (1.2f + front * 0.6f).coerceAtLeast(0.6f)), r, c)
                        if (front < -0.3f) drawCircle(Color(0xFFFFC98A).copy(alpha = (-front - 0.3f)), r, c, style = Stroke(4f))
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Light position around subject: ${angle.roundToInt()}°", style = MaterialTheme.typography.labelLarge)
                Slider(angle, { angle = it }, valueRange = 0f..360f)
                Text("Light height", style = MaterialTheme.typography.labelLarge)
                Slider(height, { height = it }, valueRange = -0.3f..1f)
            }
            item {
                GlassCard(Modifier.fillMaxWidth(), highlight = true) {
                    Eyebrow("Result")
                    Text(zone.name, style = MaterialTheme.typography.titleLarge)
                    Text(zone.mood, style = MaterialTheme.typography.bodyMedium, color = EyeColors.Muted)
                    Spacer(Modifier.height(8.dp))
                    Text(zone.how, style = MaterialTheme.typography.bodyMedium)
                    if (height > 0.8f) { Spacer(Modifier.height(6.dp)); Text("High overhead light creates eye-socket shadows — midday sun is the classic problem. Find open shade or add a bounce.", color = EyeColors.Warning, style = MaterialTheme.typography.bodySmall) }
                    if (height < 0f) { Spacer(Modifier.height(6.dp)); Text("Light from below looks unnatural (\"horror\" lighting) unless motivated by a fire or screen.", color = EyeColors.Warning, style = MaterialTheme.typography.bodySmall) }
                }
            }
            item {
                SectionHeader("Light quality by time of day", Modifier.padding(top = 16.dp))
                listOf(
                    Triple("Golden hour", "~3500–4500 K looks, low warm side/back light", "WB 5600 K keeps the warmth; shoot into the sun for rim light."),
                    Triple("Midday", "Hard, overhead, 5600 K", "Use shade, or backlight the subject. ND filters are required at 24/30 fps."),
                    Triple("Overcast", "Soft, ~6500 K, low contrast", "Natural softbox; flattering for faces. Add contrast in the grade."),
                    Triple("Blue hour", "Deep blue ambient + warm practicals", "WB ~4500–5600 K; let street lights go warm. Use a tripod or the gimbal; raise ISO before slowing shutter."),
                    Triple("Indoor tungsten", "~3200 K warm", "Set WB 3200 K. Under mains light, keep the shutter at a flicker-safe value."),
                ).forEach { (t, a, b) ->
                    Column(Modifier.padding(vertical = 8.dp)) {
                        Text(t, style = MaterialTheme.typography.titleSmall, color = EyeColors.Amber)
                        Text(a, style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
                        Text(b, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

// ───────────────────────── Colour palettes ─────────────────────────

private data class PaletteRef(val name: String, val mood: String, val colors: List<Int>, val capture: String, val grade: String)

private val palettes = listOf(
    PaletteRef("Teal & Orange", "Blockbuster contrast; skin pops against cool backgrounds.", listOf(0xFF0E3B43.toInt(), 0xFF1F6F78.toInt(), 0xFF8FB9A8.toInt(), 0xFFF4A259.toInt(), 0xFFD9653B.toInt()),
        "Shoot at golden hour or with warm key light against blue ambient. Use D-Log M for grading room.", "Push shadows toward teal, keep skin tones in the orange vector."),
    PaletteRef("Golden Hour Warmth", "Nostalgic, soft, optimistic.", listOf(0xFF3D2B1F.toInt(), 0xFF8C5A3C.toInt(), 0xFFD99A5B.toInt(), 0xFFF2C57C.toInt(), 0xFFFBE6C2.toInt()),
        "Sun within ~1 hour of sunset, backlit subject, WB locked at 5600 K so the warmth is preserved.", "Lift blacks slightly, warm highlights, reduce saturation in greens."),
    PaletteRef("Moody Blue Hour", "Quiet, cinematic, urban.", listOf(0xFF0B1026.toInt(), 0xFF1C2B4F.toInt(), 0xFF3E5C8A.toInt(), 0xFFF2B866.toInt(), 0xFFE9EEF5.toInt()),
        "20–40 min after sunset. Warm practical lights in frame. Keep ISO ≤ comfort limit; tripod or gimbal.", "Cool the shadows, protect warm practicals, add gentle halation."),
    PaletteRef("Muted Earth", "Organic travel/documentary.", listOf(0xFF2E2A24.toInt(), 0xFF5E5646.toInt(), 0xFF8A7F67.toInt(), 0xFFB9A88B.toInt(), 0xFFE3D8C3.toInt()),
        "Overcast light, natural textures (stone, wood, linen).", "Desaturate greens and blues, warm the mid-tones."),
    PaletteRef("Neon Night", "Energetic, cyberpunk streets.", listOf(0xFF07060D.toInt(), 0xFF2B0F4C.toInt(), 0xFFE0218A.toInt(), 0xFF00C2D1.toInt(), 0xFFF5F3FF.toInt()),
        "Wet streets reflect signs. Expose for the neon (EV −0.7) and let shadows fall to black.", "Boost magenta/cyan saturation, crush blacks gently."),
    PaletteRef("Clean Pastel", "Lifestyle, product, beauty.", listOf(0xFFF6E7E3.toInt(), 0xFFE8C6C0.toInt(), 0xFFBFD7D2.toInt(), 0xFFF2DDB6.toInt(), 0xFFFFFFFF.toInt()),
        "Soft window light, bright backgrounds, overexpose slightly (+0.3 EV).", "Lift shadows, lower contrast and saturation evenly."),
    PaletteRef("High-contrast Mono", "Timeless, graphic, street.", listOf(0xFF000000.toInt(), 0xFF2B2B2B.toInt(), 0xFF6E6E6E.toInt(), 0xFFB5B5B5.toInt(), 0xFFFFFFFF.toInt()),
        "Look for hard light and strong shapes; side light creates texture.", "Convert to B&W, steepen the S-curve, add grain."),
)

@Composable
fun PaletteGuideScreen(navigator: Navigator) {
    Scaffold(containerColor = Color.Black, topBar = { BackTopBar("Colour palette references", navigator::back) }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Text(
                    "Recreating a look starts on set: light, wardrobe and location do most of the work, grading finishes it. Analysed reference shots also show their own extracted palette.",
                    style = MaterialTheme.typography.bodyMedium, color = EyeColors.Muted,
                )
            }
            items(palettes) { p ->
                GlassCard(Modifier.fillMaxWidth()) {
                    PaletteSwatches(p.colors, Modifier.fillMaxWidth(), height = 36.dp)
                    Spacer(Modifier.height(10.dp))
                    Text(p.name, style = MaterialTheme.typography.titleMedium)
                    Text(p.mood, style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
                    Spacer(Modifier.height(8.dp))
                    KeyValueRow("On set", p.capture)
                    KeyValueRow("In the grade", p.grade)
                }
            }
        }
    }
}

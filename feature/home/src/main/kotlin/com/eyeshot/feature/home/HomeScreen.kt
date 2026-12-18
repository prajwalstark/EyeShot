package com.eyeshot.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import com.eyeshot.core.common.Format
import com.eyeshot.core.designsystem.component.*
import com.eyeshot.core.designsystem.diagram.ShotPreview
import com.eyeshot.core.designsystem.theme.EyeColors
import com.eyeshot.core.navigation.Navigator
import com.eyeshot.core.navigation.Route
import com.eyeshot.core.navigation.rememberAppGraph
import com.eyeshot.domain.model.*
import com.eyeshot.domain.repository.AppGraph
import kotlinx.coroutines.flow.*
import java.util.Calendar

data class HomeState(
    val camera: CameraDefinition? = null,
    val continueProject: Project? = null,
    val recentlyViewed: List<ShotTechnique> = emptyList(),
    val popularMovements: List<ShotTechnique> = emptyList(),
    val recommended: List<ShotTechnique> = emptyList(),
    val favorites: List<ShotTechnique> = emptyList(),
    val collections: List<ShotCollection> = emptyList(),
    val references: List<ReferenceVideo> = emptyList(),
    val totalTechniques: Int = 0,
)

/** Movements most creators start with; shown in this order when present. */
private val popularIds = listOf("dolly_in", "orbit", "tracking", "pan", "parallax", "crane", "push_in", "tilt")

class HomeViewModel(graph: AppGraph) : ViewModel() {
    private val base = combine(
        graph.cameras.observeSelected(),
        graph.projects.observeProjects(),
        graph.techniques.observeRecentlyViewed(10),
        graph.techniques.observeAll(),
        graph.techniques.observeFavorites(),
    ) { cam, projects, recent, all, favs ->
        val movements = all.filter { it.category == TechniqueCategory.CAMERA_MOVEMENT }
        val popular = movements.sortedBy { t -> popularIds.indexOf(t.id).let { if (it < 0) 99 else it } }.take(8)
        // Recommend what the user hasn't looked at yet, easiest first, matching the selected camera's strengths.
        val seen = recent.map { it.id }.toSet()
        val recommended = all.filter { it.id !in seen && it.category != TechniqueCategory.CAMERA_MOVEMENT }
            .sortedWith(compareBy<ShotTechnique> { it.difficulty.ordinal }.thenBy { it.name })
            .let { list -> if (cam.profile.stabilization == StabilizationType.ELECTRONIC) list.sortedByDescending { "action" in it.tags || "pov" in it.tags } else list }
            .take(8)
        HomeState(
            camera = cam,
            continueProject = projects.filter { it.totalItems == 0 || it.completedItems < it.totalItems }.maxByOrNull { it.updatedAt } ?: projects.maxByOrNull { it.updatedAt },
            recentlyViewed = recent, popularMovements = popular, recommended = recommended, favorites = favs, totalTechniques = all.size,
        )
    }
    val state: StateFlow<HomeState> = combine(base, graph.techniques.observeCollections(), graph.references.observeAll()) { s, cols, refs ->
        s.copy(collections = cols, references = refs.take(6))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeState())
}

fun NavGraphBuilder.homeScreen(navigator: Navigator) {
    composable<Route.Home> {
        val graph = rememberAppGraph()
        val vm: HomeViewModel = viewModel { HomeViewModel(graph) }
        val state by vm.state.collectAsStateWithLifecycle()
        HomeScreen(state, navigator)
    }
}

private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 5..11 -> "Good morning"
    in 12..16 -> "Good afternoon"
    in 17..21 -> "Good evening"
    else -> "Late-night session"
}

@Composable
fun HomeScreen(state: HomeState, navigator: Navigator) {
    LazyColumn(
        Modifier.fillMaxSize().background(Color.Black),
        contentPadding = PaddingValues(bottom = 32.dp),
    ) {
        item { Hero(state, navigator) }
        item {
            Column(Modifier.padding(horizontal = 20.dp)) {
                state.continueProject?.let { ContinueCard(it, state.camera, navigator) }
                Spacer(Modifier.height(16.dp))
                QuickActions(navigator)
            }
        }
        if (state.references.isNotEmpty()) item {
            Section("Your references", "Videos you imported to recreate", "Recreate") { navigator.navigate(Route.Recreate) }
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(state.references, key = { it.id }) { ReferenceChip(it) { navigator.navigate(Route.ReferenceDetail(it.id)) } }
            }
        }
        if (state.recentlyViewed.isNotEmpty()) item {
            Section("Recently viewed", null, null, null)
            TechniqueCarousel(state.recentlyViewed, navigator, animate = false, width = 200)
        }
        item {
            Section("Popular movements", "The moves that make footage feel cinematic", "All") { navigator.navigate(Route.Explore(TechniqueCategory.CAMERA_MOVEMENT)) }
            TechniqueCarousel(state.popularMovements, navigator, animate = true, width = 260)
        }
        item {
            Section("Recommended for you", state.camera?.let { "Picked for ${it.profile.name}" }, "Explore") { navigator.navigate(Route.Explore()) }
            TechniqueCarousel(state.recommended, navigator, animate = false, width = 220)
        }
        item {
            Section("Saved", "Favourites and your collections", null, null)
            SavedRow(state, navigator)
        }
        item {
            Section("Field tools", "Works offline, no camera connection needed", null, null)
            ToolsGrid(navigator)
        }
    }
}

@Composable
private fun Section(title: String, subtitle: String?, action: String?, onAction: (() -> Unit)?) {
    Box(Modifier.padding(start = 20.dp, end = 8.dp, top = 24.dp)) { SectionHeader(title, subtitle = subtitle, action = action, onAction = onAction) }
}

@Composable
private fun Hero(state: HomeState, navigator: Navigator) {
    Box(Modifier.fillMaxWidth()) {
        ShotPreview(AnimationKey.DOLLY_IN, Modifier.fillMaxWidth(), periodMs = 9000)
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.3f), Color.Transparent, Color.Black))))
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp, vertical = 8.dp)) {
            Eyebrow(greeting())
            Text("What are we shooting today?", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(8.dp))
            state.camera?.let { cam ->
                Row(
                    Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.08f)).clickable { navigator.navigate(Route.CameraSettings(cam.profile.id)) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Videocam, null, tint = EyeColors.Amber, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("${cam.profile.name} · f/${cam.profile.fixedAperture} fixed", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun ContinueCard(project: Project, camera: CameraDefinition?, navigator: Navigator) {
    GlassCard(Modifier.fillMaxWidth().padding(top = 8.dp), onClick = { navigator.navigate(Route.ProjectDetail(project.id)) }, highlight = true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Thumbnail(project.coverPath, Modifier.size(72.dp)) { Icon(Icons.Rounded.Movie, null, tint = EyeColors.Faint) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Eyebrow("Continue project")
                Text(project.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (project.totalItems == 0) "No shots yet" else "${project.completedItems} of ${project.totalItems} shots captured",
                    style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted,
                )
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator({ project.progress }, Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)), trackColor = EyeColors.Outline)
            }
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Rounded.ChevronRight, null, tint = EyeColors.Muted)
        }
    }
}

@Composable
private fun QuickActions(navigator: Navigator) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        QuickAction("Recreate a video", "Import · detect shots", Icons.Rounded.AutoAwesomeMotion, Modifier.weight(1f), primary = true) { navigator.navigate(Route.Recreate) }
        QuickAction("Camera settings", "Exposure for your light", Icons.Rounded.Tune, Modifier.weight(1f)) { navigator.navigate(Route.CameraSettings()) }
    }
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        QuickAction("Shoot Mode", "Frame with a guide", Icons.Rounded.CenterFocusStrong, Modifier.weight(1f)) { navigator.navigate(Route.ShootMode()) }
        QuickAction("Simulator", "Rehearse a move", Icons.Rounded.Animation, Modifier.weight(1f)) { navigator.navigate(Route.Simulator()) }
    }
}

@Composable
private fun QuickAction(title: String, subtitle: String, icon: ImageVector, modifier: Modifier, primary: Boolean = false, onClick: () -> Unit) {
    val bg = if (primary) Brush.linearGradient(listOf(EyeColors.Amber, EyeColors.AmberDeep)) else Brush.linearGradient(listOf(Color(0xFF17171B), Color(0xFF101013)))
    val fg = if (primary) Color.Black else EyeColors.Text
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(bg).border(1.dp, Color.White.copy(alpha = if (primary) 0f else 0.08f), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick).padding(14.dp),
    ) {
        Icon(icon, null, tint = if (primary) Color.Black else EyeColors.Amber)
        Spacer(Modifier.height(18.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, color = fg)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = fg.copy(alpha = 0.7f))
    }
}

@Composable
private fun TechniqueCarousel(list: List<ShotTechnique>, navigator: Navigator, animate: Boolean, width: Int) {
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(list, key = { it.id }) { t -> TechniqueCard(t, { navigator.navigate(Route.Technique(t.id)) }, width = width.dp, animate = animate) }
    }
}

@Composable
private fun ReferenceChip(video: ReferenceVideo, onClick: () -> Unit) {
    Column(Modifier.width(168.dp).clickable(onClick = onClick)) {
        Box {
            Thumbnail(video.posterPath, Modifier.fillMaxWidth().aspectRatio(16f / 9f)) { Icon(Icons.Rounded.Movie, null, tint = EyeColors.Faint) }
            Box(Modifier.align(Alignment.BottomStart).padding(6.dp)) {
                when {
                    video.isDemo -> Tag("Sample", color = EyeColors.Danger)
                    video.status == AnalysisStatus.ANALYZED -> Tag("Analysed", color = EyeColors.Success)
                    video.status == AnalysisStatus.ANALYZING || video.status == AnalysisStatus.QUEUED || video.status == AnalysisStatus.DOWNLOADING -> Tag("Analysing ${Format.percent(video.progress)}", color = EyeColors.Amber)
                    video.status == AnalysisStatus.FAILED -> Tag("Failed", color = EyeColors.Danger)
                    video.status == AnalysisStatus.LINK_ONLY -> Tag("Link only", color = EyeColors.Muted)
                    else -> Tag(video.status.name.lowercase().replaceFirstChar { it.uppercase() })
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(video.displayName, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (video.durationMs > 0) Text(Format.duration(video.durationMs), style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
    }
}

@Composable
private fun SavedRow(state: HomeState, navigator: Navigator) {
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            CollectionTile("Favourites", "${state.favorites.size} techniques", Icons.Rounded.Favorite) { navigator.navigate(Route.Favorites) }
        }
        items(state.collections, key = { it.id }) { c ->
            CollectionTile(c.name, "${c.techniqueIds.size} techniques", Icons.Rounded.CollectionsBookmark) { navigator.navigate(Route.Collection(c.id)) }
        }
        item { CollectionTile("Full library", "${state.totalTechniques} techniques offline", Icons.Rounded.LibraryBooks) { navigator.navigate(Route.Explore()) } }
    }
}

@Composable
private fun CollectionTile(title: String, subtitle: String, icon: ImageVector, onClick: () -> Unit) {
    GlassCard(Modifier.width(160.dp), onClick = onClick, padding = 14.dp) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(EyeColors.AmberDim), contentAlignment = Alignment.Center) { Icon(icon, null, tint = EyeColors.Amber, modifier = Modifier.size(18.dp)) }
        Spacer(Modifier.height(14.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
    }
}

@Composable
private fun ToolsGrid(navigator: Navigator) {
    val tools = listOf(
        Triple("Composition", Icons.Rounded.GridOn, Route.CompositionGuide),
        Triple("Lighting", Icons.Rounded.WbSunny, Route.LightingGuide),
        Triple("Colour palettes", Icons.Rounded.Palette, Route.PaletteGuide),
        Triple("Camera link", Icons.Rounded.Bluetooth, Route.DeviceIntegration),
    )
    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        tools.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { (label, icon, route) ->
                    GlassCard(Modifier.weight(1f), onClick = { navigator.navigate(route) }, padding = 14.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(icon, null, tint = EyeColors.Amber, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(label, style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }
        }
    }
}

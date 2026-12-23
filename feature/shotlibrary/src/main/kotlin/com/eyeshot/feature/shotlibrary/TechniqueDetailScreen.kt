package com.eyeshot.feature.shotlibrary

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.eyeshot.core.designsystem.component.*
import com.eyeshot.core.designsystem.diagram.MovementDiagram
import com.eyeshot.core.designsystem.diagram.ShotPreview
import com.eyeshot.core.designsystem.theme.EyeColors
import com.eyeshot.core.navigation.Navigator
import com.eyeshot.core.navigation.Route
import com.eyeshot.core.navigation.rememberAppGraph
import com.eyeshot.domain.model.*
import com.eyeshot.domain.repository.AppGraph
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class TechniqueViewModel(private val graph: AppGraph, private val id: String) : ViewModel() {
    val technique = graph.techniques.observe(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val collections = graph.techniques.observeCollections().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val related = graph.techniques.observeAll().combine(graph.techniques.observe(id)) { all, t ->
        if (t == null) emptyList() else all.filter { it.id != t.id && (it.category == t.category || it.tags.any { tag -> tag in t.tags }) }
            .sortedByDescending { o -> o.tags.count { it in t.tags } }.take(6)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val camera = graph.cameras.observeSelected().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val projects = graph.projects.observeProjects().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init { viewModelScope.launch { graph.techniques.markViewed(id) } }

    fun toggleFavorite() = viewModelScope.launch { technique.value?.let { graph.techniques.setFavorite(it.id, !it.isFavorite) } }
    fun addToCollection(collectionId: Long) = viewModelScope.launch { graph.techniques.addToCollection(collectionId, id) }
    fun createCollection(name: String) = viewModelScope.launch {
        val cid = graph.techniques.createCollection(name)
        graph.techniques.addToCollection(cid, id)
    }
    /** Adds this technique to the first shot list of [projectId] (creating one if needed). */
    fun addToProject(projectId: Long, onDone: (String) -> Unit) = viewModelScope.launch {
        val t = technique.value ?: return@launch
        val lists = graph.projects.observeShotLists(projectId).first()
        val listId = lists.firstOrNull()?.id ?: graph.projects.createShotList(projectId, "Shot list")
        graph.projects.addItem(listId, t.name, techniqueId = t.id)
        onDone("Added to project")
    }
}

fun NavGraphBuilder.shotLibraryScreens(navigator: Navigator) {
    composable<Route.Technique> { entry ->
        val id = entry.toRoute<Route.Technique>().id
        val graph = rememberAppGraph()
        val vm: TechniqueViewModel = viewModel(key = "tech_$id") { TechniqueViewModel(graph, id) }
        TechniqueDetailScreen(vm, navigator)
    }
    composable<Route.Favorites> { FavoritesScreen(navigator, null) }
    composable<Route.Collection> { entry -> FavoritesScreen(navigator, entry.toRoute<Route.Collection>().id) }
    composable<Route.Simulator> { entry -> SimulatorScreen(navigator, entry.toRoute<Route.Simulator>().techniqueId) }
    composable<Route.CompositionGuide> { CompositionGuideScreen(navigator) }
    composable<Route.LightingGuide> { LightingGuideScreen(navigator) }
    composable<Route.PaletteGuide> { PaletteGuideScreen(navigator) }
}

@Composable
fun TechniqueDetailScreen(vm: TechniqueViewModel, navigator: Navigator) {
    val t by vm.technique.collectAsStateWithLifecycle()
    val related by vm.related.collectAsStateWithLifecycle()
    val collections by vm.collections.collectAsStateWithLifecycle()
    val projects by vm.projects.collectAsStateWithLifecycle()
    val camera by vm.camera.collectAsStateWithLifecycle()
    var showDiagram by rememberSaveable { mutableStateOf(false) }
    var collectionSheet by remember { mutableStateOf(false) }
    var projectMenu by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val technique = t

    Scaffold(
        containerColor = Color.Black,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            BackTopBar(technique?.name ?: "", navigator::back) {
                if (technique != null) {
                    IconButton(vm::toggleFavorite) {
                        Icon(if (technique.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Favourite", tint = if (technique.isFavorite) EyeColors.Amber else EyeColors.Text)
                    }
                    IconButton({ collectionSheet = true }) { Icon(Icons.Rounded.BookmarkAdd, "Add to collection") }
                }
            }
        },
    ) { pad ->
        if (technique == null) {
            Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                Box(Modifier.padding(horizontal = 16.dp).clip(RoundedCornerShape(20.dp))) {
                    AnimatedContent(showDiagram, label = "view") { diagram ->
                        if (diagram) MovementDiagram(technique.animation, Modifier.fillMaxWidth().background(EyeColors.Surface))
                        else ShotPreview(technique.animation, Modifier.fillMaxWidth())
                    }
                }
                Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!showDiagram, { showDiagram = false }, { Text("Camera view") }, leadingIcon = { Icon(Icons.Rounded.Videocam, null, Modifier.size(16.dp)) })
                    FilterChip(showDiagram, { showDiagram = true }, { Text("Movement diagram") }, leadingIcon = { Icon(Icons.Rounded.Route, null, Modifier.size(16.dp)) })
                }
            }
            item {
                Column(Modifier.padding(horizontal = 20.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Tag(technique.category.label, color = EyeColors.Muted)
                        Tag(technique.difficulty.label, color = technique.difficulty.color())
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(technique.summary, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(technique.description, style = MaterialTheme.typography.bodyMedium, color = EyeColors.Muted)
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button({ navigator.navigate(Route.ShootMode(techniqueId = technique.id)) }, Modifier.weight(1f)) {
                            Icon(Icons.Rounded.CenterFocusStrong, null); Spacer(Modifier.width(6.dp)); Text("Shoot this")
                        }
                        OutlinedButton({ navigator.navigate(Route.Simulator(technique.id)) }, Modifier.weight(1f)) {
                            Icon(Icons.Rounded.PlayCircle, null); Spacer(Modifier.width(6.dp)); Text("Rehearse")
                        }
                    }
                    Box {
                        TextButton({ projectMenu = true }, enabled = projects.isNotEmpty()) {
                            Icon(Icons.Rounded.PlaylistAdd, null); Spacer(Modifier.width(6.dp))
                            Text(if (projects.isEmpty()) "Create a project to add this shot" else "Add to a project shot list")
                        }
                        DropdownMenu(projectMenu, { projectMenu = false }) {
                            projects.forEach { p ->
                                DropdownMenuItem({ Text(p.name) }, { projectMenu = false; vm.addToProject(p.id) { msg -> scope.launch { snackbar.showSnackbar("$msg · ${p.name}") } } })
                            }
                        }
                    }
                }
            }
            item {
                DetailSection("Real film examples", Icons.Rounded.Movie) {
                    Text(
                        "Watch it in real films on these sites, then tap Recreate on the page to plan it with your camera.",
                        style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted,
                    )
                    Spacer(Modifier.height(6.dp))
                    com.eyeshot.domain.usecase.ReferenceSiteLinks.forTechnique(technique).forEach { link ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                .clickable { navigator.navigate(Route.WebBrowser(link.site.id, link.url, technique.id)) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(if (link.specific) Icons.Rounded.PlayCircle else Icons.Rounded.Search, null, tint = EyeColors.Amber, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(link.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Icon(Icons.Rounded.ChevronRight, null, tint = EyeColors.Faint)
                        }
                    }
                    TextButton({ navigator.navigate(Route.WebReferences(technique.id)) }) { Text("About these sites") }
                }
            }
            item { DetailSection("Framing", Icons.Rounded.CropFree) { Text(technique.recommendedFraming, style = MaterialTheme.typography.bodyMedium) } }
            item { DetailSection("Subject position", Icons.Rounded.Person) { Text(technique.subjectPositioning, style = MaterialTheme.typography.bodyMedium) } }
            item { DetailSection("How to shoot it", Icons.Rounded.FormatListNumbered) { technique.instructions.forEachIndexed { i, s -> NumberedStep(i + 1, s) } } }
            item {
                DetailSection("Recommended settings", Icons.Rounded.Tune) {
                    BulletList(technique.recommendedSettings)
                    camera?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "${it.profile.name}: aperture is fixed at f/${it.profile.fixedAperture}, so exposure is controlled with shutter, ISO and ND filters.",
                            style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted,
                        )
                        TextButton({ navigator.navigate(Route.CameraSettings(it.profile.id)) }) { Text("Open the settings calculator") }
                    }
                }
            }
            item { DetailSection("Common mistakes", Icons.Rounded.ReportProblem) { BulletList(technique.commonMistakes, color = EyeColors.Danger) } }
            if (related.isNotEmpty()) item {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                    SectionHeader("Related techniques")
                    related.forEach { r -> TechniqueRow(r, { navigator.navigate(Route.Technique(r.id)) }) }
                }
            }
        }
    }

    if (collectionSheet) CollectionDialog(collections, onDismiss = { collectionSheet = false }, onPick = {
        vm.addToCollection(it); collectionSheet = false; scope.launch { snackbar.showSnackbar("Saved to collection") }
    }, onCreate = { vm.createCollection(it); collectionSheet = false; scope.launch { snackbar.showSnackbar("Collection \"$it\" created") } })
}

@Composable
internal fun DetailSection(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, content: @Composable ColumnScope.() -> Unit) {
    GlassCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = EyeColors.Amber, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(title, style = MaterialTheme.typography.titleSmall)
        }
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun CollectionDialog(collections: List<ShotCollection>, onDismiss: () -> Unit, onPick: (Long) -> Unit, onCreate: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save to collection") },
        text = {
            Column {
                collections.forEach { c ->
                    ListItem(
                        headlineContent = { Text(c.name) }, supportingContent = { Text("${c.techniqueIds.size} techniques") },
                        modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickableNoRipple { onPick(c.id) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(name, { name = it }, label = { Text("New collection") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton({ onCreate(name.trim()) }, enabled = name.isNotBlank()) { Text("Create & save") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

internal fun Modifier.clickableNoRipple(onClick: () -> Unit) = this.then(Modifier.clickable(onClick = onClick))

package com.eyeshot.feature.projects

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.eyeshot.core.designsystem.component.*
import com.eyeshot.core.designsystem.theme.EyeColors
import com.eyeshot.core.navigation.Navigator
import com.eyeshot.core.navigation.Route
import com.eyeshot.core.navigation.rememberAppGraph
import com.eyeshot.domain.model.CameraDefinition
import com.eyeshot.domain.model.Project
import com.eyeshot.domain.repository.AppGraph
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

class ProjectsViewModel(private val graph: AppGraph) : ViewModel() {
    val projects = graph.projects.observeProjects().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val cameras: List<CameraDefinition> = graph.cameras.definitions()
    val selectedCamera = graph.cameras.observeSelected().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val sampleIds = graph.references.observeAll().map { refs -> refs.filter { it.isDemo }.map { it.id }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    fun create(name: String, description: String, cameraId: String, onCreated: (Long) -> Unit) = viewModelScope.launch {
        val id = graph.projects.createProject(name, description, cameraId, null)
        graph.projects.createShotList(id, "Shot list")
        onCreated(id)
    }
}

fun NavGraphBuilder.projectScreens(navigator: Navigator) {
    composable<Route.Projects> {
        val graph = rememberAppGraph()
        val vm: ProjectsViewModel = viewModel { ProjectsViewModel(graph) }
        ProjectsScreen(vm, navigator)
    }
    composable<Route.ProjectDetail> { entry ->
        val id = entry.toRoute<Route.ProjectDetail>().projectId
        val graph = rememberAppGraph()
        val vm: ProjectDetailViewModel = viewModel(key = "project_$id") { ProjectDetailViewModel(graph, id) }
        ProjectDetailScreen(vm, navigator)
    }
    composable<Route.ShotListItemDetail> { entry ->
        val id = entry.toRoute<Route.ShotListItemDetail>().itemId
        val graph = rememberAppGraph()
        val vm: ItemDetailViewModel = viewModel(key = "item_$id") { ItemDetailViewModel(graph, id) }
        ItemDetailScreen(vm, navigator)
    }
    composable<Route.TakeCompare> { entry ->
        val id = entry.toRoute<Route.TakeCompare>().itemId
        val graph = rememberAppGraph()
        val vm: ItemDetailViewModel = viewModel(key = "item_$id") { ItemDetailViewModel(graph, id) }
        TakeCompareScreen(vm, navigator)
    }
}

@Composable
fun ProjectsScreen(vm: ProjectsViewModel, navigator: Navigator) {
    val projects by vm.projects.collectAsStateWithLifecycle()
    val selected by vm.selectedCamera.collectAsStateWithLifecycle()
    val sampleIds by vm.sampleIds.collectAsStateWithLifecycle()
    var createDialog by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = Color.Black,
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { createDialog = true }, icon = { Icon(Icons.Rounded.Add, null) }, text = { Text("New project") })
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Eyebrow("My projects")
                Text("Plan, shoot, tick off", style = MaterialTheme.typography.headlineMedium)
                val list = projects.orEmpty()
                if (list.isNotEmpty()) {
                    val total = list.sumOf { it.totalItems }
                    val done = list.sumOf { it.completedItems }
                    Spacer(Modifier.height(12.dp))
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text("Progress across ${list.size} project${if (list.size == 1) "" else "s"}", style = MaterialTheme.typography.labelLarge, color = EyeColors.Muted)
                        Text("$done / $total shots captured", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator({ if (total == 0) 0f else done.toFloat() / total }, Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)), trackColor = EyeColors.Outline)
                    }
                }
            }
            val list = projects
            when {
                list == null -> item { CircularProgressIndicator() }
                list.isEmpty() -> item {
                    EmptyState("No projects yet", "Create one from scratch, or analyse a reference video and save its shots as a project.", icon = Icons.Rounded.MovieCreation,
                        action = "Recreate a video", onAction = { navigator.navigate(Route.Recreate) })
                }
                else -> items(list, key = { it.id }) { p -> ProjectCard(p, vm.cameras, p.referenceVideoId in sampleIds) { navigator.navigate(Route.ProjectDetail(p.id)) } }
            }
        }
    }
    if (createDialog) CreateProjectDialog(vm.cameras, selected?.profile?.id, { createDialog = false }) { name, desc, cam ->
        createDialog = false
        vm.create(name, desc, cam) { navigator.navigate(Route.ProjectDetail(it)) }
    }
}

@Composable
private fun ProjectCard(p: Project, cameras: List<CameraDefinition>, isSample: Boolean, onClick: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), onClick = onClick, padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Thumbnail(p.coverPath, Modifier.width(110.dp).aspectRatio(16f / 9f)) { Icon(Icons.Rounded.Movie, null, tint = EyeColors.Faint) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    (cameras.firstOrNull { it.profile.id == p.cameraId }?.profile?.name ?: "Camera") + " · " + DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(p.updatedAt)),
                    style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted, maxLines = 1,
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LinearProgressIndicator({ p.progress }, Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)), trackColor = EyeColors.Outline)
                    Spacer(Modifier.width(8.dp))
                    Text("${p.completedItems}/${p.totalItems}", style = MaterialTheme.typography.labelMedium, color = EyeColors.Muted)
                }
                if (isSample) { Spacer(Modifier.height(6.dp)); Tag("Sample data", color = EyeColors.Danger) }
            }
        }
    }
}

@Composable
private fun CreateProjectDialog(cameras: List<CameraDefinition>, defaultCamera: String?, onDismiss: () -> Unit, onCreate: (String, String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var cam by remember { mutableStateOf(defaultCamera ?: cameras.first().profile.id) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New project") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(desc, { desc = it }, label = { Text("Description (optional)") }, modifier = Modifier.fillMaxWidth())
                Text("Camera", style = MaterialTheme.typography.labelLarge)
                cameras.forEach { d ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { cam = d.profile.id }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(cam == d.profile.id, { cam = d.profile.id })
                        Text(d.profile.name)
                    }
                }
            }
        },
        confirmButton = { TextButton({ onCreate(name.trim(), desc.trim(), cam) }, enabled = name.isNotBlank()) { Text("Create") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

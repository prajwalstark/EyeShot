package com.eyeshot.feature.projects

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eyeshot.core.common.Format
import com.eyeshot.core.designsystem.component.*
import com.eyeshot.core.designsystem.theme.EyeColors
import com.eyeshot.core.media.ShareUtils
import com.eyeshot.core.navigation.Navigator
import com.eyeshot.core.navigation.Route
import com.eyeshot.domain.model.*
import com.eyeshot.domain.repository.AppGraph
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class ProjectDetailViewModel(private val graph: AppGraph, val projectId: Long) : ViewModel() {
    val project = graph.projects.observeProject(projectId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val lists = graph.projects.observeShotLists(projectId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val techniques = graph.techniques.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val reference = project.flatMapLatest { p -> p?.referenceVideoId?.let { graph.references.observe(it) } ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val cameraName = project.map { p -> p?.let { graph.cameras.definition(it.cameraId)?.profile?.name } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val message = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val shareRequest = MutableSharedFlow<Pair<String, ExportFormat>>(extraBufferCapacity = 1)

    fun rename(name: String) = viewModelScope.launch { project.value?.let { graph.projects.updateProject(it.copy(name = name)) } }
    fun saveNotes(notes: String) = viewModelScope.launch { project.value?.let { graph.projects.updateProject(it.copy(notes = notes)); message.emit("Notes saved") } }
    fun delete(onDone: () -> Unit) = viewModelScope.launch { graph.projects.deleteProject(projectId); onDone() }
    fun addList(name: String) = viewModelScope.launch { graph.projects.createShotList(projectId, name) }
    fun deleteList(id: Long) = viewModelScope.launch { graph.projects.deleteShotList(id) }
    fun addItem(listId: Long, title: String, techniqueId: String?) = viewModelScope.launch { graph.projects.addItem(listId, title, techniqueId = techniqueId) }
    fun move(itemId: Long, delta: Int) = viewModelScope.launch { graph.projects.moveItem(itemId, delta) }
    fun toggle(item: ShotListItem) = viewModelScope.launch { graph.projects.setCompleted(item.id, !item.completed) }
    fun deleteItem(itemId: Long) = viewModelScope.launch { graph.projects.deleteItem(itemId) }
    fun export(format: ExportFormat) = viewModelScope.launch {
        graph.projects.export(projectId, format)
            .onSuccess { shareRequest.emit(it to format) }
            .onFailure { message.emit("Export failed: ${it.message}") }
    }
}

@Composable
fun ProjectDetailScreen(vm: ProjectDetailViewModel, navigator: Navigator) {
    val project by vm.project.collectAsStateWithLifecycle()
    val lists by vm.lists.collectAsStateWithLifecycle()
    val techniques by vm.techniques.collectAsStateWithLifecycle()
    val reference by vm.reference.collectAsStateWithLifecycle()
    val cameraName by vm.cameraName.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var menu by remember { mutableStateOf(false) }
    var exportMenu by remember { mutableStateOf(false) }
    var renameDialog by remember { mutableStateOf(false) }
    var newListDialog by remember { mutableStateOf(false) }
    var addItemTo by remember { mutableStateOf<Long?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    LaunchedEffect(vm) { vm.message.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(vm) { vm.shareRequest.collect { (path, f) -> ShareUtils.share(context, path, f.mime, "Share shot list") } }

    val p = project
    Scaffold(
        containerColor = Color.Black,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            BackTopBar(p?.name ?: "Project", navigator::back) {
                Box {
                    IconButton({ exportMenu = true }) { Icon(Icons.Rounded.IosShare, "Export") }
                    DropdownMenu(exportMenu, { exportMenu = false }) {
                        DropdownMenuItem({ Text("PDF shot list") }, { exportMenu = false; vm.export(ExportFormat.PDF) }, leadingIcon = { Icon(Icons.Rounded.PictureAsPdf, null) })
                        DropdownMenuItem({ Text("CSV (spreadsheet)") }, { exportMenu = false; vm.export(ExportFormat.CSV) }, leadingIcon = { Icon(Icons.Rounded.TableChart, null) })
                        DropdownMenuItem({ Text("Markdown") }, { exportMenu = false; vm.export(ExportFormat.MARKDOWN) }, leadingIcon = { Icon(Icons.Rounded.Description, null) })
                    }
                }
                Box {
                    IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text("Rename") }, { menu = false; renameDialog = true })
                        DropdownMenuItem({ Text("New shot list") }, { menu = false; newListDialog = true })
                        DropdownMenuItem({ Text("Delete project") }, { menu = false; confirmDelete = true })
                    }
                }
            }
        },
    ) { pad ->
        if (p == null) { Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return@Scaffold }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp)) {
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(cameraName ?: "", style = MaterialTheme.typography.labelLarge, color = EyeColors.Amber)
                            Text("${p.completedItems} of ${p.totalItems} shots captured", style = MaterialTheme.typography.titleMedium)
                            if (p.description.isNotBlank()) Text(p.description, style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
                        }
                        Text(Format.percent(p.progress), style = MaterialTheme.typography.headlineSmall, color = EyeColors.Amber)
                    }
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator({ p.progress }, Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)), trackColor = EyeColors.Outline)
                    reference?.let { r ->
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.clip(RoundedCornerShape(10.dp)).clickable { navigator.navigate(Route.ReferenceDetail(r.id)) }.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Movie, null, tint = EyeColors.Muted, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Reference: ${r.displayName}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
                            if (r.isDemo) { Spacer(Modifier.width(6.dp)); Tag("Sample data", color = EyeColors.Danger) }
                        }
                    }
                }
            }
            if (reference?.isDemo == true) item { Spacer(Modifier.height(8.dp)); SampleDataBanner(text = "Sample project — its shots were written by hand to show how EyeShot works. You can turn it off in Settings.") }
            lists.forEach { list ->
                item(key = "list_${list.id}") {
                    Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(list.name, style = MaterialTheme.typography.titleLarge)
                            Text("${list.items.count { it.completed }}/${list.items.size} done", style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
                        }
                        IconButton({ addItemTo = list.id }) { Icon(Icons.Rounded.AddCircle, "Add shot", tint = EyeColors.Amber) }
                        if (lists.size > 1) IconButton({ vm.deleteList(list.id) }) { Icon(Icons.Rounded.DeleteOutline, "Delete list", tint = EyeColors.Muted) }
                    }
                }
                if (list.items.isEmpty()) item(key = "empty_${list.id}") {
                    Text("No shots yet — add one from the library or type your own.", style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted, modifier = Modifier.padding(vertical = 8.dp))
                }
                items(list.items, key = { "item_${it.id}" }) { item ->
                    ItemRow(
                        item, isFirst = item == list.items.first(), isLast = item == list.items.last(),
                        onToggle = { vm.toggle(item) }, onUp = { vm.move(item.id, -1) }, onDown = { vm.move(item.id, 1) },
                        onOpen = { navigator.navigate(Route.ShotListItemDetail(item.id)) }, onShoot = { navigator.navigate(Route.ShootMode(itemId = item.id)) },
                    )
                }
            }
            item {
                var notes by remember(p.id) { mutableStateOf(p.notes) }
                Spacer(Modifier.height(20.dp))
                OutlinedTextField(notes, { notes = it }, label = { Text("Project notes") }, minLines = 3, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
                TextButton({ vm.saveNotes(notes) }, enabled = notes != p.notes) { Text("Save notes") }
            }
        }
    }

    if (renameDialog) SimpleTextDialog("Rename project", p?.name ?: "", "Save", { renameDialog = false }) { vm.rename(it); renameDialog = false }
    if (newListDialog) SimpleTextDialog("New shot list", "Day 2", "Create", { newListDialog = false }) { vm.addList(it); newListDialog = false }
    addItemTo?.let { listId -> AddItemDialog(techniques, { addItemTo = null }) { title, tid -> vm.addItem(listId, title, tid); addItemTo = null } }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete project?") },
        text = { Text("Shot lists, notes, checklists and saved settings are removed. Reference videos stay in Recreate.") },
        confirmButton = { TextButton({ confirmDelete = false; vm.delete { navigator.back() } }) { Text("Delete", color = EyeColors.Danger) } },
        dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancel") } },
    )
}

@Composable
private fun ItemRow(item: ShotListItem, isFirst: Boolean, isLast: Boolean, onToggle: () -> Unit, onUp: () -> Unit, onDown: () -> Unit, onOpen: () -> Unit, onShoot: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(14.dp)).background(EyeColors.Surface)
            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(14.dp)).clickable(onClick = onOpen).padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(item.completed, { onToggle() })
        Thumbnail(item.thumbnailPath ?: item.lastTakePath, Modifier.width(84.dp).aspectRatio(16f / 9f)) { Text("${item.position + 1}", color = EyeColors.Faint) }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                textDecoration = if (item.completed) TextDecoration.LineThrough else null, color = if (item.completed) EyeColors.Muted else EyeColors.Text,
            )
            val meta = listOfNotNull(item.movement?.label, item.framing?.short, item.targetDurationMs?.let { Format.duration(it) }).joinToString(" · ")
            if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted, maxLines = 1)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                item.savedSettings?.let { Tag("${it.frameRate}fps ${it.shutterLabel}", color = EyeColors.Info) }
                item.lastMatchScore?.takeIf { it >= 0 }?.let { Tag("Match $it%", color = if (it >= 75) EyeColors.Success else EyeColors.Warning) }
            }
        }
        Column {
            IconButton(onUp, enabled = !isFirst, modifier = Modifier.size(32.dp)) { Icon(Icons.Rounded.KeyboardArrowUp, "Move up") }
            IconButton(onDown, enabled = !isLast, modifier = Modifier.size(32.dp)) { Icon(Icons.Rounded.KeyboardArrowDown, "Move down") }
        }
        IconButton(onShoot) { Icon(Icons.Rounded.CenterFocusStrong, "Shoot Mode", tint = EyeColors.Amber) }
    }
}

@Composable
internal fun SimpleTextDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) },
        text = { OutlinedTextField(text, { text = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton({ onConfirm(text.trim()) }, enabled = text.isNotBlank()) { Text(confirm) } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun AddItemDialog(techniques: List<ShotTechnique>, onDismiss: () -> Unit, onAdd: (String, String?) -> Unit) {
    var title by remember { mutableStateOf("") }
    var technique by remember { mutableStateOf<ShotTechnique?>(null) }
    var query by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a shot") },
        text = {
            Column {
                OutlinedTextField(title, { title = it }, label = { Text("Shot description") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(query, { query = it }, label = { Text("Link a technique (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                val matches = techniques.filter { query.isNotBlank() && it.name.contains(query, ignoreCase = true) }.take(5)
                matches.forEach { t ->
                    Text(
                        t.name, modifier = Modifier.fillMaxWidth().clickable { technique = t; query = t.name; if (title.isBlank()) title = t.name }.padding(vertical = 8.dp),
                        color = if (technique?.id == t.id) EyeColors.Amber else EyeColors.Text,
                    )
                }
                technique?.let { Text("Linked: ${it.name}", style = MaterialTheme.typography.bodySmall, color = EyeColors.Amber) }
            }
        },
        confirmButton = { TextButton({ onAdd(title.trim(), technique?.id) }, enabled = title.isNotBlank()) { Text("Add") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

package com.eyeshot.feature.explore

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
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
import com.eyeshot.domain.model.Difficulty
import com.eyeshot.domain.model.ShotTechnique
import com.eyeshot.domain.model.TechniqueCategory
import com.eyeshot.domain.repository.AppGraph
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.*

data class ExploreState(
    val query: String = "",
    val category: TechniqueCategory? = null,
    val difficulty: Difficulty? = null,
    val results: List<ShotTechnique> = emptyList(),
    val loading: Boolean = true,
)

@OptIn(FlowPreview::class)
class ExploreViewModel(graph: AppGraph, initialCategory: TechniqueCategory?) : ViewModel() {
    private val query = MutableStateFlow("")
    private val category = MutableStateFlow(initialCategory)
    private val difficulty = MutableStateFlow<Difficulty?>(null)

    val state: StateFlow<ExploreState> = combine(query.debounce { if (it.isBlank()) 0L else 150L }, category, difficulty) { q, c, d -> Triple(q, c, d) }
        .flatMapLatest { (q, c, d) ->
            graph.techniques.search(q.trim(), c).map { list -> ExploreState(q, c, d, list.filter { d == null || it.difficulty == d }, loading = false) }
        }
        .combine(query) { s, q -> s.copy(query = q) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ExploreState(category = initialCategory))

    fun setQuery(q: String) { query.value = q }
    fun setCategory(c: TechniqueCategory?) { category.value = c }
    fun setDifficulty(d: Difficulty?) { difficulty.value = d }
}

fun NavGraphBuilder.exploreScreen(navigator: Navigator) {
    composable<Route.Explore> { entry ->
        val route = entry.toRoute<Route.Explore>()
        val graph = rememberAppGraph()
        val vm: ExploreViewModel = viewModel { ExploreViewModel(graph, route.category) }
        val state by vm.state.collectAsStateWithLifecycle()
        ExploreScreen(state, vm, navigator)
    }
}

@Composable
fun ExploreScreen(state: ExploreState, vm: ExploreViewModel, navigator: Navigator) {
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding()) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(12.dp))
            Eyebrow("Shot library · offline")
            Text("Explore techniques", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(
                value = state.query, onValueChange = vm::setQuery, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Search moves, angles, styles…") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = { if (state.query.isNotEmpty()) IconButton({ vm.setQuery("") }) { Icon(Icons.Rounded.Clear, "Clear") } },
                singleLine = true, shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = EyeColors.Surface, focusedContainerColor = EyeColors.Surface, unfocusedBorderColor = EyeColors.Outline),
            )
        }
        Spacer(Modifier.height(12.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { FilterChip(state.category == null, { vm.setCategory(null) }, { Text("All") }) }
            items(TechniqueCategory.entries) { c -> FilterChip(state.category == c, { vm.setCategory(if (state.category == c) null else c) }, { Text(c.label) }) }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(Difficulty.entries) { d ->
                FilterChip(state.difficulty == d, { vm.setDifficulty(if (state.difficulty == d) null else d) }, { Text(d.label) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = d.color().copy(alpha = 0.2f), selectedLabelColor = d.color()))
            }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
            if (state.query.isBlank() && state.category == null) item(key = "web_refs") {
                GlassCard(Modifier.fillMaxWidth().padding(top = 12.dp), onClick = { navigator.navigate(Route.WebReferences()) }, highlight = true) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.TravelExplore, null, tint = EyeColors.Amber)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Real film examples", style = MaterialTheme.typography.titleMedium)
                            Text("Browse EyeCannndy, Melies and Film Vibes, then recreate a shot with your camera", style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
                        }
                        Icon(Icons.Rounded.ChevronRight, null, tint = EyeColors.Muted)
                    }
                }
            }
            if (!state.loading && state.results.isEmpty()) item {
                EmptyState("No matches", "Try a broader word like \"move\", \"low\" or \"night\", or clear the filters.", icon = Icons.Rounded.SearchOff)
            }
            val grouped = if (state.category == null && state.query.isBlank()) state.results.groupBy { it.category } else mapOf(null to state.results)
            grouped.forEach { (cat, list) ->
                if (cat != null) item(key = "h_$cat") { SectionHeader(cat.label, Modifier.padding(top = 12.dp), subtitle = "${list.size} techniques") }
                items(list, key = { it.id }) { t -> TechniqueRow(t, { navigator.navigate(Route.Technique(t.id)) }) }
            }
        }
    }
}

package com.eyeshot.feature.references

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.eyeshot.core.designsystem.component.*
import com.eyeshot.core.designsystem.theme.EyeColors
import com.eyeshot.core.navigation.Navigator
import com.eyeshot.core.navigation.Route
import com.eyeshot.core.navigation.rememberAppGraph
import com.eyeshot.domain.model.ReferenceSite
import com.eyeshot.domain.model.SiteDownloads
import com.eyeshot.domain.model.SiteLink
import com.eyeshot.domain.usecase.ReferenceSiteLinks
import kotlinx.coroutines.launch

fun NavGraphBuilder.referenceScreens(navigator: Navigator) {
    composable<Route.WebReferences> { entry ->
        val route = entry.toRoute<Route.WebReferences>()
        val graph = rememberAppGraph()
        val vm: WebReferenceViewModel = viewModel { WebReferenceViewModel(graph) }
        WebReferencesScreen(vm, route.techniqueId, navigator)
    }
    composable<Route.WebBrowser> { entry ->
        val route = entry.toRoute<Route.WebBrowser>()
        val site = ReferenceSite.byId(route.siteId) ?: ReferenceSite.EYECANNNDY
        val graph = rememberAppGraph()
        val vm: WebReferenceViewModel = viewModel { WebReferenceViewModel(graph) }
        WebBrowserScreen(vm, site, route.url?.takeIf { site.owns(it) } ?: site.homeUrl, route.techniqueId, navigator)
    }
}

@Composable
fun WebReferencesScreen(vm: WebReferenceViewModel, techniqueId: String?, navigator: Navigator) {
    val techniques by vm.techniques.collectAsStateWithLifecycle()
    val technique = techniques.firstOrNull { it.id == techniqueId }
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun open(link: SiteLink) {
        if (!link.specific && link.site == ReferenceSite.FILMVIBES && technique != null) {
            // Film Vibes is searched on its own page; copying the name saves typing it there.
            context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Technique", technique.name))
            scope.launch { snackbar.showSnackbar("Copied “${technique.name}” — paste it into Film Vibes' search") }
        }
        navigator.navigate(Route.WebBrowser(link.site.id, link.url, techniqueId))
    }

    Scaffold(
        containerColor = Color.Black,
        topBar = { BackTopBar(technique?.let { "Real examples · ${it.name}" } ?: "Web references", navigator::back) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    "Watch real film examples on these sites inside EyeShot, then tap Recreate to plan the shot with your camera.",
                    style = MaterialTheme.typography.bodyMedium, color = EyeColors.Muted,
                )
            }
            if (technique != null) {
                item { SectionHeader("Pages for ${technique.name}", subtitle = "Opens in EyeShot's browser") }
                items(ReferenceSiteLinks.forTechnique(technique), key = { it.url + it.label }) { link -> LinkRow(link) { open(link) } }
            }
            item { SectionHeader("Sites", subtitle = if (technique != null) "Or browse a whole site" else null) }
            items(ReferenceSite.entries, key = { it.id }) { site ->
                SiteCard(site) { navigator.navigate(Route.WebBrowser(site.id, null, techniqueId)) }
            }
            item {
                Text(
                    "EyeShot isn't affiliated with these sites. Their pages and clips load from the sites themselves; " +
                        "EyeShot doesn't copy or re-host them, and it only saves a clip when a site offers the download and you agree.",
                    style = MaterialTheme.typography.bodySmall, color = EyeColors.Faint, modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun LinkRow(link: SiteLink, onClick: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), onClick = onClick, padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Eyebrow(link.site.displayName)
                Spacer(Modifier.height(2.dp))
                Text(link.label, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(6.dp))
                if (link.specific) Tag("Technique page", color = EyeColors.Success, icon = Icons.Rounded.Visibility)
                else Tag(if (link.site == ReferenceSite.FILMVIBES) "Search on the site" else "Category page", icon = Icons.Rounded.Search)
            }
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = EyeColors.Muted)
        }
    }
}

@Composable
private fun SiteCard(site: ReferenceSite, onClick: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(site.displayName, style = MaterialTheme.typography.titleMedium)
                Text(site.host, style = MaterialTheme.typography.bodySmall, color = EyeColors.Faint)
            }
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = EyeColors.Amber)
        }
        Spacer(Modifier.height(8.dp))
        Text(site.tagline, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(4.dp))
        Text(site.about, style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
        Spacer(Modifier.height(10.dp))
        when (site.downloads) {
            SiteDownloads.NONE -> Tag("Watch only", icon = Icons.Rounded.Visibility)
            SiteDownloads.PERSONAL_REFERENCE -> Tag("Downloads for personal reference", color = EyeColors.Info, icon = Icons.Rounded.Download)
        }
        Spacer(Modifier.height(6.dp))
        Text(site.usageNote, style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
    }
}

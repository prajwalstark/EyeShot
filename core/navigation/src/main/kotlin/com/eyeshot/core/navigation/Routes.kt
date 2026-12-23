package com.eyeshot.core.navigation

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.eyeshot.domain.model.TechniqueCategory
import com.eyeshot.domain.repository.AppGraph
import com.eyeshot.domain.repository.AppGraphProvider
import kotlinx.serialization.Serializable

/** Type-safe navigation destinations. */
sealed interface Route {
    // top-level tabs
    @Serializable data object Home : Route
    @Serializable data class Explore(val category: TechniqueCategory? = null) : Route
    @Serializable data object Recreate : Route
    @Serializable data object Projects : Route
    @Serializable data object Settings : Route

    // detail destinations
    @Serializable data class Technique(val id: String) : Route
    @Serializable data object Favorites : Route
    @Serializable data class Collection(val id: Long) : Route
    @Serializable data class Simulator(val techniqueId: String? = null) : Route
    @Serializable data object CompositionGuide : Route
    @Serializable data object LightingGuide : Route
    @Serializable data object PaletteGuide : Route

    @Serializable data class ReferenceDetail(val videoId: Long) : Route
    @Serializable data class ShotDetail(val shotId: Long) : Route

    /** Shoot Mode is opened either for a project shot-list item, a detected shot or a library technique. */
    @Serializable data class ShootMode(val itemId: Long? = null, val shotId: Long? = null, val techniqueId: String? = null) : Route

    @Serializable data class ProjectDetail(val projectId: Long) : Route
    @Serializable data class ShotListItemDetail(val itemId: Long) : Route
    @Serializable data class TakeCompare(val itemId: Long) : Route

    /** Reference websites with technique examples; [techniqueId] shows that technique's pages first. */
    @Serializable data class WebReferences(val techniqueId: String? = null) : Route
    /** In-app browser for one reference site, optionally at a specific page; [techniqueId] is the technique the user was looking for. */
    @Serializable data class WebBrowser(val siteId: String, val url: String? = null, val techniqueId: String? = null) : Route
    /** Compare a recorded take video with a reference shot, a shot-list item or a technique. */
    @Serializable data class VideoCompare(val itemId: Long? = null, val shotId: Long? = null, val techniqueId: String? = null) : Route

    @Serializable data class CameraSettings(val cameraId: String? = null) : Route
    @Serializable data object DeviceIntegration : Route
}

/** Navigation callbacks shared by every feature, implemented once by the app's NavHost. */
interface Navigator {
    fun navigate(route: Route)
    fun back()
}

/** The app-wide dependency graph. The Application implements [AppGraphProvider]. */
@Composable
fun rememberAppGraph(): AppGraph {
    val context = LocalContext.current
    return remember(context) { context.findGraph() }
}

fun Context.findGraph(): AppGraph {
    (applicationContext as? AppGraphProvider)?.let { return it.appGraph }
    var c: Context? = this
    while (c is ContextWrapper) {
        (c as? AppGraphProvider)?.let { return it.appGraph }
        c = c.baseContext
    }
    error("Application must implement AppGraphProvider")
}

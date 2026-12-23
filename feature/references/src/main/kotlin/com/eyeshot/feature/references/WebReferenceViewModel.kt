package com.eyeshot.feature.references

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.eyeshot.core.navigation.Route
import com.eyeshot.domain.model.CameraDefinition
import com.eyeshot.domain.model.CameraSettings
import com.eyeshot.domain.model.GearAssessment
import com.eyeshot.domain.model.LightingCondition
import com.eyeshot.domain.model.ReferenceSite
import com.eyeshot.domain.model.ShootingConditions
import com.eyeshot.domain.model.ShotIntent
import com.eyeshot.domain.model.ShotTechnique
import com.eyeshot.domain.model.TechniqueMatch
import com.eyeshot.domain.model.UserPreferences
import com.eyeshot.domain.repository.AppGraph
import com.eyeshot.domain.repository.ImportResult
import com.eyeshot.domain.usecase.CameraSettingsEngine
import com.eyeshot.domain.usecase.GearAdvisor
import com.eyeshot.domain.usecase.TechniqueMatcher
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The page shown when the user taps Recreate: what EyeShot knows about it is only its address and title. */
data class PageInfo(val url: String, val title: String?, val site: ReferenceSite?)

class WebReferenceViewModel(private val graph: AppGraph) : ViewModel() {
    sealed interface Event {
        data class Open(val route: Route) : Event
        data class Message(val text: String) : Event
    }

    val events = MutableSharedFlow<Event>(extraBufferCapacity = 4)
    val techniques: StateFlow<List<ShotTechnique>> = graph.techniques.observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val cameras: List<CameraDefinition> = graph.cameras.definitions()
    val selectedCamera: StateFlow<CameraDefinition> = graph.cameras.observeSelected().stateIn(viewModelScope, SharingStarted.Eagerly, cameras.first())
    val prefs: StateFlow<UserPreferences> = graph.preferences.preferences.stateIn(viewModelScope, SharingStarted.Eagerly, UserPreferences())
    private val engine = CameraSettingsEngine()

    fun matches(page: PageInfo): List<TechniqueMatch> =
        TechniqueMatcher.match(page.url, page.title, techniques.value.map { it.id }.toSet())

    fun assess(t: ShotTechnique, def: CameraDefinition): GearAssessment = GearAdvisor.assess(t, def.profile)

    fun settingsFor(def: CameraDefinition, t: ShotTechnique, lighting: LightingCondition): CameraSettings =
        engine.recommend(def, ShootingConditions(lighting, ShotIntent.CINEMATIC, movement = t.relatedMovement, mains = prefs.value.mains))

    /**
     * Adds the shot to the "Web recreations" project (created on first use) with the page linked in its notes,
     * then opens Shoot Mode for it, so checklists, settings, takes and comparisons are kept together.
     */
    fun recreate(t: ShotTechnique, page: PageInfo, cameraId: String) = viewModelScope.launch {
        runCatching {
            // Shoot Mode plans with the selected camera, so the camera picked here becomes the selected one.
            if (selectedCamera.value.profile.id != cameraId) graph.preferences.update { it.copy(defaultCameraId = cameraId) }
            val projects = graph.projects
            val projectId = projects.observeProjects().first().firstOrNull { it.name == RECREATIONS_PROJECT }?.id
                ?: projects.createProject(RECREATIONS_PROJECT, "Shots recreated from web references", cameraId, null)
            val listId = projects.observeShotLists(projectId).first().firstOrNull()?.id
                ?: projects.createShotList(projectId, "Shot list")
            val itemId = projects.addItem(listId, "${t.name} · ${page.site?.displayName ?: "web"}", techniqueId = t.id)
            projects.observeItem(itemId).first()?.let { item ->
                val source = listOfNotNull(page.title?.takeIf { it.isNotBlank() }, page.url).joinToString("\n")
                projects.updateItem(item.copy(notes = "Reference page (not analysed by EyeShot):\n$source"))
            }
            itemId
        }.onSuccess { events.emit(Event.Open(Route.ShootMode(itemId = it))) }
            .onFailure { events.emit(Event.Message("Couldn't add the shot: ${it.message}")) }
    }

    fun saveLink(page: PageInfo) = viewModelScope.launch {
        when (val r = graph.references.importUrl(page.url, downloadConsent = false)) {
            is ImportResult.LinkSaved -> events.emit(Event.Message("Link saved to your references in Recreate"))
            is ImportResult.Success -> events.emit(Event.Message("Saved to your references"))
            is ImportResult.Failure -> events.emit(Event.Message(r.message))
        }
    }

    fun practise(t: ShotTechnique, cameraId: String) = viewModelScope.launch {
        if (selectedCamera.value.profile.id != cameraId) graph.preferences.update { it.copy(defaultCameraId = cameraId) }
        events.emit(Event.Open(Route.ShootMode(techniqueId = t.id)))
    }

    /** Shown while a download the user agreed to is running. */
    val downloadStatus = MutableStateFlow<String?>(null)

    /**
     * Saves a file the site offered (after the user agreed) and, for videos when [analyse] is set, imports it so it's
     * analysed on this phone like any local video. Runs here so it isn't cut short when the user leaves the page.
     */
    fun download(appContext: Context, d: PendingDownload, analyse: Boolean) = viewModelScope.launch {
        val id = runCatching { SiteDownloads.enqueue(appContext, d) }.getOrElse {
            events.emit(Event.Message("Couldn't start the download: ${it.message}")); return@launch
        }
        downloadStatus.value = "Downloading ${d.fileName}…"
        val result = SiteDownloads.await(appContext, id)
        downloadStatus.value = null
        result.onSuccess { uri ->
            if (!analyse) events.emit(Event.Message("Saved to ${SiteDownloads.savedLocation}"))
            else when (val r = graph.references.importLocal(uri.toString())) {
                is ImportResult.Success -> events.emit(Event.Open(Route.ReferenceDetail(r.videoId)))
                is ImportResult.LinkSaved -> events.emit(Event.Message(r.message))
                is ImportResult.Failure -> events.emit(Event.Message("Saved to ${SiteDownloads.savedLocation}, but EyeShot couldn't import it: ${r.message}"))
            }
        }.onFailure { events.emit(Event.Message(it.message ?: "The download failed.")) }
    }

    companion object {
        const val RECREATIONS_PROJECT = "Web recreations"
    }
}

package com.eyeshot.domain.repository

import com.eyeshot.domain.model.*
import kotlinx.coroutines.flow.Flow

interface TechniqueRepository {
    fun observeAll(): Flow<List<ShotTechnique>>
    fun search(query: String, category: TechniqueCategory?): Flow<List<ShotTechnique>>
    fun observe(id: String): Flow<ShotTechnique?>
    fun observeRecentlyViewed(limit: Int = 10): Flow<List<ShotTechnique>>
    fun observeFavorites(): Flow<List<ShotTechnique>>
    suspend fun markViewed(id: String)
    suspend fun setFavorite(id: String, favorite: Boolean)
    fun observeCollections(): Flow<List<ShotCollection>>
    suspend fun createCollection(name: String): Long
    suspend fun addToCollection(collectionId: Long, techniqueId: String)
    suspend fun removeFromCollection(collectionId: Long, techniqueId: String)
}

interface CameraRepository {
    fun definitions(): List<CameraDefinition>
    fun definition(id: String): CameraDefinition?
    fun observeSelected(): Flow<CameraDefinition>
}

interface PresetRepository {
    fun observePresets(): Flow<List<ShootingPreset>>
}

sealed interface ImportResult {
    data class Success(val videoId: Long) : ImportResult
    data class LinkSaved(val videoId: Long, val message: String) : ImportResult
    data class Failure(val message: String) : ImportResult
}

interface ReferenceVideoRepository {
    fun observeAll(): Flow<List<ReferenceVideo>>
    fun observe(id: Long): Flow<ReferenceVideo?>
    /** Import a local content:// or file:// video picked by the user. */
    suspend fun importLocal(uri: String): ImportResult
    /** Save a pasted URL. Direct media links may be downloaded (with consent); platform links are saved as references only. */
    suspend fun importUrl(url: String, downloadConsent: Boolean): ImportResult
    suspend fun startAnalysis(videoId: Long)
    suspend fun cancelAnalysis(videoId: Long)
    suspend fun delete(videoId: Long)
    suspend fun rename(videoId: Long, name: String)
}

interface ShotRepository {
    fun observeShots(videoId: Long): Flow<List<DetectedShot>>
    fun observeShot(shotId: Long): Flow<DetectedShot?>
    fun observeRecentShots(limit: Int = 12): Flow<List<DetectedShot>>
    suspend fun updateShot(shot: DetectedShot)
    /** Split the shot containing [atMs] into two at that time. */
    suspend fun splitAt(videoId: Long, atMs: Long): Boolean
    /** Merge shot with the following one. */
    suspend fun mergeWithNext(shotId: Long): Boolean
    /** Move the boundary between shot and its successor. */
    suspend fun moveBoundary(shotId: Long, newEndMs: Long): Boolean
    suspend fun addManualShot(videoId: Long, startMs: Long, endMs: Long): Long
}

interface ProjectRepository {
    fun observeProjects(): Flow<List<Project>>
    fun observeProject(id: Long): Flow<Project?>
    fun observeShotLists(projectId: Long): Flow<List<ShotList>>
    suspend fun createProject(name: String, description: String, cameraId: String, referenceVideoId: Long?): Long
    /** Creates a project whose default shot list mirrors the analysed shots of [videoId]. */
    suspend fun createProjectFromVideo(videoId: Long, name: String, cameraId: String): Long
    suspend fun updateProject(project: Project)
    suspend fun deleteProject(id: Long)
    suspend fun createShotList(projectId: Long, name: String): Long
    suspend fun deleteShotList(id: Long)
    suspend fun addItem(shotListId: Long, title: String, techniqueId: String? = null, detectedShotId: Long? = null): Long
    suspend fun updateItem(item: ShotListItem)
    suspend fun deleteItem(itemId: Long)
    suspend fun moveItem(itemId: Long, delta: Int)
    suspend fun setCompleted(itemId: Long, completed: Boolean)
    suspend fun saveSettings(itemId: Long, settings: CameraSettings?)
    suspend fun saveTake(itemId: Long, path: String, matchScore: Int)
    fun observeItem(itemId: Long): Flow<ShotListItem?>
    fun observeChecklist(itemId: Long): Flow<ShootingChecklist?>
    suspend fun saveChecklist(itemId: Long, checklist: ShootingChecklist)
    /** Writes the export to app storage and returns its absolute path. */
    suspend fun export(projectId: Long, format: ExportFormat): Result<String>
}

interface ComparisonRepository {
    /**
     * Measures a recorded take (picked by the user) as one shot, with the same on-device analysis as references.
     * [moving] and [originalDurationMs] describe the shot it recreates and only decide which section is measured.
     * Fails with a message for the user; never returns made-up values.
     */
    suspend fun measureTake(uri: String, moving: Boolean, originalDurationMs: Long?, progress: suspend (Float, String) -> Unit): Result<MeasuredTake>
    /** The last take measured for [key], e.g. "item_12", "shot_5" or "technique_pan". Comparisons are recomputed from it. */
    suspend fun latestTake(key: String): MeasuredTake?
    suspend fun saveTake(key: String, take: MeasuredTake)
}

interface PreferencesRepository {
    val preferences: Flow<UserPreferences>
    suspend fun update(transform: (UserPreferences) -> UserPreferences)
}

interface StorageRepository {
    suspend fun cacheSizeBytes(): Long
    suspend fun clearCaches(): Long
}

interface DeviceIntegrationRepository {
    fun adapters(): List<DeviceAdapterInfo>
    fun adapterFor(cameraId: String): DeviceAdapterInfo?
    val connectionState: Flow<DeviceConnectionState>
    fun requiredPermissions(): List<String>
    suspend fun connect(cameraId: String)
    suspend fun disconnect()
    suspend fun setRecording(recording: Boolean): Result<Unit>
}

/** Everything the UI layer needs, provided by the application (manual DI). */
interface AppGraph {
    val techniques: TechniqueRepository
    val cameras: CameraRepository
    val presets: PresetRepository
    val references: ReferenceVideoRepository
    val shots: ShotRepository
    val projects: ProjectRepository
    val preferences: PreferencesRepository
    val storage: StorageRepository
    val devices: DeviceIntegrationRepository
    val comparisons: ComparisonRepository
}

interface AppGraphProvider {
    val appGraph: AppGraph
}

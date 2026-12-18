package com.eyeshot.core.data.repository

import android.content.Context
import com.eyeshot.camera.integration.CameraCatalog
import com.eyeshot.core.data.checklistItems
import com.eyeshot.core.data.appJson
import com.eyeshot.core.data.toDomain
import com.eyeshot.core.database.CameraSettingsEntity
import com.eyeshot.core.database.EyeShotDatabase
import com.eyeshot.core.database.ProjectEntity
import com.eyeshot.core.database.ShootingChecklistEntity
import com.eyeshot.core.database.ShotListEntity
import com.eyeshot.core.database.ShotListItemEntity
import com.eyeshot.core.media.ShareUtils
import com.eyeshot.core.media.ShotListPdfExporter
import com.eyeshot.domain.model.*
import com.eyeshot.domain.repository.ProjectRepository
import com.eyeshot.domain.usecase.ShotListExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File

class ProjectRepositoryImpl(private val context: Context, private val db: EyeShotDatabase) : ProjectRepository {
    private val projects = db.projectDao()
    private val lists = db.shotListDao()
    private val settingsDao = db.cameraDao()

    private suspend fun settingsFor(id: Long?): CameraSettings? = id?.let { settingsDao.settings(it)?.toDomain() }

    override fun observeProjects(): Flow<List<Project>> = projects.observeAll().map { l -> l.map { it.toDomain() } }
    override fun observeProject(id: Long): Flow<Project?> = projects.observe(id).map { it?.toDomain() }

    override fun observeShotLists(projectId: Long): Flow<List<ShotList>> =
        combine(lists.observeLists(projectId), lists.observeItemsForProject(projectId)) { ls, items ->
            ls.map { l -> ShotList(l.id, l.projectId, l.name, items.filter { it.shotListId == l.id }.sortedBy { it.position }.map { it.toDomain(settingsFor(it.settingsId)) }) }
        }

    override suspend fun createProject(name: String, description: String, cameraId: String, referenceVideoId: Long?): Long {
        val now = System.currentTimeMillis()
        val id = projects.insert(ProjectEntity(name = name.trim().ifEmpty { "Untitled project" }, description = description, cameraId = cameraId,
            referenceVideoId = referenceVideoId, coverPath = null, notes = "", createdAt = now, updatedAt = now))
        lists.insertList(ShotListEntity(projectId = id, name = "Shot list", createdAt = now))
        return id
    }

    override suspend fun createProjectFromVideo(videoId: Long, name: String, cameraId: String): Long {
        val video = db.referenceVideoDao().get(videoId)
        val shots = db.detectedShotDao().forVideo(videoId).map { it.toDomain() }
        val now = System.currentTimeMillis()
        val id = projects.insert(ProjectEntity(name = name.trim().ifEmpty { video?.displayName ?: "Recreation" }, description = "Recreation of ${video?.displayName ?: "a reference video"}",
            cameraId = cameraId, referenceVideoId = videoId, coverPath = video?.posterPath ?: shots.firstOrNull()?.thumbnailPath, notes = "", createdAt = now, updatedAt = now))
        val listId = lists.insertList(ShotListEntity(projectId = id, name = "Reference shots", createdAt = now))
        lists.insertItems(shots.mapIndexed { i, s ->
            ShotListItemEntity(shotListId = listId, position = i, title = "Shot ${i + 1} — ${s.framing.label}, ${s.movement.label}",
                detectedShotId = s.id, techniqueId = null, notes = "", completed = false, completedAt = null, targetDurationMs = s.durationMs,
                thumbnailPath = s.thumbnailPath, movement = s.movement.name, framing = s.framing.name, angle = s.angle.name,
                settingsId = null, lastTakePath = null, lastMatchScore = null)
        })
        return id
    }

    override suspend fun updateProject(project: Project) {
        projects.get(project.id)?.let {
            projects.update(it.copy(name = project.name, description = project.description, cameraId = project.cameraId, notes = project.notes, updatedAt = System.currentTimeMillis()))
        }
    }

    override suspend fun deleteProject(id: Long) = projects.delete(id)
    override suspend fun createShotList(projectId: Long, name: String): Long =
        lists.insertList(ShotListEntity(projectId = projectId, name = name.trim().ifEmpty { "Shot list" }, createdAt = System.currentTimeMillis()))
    override suspend fun deleteShotList(id: Long) = lists.deleteList(id)

    override suspend fun addItem(shotListId: Long, title: String, techniqueId: String?, detectedShotId: Long?): Long {
        val shot = detectedShotId?.let { db.detectedShotDao().get(it)?.toDomain() }
        val tech = techniqueId?.let { db.techniqueDao().observe(it).first()?.toDomain() }
        val id = lists.insertItem(ShotListItemEntity(
            shotListId = shotListId, position = lists.nextPosition(shotListId), title = title.trim().ifEmpty { tech?.name ?: "New shot" },
            detectedShotId = detectedShotId, techniqueId = techniqueId, notes = "", completed = false, completedAt = null,
            targetDurationMs = shot?.durationMs, thumbnailPath = shot?.thumbnailPath,
            movement = (shot?.movement ?: tech?.relatedMovement)?.name, framing = shot?.framing?.name, angle = shot?.angle?.name,
            settingsId = null, lastTakePath = null, lastMatchScore = null,
        ))
        touch(shotListId)
        return id
    }

    private suspend fun touch(listId: Long) { lists.list(listId)?.let { projects.touch(it.projectId, System.currentTimeMillis()) } }

    override suspend fun updateItem(item: ShotListItem) {
        val e = lists.item(item.id) ?: return
        lists.updateItem(e.copy(title = item.title, notes = item.notes, targetDurationMs = item.targetDurationMs,
            movement = item.movement?.name, framing = item.framing?.name, angle = item.angle?.name))
        touch(e.shotListId)
    }

    override suspend fun deleteItem(itemId: Long) {
        val e = lists.item(itemId) ?: return
        lists.deleteItem(itemId)
        lists.updateItems(lists.items(e.shotListId).mapIndexed { i, it -> it.copy(position = i) })
        touch(e.shotListId)
    }

    override suspend fun moveItem(itemId: Long, delta: Int) {
        val e = lists.item(itemId) ?: return
        val items = lists.items(e.shotListId).toMutableList()
        val from = items.indexOfFirst { it.id == itemId }
        val to = (from + delta).coerceIn(0, items.lastIndex)
        if (from == to) return
        items.add(to, items.removeAt(from))
        lists.updateItems(items.mapIndexed { i, it -> it.copy(position = i) })
        touch(e.shotListId)
    }

    override suspend fun setCompleted(itemId: Long, completed: Boolean) {
        val e = lists.item(itemId) ?: return
        lists.updateItem(e.copy(completed = completed, completedAt = if (completed) System.currentTimeMillis() else null))
        touch(e.shotListId)
    }

    override suspend fun saveSettings(itemId: Long, settings: CameraSettings?) {
        val e = lists.item(itemId) ?: return
        if (settings == null) {
            e.settingsId?.let { settingsDao.deleteSettings(it) }
            lists.updateItem(e.copy(settingsId = null)); return
        }
        val encoded = appJson.encodeToString(CameraSettings.serializer(), settings)
        val existing = e.settingsId?.let { settingsDao.settings(it) }
        if (existing != null) settingsDao.updateSettings(existing.copy(json = encoded, cameraId = settings.cameraId))
        else {
            val id = settingsDao.insertSettings(CameraSettingsEntity(cameraId = settings.cameraId, label = e.title, json = encoded, createdAt = System.currentTimeMillis()))
            lists.updateItem(e.copy(settingsId = id))
        }
    }

    override suspend fun saveTake(itemId: Long, path: String, matchScore: Int) {
        lists.item(itemId)?.let { lists.updateItem(it.copy(lastTakePath = path, lastMatchScore = matchScore)) }
    }

    override fun observeItem(itemId: Long): Flow<ShotListItem?> = lists.observeItem(itemId).map { it?.toDomain(settingsFor(it.settingsId)) }

    override fun observeChecklist(itemId: Long): Flow<ShootingChecklist?> = lists.observeChecklist(itemId).map { e ->
        e?.let { ShootingChecklist(it.id, it.title, runCatching { appJson.decodeFromString(checklistItems, it.itemsJson) }.getOrDefault(emptyList())) }
    }

    override suspend fun saveChecklist(itemId: Long, checklist: ShootingChecklist) {
        val existing = lists.checklist(itemId)
        lists.upsertChecklist(ShootingChecklistEntity(id = existing?.id ?: 0, shotListItemId = itemId, title = checklist.title,
            itemsJson = appJson.encodeToString(checklistItems, checklist.items), updatedAt = System.currentTimeMillis()))
    }

    override suspend fun export(projectId: Long, format: ExportFormat): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val project = observeProject(projectId).first() ?: error("Project not found")
            val shotLists = observeShotLists(projectId).first()
            val camera = CameraCatalog.byId(project.cameraId)?.profile
            val safe = project.name.replace(Regex("[^A-Za-z0-9_-]+"), "_").take(40).ifEmpty { "shotlist" }
            val file = File(ShareUtils.exportsDir(context), "${safe}.${format.extension}")
            when (format) {
                ExportFormat.CSV -> file.writeText(ShotListExporter.csv(project, shotLists, camera))
                ExportFormat.MARKDOWN -> file.writeText(ShotListExporter.markdown(project, shotLists, camera))
                ExportFormat.PDF -> ShotListPdfExporter.export(file, project, shotLists, camera)
            }
            file.absolutePath
        }
    }
}

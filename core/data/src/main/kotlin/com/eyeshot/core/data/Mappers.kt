package com.eyeshot.core.data

import com.eyeshot.core.database.*
import com.eyeshot.domain.model.*
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

internal val appJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

internal inline fun <reified T : Enum<T>> enumOr(name: String?, fallback: T): T =
    name?.let { n -> enumValues<T>().firstOrNull { it.name == n } } ?: fallback

internal fun ShotTechniqueEntity.toDomain(): ShotTechnique =
    appJson.decodeFromString(ShotTechnique.serializer(), this.json).copy(isFavorite = isFavorite, lastViewedAt = lastViewedAt)

internal fun ShotTechnique.toEntity(): ShotTechniqueEntity = ShotTechniqueEntity(
    id = id, name = name, category = category.name, summary = summary,
    searchText = (listOf(name, summary, category.label, description) + tags).joinToString(" ").lowercase(),
    json = appJson.encodeToString(ShotTechnique.serializer(), copy(isFavorite = false, lastViewedAt = null)),
)

internal fun ReferenceVideoEntity.toDomain() = ReferenceVideo(
    id = id, displayName = displayName, uri = uri, source = enumOr(source, ReferenceSource.LOCAL_FILE), sourceUrl = sourceUrl,
    durationMs = durationMs, width = width, height = height, frameRate = frameRate, sizeBytes = sizeBytes,
    status = enumOr(status, AnalysisStatus.IMPORTED), progress = progress, progressMessage = progressMessage,
    errorMessage = errorMessage, analysisEngine = analysisEngine, posterPath = posterPath, createdAt = createdAt, analyzedAt = analyzedAt,
)

private val intList = ListSerializer(Int.serializer())
private val stringList = ListSerializer(String.serializer())

internal fun DetectedShotEntity.toDomain() = DetectedShot(
    id = id, videoId = videoId, index = shotIndex, startMs = startMs, endMs = endMs, thumbnailPath = thumbnailPath,
    framing = enumOr(framing, Framing.UNKNOWN), angle = enumOr(angle, CameraAngle.UNKNOWN), movement = enumOr(movement, CameraMovement.UNKNOWN),
    movementAlternatives = runCatching { appJson.decodeFromString(stringList, movementAlternatives) }.getOrDefault(emptyList())
        .mapNotNull { n -> CameraMovement.entries.firstOrNull { it.name == n } },
    subjectMovement = enumOr(subjectMovement, SubjectMovement.UNKNOWN), transitionIn = enumOr(transitionIn, TransitionType.UNKNOWN),
    confidence = runCatching { appJson.decodeFromString(Confidence.serializer(), confidenceJson) }.getOrDefault(Confidence()),
    motion = motionJson?.let { runCatching { appJson.decodeFromString(MotionStats.serializer(), it) }.getOrNull() },
    palette = runCatching { appJson.decodeFromString(intList, paletteJson) }.getOrDefault(emptyList()),
    lightingNote = lightingNote, origin = enumOr(origin, DataOrigin.DETECTED), notes = notes,
)

internal fun DetectedShot.toEntity(now: Long = System.currentTimeMillis()) = DetectedShotEntity(
    id = id, videoId = videoId, shotIndex = index, startMs = startMs, endMs = endMs, thumbnailPath = thumbnailPath,
    framing = framing.name, angle = angle.name, movement = movement.name,
    movementAlternatives = appJson.encodeToString(stringList, movementAlternatives.map { it.name }),
    subjectMovement = subjectMovement.name, transitionIn = transitionIn.name,
    confidenceJson = appJson.encodeToString(Confidence.serializer(), confidence),
    motionJson = motion?.let { appJson.encodeToString(MotionStats.serializer(), it) },
    paletteJson = appJson.encodeToString(intList, palette), lightingNote = lightingNote, origin = origin.name, notes = notes, updatedAt = now,
)

internal fun ProjectWithCounts.toDomain() = Project(id, name, description, cameraId, referenceVideoId, coverPath, notes, createdAt, updatedAt, totalItems, completedItems)

internal fun ShotListItemEntity.toDomain(settings: CameraSettings?) = ShotListItem(
    id = id, shotListId = shotListId, position = position, title = title, detectedShotId = detectedShotId, techniqueId = techniqueId,
    notes = notes, completed = completed, targetDurationMs = targetDurationMs, thumbnailPath = thumbnailPath,
    movement = movement?.let { enumOr(it, CameraMovement.UNKNOWN) }, framing = framing?.let { enumOr(it, Framing.UNKNOWN) },
    angle = angle?.let { enumOr(it, CameraAngle.UNKNOWN) }, savedSettings = settings, lastTakePath = lastTakePath, lastMatchScore = lastMatchScore,
)

internal fun CameraSettingsEntity.toDomain(): CameraSettings? = runCatching { appJson.decodeFromString(CameraSettings.serializer(), this.json) }.getOrNull()

internal fun ShootingPresetEntity.toDomain() = ShootingPreset(id, name, description, enumOr(lighting, LightingCondition.OVERCAST), enumOr(intent, ShotIntent.CINEMATIC), iconKey, isBuiltIn)

internal val checklistItems = ListSerializer(ChecklistItem.serializer())

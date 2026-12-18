package com.eyeshot.core.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Camera hardware profile. [specJson] holds the serialized CameraProfile so new cameras need no migration. */
@Entity(tableName = "camera_profiles")
data class CameraProfileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val manufacturer: String,
    val specJson: String,
    val isBuiltIn: Boolean,
    val sortOrder: Int,
)

/** A saved settings snapshot (there is deliberately no aperture column). */
@Entity(tableName = "camera_settings")
data class CameraSettingsEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val cameraId: String,
    val label: String,
    val json: String,
    val createdAt: Long,
)

@Entity(tableName = "shooting_presets")
data class ShootingPresetEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val lighting: String,
    val intent: String,
    val iconKey: String,
    val isBuiltIn: Boolean,
)

@Entity(tableName = "reference_videos")
data class ReferenceVideoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val displayName: String,
    val uri: String?,
    val source: String,
    val sourceUrl: String?,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val frameRate: Float?,
    val sizeBytes: Long?,
    val status: String,
    val progress: Float,
    val progressMessage: String?,
    val errorMessage: String?,
    val analysisEngine: String?,
    val posterPath: String?,
    val createdAt: Long,
    val analyzedAt: Long?,
)

@Entity(
    tableName = "detected_shots",
    foreignKeys = [ForeignKey(ReferenceVideoEntity::class, ["id"], ["videoId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("videoId")],
)
data class DetectedShotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val videoId: Long,
    val shotIndex: Int,
    val startMs: Long,
    val endMs: Long,
    val thumbnailPath: String?,
    val framing: String,
    val angle: String,
    val movement: String,
    val movementAlternatives: String,
    val subjectMovement: String,
    val transitionIn: String,
    val confidenceJson: String,
    val motionJson: String?,
    val paletteJson: String,
    val lightingNote: String?,
    val origin: String,
    val notes: String,
    val updatedAt: Long,
)

@Entity(tableName = "shot_techniques")
data class ShotTechniqueEntity(
    @PrimaryKey val id: String,
    val name: String,
    val category: String,
    val summary: String,
    val searchText: String,
    val json: String,
    val isFavorite: Boolean = false,
    val lastViewedAt: Long? = null,
    val viewCount: Int = 0,
)

@Entity(tableName = "shot_collections")
data class ShotCollectionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
)

@Entity(
    tableName = "collection_items",
    primaryKeys = ["collectionId", "techniqueId"],
    foreignKeys = [ForeignKey(ShotCollectionEntity::class, ["id"], ["collectionId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("techniqueId")],
)
data class CollectionItemEntity(val collectionId: Long, val techniqueId: String, val addedAt: Long)

@Entity(tableName = "projects", indices = [Index("referenceVideoId")])
data class ProjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String,
    val cameraId: String,
    val referenceVideoId: Long?,
    val coverPath: String?,
    val notes: String,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "shot_lists",
    foreignKeys = [ForeignKey(ProjectEntity::class, ["id"], ["projectId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("projectId")],
)
data class ShotListEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val name: String,
    val createdAt: Long,
)

@Entity(
    tableName = "shot_list_items",
    foreignKeys = [ForeignKey(ShotListEntity::class, ["id"], ["shotListId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("shotListId"), Index("detectedShotId")],
)
data class ShotListItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val shotListId: Long,
    val position: Int,
    val title: String,
    val detectedShotId: Long?,
    val techniqueId: String?,
    val notes: String,
    val completed: Boolean,
    val completedAt: Long?,
    val targetDurationMs: Long?,
    val thumbnailPath: String?,
    val movement: String?,
    val framing: String?,
    val angle: String?,
    val settingsId: Long?,
    val lastTakePath: String?,
    val lastMatchScore: Int?,
)

@Entity(
    tableName = "shooting_checklists",
    foreignKeys = [ForeignKey(ShotListItemEntity::class, ["id"], ["shotListItemId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["shotListItemId"], unique = true)],
)
data class ShootingChecklistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val shotListItemId: Long,
    val title: String,
    val itemsJson: String,
    val updatedAt: Long,
)

/** Projection used for project progress. */
data class ProjectWithCounts(
    val id: Long,
    val name: String,
    val description: String,
    val cameraId: String,
    val referenceVideoId: Long?,
    val coverPath: String?,
    val notes: String,
    val createdAt: Long,
    val updatedAt: Long,
    val totalItems: Int,
    val completedItems: Int,
)

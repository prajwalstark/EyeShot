package com.eyeshot.domain.model

data class Project(
    val id: Long,
    val name: String,
    val description: String,
    val cameraId: String,
    val referenceVideoId: Long?,
    val coverPath: String?,
    val notes: String,
    val createdAt: Long,
    val updatedAt: Long,
    val totalItems: Int = 0,
    val completedItems: Int = 0,
) {
    val progress: Float get() = if (totalItems == 0) 0f else completedItems.toFloat() / totalItems
}

data class ShotList(
    val id: Long,
    val projectId: Long,
    val name: String,
    val items: List<ShotListItem>,
)

data class ShotListItem(
    val id: Long,
    val shotListId: Long,
    val position: Int,
    val title: String,
    val detectedShotId: Long?,
    val techniqueId: String?,
    val notes: String,
    val completed: Boolean,
    val targetDurationMs: Long?,
    val thumbnailPath: String?,
    val movement: CameraMovement?,
    val framing: Framing?,
    val angle: CameraAngle?,
    val savedSettings: CameraSettings?,
    val lastTakePath: String?,
    val lastMatchScore: Int?,
)

enum class ExportFormat(val extension: String, val mime: String) {
    CSV("csv", "text/csv"),
    MARKDOWN("md", "text/markdown"),
    PDF("pdf", "application/pdf"),
}

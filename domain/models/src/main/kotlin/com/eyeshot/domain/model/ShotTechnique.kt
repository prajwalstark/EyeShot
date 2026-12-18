package com.eyeshot.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class ShotTechnique(
    val id: String,
    val name: String,
    val category: TechniqueCategory,
    val summary: String,
    val description: String,
    val recommendedFraming: String,
    val subjectPositioning: String,
    val instructions: List<String>,
    val recommendedSettings: List<String>,
    val commonMistakes: List<String>,
    val difficulty: Difficulty,
    val animation: AnimationKey,
    val tags: List<String> = emptyList(),
    val relatedMovement: CameraMovement? = null,
    val isFavorite: Boolean = false,
    val lastViewedAt: Long? = null,
)

data class ShotCollection(
    val id: Long,
    val name: String,
    val techniqueIds: List<String>,
)

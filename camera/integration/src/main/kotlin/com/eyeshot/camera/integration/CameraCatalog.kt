package com.eyeshot.camera.integration

import com.eyeshot.camera.action5pro.Action5Pro
import com.eyeshot.camera.pocket3.Pocket3
import com.eyeshot.domain.model.CameraDefinition

/**
 * Registry of supported cameras. To add a camera: create a `camera:<device>` module exposing a
 * [CameraDefinition] (profile + rules), then add it here — and optionally a [CameraDeviceAdapter].
 */
object CameraCatalog {
    val all: List<CameraDefinition> = listOf(Pocket3.definition, Action5Pro.definition)
    fun byId(id: String): CameraDefinition? = all.firstOrNull { it.profile.id == id }
    val default: CameraDefinition get() = all.first()
}

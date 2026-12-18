package com.eyeshot.domain.model.analysis

/**
 * A small, downscaled frame used by the analysis algorithms.
 * Pixels are packed ARGB ints (row-major). Luma is 0..255.
 */
class FrameSample(
    val timeUs: Long,
    val width: Int,
    val height: Int,
    val argb: IntArray,
) {
    val luma: IntArray by lazy {
        IntArray(argb.size) { i ->
            val p = argb[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            (r * 77 + g * 150 + b * 29) shr 8
        }
    }

    val meanLuma: Double by lazy { luma.average() }

    init {
        require(argb.size == width * height) { "argb size ${argb.size} != $width x $height" }
    }
}

/** Optional subject region (e.g. a detected face), normalised 0..1 coordinates. */
data class SubjectRegion(
    val centerX: Float,
    val centerY: Float,
    val width: Float,
    val height: Float,
    val kind: Kind,
    val confidence: Float,
) {
    enum class Kind { FACE, SALIENT }
}

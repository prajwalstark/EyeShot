package com.eyeshot.analysis.movement

import com.eyeshot.domain.model.analysis.FrameSample

/** Float grayscale image used by the pure-Kotlin motion algorithms. */
class GrayImage(val width: Int, val height: Int, val data: FloatArray) {
    operator fun get(x: Int, y: Int): Float = data[y * width + x]

    /** 2× box downsample. */
    fun half(): GrayImage {
        val w = width / 2; val h = height / 2
        val out = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val i = (2 * y) * width + 2 * x
            out[y * w + x] = (data[i] + data[i + 1] + data[i + width] + data[i + width + 1]) * 0.25f
        }
        return GrayImage(w, h, out)
    }

    companion object {
        fun from(sample: FrameSample): GrayImage =
            GrayImage(sample.width, sample.height, FloatArray(sample.luma.size) { sample.luma[it].toFloat() })
    }
}

/** A displacement measured at (x, y) in pixels of the working image. */
data class MotionVector(val x: Float, val y: Float, val dx: Float, val dy: Float, val weight: Float = 1f)

interface MotionEstimator {
    val name: String
    fun vectors(prev: FrameSample, next: FrameSample): List<MotionVector>
}

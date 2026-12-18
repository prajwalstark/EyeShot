package com.eyeshot.analysis.movement

import com.eyeshot.domain.model.analysis.FrameSample
import org.opencv.android.OpenCVLoader
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfByte
import org.opencv.core.MatOfFloat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Size
import org.opencv.core.TermCriteria
import org.opencv.imgproc.Imgproc
import org.opencv.video.Video

/**
 * Sparse pyramidal Lucas–Kanade optical flow (OpenCV) on Shi–Tomasi corners.
 * Use [tryCreate]; it returns null if the native library cannot be loaded on this device.
 */
class OpenCvFlowEstimator private constructor() : MotionEstimator {
    override val name = "OpenCV pyramidal Lucas–Kanade"

    override fun vectors(prev: FrameSample, next: FrameSample): List<MotionVector> {
        val a = toMat(prev); val b = toMat(next)
        val corners = MatOfPoint()
        val p0 = MatOfPoint2f(); val p1 = MatOfPoint2f()
        val status = MatOfByte(); val err = MatOfFloat()
        try {
            Imgproc.goodFeaturesToTrack(a, corners, 160, 0.01, 4.0)
            if (corners.rows() < 4) return emptyList()
            p0.fromArray(*corners.toArray().map { org.opencv.core.Point(it.x, it.y) }.toTypedArray())
            Video.calcOpticalFlowPyrLK(
                a, b, p0, p1, status, err, Size(15.0, 15.0), 3,
                TermCriteria(TermCriteria.COUNT + TermCriteria.EPS, 20, 0.03),
            )
            val s = status.toArray(); val from = p0.toArray(); val to = p1.toArray(); val e = err.toArray()
            val out = ArrayList<MotionVector>(s.size)
            for (i in s.indices) {
                if (s[i].toInt() == 0) continue
                val weight = (1f / (1f + e[i] / 10f)).coerceIn(0.05f, 1f)
                out += MotionVector(from[i].x.toFloat(), from[i].y.toFloat(), (to[i].x - from[i].x).toFloat(), (to[i].y - from[i].y).toFloat(), weight)
            }
            return out
        } finally {
            a.release(); b.release(); corners.release(); p0.release(); p1.release(); status.release(); err.release()
        }
    }

    private fun toMat(f: FrameSample): Mat {
        val m = Mat(f.height, f.width, CvType.CV_8UC1)
        val bytes = ByteArray(f.luma.size) { f.luma[it].toByte() }
        m.put(0, 0, bytes)
        return m
    }

    companion object {
        @Volatile private var loaded: Boolean? = null

        fun tryCreate(): OpenCvFlowEstimator? {
            val ok = loaded ?: runCatching { OpenCVLoader.initLocal() }.getOrDefault(false).also { loaded = it }
            return if (ok) OpenCvFlowEstimator() else null
        }
    }
}

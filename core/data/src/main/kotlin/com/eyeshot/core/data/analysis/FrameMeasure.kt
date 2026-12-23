package com.eyeshot.core.data.analysis

import android.graphics.Bitmap
import com.eyeshot.analysis.frames.AnalysisSize
import com.eyeshot.analysis.frames.FaceRegionDetector
import com.eyeshot.analysis.frames.MlShotScaleClassifier
import com.eyeshot.analysis.frames.RetrieverFrameSource
import com.eyeshot.analysis.movement.AngleEstimator
import com.eyeshot.analysis.movement.Classified
import com.eyeshot.analysis.movement.FramingClassifier
import com.eyeshot.analysis.movement.HorizonDetector
import com.eyeshot.analysis.movement.LightingEstimator
import com.eyeshot.analysis.movement.PaletteExtractor
import com.eyeshot.analysis.scene.Sharpness
import com.eyeshot.domain.model.CameraAngle
import com.eyeshot.domain.model.Framing
import com.eyeshot.domain.model.analysis.FrameSample

/** What one representative frame of a shot shows. */
internal data class FrameMeasurement(
    val framing: Classified<Framing>,
    val angle: Classified<CameraAngle>,
    val palette: List<Int>,
    val lighting: String?,
    val horizonTiltDeg: Double?,
)

/** Per-frame measurements shared by reference analysis and take comparison, so both sides are measured the same way. */
internal object FrameMeasure {
    fun measure(bmp: Bitmap, timeUs: Long, size: AnalysisSize, ml: MlShotScaleClassifier?): FrameMeasurement {
        val face = FaceRegionDetector.largestFace(bmp)
        val small = RetrieverFrameSource.bitmapToSample(bmp, timeUs, size)
        val horizon = HorizonDetector.detect(small)
        val (centre, edge) = centreEdgeSharpness(small)
        val framing = ml?.classify(bmp)?.takeIf { it.confidence > 0.5f }
            ?.let { Classified(it.framing, (it.confidence * 0.9f), "On-device ML model") }
            ?: FramingClassifier.classify(face, centre, edge, horizon)
        return FrameMeasurement(
            framing = framing,
            angle = AngleEstimator.classify(horizon, face),
            palette = PaletteExtractor.extract(small),
            lighting = LightingEstimator.describe(small, face),
            horizonTiltDeg = horizon?.tiltDegrees,
        )
    }

    private fun centreEdgeSharpness(f: FrameSample): Pair<Double, Double> {
        fun crop(x0: Int, y0: Int, w: Int, h: Int) = FrameSample(0, w, h, IntArray(w * h) { i -> f.argb[(y0 + i / w) * f.width + x0 + i % w] })
        val cw = f.width / 3; val ch = f.height / 3
        val centre = Sharpness.of(crop(cw, ch, cw, ch))
        val edges = listOf(crop(0, 0, cw, ch), crop(f.width - cw, 0, cw, ch), crop(0, f.height - ch, cw, ch), crop(f.width - cw, f.height - ch, cw, ch))
            .map { Sharpness.of(it) }.average()
        return centre to edges
    }
}

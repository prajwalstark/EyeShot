package com.eyeshot.core.data.analysis

import android.content.Context
import android.net.Uri
import com.eyeshot.analysis.frames.AnalysisSize
import com.eyeshot.analysis.frames.CodecFrameSequence
import com.eyeshot.analysis.frames.MlShotScaleClassifier
import com.eyeshot.analysis.frames.RetrieverFrameSource
import com.eyeshot.analysis.frames.ThumbnailStore
import com.eyeshot.analysis.frames.VideoProbe
import com.eyeshot.analysis.movement.BlockMatchingEstimator
import com.eyeshot.analysis.movement.GlobalMotionFitter
import com.eyeshot.analysis.movement.MotionEstimator
import com.eyeshot.analysis.movement.MovementClassifier
import com.eyeshot.analysis.movement.OpenCvFlowEstimator
import com.eyeshot.analysis.movement.PairMotion
import com.eyeshot.analysis.movement.TakeWindow
import com.eyeshot.analysis.scene.Sharpness
import com.eyeshot.domain.model.*
import com.eyeshot.domain.model.analysis.FrameSample
import com.eyeshot.domain.repository.PreferencesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first

/** Measures a recorded take as one shot, with the same steps [ReferenceAnalyzer] uses for each reference shot. */
internal class TakeProfiler(
    private val context: Context,
    private val thumbnails: ThumbnailStore,
    private val prefs: PreferencesRepository,
) {
    suspend fun measure(uri: Uri, name: String, moving: Boolean, originalDurationMs: Long?, progress: suspend (Float, String) -> Unit): MeasuredTake {
        progress(0.01f, "Reading your take")
        val info = VideoProbe.probe(context, uri)
        val durationUs = info.durationMs * 1000
        val intervalUs = (1_000_000 / prefs.preferences.first().analysisQuality.samplesPerSecond).toLong()
        val size = AnalysisSize.forAspect(info.displayWidth, info.displayHeight)
        val estimator: MotionEstimator = OpenCvFlowEstimator.tryCreate() ?: BlockMatchingEstimator()

        val pairs = ArrayList<PairMotion>()
        var previous: FrameSample? = null
        var lastReported = 0f
        val onFrame: suspend (FrameSample) -> Unit = { f ->
            currentCoroutineContext().ensureActive()
            previous?.let { prev ->
                val dt = (f.timeUs - prev.timeUs).coerceAtLeast(1) / 1_000_000.0
                pairs += PairMotion(f.timeUs, dt, GlobalMotionFitter.fit(estimator.vectors(prev, f), f.width, f.height), Sharpness.of(f))
            }
            previous = f
            val frac = 0.05f + 0.8f * (f.timeUs.toFloat() / durationUs).coerceIn(0f, 1f)
            if (frac - lastReported > 0.01f) { lastReported = frac; progress(frac, "Measuring movement") }
        }
        var engine = "MediaCodec"
        val delivered = runCatching { CodecFrameSequence(context, uri, info).forEachSample(intervalUs, size, onFrame) }
            .onFailure { if (it is CancellationException) throw it }
            .getOrDefault(0)
        if (delivered < 2) {
            pairs.clear(); previous = null; engine = "MediaMetadataRetriever"
            RetrieverFrameSource(context, uri).use { src ->
                var t = 0L
                while (t < durationUs) { src.sample(t, size)?.let { onFrame(it) }; t += intervalUs }
            }
        }
        if (pairs.isEmpty()) throw IllegalStateException("No frames could be read from this video on this phone.")

        progress(0.88f, "Measuring framing and colour")
        val window = TakeWindow.select(pairs, moving, originalDurationMs?.let { it * 1000 }) ?: (0L..durationUs)
        val inside = TakeWindow.within(pairs, window).ifEmpty { pairs }
        val movement = MovementClassifier.classify(inside)

        // Representative frame: sharpest sample in the middle 60% of the measured section, as for reference shots.
        val len = window.last - window.first
        val repTime = inside.filter { it.timeUs in (window.first + len / 5)..(window.last - len / 5) }
            .maxByOrNull { it.sharpness }?.timeUs ?: (window.first + len / 2)
        val ml = MlShotScaleClassifier.create(context)
        try {
            var thumb: String? = null
            var frame: FrameMeasurement? = null
            RetrieverFrameSource(context, uri).use { src ->
                src.thumbnail(repTime)?.let { bmp ->
                    try {
                        thumb = thumbnails.save(TAKES_ID, "take_${System.currentTimeMillis()}", bmp)
                        frame = FrameMeasure.measure(bmp, repTime, size, ml)
                    } finally { bmp.recycle() }
                }
            }
            val m = frame
            return MeasuredTake(
                uri = uri.toString(), name = name,
                profile = ShotProfile(
                    durationMs = info.durationMs, movement = movement.movement, movementConfidence = movement.confidence,
                    movementAlternatives = movement.alternatives, motion = movement.stats.copy(horizonTiltDeg = m?.horizonTiltDeg),
                    framing = m?.framing?.value ?: Framing.UNKNOWN, framingConfidence = m?.framing?.confidence ?: 0f,
                    angle = m?.angle?.value ?: CameraAngle.UNKNOWN, angleConfidence = m?.angle?.confidence ?: 0f,
                    palette = m?.palette.orEmpty(),
                ),
                thumbnailPath = thumb,
                windowStartMs = window.first / 1000, windowEndMs = (window.last / 1000).coerceAtMost(info.durationMs),
                engine = "$engine · ${estimator.name}" + if (ml != null) " · ML framing" else " · heuristic framing",
                measuredAt = System.currentTimeMillis(),
            )
        } finally { ml?.close() }
    }

    companion object {
        /** Thumbnail folder for takes; reference videos have positive ids. */
        const val TAKES_ID = -1L
    }
}

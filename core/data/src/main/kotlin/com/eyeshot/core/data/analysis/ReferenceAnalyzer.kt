package com.eyeshot.core.data.analysis

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.eyeshot.analysis.frames.AnalysisSize
import com.eyeshot.analysis.frames.CodecFrameSequence
import com.eyeshot.analysis.frames.FaceRegionDetector
import com.eyeshot.analysis.frames.MlShotScaleClassifier
import com.eyeshot.analysis.frames.RetrieverFrameSource
import com.eyeshot.analysis.frames.ThumbnailStore
import com.eyeshot.analysis.frames.VideoProbe
import com.eyeshot.analysis.movement.AngleEstimator
import com.eyeshot.analysis.movement.BlockMatchingEstimator
import com.eyeshot.analysis.movement.Classified
import com.eyeshot.analysis.movement.CompositionMatcher
import com.eyeshot.analysis.movement.FramingClassifier
import com.eyeshot.analysis.movement.GlobalMotionFitter
import com.eyeshot.analysis.movement.HorizonDetector
import com.eyeshot.analysis.movement.LightingEstimator
import com.eyeshot.analysis.movement.MotionEstimator
import com.eyeshot.analysis.movement.MovementClassifier
import com.eyeshot.analysis.movement.OpenCvFlowEstimator
import com.eyeshot.analysis.movement.PairMotion
import com.eyeshot.analysis.movement.PaletteExtractor
import com.eyeshot.analysis.movement.TransitionClassifier
import com.eyeshot.analysis.scene.BoundaryKind
import com.eyeshot.analysis.scene.BoundaryRefiner
import com.eyeshot.analysis.scene.DetectorConfig
import com.eyeshot.analysis.scene.FrameFeatures
import com.eyeshot.analysis.scene.SceneDetector
import com.eyeshot.analysis.scene.Segmenter
import com.eyeshot.analysis.scene.Sharpness
import com.eyeshot.core.data.toEntity
import com.eyeshot.core.database.EyeShotDatabase
import com.eyeshot.domain.model.*
import com.eyeshot.domain.model.analysis.FrameSample
import com.eyeshot.domain.repository.PreferencesRepository
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first

/**
 * Turns a local reference video into persisted [DetectedShot]s:
 * probe → sequential sampling (scene features + optical flow) → shot boundaries → cut refinement →
 * per-shot classification and thumbnails. Throws on failure; never writes placeholder results.
 */
class ReferenceAnalyzer(
    private val context: Context,
    private val db: EyeShotDatabase,
    private val thumbnails: ThumbnailStore,
    private val prefs: PreferencesRepository,
) {
    class AnalysisException(message: String, cause: Throwable? = null) : Exception(message, cause)

    suspend fun analyze(videoId: Long, progress: suspend (Float, String) -> Unit) {
        val videoDao = db.referenceVideoDao()
        val video = videoDao.get(videoId) ?: throw AnalysisException("Reference video no longer exists.")
        val uri = Uri.parse(video.uri ?: throw AnalysisException("No local video file to analyse. Import the video from your device."))
        val p = prefs.preferences.first()

        progress(0.01f, "Reading video")
        val info = try { VideoProbe.probe(context, uri) } catch (e: Exception) {
            throw AnalysisException(e.message ?: "Couldn't open the video. It may have been moved or deleted.", e)
        }
        videoDao.update(video.copy(durationMs = info.durationMs, width = info.displayWidth, height = info.displayHeight, frameRate = info.frameRate))

        val durationUs = info.durationMs * 1000
        val intervalUs = (1_000_000 / p.analysisQuality.samplesPerSecond).toLong()
        val size = AnalysisSize.forAspect(info.displayWidth, info.displayHeight)
        val estimator: MotionEstimator = OpenCvFlowEstimator.tryCreate() ?: BlockMatchingEstimator()

        val features = ArrayList<FrameFeatures>()
        val pairs = ArrayList<PairMotion>()
        var previous: FrameSample? = null
        var lastReported = 0f
        val onFrame: suspend (FrameSample) -> Unit = { f ->
            currentCoroutineContext().ensureActive()
            val feat = FrameFeatures.compute(f, previous, features.lastOrNull()?.histogram)
            features += feat
            previous?.let { prev ->
                val dt = (f.timeUs - prev.timeUs).coerceAtLeast(1) / 1_000_000.0
                pairs += PairMotion(f.timeUs, dt, GlobalMotionFitter.fit(estimator.vectors(prev, f), f.width, f.height), feat.sharpness)
            }
            previous = f
            val frac = 0.03f + 0.67f * (f.timeUs.toFloat() / durationUs).coerceIn(0f, 1f)
            if (frac - lastReported > 0.01f) { lastReported = frac; progress(frac, "Scanning frames · ${estimator.name}") }
        }

        var decodeEngine: String
        val delivered = runCatching { CodecFrameSequence(context, uri, info).forEachSample(intervalUs, size, onFrame) }
            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
            .getOrDefault(0)
        decodeEngine = "MediaCodec"
        if (delivered < 2) {
            // Fallback: random access decoding.
            features.clear(); pairs.clear(); previous = null
            decodeEngine = "MediaMetadataRetriever"
            RetrieverFrameSource(context, uri).use { src ->
                var t = 0L
                while (t < durationUs) {
                    src.sample(t, size)?.let { onFrame(it) }
                    t += intervalUs
                }
            }
        }
        if (features.isEmpty()) throw AnalysisException("No frames could be decoded from this video on this device.")

        progress(0.72f, "Detecting cuts")
        val detected = SceneDetector(DetectorConfig(sensitivity = p.cutSensitivity)).detect(features)

        RetrieverFrameSource(context, uri).use { src ->
            val refiner = BoundaryRefiner()
            val refined = detected.mapIndexed { i, b ->
                progress(0.72f + 0.08f * i / detected.size.coerceAtLeast(1), "Refining cut ${i + 1} of ${detected.size}")
                refiner.refine(b) { t -> src.sample(t, size) }
            }
            val segments = Segmenter.segments(durationUs, refined)
            val ml = MlShotScaleClassifier.create(context)
            val shots = ArrayList<DetectedShot>()
            try {
                segments.forEachIndexed { index, seg ->
                    currentCoroutineContext().ensureActive()
                    progress(0.8f + 0.19f * index / segments.size, "Classifying shot ${index + 1} of ${segments.size}")
                    val segPairs = pairs.filter { it.timeUs - (it.dtSeconds * 1_000_000).toLong() >= seg.startUs - 1000 && it.timeUs <= seg.endUs }
                    val movement = MovementClassifier.classify(segPairs)

                    // Representative frame: sharpest sample in the middle 60% of the shot.
                    val len = seg.endUs - seg.startUs
                    val repTime = features.filter { it.timeUs in (seg.startUs + len / 5)..(seg.endUs - len / 5) }
                        .maxByOrNull { it.sharpness }?.timeUs ?: (seg.startUs + len / 2)

                    val bmp = src.thumbnail(repTime)
                    var thumbPath: String? = null
                    var framing: Classified<Framing> = Classified(Framing.UNKNOWN, 0f, "No frame")
                    var angle: Classified<CameraAngle> = Classified(CameraAngle.UNKNOWN, 0f, "No frame")
                    var palette = emptyList<Int>()
                    var lighting: String? = null
                    var tilt: Double? = null
                    if (bmp != null) {
                        try {
                            thumbPath = thumbnails.save(videoId, "shot_${index}_${System.currentTimeMillis()}", bmp)
                            val face = FaceRegionDetector.largestFace(bmp)
                            val small = RetrieverFrameSource.bitmapToSample(bmp, repTime, size)
                            val horizon = HorizonDetector.detect(small)
                            tilt = horizon?.tiltDegrees
                            val (centre, edge) = centreEdgeSharpness(small)
                            framing = ml?.classify(bmp)?.takeIf { it.confidence > 0.5f }
                                ?.let { Classified(it.framing, (it.confidence * 0.9f), "On-device ML model") }
                                ?: FramingClassifier.classify(face, centre, edge, horizon)
                            angle = AngleEstimator.classify(horizon, face)
                            palette = PaletteExtractor.extract(small)
                            lighting = LightingEstimator.describe(small, face)
                        } finally { bmp.recycle() }
                    }

                    val boundary = seg.boundaryIn
                    val transition = if (boundary == null) Classified(TransitionType.NONE, 1f, "Start")
                    else {
                        val before = pairs.filter { it.timeUs in (boundary.timeUs - 3 * intervalUs)..boundary.timeUs }
                        val after = pairs.filter { it.timeUs in boundary.timeUs..(boundary.timeUs + 3 * intervalUs) }
                        val sim = if (boundary.kind == BoundaryKind.CUT) {
                            val a = src.sample((boundary.transitionStartUs - 1000).coerceAtLeast(0), size)
                            val b = src.sample(boundary.timeUs + 1000, size)
                            if (a != null && b != null) CompositionMatcher.structuralSimilarity(a, b) else null
                        } else null
                        TransitionClassifier.classify(boundary.kind, before, after, sim)
                    }

                    shots += DetectedShot(
                        id = 0, videoId = videoId, index = index,
                        startMs = seg.startUs / 1000, endMs = seg.endUs / 1000, thumbnailPath = thumbPath,
                        framing = framing.value, angle = angle.value, movement = movement.movement,
                        movementAlternatives = movement.alternatives, subjectMovement = movement.subject,
                        transitionIn = transition.value,
                        confidence = Confidence(
                            boundary = boundary?.confidence ?: 1f, movement = movement.confidence,
                            framing = framing.confidence, angle = angle.confidence, transition = transition.confidence,
                        ),
                        motion = movement.stats.copy(horizonTiltDeg = tilt),
                        palette = palette, lightingNote = lighting, origin = DataOrigin.DETECTED,
                        notes = listOf(framing.reason, angle.reason, transition.reason).joinToString(" · "),
                    )
                }
            } finally { ml?.close() }

            db.detectedShotDao().replaceForVideo(videoId, shots.map { it.toEntity() })
            val latest = videoDao.get(videoId) ?: return
            videoDao.update(latest.copy(
                status = AnalysisStatus.ANALYZED.name, progress = 1f, progressMessage = null, errorMessage = null,
                analysisEngine = "$decodeEngine · ${estimator.name} · ${p.analysisQuality.label} sampling" + if (ml != null) " · ML framing" else " · heuristic framing",
                posterPath = shots.firstOrNull { it.thumbnailPath != null }?.thumbnailPath, analyzedAt = System.currentTimeMillis(),
            ))
            progress(1f, "Done")
        }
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

@Suppress("unused")
private fun Bitmap.safeRecycle() { if (!isRecycled) recycle() }

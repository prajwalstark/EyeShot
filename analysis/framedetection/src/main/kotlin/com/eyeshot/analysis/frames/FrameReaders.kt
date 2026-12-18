package com.eyeshot.analysis.frames

import android.content.Context
import android.graphics.Bitmap
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.eyeshot.domain.model.analysis.FrameSample
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Size of analysis frames. Small on purpose: analysis never touches full-resolution pixels. */
data class AnalysisSize(val width: Int, val height: Int) {
    companion object {
        fun forAspect(displayW: Int, displayH: Int, longSide: Int = 160): AnalysisSize =
            if (displayW >= displayH) AnalysisSize(longSide, (longSide * displayH / displayW).coerceAtLeast(16) and 0x7FFFFFFE)
            else AnalysisSize((longSide * displayW / displayH).coerceAtLeast(16) and 0x7FFFFFFE, longSide)
    }
}

/**
 * Sequential hardware decode with [MediaCodec]: every frame is decoded once and only the frames at
 * the requested sample times are downscaled from the YUV planes into tiny ARGB arrays.
 */
class CodecFrameSequence(private val context: Context, private val uri: Uri, private val info: VideoInfo) {
    val engineName = "MediaCodec sequential decode"

    suspend fun forEachSample(
        intervalUs: Long,
        size: AnalysisSize,
        onFrame: suspend (FrameSample) -> Unit,
    ): Int {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var delivered = 0
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: throw UnsupportedVideoException("No video track found.")
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var nextSampleUs = 0L
            var idleLoops = 0
            while (!outputDone) {
                currentCoroutineContext().ensureActive()
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        val buf = codec.getInputBuffer(inIndex)!!
                        val n = extractor.readSampleData(buf, 0)
                        if (n < 0) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIndex, 0, n, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIndex = codec.dequeueOutputBuffer(bufferInfo, 10_000)
                if (outIndex >= 0) {
                    idleLoops = 0
                    if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    val t = bufferInfo.presentationTimeUs
                    if (bufferInfo.size > 0 && t >= nextSampleUs) {
                        val image = codec.getOutputImage(outIndex)
                        if (image != null) {
                            val sample = image.use { toSample(it, t, size) }
                            onFrame(sample)
                            delivered++
                        }
                        nextSampleUs = t + intervalUs
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                } else if (++idleLoops > 500) {
                    // ~5 s without output — decoder stalled.
                    break
                }
            }
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            extractor.release()
        }
        return delivered
    }

    private fun toSample(image: Image, timeUs: Long, size: AnalysisSize): FrameSample {
        val crop = image.cropRect
        val srcW = crop.width(); val srcH = crop.height()
        val yPlane = image.planes[0]; val uPlane = image.planes[1]; val vPlane = image.planes[2]
        val yBuf = yPlane.buffer; val uBuf = uPlane.buffer; val vBuf = vPlane.buffer
        val yRow = yPlane.rowStride; val yPix = yPlane.pixelStride
        val uvRow = uPlane.rowStride; val uvPix = uPlane.pixelStride
        // Output in un-rotated orientation, then rotate.
        val rotated = info.rotation % 180 != 0
        val outW = if (rotated) size.height else size.width
        val outH = if (rotated) size.width else size.height
        val argb = IntArray(outW * outH)
        for (oy in 0 until outH) {
            val sy = crop.top + (oy * srcH + srcH / 2) / outH
            for (ox in 0 until outW) {
                val sx = crop.left + (ox * srcW + srcW / 2) / outW
                // 2×2 luma box filter reduces aliasing.
                val sx1 = (sx + 1).coerceAtMost(crop.right - 1); val sy1 = (sy + 1).coerceAtMost(crop.bottom - 1)
                val y = ((yBuf.get(sy * yRow + sx * yPix).toInt() and 0xFF) + (yBuf.get(sy * yRow + sx1 * yPix).toInt() and 0xFF) +
                    (yBuf.get(sy1 * yRow + sx * yPix).toInt() and 0xFF) + (yBuf.get(sy1 * yRow + sx1 * yPix).toInt() and 0xFF)) / 4
                val uvIndex = (sy / 2) * uvRow + (sx / 2) * uvPix
                val u = (uBuf.get(uvIndex).toInt() and 0xFF) - 128
                val v = (vBuf.get(uvIndex).toInt() and 0xFF) - 128
                val c = (y - 16).coerceAtLeast(0) * 298
                val r = ((c + 409 * v + 128) shr 8).coerceIn(0, 255)
                val g = ((c - 100 * u - 208 * v + 128) shr 8).coerceIn(0, 255)
                val b = ((c + 516 * u + 128) shr 8).coerceIn(0, 255)
                argb[oy * outW + ox] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return if (rotated || info.rotation == 180) rotate(argb, outW, outH, info.rotation, timeUs) else FrameSample(timeUs, outW, outH, argb)
    }

    private fun rotate(src: IntArray, w: Int, h: Int, rotation: Int, timeUs: Long): FrameSample = when ((rotation % 360 + 360) % 360) {
        90 -> FrameSample(timeUs, h, w, IntArray(w * h) { i -> val x = i % h; val y = i / h; src[(h - 1 - x) * w + y] })
        180 -> FrameSample(timeUs, w, h, IntArray(w * h) { i -> src[w * h - 1 - i] })
        270 -> FrameSample(timeUs, h, w, IntArray(w * h) { i -> val x = i % h; val y = i / h; src[x * w + (w - 1 - y)] })
        else -> FrameSample(timeUs, w, h, src)
    }
}

/**
 * Random-access frames via [MediaMetadataRetriever] (rotation already applied). Slower per frame,
 * used for boundary refinement, thumbnails and as a fallback when [CodecFrameSequence] fails.
 */
class RetrieverFrameSource(context: Context, uri: Uri) : AutoCloseable {
    val engineName = "MediaMetadataRetriever"
    private val mmr = MediaMetadataRetriever().apply { setDataSource(context, uri) }

    fun sample(timeUs: Long, size: AnalysisSize): FrameSample? {
        val bmp = mmr.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST, size.width, size.height) ?: return null
        return try { bitmapToSample(bmp, timeUs, size) } finally { bmp.recycle() }
    }

    /** A display-quality frame bounded by [maxLongSide] pixels. Caller recycles. */
    fun thumbnail(timeUs: Long, maxLongSide: Int = 640): Bitmap? {
        val w = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: return null
        val h = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: return null
        val rot = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        val dw = if (rot % 180 == 0) w else h; val dh = if (rot % 180 == 0) h else w
        val scale = maxLongSide.toFloat() / maxOf(dw, dh)
        val tw = (dw * scale).toInt().coerceAtLeast(2); val th = (dh * scale).toInt().coerceAtLeast(2)
        return mmr.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST, tw, th)
    }

    override fun close() { runCatching { mmr.release() } }

    companion object {
        fun bitmapToSample(src: Bitmap, timeUs: Long, size: AnalysisSize): FrameSample {
            val bmp = if (src.width == size.width && src.height == size.height) src else Bitmap.createScaledBitmap(src, size.width, size.height, true)
            val px = IntArray(size.width * size.height)
            val argbBmp = if (bmp.config == Bitmap.Config.ARGB_8888) bmp else bmp.copy(Bitmap.Config.ARGB_8888, false)
            argbBmp.getPixels(px, 0, size.width, 0, 0, size.width, size.height)
            if (argbBmp !== bmp) argbBmp.recycle()
            if (bmp !== src) bmp.recycle()
            return FrameSample(timeUs, size.width, size.height, px)
        }
    }
}

package com.eyeshot.analysis.frames

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri

data class VideoInfo(
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val rotation: Int,
    val frameRate: Float?,
    val mimeType: String?,
    val hasVideo: Boolean,
) {
    /** Display size after applying rotation. */
    val displayWidth: Int get() = if (rotation % 180 == 0) width else height
    val displayHeight: Int get() = if (rotation % 180 == 0) height else width
}

class UnsupportedVideoException(message: String, cause: Throwable? = null) : Exception(message, cause)

object VideoProbe {
    fun probe(context: Context, uri: Uri): VideoInfo {
        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(context, uri)
            val hasVideo = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes"
            if (!hasVideo) throw UnsupportedVideoException("This file has no video track.")
            val duration = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val w = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val h = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rot = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val mime = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
            if (duration <= 0 || w <= 0 || h <= 0) throw UnsupportedVideoException("Couldn't read the video's duration or size.")
            return VideoInfo(duration, w, h, rot, frameRate(context, uri), mime, true)
        } catch (e: UnsupportedVideoException) {
            throw e
        } catch (e: Exception) {
            throw UnsupportedVideoException("This video format isn't supported on this device (${e.javaClass.simpleName}).", e)
        } finally {
            runCatching { mmr.release() }
        }
    }

    private fun frameRate(context: Context, uri: Uri): Float? = runCatching {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(context, uri, null)
            (0 until ex.trackCount).map { ex.getTrackFormat(it) }
                .firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
                ?.let { f -> if (f.containsKey(MediaFormat.KEY_FRAME_RATE)) frameRateOf(f) else null }
        } finally { ex.release() }
    }.getOrNull()
}

/** KEY_FRAME_RATE may be stored as an int or a float depending on the extractor; getNumber() needs API 29. */
internal fun frameRateOf(f: MediaFormat): Float? =
    runCatching { f.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat() }.getOrNull()
        ?: runCatching { f.getFloat(MediaFormat.KEY_FRAME_RATE) }.getOrNull()

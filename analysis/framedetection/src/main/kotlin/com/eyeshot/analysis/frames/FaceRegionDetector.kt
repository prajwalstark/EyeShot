package com.eyeshot.analysis.frames

import android.graphics.Bitmap
import android.graphics.PointF
import android.media.FaceDetector
import com.eyeshot.domain.model.analysis.SubjectRegion

/** On-device face finder using the platform [FaceDetector] (no network, no model download). */
object FaceRegionDetector {
    fun largestFace(bitmap: Bitmap, maxFaces: Int = 4): SubjectRegion? = runCatching {
        // FaceDetector needs RGB_565 and an even width.
        val w = bitmap.width and 0x7FFFFFFE
        val src = if (w != bitmap.width) Bitmap.createBitmap(bitmap, 0, 0, w, bitmap.height) else bitmap
        val rgb565 = src.copy(Bitmap.Config.RGB_565, false)
        if (src !== bitmap) src.recycle()
        try {
            val faces = arrayOfNulls<FaceDetector.Face>(maxFaces)
            val n = FaceDetector(rgb565.width, rgb565.height, maxFaces).findFaces(rgb565, faces)
            val best = faces.take(n).filterNotNull().filter { it.confidence() >= 0.3f }.maxByOrNull { it.eyesDistance() } ?: return null
            val mid = PointF(); best.getMidPoint(mid)
            val eyes = best.eyesDistance()
            // A face is roughly 2.2× eye distance wide and 3× tall (forehead to chin).
            val fw = eyes * 2.2f; val fh = eyes * 3.0f
            SubjectRegion(
                centerX = mid.x / rgb565.width,
                centerY = (mid.y + eyes * 0.35f) / rgb565.height,
                width = (fw / rgb565.width).coerceAtMost(1f),
                height = (fh / rgb565.height).coerceAtMost(1f),
                kind = SubjectRegion.Kind.FACE,
                confidence = best.confidence().coerceIn(0f, 1f),
            )
        } finally { rgb565.recycle() }
    }.getOrNull()
}

package com.eyeshot.analysis.frames

import android.content.Context
import android.graphics.Bitmap
import java.io.File

/** Persistent, app-private JPEG thumbnails (survive offline; deleted with their video). */
class ThumbnailStore(private val context: Context) {
    private val root: File get() = File(context.filesDir, "thumbnails").apply { mkdirs() }

    fun dirFor(videoId: Long): File = File(root, "v$videoId").apply { mkdirs() }

    fun save(videoId: Long, name: String, bitmap: Bitmap, quality: Int = 82): String {
        val f = File(dirFor(videoId), "$name.jpg")
        f.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it) }
        return f.absolutePath
    }

    fun deleteVideo(videoId: Long) { File(root, "v$videoId").deleteRecursively() }

    fun sizeBytes(): Long = root.walkTopDown().filter { it.isFile }.sumOf { it.length() }
}

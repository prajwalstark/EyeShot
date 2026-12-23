package com.eyeshot.core.media

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class ImportedFile(val uri: Uri, val displayName: String, val sizeBytes: Long?, val mimeType: String?, val copied: Boolean)

/**
 * Keeps imported videos on the device. Prefers a persistable read grant on the user's file (no copy);
 * if the provider doesn't allow that, copies small files into app-private storage.
 */
class VideoImporter(private val context: Context) {
    private val resolver get() = context.contentResolver
    private val importDir get() = File(context.filesDir, "imports").apply { mkdirs() }

    suspend fun import(uri: Uri): ImportedFile = withContext(Dispatchers.IO) {
        val mime = resolver.getType(uri)
        if (mime != null && !mime.startsWith("video/")) throw IOException("That file isn't a video ($mime).")
        val (name, size) = queryNameAndSize(uri)
        val persisted = runCatching {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }.isSuccess
        if (persisted || uri.scheme == "file") return@withContext ImportedFile(uri, name, size, mime, copied = false)
        if (size != null && size > MAX_COPY_BYTES) {
            // Access may expire after the app restarts; analyse now and keep thumbnails.
            return@withContext ImportedFile(uri, name, size, mime, copied = false)
        }
        val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val ext = mime?.substringAfter("video/", "")?.takeIf { it.isNotBlank() && it.length <= 4 } ?: "mp4"
        val target = File(importDir, "${System.currentTimeMillis()}_" + if ('.' in safe) safe else "$safe.$ext")
        resolver.openInputStream(uri)?.use { input -> target.outputStream().use { input.copyTo(it) } }
            ?: throw IOException("Couldn't open the selected video.")
        ImportedFile(Uri.fromFile(target), name, target.length(), mime, copied = true)
    }

    private fun queryNameAndSize(uri: Uri): Pair<String, Long?> {
        var name = uri.lastPathSegment ?: "Reference video"
        var size: Long? = null
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { c.getString(it) }?.let { name = it }
                    c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { size = c.getLong(it) }
                }
            }
        }
        return readableName(name, uri.path) to size
    }

    companion object {
        const val MAX_COPY_BYTES = 300L shl 20
        const val MAX_DOWNLOAD_BYTES = 500L shl 20

        /**
         * The Android photo picker hides real file names and reports "<media id>.<ext>" (for example "1185.mp4").
         * Show "Gallery video · 18 Dec 14:06" instead; the user can rename it.
         */
        fun readableName(reported: String, uriPath: String?, now: java.util.Date = java.util.Date()): String {
            val pickerId = Regex("""\d+\.[A-Za-z0-9]{2,4}""").matches(reported) && uriPath?.contains("picker") == true
            if (!pickerId) return reported
            return "Gallery video · " + java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.getDefault()).format(now)
        }
    }

    /** Downloads a direct video link into app storage. Only call after explicit user consent. */
    suspend fun download(url: String, fileName: String, onProgress: suspend (Float) -> Unit): ImportedFile = withContext(Dispatchers.IO) {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 30_000; instanceFollowRedirects = true
            setRequestProperty("User-Agent", "EyeShot-Android")
        }
        try {
            if (conn.responseCode !in 200..299) throw IOException("Server responded ${conn.responseCode}. The file may be private or require sign-in.")
            val type = conn.contentType
            if (type != null && !type.startsWith("video/") && !type.startsWith("application/octet-stream"))
                throw IOException("The link doesn't serve a video file ($type).")
            val total = conn.contentLengthLong.takeIf { it > 0 }
            if (total != null && total > MAX_DOWNLOAD_BYTES) throw IOException("The file is larger than ${MAX_DOWNLOAD_BYTES shr 20} MB.")
            val target = File(importDir, "${System.currentTimeMillis()}_${fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")}")
            var read = 0L
            conn.inputStream.use { input ->
                target.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n); read += n
                        if (read > MAX_DOWNLOAD_BYTES) { target.delete(); throw IOException("Download exceeded the size limit.") }
                        total?.let { onProgress(read.toFloat() / it) }
                    }
                }
            }
            ImportedFile(Uri.fromFile(target), fileName, read, type, copied = true)
        } finally { conn.disconnect() }
    }

    fun deleteLocalCopy(uri: String?) {
        val u = uri?.let(Uri::parse) ?: return
        if (u.scheme == "file") u.path?.let { p -> File(p).takeIf { it.startsWith(importDir) }?.delete() }
        else runCatching { resolver.releasePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    fun importsSizeBytes(): Long = importDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

}

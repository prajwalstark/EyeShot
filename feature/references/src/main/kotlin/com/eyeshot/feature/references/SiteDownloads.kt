package com.eyeshot.feature.references

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.webkit.CookieManager
import android.webkit.URLUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** A download the site's page started (the user tapped the site's own download button). */
data class PendingDownload(
    val url: String,
    val userAgent: String?,
    val contentDisposition: String?,
    val mimeType: String?,
    val pageUrl: String?,
    val contentLength: Long = -1,
) {
    val fileName: String get() = URLUtil.guessFileName(url, contentDisposition, mimeType)
    /** Created inside the page (blob:/data:), so it can't be fetched outside the WebView. */
    val isInPage: Boolean get() = url.startsWith("blob:") || url.startsWith("data:")
    val isVideo: Boolean get() = mimeType?.startsWith("video/") == true ||
        fileName.substringAfterLast('.', "").lowercase() in setOf("mp4", "m4v", "mov", "webm")
}

/** Saves site-offered downloads with Android's download manager, using the page's own session. */
object SiteDownloads {
    /** Where finished downloads end up, in words. */
    val savedLocation: String
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) "Downloads/EyeShot" else "EyeShot's app storage"

    fun enqueue(context: Context, d: PendingDownload): Long {
        val dm = context.getSystemService(DownloadManager::class.java)
        val name = d.fileName
        val request = DownloadManager.Request(Uri.parse(d.url))
            .setTitle(name)
            .setDescription("Saved by EyeShot for personal reference")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        // Android 10+ lets apps save to public Downloads without a permission; Android 9 would need one, so it uses app storage.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "EyeShot/$name")
        else request.setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, name)
        d.mimeType?.takeIf { it.isNotBlank() }?.let { request.setMimeType(it) }
        d.userAgent?.let { request.addRequestHeader("User-Agent", it) }
        d.pageUrl?.let { request.addRequestHeader("Referer", it) }
        CookieManager.getInstance().getCookie(d.url)?.let { request.addRequestHeader("Cookie", it) }
        return dm.enqueue(request)
    }

    /** Waits for the download to finish. Returns the file's content URI, or an error the user can act on. */
    suspend fun await(context: Context, id: Long): Result<Uri> {
        val dm = context.getSystemService(DownloadManager::class.java)
        while (true) {
            val status = withContext(Dispatchers.IO) {
                dm.query(DownloadManager.Query().setFilterById(id))?.use { c ->
                    if (!c.moveToFirst()) null
                    else c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) to c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
                }
            } ?: return Result.failure(IllegalStateException("The download was cancelled."))
            when (status.first) {
                DownloadManager.STATUS_SUCCESSFUL -> return dm.getUriForDownloadedFile(id)?.let { Result.success(it) }
                    ?: Result.failure(IllegalStateException("The download finished but the file can't be opened."))
                DownloadManager.STATUS_FAILED -> return Result.failure(IllegalStateException(
                    "The download failed (code ${status.second}). The site may need you to sign in: open the page in your browser, " +
                        "download it there, then import the file in Recreate."))
            }
            delay(500)
        }
    }
}

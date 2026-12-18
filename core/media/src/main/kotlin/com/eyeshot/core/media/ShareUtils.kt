package com.eyeshot.core.media

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

object ShareUtils {
    fun authority(context: Context) = "${context.packageName}.fileprovider"

    fun share(context: Context, path: String, mime: String, title: String = "Share") {
        val uri = FileProvider.getUriForFile(context, authority(context), File(path))
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun openUrl(context: Context, url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun takesDir(context: Context): File = File(context.filesDir, "takes").apply { mkdirs() }
    fun exportsDir(context: Context): File = File(context.filesDir, "exports").apply { mkdirs() }
}

package com.eyeshot.core.data.repository

import android.content.Context
import android.net.Uri
import com.eyeshot.analysis.frames.ThumbnailStore
import com.eyeshot.core.data.analysis.TakeProfiler
import com.eyeshot.core.media.VideoImporter
import com.eyeshot.domain.model.MeasuredTake
import com.eyeshot.domain.repository.ComparisonRepository
import com.eyeshot.domain.repository.PreferencesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

/** Measures takes on this phone and remembers the latest one per shot as a small JSON file. Nothing leaves the device. */
class ComparisonRepositoryImpl(
    private val context: Context,
    private val importer: VideoImporter,
    thumbnails: ThumbnailStore,
    prefs: PreferencesRepository,
) : ComparisonRepository {
    private val profiler = TakeProfiler(context, thumbnails, prefs)
    private val json = Json { ignoreUnknownKeys = true }
    private fun fileFor(key: String) =
        File(File(context.filesDir, "comparisons").apply { mkdirs() }, key.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".json")

    override suspend fun measureTake(
        uri: String, moving: Boolean, originalDurationMs: Long?, progress: suspend (Float, String) -> Unit,
    ): Result<MeasuredTake> = withContext(Dispatchers.IO) {
        try {
            val file = importer.import(Uri.parse(uri))
            try {
                Result.success(profiler.measure(file.uri, file.displayName, moving, originalDurationMs, progress))
            } catch (e: Throwable) {
                if (file.copied) file.uri.path?.let { File(it).delete() }
                throw e
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.message ?: "Couldn't read that video.", e))
        }
    }

    override suspend fun latestTake(key: String): MeasuredTake? = withContext(Dispatchers.IO) {
        runCatching { fileFor(key).takeIf { it.exists() }?.let { json.decodeFromString<MeasuredTake>(it.readText()) } }.getOrNull()
    }

    override suspend fun saveTake(key: String, take: MeasuredTake): Unit = withContext(Dispatchers.IO) {
        val previous = latestTake(key)
        fileFor(key).writeText(json.encodeToString(MeasuredTake.serializer(), take))
        // The replaced take's thumbnail and app-private copy belong only to this entry. The user's own files are never touched.
        if (previous != null) {
            previous.thumbnailPath?.takeIf { it != take.thumbnailPath }?.let { File(it).delete() }
            val uri = Uri.parse(previous.uri)
            val copies = File(context.filesDir, "imports").canonicalPath + File.separator
            if (uri.scheme == "file" && previous.uri != take.uri) uri.path?.let(::File)?.takeIf { it.canonicalPath.startsWith(copies) }?.delete()
        }
    }
}

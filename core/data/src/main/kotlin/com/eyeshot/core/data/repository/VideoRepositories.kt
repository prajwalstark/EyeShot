package com.eyeshot.core.data.repository

import android.content.Context
import android.net.Uri
import com.eyeshot.analysis.frames.AnalysisSize
import com.eyeshot.analysis.frames.RetrieverFrameSource
import com.eyeshot.analysis.frames.ThumbnailStore
import com.eyeshot.analysis.frames.VideoProbe
import com.eyeshot.core.data.analysis.AnalysisWorker
import com.eyeshot.core.data.toDomain
import com.eyeshot.core.data.toEntity
import com.eyeshot.core.database.EyeShotDatabase
import com.eyeshot.core.database.ReferenceVideoEntity
import com.eyeshot.core.media.UrlClassifier
import com.eyeshot.core.media.UrlKind
import com.eyeshot.core.media.VideoImporter
import com.eyeshot.domain.model.*
import com.eyeshot.domain.repository.ImportResult
import com.eyeshot.domain.repository.ReferenceVideoRepository
import com.eyeshot.domain.repository.ShotRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class ReferenceVideoRepositoryImpl(
    private val context: Context,
    private val db: EyeShotDatabase,
    private val importer: VideoImporter,
    private val thumbnails: ThumbnailStore,
) : ReferenceVideoRepository {
    private val dao = db.referenceVideoDao()

    override fun observeAll(): Flow<List<ReferenceVideo>> = dao.observeAll().map { l -> l.map { it.toDomain() } }
    override fun observe(id: Long): Flow<ReferenceVideo?> = dao.observe(id).map { it?.toDomain() }

    override suspend fun importLocal(uri: String): ImportResult = withContext(Dispatchers.IO) {
        try {
            val file = importer.import(Uri.parse(uri))
            val info = VideoProbe.probe(context, file.uri)
            val id = dao.insert(ReferenceVideoEntity(
                displayName = file.displayName, uri = file.uri.toString(), source = ReferenceSource.LOCAL_FILE.name, sourceUrl = null,
                durationMs = info.durationMs, width = info.displayWidth, height = info.displayHeight, frameRate = info.frameRate,
                sizeBytes = file.sizeBytes, status = AnalysisStatus.QUEUED.name, progress = 0f, progressMessage = "Waiting to start",
                errorMessage = null, analysisEngine = null, posterPath = null, createdAt = System.currentTimeMillis(), analyzedAt = null,
            ))
            // Poster frame right away so the library looks right before analysis finishes.
            runCatching {
                RetrieverFrameSource(context, file.uri).use { src ->
                    src.thumbnail(minOf(1_000_000L, info.durationMs * 500), 480)?.let { bmp ->
                        val path = thumbnails.save(id, "poster", bmp); bmp.recycle()
                        dao.get(id)?.let { dao.update(it.copy(posterPath = path)) }
                    }
                }
            }
            AnalysisWorker.enqueue(context, id)
            ImportResult.Success(id)
        } catch (e: Exception) {
            ImportResult.Failure(e.message ?: "Couldn't import that video.")
        }
    }

    override suspend fun importUrl(url: String, downloadConsent: Boolean): ImportResult = when (val kind = UrlClassifier.classify(url)) {
        is UrlKind.Invalid -> ImportResult.Failure(kind.reason)
        is UrlKind.Platform -> {
            val site = ReferenceSite.forUrl(kind.url)
            if (site != null) {
                // A page on one of the reference sites: say what that site actually allows.
                val note = when (site.downloads) {
                    SiteDownloads.NONE -> "Saved link to a ${site.displayName} page. ${site.displayName} doesn't offer downloads, so EyeShot " +
                        "hasn't analysed it. Open the page to watch it, or import your own copy to analyse it."
                    SiteDownloads.PERSONAL_REFERENCE -> "Saved link to a ${site.displayName} page. ${site.displayName} lets you download short " +
                        "clips for personal reference: open the page and use its download button, and EyeShot analyses the clip on this phone."
                }
                val id = dao.insert(base(kind.url, "${site.displayName} page", ReferenceSource.PLATFORM_LINK, AnalysisStatus.LINK_ONLY).copy(errorMessage = note))
                ImportResult.LinkSaved(id, note)
            } else {
                val id = dao.insert(base(kind.url, "${kind.platform} reference", ReferenceSource.PLATFORM_LINK, AnalysisStatus.LINK_ONLY))
                ImportResult.LinkSaved(id,
                    "${kind.platform} doesn't allow third-party apps to download or analyse its videos, so EyeShot saved the link only. " +
                        "To analyse it, import a copy you're allowed to use (for example your own export or a saved file) from your gallery.")
            }
        }
        is UrlKind.DirectMedia -> {
            if (!downloadConsent) ImportResult.Failure("Downloading needs your permission. Nothing was downloaded.")
            else {
                val id = dao.insert(base(kind.url, kind.fileName, ReferenceSource.DIRECT_URL, AnalysisStatus.QUEUED))
                AnalysisWorker.enqueue(context, id)
                ImportResult.Success(id)
            }
        }
    }

    private fun base(url: String, name: String, source: ReferenceSource, status: AnalysisStatus) = ReferenceVideoEntity(
        displayName = name, uri = null, source = source.name, sourceUrl = url, durationMs = 0, width = 0, height = 0, frameRate = null,
        sizeBytes = null, status = status.name, progress = 0f, progressMessage = null, errorMessage = null, analysisEngine = null,
        posterPath = null, createdAt = System.currentTimeMillis(), analyzedAt = null,
    )

    override suspend fun startAnalysis(videoId: Long) {
        val v = dao.get(videoId) ?: return
        if (v.source == ReferenceSource.DEMO.name || v.source == ReferenceSource.PLATFORM_LINK.name) return
        dao.setStatus(videoId, AnalysisStatus.QUEUED.name, 0f, "Waiting to start", null)
        AnalysisWorker.enqueue(context, videoId)
    }

    override suspend fun cancelAnalysis(videoId: Long) = AnalysisWorker.cancel(context, videoId)

    override suspend fun delete(videoId: Long) {
        AnalysisWorker.cancel(context, videoId)
        val v = dao.get(videoId)
        dao.delete(videoId)
        thumbnails.deleteVideo(videoId)
        importer.deleteLocalCopy(v?.uri)
    }

    override suspend fun rename(videoId: Long, name: String) {
        dao.get(videoId)?.let { dao.update(it.copy(displayName = name.trim().ifEmpty { it.displayName })) }
    }
}

class ShotRepositoryImpl(
    private val context: Context,
    private val db: EyeShotDatabase,
    private val thumbnails: ThumbnailStore,
) : ShotRepository {
    private val dao = db.detectedShotDao()

    override fun observeShots(videoId: Long) = dao.observeForVideo(videoId).map { l -> l.map { it.toDomain() } }
    override fun observeShot(shotId: Long) = dao.observe(shotId).map { it?.toDomain() }
    override fun observeRecentShots(limit: Int) = dao.observeRecent(limit).map { l -> l.map { it.toDomain() } }

    override suspend fun updateShot(shot: DetectedShot) {
        val origin = if (shot.origin == DataOrigin.DETECTED) DataOrigin.USER_EDITED else shot.origin
        dao.update(shot.copy(origin = origin).toEntity())
    }

    private suspend fun reindex(videoId: Long) {
        val all = dao.forVideo(videoId)
        dao.updateAll(all.mapIndexed { i, e -> e.copy(shotIndex = i) })
    }

    override suspend fun splitAt(videoId: Long, atMs: Long): Boolean {
        val shot = dao.forVideo(videoId).firstOrNull { atMs > it.startMs + 200 && atMs < it.endMs - 200 } ?: return false
        val domain = shot.toDomain()
        dao.update(domain.copy(endMs = atMs, origin = if (domain.origin == DataOrigin.DETECTED) DataOrigin.USER_EDITED else domain.origin).toEntity())
        val thumb = frameThumbnail(videoId, (atMs + shot.endMs) / 2)
        dao.insert(domain.copy(
            id = 0, startMs = atMs, thumbnailPath = thumb ?: domain.thumbnailPath, transitionIn = TransitionType.CUT,
            confidence = domain.confidence.copy(boundary = 1f, transition = 1f), origin = DataOrigin.MANUAL,
            notes = "Split manually",
        ).toEntity())
        reindex(videoId)
        return true
    }

    override suspend fun mergeWithNext(shotId: Long): Boolean {
        val shot = dao.get(shotId) ?: return false
        val list = dao.forVideo(shot.videoId)
        val idx = list.indexOfFirst { it.id == shotId }
        val next = list.getOrNull(idx + 1) ?: return false
        val d = shot.toDomain()
        dao.update(d.copy(endMs = next.endMs, origin = if (d.origin == DataOrigin.DETECTED) DataOrigin.USER_EDITED else d.origin).toEntity())
        dao.delete(next)
        reindex(shot.videoId)
        return true
    }

    override suspend fun moveBoundary(shotId: Long, newEndMs: Long): Boolean {
        val shot = dao.get(shotId) ?: return false
        val list = dao.forVideo(shot.videoId)
        val next = list.getOrNull(list.indexOfFirst { it.id == shotId } + 1) ?: return false
        if (newEndMs <= shot.startMs + 100 || newEndMs >= next.endMs - 100) return false
        val a = shot.toDomain(); val b = next.toDomain()
        fun edited(o: DataOrigin) = if (o == DataOrigin.DETECTED) DataOrigin.USER_EDITED else o
        dao.update(a.copy(endMs = newEndMs, origin = edited(a.origin)).toEntity())
        dao.update(b.copy(startMs = newEndMs, origin = edited(b.origin)).toEntity())
        return true
    }

    override suspend fun addManualShot(videoId: Long, startMs: Long, endMs: Long): Long {
        val id = dao.insert(DetectedShot(
            0, videoId, 0, startMs, endMs, frameThumbnail(videoId, (startMs + endMs) / 2), Framing.UNKNOWN, CameraAngle.UNKNOWN,
            CameraMovement.UNKNOWN, emptyList(), SubjectMovement.UNKNOWN, TransitionType.CUT, Confidence(), null, emptyList(), null,
            DataOrigin.MANUAL, "",
        ).toEntity())
        reindex(videoId)
        return id
    }

    private suspend fun frameThumbnail(videoId: Long, atMs: Long): String? = withContext(Dispatchers.IO) {
        val uri = db.referenceVideoDao().get(videoId)?.uri ?: return@withContext null
        runCatching {
            RetrieverFrameSource(context, Uri.parse(uri)).use { src ->
                src.thumbnail(atMs * 1000)?.let { bmp -> thumbnails.save(videoId, "manual_${atMs}_${System.currentTimeMillis()}", bmp).also { bmp.recycle() } }
            }
        }.getOrNull()
    }

    @Suppress("unused") private val analysisSize = AnalysisSize(160, 90)
}

package com.eyeshot.core.data.analysis

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.eyeshot.core.data.EyeShotData
import com.eyeshot.domain.model.AnalysisStatus
import com.eyeshot.domain.model.ReferenceSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Background worker: optional consented download, then analysis. Survives app backgrounding. */
class AnalysisWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val videoId = inputData.getLong(KEY_VIDEO_ID, -1)
        val data = EyeShotData.get(applicationContext)
        val dao = data.db.referenceVideoDao()
        val video = dao.get(videoId) ?: return Result.failure()
        runCatching { setForeground(foregroundInfo(video.displayName, 0f)) }

        return try {
            var current = video
            if (current.uri == null && current.source == ReferenceSource.DIRECT_URL.name && current.sourceUrl != null) {
                dao.setStatus(videoId, AnalysisStatus.DOWNLOADING.name, 0f, "Downloading", null)
                var last = -1f
                val file = data.importer.download(current.sourceUrl!!, current.displayName) { f ->
                    if (f - last >= 0.02f) { last = f; dao.setStatus(videoId, AnalysisStatus.DOWNLOADING.name, f, "Downloading", null) }
                }
                current = current.copy(uri = file.uri.toString(), sizeBytes = file.sizeBytes)
                dao.update(current)
            }
            dao.setStatus(videoId, AnalysisStatus.ANALYZING.name, 0f, "Starting", null)
            var lastWrite = -1f
            data.analyzer.analyze(videoId) { fraction, stage ->
                if (fraction - lastWrite >= 0.02f || fraction >= 1f) {
                    lastWrite = fraction
                    dao.setStatus(videoId, AnalysisStatus.ANALYZING.name, fraction, stage, null)
                    runCatching { setForeground(foregroundInfo(current.displayName, fraction)) }
                }
            }
            Result.success()
        } catch (e: CancellationException) {
            withContext(NonCancellable) { dao.setStatus(videoId, AnalysisStatus.CANCELLED.name, 0f, null, "Analysis cancelled.") }
            throw e
        } catch (e: Throwable) {
            val message = when (e) {
                is ReferenceAnalyzer.AnalysisException -> e.message
                is java.io.IOException -> "Couldn't read the video: ${e.message}"
                is OutOfMemoryError -> "The device ran out of memory. Try Fast analysis quality in Settings."
                else -> "Analysis failed (${e.javaClass.simpleName}${e.message?.let { ": $it" } ?: ""})."
            }
            dao.setStatus(videoId, AnalysisStatus.FAILED.name, 0f, null, message)
            Result.failure()
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo("Reference video", 0f)

    private fun foregroundInfo(title: String, progress: Float): ForegroundInfo {
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Video analysis", NotificationManager.IMPORTANCE_LOW))
        }
        val n = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("Analysing $title")
            .setContentText("On-device shot detection · ${(progress * 100).toInt()}%")
            .setProgress(100, (progress * 100).toInt(), progress <= 0f)
            .setOngoing(true).setSilent(true)
            .build()
        val id = 4100 + (inputData.getLong(KEY_VIDEO_ID, 0) % 1000).toInt()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ForegroundInfo(id, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(id, n)
    }

    companion object {
        const val KEY_VIDEO_ID = "video_id"
        private const val CHANNEL = "analysis"
        fun workName(videoId: Long) = "analysis-$videoId"

        fun enqueue(context: Context, videoId: Long) {
            val req = OneTimeWorkRequestBuilder<AnalysisWorker>().setInputData(workDataOf(KEY_VIDEO_ID to videoId)).build()
            WorkManager.getInstance(context).enqueueUniqueWork(workName(videoId), ExistingWorkPolicy.REPLACE, req)
        }

        fun cancel(context: Context, videoId: Long) {
            WorkManager.getInstance(context).cancelUniqueWork(workName(videoId))
        }
    }
}

@Suppress("unused") private fun Uri.isFile() = scheme == "file"

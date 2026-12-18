package com.eyeshot.core.data

import com.eyeshot.camera.pocket3.Pocket3
import com.eyeshot.core.database.EyeShotDatabase
import com.eyeshot.core.database.ReferenceVideoEntity
import com.eyeshot.domain.model.*
import com.eyeshot.domain.repository.ProjectRepository
import kotlinx.coroutines.flow.first

/**
 * A clearly labelled SAMPLE breakdown so first-time users can explore Shoot Mode and projects.
 * It has no video file, its source is [ReferenceSource.DEMO] and every shot's origin is [DataOrigin.DEMO];
 * the UI shows a "Sample data" badge wherever it appears. It is never presented as analysis output.
 */
internal object SampleData {
    suspend fun seed(db: EyeShotDatabase, projects: ProjectRepository) {
        val dao = db.referenceVideoDao()
        if (dao.demoCount() > 0) return
        val videoId = dao.insert(ReferenceVideoEntity(
            displayName = "Sample: Coastal Morning B-Roll", uri = null, source = ReferenceSource.DEMO.name, sourceUrl = null,
            durationMs = 21_500, width = 1920, height = 1080, frameRate = 24f, sizeBytes = null,
            status = AnalysisStatus.ANALYZED.name, progress = 1f, progressMessage = null, errorMessage = null,
            analysisEngine = "Sample data — hand-written example, not produced by analysis", posterPath = null,
            createdAt = System.currentTimeMillis() - 86_400_000, analyzedAt = null,
        ))
        fun shot(i: Int, start: Long, end: Long, f: Framing, a: CameraAngle, m: CameraMovement, t: TransitionType, s: SubjectMovement, note: String, palette: List<Int>) =
            DetectedShot(0, videoId, i, start, end, null, f, a, m, emptyList(), s, t, Confidence(), null, palette,
                "Example lighting note", DataOrigin.DEMO, note).toEntity()
        db.detectedShotDao().insertAll(listOf(
            shot(0, 0, 4200, Framing.EXTREME_WIDE, CameraAngle.HIGH_ANGLE, CameraMovement.CRANE_UP, TransitionType.NONE, SubjectMovement.NONE,
                "Opening reveal over the cliffs", listOf(0xFF1D3557.toInt(), 0xFFF4A261.toInt(), 0xFF457B9D.toInt())),
            shot(1, 4200, 7600, Framing.WIDE, CameraAngle.EYE_LEVEL, CameraMovement.TRACKING, TransitionType.CUT, SubjectMovement.MOVING_RIGHT,
                "Walker on the coastal path", listOf(0xFF2A9D8F.toInt(), 0xFFE9C46A.toInt(), 0xFF264653.toInt())),
            shot(2, 7600, 10_400, Framing.CLOSE_UP, CameraAngle.LOW_ANGLE, CameraMovement.PUSH_IN, TransitionType.CUT, SubjectMovement.NONE,
                "Coffee cup steam, golden backlight", listOf(0xFF6D4C41.toInt(), 0xFFFFB74D.toInt(), 0xFF3E2723.toInt())),
            shot(3, 10_400, 13_900, Framing.MEDIUM, CameraAngle.EYE_LEVEL, CameraMovement.ORBIT_LEFT, TransitionType.WHIP_PAN, SubjectMovement.NONE,
                "Orbit around subject at the railing", listOf(0xFF8D99AE.toInt(), 0xFFEF8354.toInt(), 0xFF2B2D42.toInt())),
            shot(4, 13_900, 17_300, Framing.EXTREME_CLOSE_UP, CameraAngle.EYE_LEVEL, CameraMovement.PARALLAX, TransitionType.MATCH_CUT, SubjectMovement.NONE,
                "Grass in foreground, sea behind", listOf(0xFF52796F.toInt(), 0xFFCAD2C5.toInt(), 0xFF354F52.toInt())),
            shot(5, 17_300, 21_500, Framing.WIDE, CameraAngle.EYE_LEVEL, CameraMovement.DOLLY_OUT, TransitionType.FADE, SubjectMovement.AWAY_FROM_CAMERA,
                "Closing pull-back as the walker leaves", listOf(0xFF023047.toInt(), 0xFFFFB703.toInt(), 0xFF219EBC.toInt())),
        ))
        val projectId = projects.createProjectFromVideo(videoId, "Sample: Coastal Morning B-Roll", Pocket3.ID)
        db.projectDao().get(projectId)?.let {
            db.projectDao().update(it.copy(description = "Sample project with example (not analysed) shots — delete it any time or hide it in Settings."))
        }
    }

    suspend fun remove(db: EyeShotDatabase) {
        val dao = db.referenceVideoDao()
        val demo = db.projectDao()
        // Delete demo projects (those pointing at a DEMO reference) and the demo videos.
        val videos = dao.observeAll().first().filter { it.source == ReferenceSource.DEMO.name }
        val projects = demo.observeAll().first()
        for (v in videos) {
            projects.filter { it.referenceVideoId == v.id }.forEach { demo.delete(it.id) }
            dao.delete(v.id)
        }
    }
}

package com.eyeshot.core.data

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.eyeshot.domain.model.*
import com.eyeshot.domain.repository.ImportResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/**
 * Exercises the real repositories against a real Room database and DataStore (Robolectric).
 * One test method because [EyeShotData] is a process-wide singleton.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class RepositoryIntegrationTest {

    @Test
    fun libraryEditingProjectsAndExport() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        androidx.work.testing.WorkManagerTestInitHelper.initializeTestWorkManager(context)
        val graph = EyeShotData.get(context)

        // ── Offline catalogue is seeded, searchable and has all 42 techniques.
        val all = graph.techniques.observeAll().first { it.size >= 42 }
        assertEquals(42, all.size)
        assertEquals(11, all.count { it.category == TechniqueCategory.CAMERA_MOVEMENT })
        assertTrue(graph.techniques.search("dolly", null).first().any { it.id == "dolly_in" })
        assertTrue(graph.techniques.search("", TechniqueCategory.TRANSITION).first().all { it.category == TechniqueCategory.TRANSITION })

        // ── Platform links are saved as links only — never downloaded or marked analysed.
        val link = graph.references.importUrl("https://www.youtube.com/watch?v=abc123", downloadConsent = true)
        assertTrue(link is ImportResult.LinkSaved)
        val linkVideo = graph.references.observe((link as ImportResult.LinkSaved).videoId).first()!!
        assertEquals(AnalysisStatus.LINK_ONLY, linkVideo.status)
        assertTrue(graph.shots.observeShots(linkVideo.id).first().isEmpty())

        // ── Direct links are refused without consent.
        val refused = graph.references.importUrl("https://example.com/clip.mp4", downloadConsent = false)
        assertTrue(refused is ImportResult.Failure)

        // ── Manual shot editing: add → split → move boundary → merge; origins stay honest.
        val vid = linkVideo.id
        graph.shots.addManualShot(vid, 0, 10_000)
        assertTrue(graph.shots.splitAt(vid, 4_000))
        var shots = graph.shots.observeShots(vid).first()
        assertEquals(listOf(0L to 4_000L, 4_000L to 10_000L), shots.map { it.startMs to it.endMs })
        assertEquals(listOf(0, 1), shots.map { it.index })
        assertTrue(shots.none { it.origin == DataOrigin.DETECTED || it.origin == DataOrigin.DEMO })
        assertFalse("split too close to a cut is rejected", graph.shots.splitAt(vid, 4_100))
        assertTrue(graph.shots.moveBoundary(shots[0].id, 6_000))
        shots = graph.shots.observeShots(vid).first()
        assertEquals(listOf(0L to 6_000L, 6_000L to 10_000L), shots.map { it.startMs to it.endMs })
        assertFalse("boundary can't cross the next shot", graph.shots.moveBoundary(shots[0].id, 9_990))
        assertTrue(graph.shots.mergeWithNext(shots[0].id))
        shots = graph.shots.observeShots(vid).first()
        assertEquals(1, shots.size); assertEquals(10_000L, shots[0].endMs)
        graph.shots.splitAt(vid, 5_000)

        // ── Project from video mirrors shots; reorder, complete, settings, checklist, export.
        val projectId = graph.projects.createProjectFromVideo(vid, "Test shoot", "dji_osmo_action_5_pro")
        val list = graph.projects.observeShotLists(projectId).first().single()
        assertEquals(2, list.items.size)
        val (a, b) = list.items
        graph.projects.moveItem(b.id, -1)
        assertEquals(listOf(b.id, a.id), graph.projects.observeShotLists(projectId).first().single().items.map { it.id })
        graph.projects.setCompleted(a.id, true)
        val project = graph.projects.observeProject(projectId).first()!!
        assertEquals(2, project.totalItems); assertEquals(1, project.completedItems)

        val cameras = graph.cameras.definitions()
        val action = cameras.first { it.profile.id == "dji_osmo_action_5_pro" }
        val settings = com.eyeshot.domain.usecase.CameraSettingsEngine().recommend(action, ShootingConditions(LightingCondition.OVERCAST, ShotIntent.CINEMATIC))
        graph.projects.saveSettings(a.id, settings)
        assertEquals(settings.shutterDenominator, graph.projects.observeItem(a.id).first()!!.savedSettings!!.shutterDenominator)
        graph.projects.saveChecklist(a.id, ShootingChecklist(title = "t", items = listOf(ChecklistItem("ND on", checked = true))))
        assertTrue(graph.projects.observeChecklist(a.id).first()!!.items.single().checked)

        for (format in listOf(ExportFormat.CSV, ExportFormat.MARKDOWN)) {
            val path = graph.projects.export(projectId, format).getOrThrow()
            val text = File(path).readText()
            assertTrue("$format contains project", text.contains("Test shoot"))
            assertFalse("$format never lists an aperture setting", Regex("(?i)aperture\\s*[:,|]\\s*f/").containsMatchIn(text))
        }

        // ── Preferences round-trip through DataStore, and the camera selection follows them.
        graph.preferences.update { it.copy(defaultCameraId = "dji_osmo_action_5_pro", mains = MainsFrequency.HZ_60) }
        assertEquals("dji_osmo_action_5_pro", graph.cameras.observeSelected().first { it.profile.id == "dji_osmo_action_5_pro" }.profile.id)
        assertEquals(MainsFrequency.HZ_60, graph.preferences.preferences.first().mains)

        // ── Deleting a reference removes its shots.
        graph.references.delete(vid)
        assertTrue(graph.shots.observeShots(vid).first().isEmpty())
    }
}

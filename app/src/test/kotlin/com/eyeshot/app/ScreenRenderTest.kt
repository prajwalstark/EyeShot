package com.eyeshot.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.eyeshot.domain.model.*
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Launches the real MainActivity (real Room database, DataStore and seeded catalogue) on the JVM
 * and renders each top-level screen. Fails if a screen crashes; writes PNGs to docs/screenshots.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi", application = EyeShotApp::class)
class ScreenRenderTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun settle() {
        compose.mainClock.autoAdvance = false
        repeat(20) { compose.mainClock.advanceTimeBy(100); Thread.sleep(40) }
        compose.waitForIdle()
    }

    /** Advances the (paused) frame clock until [text] is on screen, giving background I/O real time too. */
    private fun waitForText(text: String) {
        repeat(100) {
            if (compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()) return
            compose.mainClock.advanceTimeBy(100); Thread.sleep(50)
        }
    }

    private fun tab(label: String) =
        compose.onNode(hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))

    private fun shot(name: String) = compose.onRoot().captureRoboImage("../docs/screenshots/$name.png")

    @Test fun home() { settle(); waitForText("What are we shooting today?"); compose.onNodeWithText("What are we shooting today?").assertExists(); shot("01_home") }

    @Test fun explore() {
        settle(); tab("Explore").performClick(); settle(); waitForText("Explore techniques")
        waitForText("Dolly In")
        compose.onNodeWithText("Dolly In").assertExists(); shot("02_explore")
    }

    @Test fun recreate() {
        settle(); tab("Recreate").performClick(); settle(); waitForText("Choose from gallery")
        compose.onNodeWithText("Choose from gallery").assertExists(); shot("03_recreate")
    }

    @Test fun projects() {
        settle(); tab("Projects").performClick(); settle(); waitForText("Plan, shoot, tick off")
        compose.onNodeWithText("Plan, shoot, tick off").assertExists(); shot("04_projects")
    }

    @Test fun settings() {
        settle(); tab("Settings").performClick(); settle(); waitForText("Your kit & preferences")
        compose.onNodeWithText("Your kit & preferences").assertExists(); shot("05_settings")
    }

    @Test fun techniqueDetail() {
        settle(); tab("Explore").performClick(); settle(); waitForText("Dolly In")
        compose.onNodeWithText("Dolly In").performClick(); settle(); waitForText("How to shoot it")
        compose.onNodeWithText("Shoot this").assertExists(); shot("06_technique_detail")
    }

    @Test fun cameraSettingsCalculator() {
        settle(); waitForText("Camera settings")
        compose.onNodeWithText("Camera settings").performClick(); settle(); waitForText("Presets")
        // Aperture must only ever appear as a fixed hardware fact.
        compose.onNodeWithText("fixed on this camera", substring = true).assertExists()
        shot("07_camera_settings")
    }

    @Test fun sampleProjectAndShootMode() {
        settle(); waitForText("CONTINUE PROJECT")
        compose.onNodeWithText("CONTINUE PROJECT").performClick(); settle(); waitForText("Shot list")
        compose.onAllNodesWithText("Sample project", substring = true)[0].assertExists()
        shot("08_project_detail")
        compose.onAllNodesWithContentDescription("Shoot Mode")[0].performClick(); settle(); waitForText("Ghost overlay"); waitForText("Sample data")
        shot("09_shoot_mode")
        compose.onAllNodesWithText("Sample data", substring = true)[0].assertExists()
    }

    @Test fun sampleReferenceBreakdown() {
        settle(); tab("Recreate").performClick(); settle(); waitForText("Sample: Coastal Morning B-Roll")
        compose.onNodeWithText("Sample: Coastal Morning B-Roll").performClick(); settle(); waitForText("6 shots")
        compose.onAllNodesWithText("Sample data", substring = true)[0].assertExists()
        shot("10_reference_breakdown")
    }

    @Test fun webReferences() {
        settle(); tab("Explore").performClick(); settle(); waitForText("Real film examples")
        compose.onNodeWithText("Real film examples").performClick(); settle(); waitForText("EyeCannndy")
        listOf("EyeCannndy", "Melies").forEach { compose.onNodeWithText(it).assertExists() }
        shot("11_web_references")
    }

    @Test fun recreateSheetFromAReferencePage() {
        settle(); tab("Explore").performClick(); settle(); waitForText("Dolly In")
        compose.onNodeWithText("Dolly In").performClick(); settle(); waitForText("Real film examples")
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("on EyeCannndy", substring = true))
        compose.onAllNodesWithText("on EyeCannndy", substring = true)[0].performClick(); settle(); waitForText("Recreate this shot")
        compose.onNodeWithText("Recreate this shot", useUnmergedTree = true).performClick(); settle(); waitForText("Your camera")
        compose.onNodeWithText("Recreate with my gear").assertExists()
        // The clip on the page is never presented as analysed.
        compose.onNodeWithText("It hasn't analysed the clip", substring = true).assertExists()
        // No screenshot: Robolectric doesn't draw the sheet's separate window.
    }

    @Test fun compareATakeWithATechnique() {
        val graph = (compose.activity.application as EyeShotApp).appGraph
        // A take that stood still instead of moving in, measured earlier.
        kotlinx.coroutines.runBlocking {
            graph.comparisons.saveTake("technique_dolly_in", MeasuredTake(
                uri = "file:///missing.mp4", name = "DJI_0042.MP4",
                profile = ShotProfile(9_000, CameraMovement.STATIC, 0.8f, emptyList(), MotionStats(jitter = 0.014, horizonTiltDeg = 6.0),
                    Framing.MEDIUM, 0.6f, CameraAngle.EYE_LEVEL, 0.6f, listOf(0xFF808080.toInt())),
                thumbnailPath = null, windowStartMs = 0, windowEndMs = 9_000, engine = "test data", measuredAt = 0,
            ))
        }
        settle(); tab("Explore").performClick(); settle(); waitForText("Dolly In")
        compose.onNodeWithText("Dolly In").performClick(); settle(); waitForText("Shoot this")
        compose.onNodeWithText("Shoot this").performClick(); settle(); waitForText("Ghost overlay")
        repeat(100) {
            if (compose.onAllNodesWithContentDescription("Compare my take").fetchSemanticsNodes().isEmpty()) { compose.mainClock.advanceTimeBy(100); Thread.sleep(50) }
        }
        compose.onNodeWithContentDescription("Compare my take").performClick(); settle(); waitForText("What to change next time")
        // Without an original clip the screen says so.
        compose.onNodeWithText("There's no original clip on this phone", substring = true).assertExists()
        shot("12_compare_take")
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("What to change next time"))
        compose.onNodeWithText("Match the move: Dolly In").assertExists()
        compose.onNodeWithText("Level the horizon").assertExists()
    }
}

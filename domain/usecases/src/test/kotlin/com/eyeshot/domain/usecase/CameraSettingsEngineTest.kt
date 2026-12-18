package com.eyeshot.domain.usecase

import com.eyeshot.camera.action5pro.Action5Pro
import com.eyeshot.camera.pocket3.Pocket3
import com.eyeshot.domain.model.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.reflect.full.memberProperties

class CameraSettingsEngineTest {
    private val engine = CameraSettingsEngine()
    private val cameras = listOf(Pocket3.definition, Action5Pro.definition)

    @Test fun `shutter angle starting points match 180 degree rule`() {
        assertEquals(50, ShutterAngle.denominatorFor(24))
        assertEquals(60, ShutterAngle.denominatorFor(30))
        assertEquals(120, ShutterAngle.denominatorFor(60))
        assertEquals(50, ShutterAngle.denominatorFor(25))
        assertEquals(240, ShutterAngle.denominatorFor(120))
    }

    @Test fun `flicker safe shutter snaps to mains multiples`() {
        assertEquals(50, ShutterAngle.denominatorFor(24, flickerSafe = MainsFrequency.HZ_50))
        assertEquals(60, ShutterAngle.denominatorFor(24, flickerSafe = MainsFrequency.HZ_60))
        assertEquals(120, ShutterAngle.denominatorFor(60, flickerSafe = MainsFrequency.HZ_60))
        assertEquals(100, ShutterAngle.denominatorFor(50, flickerSafe = MainsFrequency.HZ_50))
    }

    @Test fun `exposure math matches sunny 16`() {
        // f/16, ISO 100, 1/100 s ≈ EV 14.6; at EV15 ISO≈ 100*256/(0.01*32768)=78
        val iso = ExposureMath.isoFor(16.0, 1.0 / 100, 15.0)
        assertEquals(78.1, iso, 1.0)
    }

    @Test fun `settings never contain an aperture field`() {
        val names = CameraSettings::class.memberProperties.map { it.name.lowercase() }
        assertFalse(names.any { "aperture" in it || it == "fstop" || it == "fnumber" })
    }

    @Test fun `bright sun at 24fps on pocket 3 keeps 180 degree shutter with ND`() {
        val s = engine.recommend(Pocket3.definition, ShootingConditions(LightingCondition.BRIGHT_SUN, ShotIntent.CINEMATIC))
        assertEquals(24, s.frameRate)
        assertEquals(50, s.shutterDenominator)
        assertEquals("ND64", s.nd.filter?.name)
        assertEquals(50, s.iso)
    }

    @Test fun `bright sun on action 5 pro uses strongest ND then raises shutter honestly`() {
        // f/2.8 + base ISO 100 needs ~6.4 stops of ND at 1/50; the ND8/16/32 set tops out at 5 stops.
        val s = engine.recommend(Action5Pro.definition, ShootingConditions(LightingCondition.BRIGHT_SUN, ShotIntent.CINEMATIC))
        assertEquals("ND32", s.nd.filter?.name)
        assertTrue(s.shutterDenominator > 50)
        assertTrue(s.notes.any { "shutter raised" in it })
        assertEquals(100, s.iso)
    }

    @Test fun `recommendations always stay inside hardware limits`() {
        for (def in cameras) for (light in LightingCondition.entries) for (intent in ShotIntent.entries) for (artificial in listOf(false, true)) {
            val s = engine.recommend(def, ShootingConditions(light, intent, artificialLight = artificial))
            val p = def.profile
            assertTrue("iso ${s.iso}", s.iso in p.isoMin..p.isoMax)
            assertTrue("wb", s.whiteBalanceK in p.whiteBalanceMinK..p.whiteBalanceMaxK)
            assertTrue("fps ${s.frameRate} at ${s.resolution}", p.videoModes.any { it.resolution == s.resolution && s.frameRate in it.frameRates })
            assertTrue("shutter must not be slower than 1/fps", s.shutterDenominator >= s.frameRate)
            assertTrue(s.exposureCompensation in p.evMin..p.evMax)
            s.nd.filter?.let { assertTrue(it in p.ndFilters) }
        }
    }

    @Test fun `low light warns or opens shutter instead of exceeding limits`() {
        val s = engine.recommend(Action5Pro.definition, ShootingConditions(LightingCondition.LOW_LIGHT, ShotIntent.CINEMATIC))
        assertNull(s.nd.filter)
        assertTrue(s.warnings.isNotEmpty() || s.shutterDenominator == s.frameRate)
    }

    @Test fun `action 5 pro horizon steady respects resolution limits`() {
        val s = engine.recommend(Action5Pro.definition, ShootingConditions(LightingCondition.OVERCAST, ShotIntent.CINEMATIC, movement = CameraMovement.ROLL))
        // Preferred resolution is 4K, where HorizonSteady is unavailable.
        assertEquals("HorizonBalancing", s.stabilization)
        assertTrue(s.warnings.any { "HorizonSteady" in it })
    }

    @Test fun `pocket 3 uses tilt locked for pans and AF`() {
        val s = engine.recommend(Pocket3.definition, ShootingConditions(LightingCondition.OVERCAST, ShotIntent.CINEMATIC, movement = CameraMovement.PAN_LEFT))
        assertTrue(s.stabilization.contains("Tilt Locked"))
        assertTrue(s.focus.contains("AF"))
        assertNull(s.fov)
    }

    @Test fun `slow motion flags slow motion mode`() {
        val s = engine.recommend(Pocket3.definition, ShootingConditions(LightingCondition.BRIGHT_SUN, ShotIntent.SLOW_MOTION))
        assertEquals(120, s.frameRate)
        assertTrue(s.requiresSlowMotionMode)
        assertEquals(240, s.shutterDenominator)
    }

    @Test fun `nd choice prefers not over filtering`() {
        val f = listOf(NdFilter("ND8", 3.0), NdFilter("ND16", 4.0), NdFilter("ND32", 5.0))
        assertNull(engine.chooseNd(f, 0.3))
        assertEquals("ND16", engine.chooseNd(f, 4.2)?.name)
        assertEquals("ND32", engine.chooseNd(f, 7.0)?.name)
        assertEquals("ND8", engine.chooseNd(f, 1.5)?.name)
    }

    @Test fun `every preset produces settings for both cameras`() {
        for (preset in PresetCatalog.builtIn) for (def in cameras) {
            val s = engine.recommend(def, PresetCatalog.conditionsFor(preset))
            assertTrue(s.frameRate > 0)
        }
        assertEquals(11, PresetCatalog.builtIn.size)
    }
}

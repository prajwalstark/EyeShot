package com.eyeshot.domain.usecase

import com.eyeshot.camera.action5pro.Action5Pro
import com.eyeshot.camera.pocket3.Pocket3
import com.eyeshot.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class WebReferencesTest {
    private val ids = setOf(
        "dolly_in", "dolly_out", "pan", "tilt", "orbit", "tracking", "push_in", "pull_out", "crane", "handheld", "parallax",
        "eye_level", "low_angle", "high_angle", "dutch_angle", "birds_eye", "worms_eye", "ots", "pov", "ews", "ws", "ms",
        "mcu", "cu", "ecu", "macro", "top_down", "whip_pan", "match_cut", "movement_cut", "speed_ramp", "masking",
        "object_wipe", "zoom_transition", "broll", "travel", "lifestyle", "street", "product", "action_style",
        "slowmo_style", "night_style",
    )

    private fun technique(id: String, category: TechniqueCategory = TechniqueCategory.CAMERA_MOVEMENT) = ShotTechnique(
        id, id, category, "", "", "", "", emptyList(), emptyList(), emptyList(), Difficulty.BEGINNER, AnimationKey.entries.first(),
    )

    @Test fun `orbit links to verified pages on both glossaries and Film Vibes search`() {
        val links = ReferenceSiteLinks.forTechnique(technique("orbit"))
        assertTrue(links.any { it.url == "https://eyecannndy.com/technique/arc-movement" && it.specific })
        assertTrue(links.any { it.url == "https://melies.co/cinematic-techniques/camera-movement/arc" && it.specific })
        assertTrue(links.any { it.url == "https://melies.co/cinematic-techniques/camera-movement/orbit-360" })
        assertTrue(links.any { it.site == ReferenceSite.FILMVIBES && !it.specific })
        links.forEach { assertEquals(it.site, ReferenceSite.forUrl(it.url)) }
    }

    @Test fun `techniques without a verified page fall back to category or home pages`() {
        val links = ReferenceSiteLinks.forTechnique(technique("broll", TechniqueCategory.SHOOTING_STYLE))
        assertTrue(links.none { it.specific })
        assertEquals(3, links.size)
        val angle = ReferenceSiteLinks.forTechnique(technique("ots", TechniqueCategory.CAMERA_ANGLE))
        assertTrue(angle.any { it.url == "https://melies.co/cinematic-techniques/camera-angles" && !it.specific })
    }

    @Test fun `a known page matches its technique with high confidence`() {
        val m = TechniqueMatcher.match("https://www.eyecannndy.com/technique/arc-movement/?utm=x#top", "Arc - Eyecandy Technique", ids)
        assertEquals("orbit", m.first().techniqueId)
        assertTrue(m.first().confidence >= 0.9f)
    }

    @Test fun `a shared page lists the main technique first`() {
        val m = TechniqueMatcher.match("https://eyecannndy.com/technique/dolly-shot", "Dolly - Eyecandy Technique", ids)
        assertEquals(listOf("dolly_in", "push_in", "dolly_out"), m.map { it.techniqueId })
        assertTrue(m[0].confidence > m[1].confidence)
    }

    @Test fun `unknown pages are matched from their address, longest phrase winning`() {
        val whip = TechniqueMatcher.match("https://melies.co/cinematic-techniques/camera-movement/whip-pan", null, ids)
        assertEquals("whip_pan", whip.first().techniqueId)
        assertTrue(whip.none { it.techniqueId == "pan" })
        val ecu = TechniqueMatcher.match("https://melies.co/cinematic-techniques/framing/extreme-close-up", null, ids)
        assertEquals("ecu", ecu.first().techniqueId)
        assertTrue(ecu.none { it.techniqueId == "cu" })
        val zoom = TechniqueMatcher.match("https://eyecannndy.com/technique/dolly-zoom", "Dolly Zoom - Eyecandy Technique", ids)
        assertEquals("dolly_in", zoom.first().techniqueId)
        assertTrue(zoom.none { it.techniqueId == "zoom_transition" })
    }

    @Test fun `page titles are used when the address says nothing`() {
        val m = TechniqueMatcher.match("https://filmvibes.io/home/", "Crane shot over a city", ids)
        assertEquals("crane", m.first().techniqueId)
        assertTrue(m.first().confidence < 0.62f)
    }

    @Test fun `pages that show no technique give no match`() {
        assertTrue(TechniqueMatcher.match("https://filmvibes.io/movies/dune-part-two", "Dune: Part Two Stills", ids).isEmpty())
    }

    @Test fun `only known techniques are suggested`() {
        assertTrue(TechniqueMatcher.match("https://eyecannndy.com/technique/arc-movement", null, setOf("pan")).isEmpty())
    }

    @Test fun `gear advice reflects each camera's stabilisation and focus`() {
        val handheldPocket = GearAdvisor.assess(technique("handheld"), Pocket3.profile)
        val handheldAction = GearAdvisor.assess(technique("handheld"), Action5Pro.profile)
        assertEquals(GearFit.ADAPT, handheldPocket.fit)
        assertEquals(GearFit.READY, handheldAction.fit)

        val ecuAction = GearAdvisor.assess(technique("ecu", TechniqueCategory.FRAMING), Action5Pro.profile)
        assertEquals(GearFit.LIMITED, ecuAction.fit)
        assertTrue(ecuAction.notes.joinToString().contains("0.35 m"))
        assertEquals(GearFit.ADAPT, GearAdvisor.assess(technique("ecu", TechniqueCategory.FRAMING), Pocket3.profile).fit)

        val dutchPocket = GearAdvisor.assess(technique("dutch_angle", TechniqueCategory.CAMERA_ANGLE), Pocket3.profile)
        assertTrue(dutchPocket.notes.joinToString(), dutchPocket.notes.any { "FPV" in it || "Fpv" in it || "fpv" in it.lowercase() })
    }

    @Test fun `gear advice never treats aperture as adjustable`() {
        for (id in ids) for (p in listOf(Pocket3.profile, Action5Pro.profile)) {
            val text = GearAdvisor.assess(technique(id), p).notes.joinToString(" ").lowercase()
            assertFalse("$id mentions aperture: $text", "aperture" in text || Regex("""f/\d""").containsMatchIn(text))
        }
    }
}

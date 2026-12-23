package com.eyeshot.domain.usecase

import com.eyeshot.domain.model.CameraProfile
import com.eyeshot.domain.model.FocusSystem
import com.eyeshot.domain.model.GearAssessment
import com.eyeshot.domain.model.GearFit
import com.eyeshot.domain.model.ReferenceSite
import com.eyeshot.domain.model.ShotTechnique
import com.eyeshot.domain.model.SiteLink
import com.eyeshot.domain.model.StabilizationType
import com.eyeshot.domain.model.TechniqueCategory
import com.eyeshot.domain.model.TechniqueMatch
import kotlin.math.roundToInt

/**
 * Pages on the reference sites that show each library technique.
 *
 * Only pages confirmed to exist (December 2026) are linked as specific pages; otherwise the site's
 * category page or home page is offered. Film Vibes is search-driven, so it always opens at its search page.
 */
object ReferenceSiteLinks {
    private const val EC = "https://eyecannndy.com/technique/"
    private const val ME = "https://melies.co/cinematic-techniques/"

    /** technique id → (EyeCannndy slug, page title). The first technique listed for a page is its main match. */
    internal val eyecannndy: Map<String, List<Pair<String, String>>> = linkedMapOf(
        "dolly_in" to listOf("dolly-shot" to "Dolly"),
        "push_in" to listOf("dolly-shot" to "Dolly"),
        "dolly_out" to listOf("dolly-shot" to "Dolly"),
        "pull_out" to listOf("dolly-shot" to "Dolly"),
        "pan" to listOf("pan" to "Pan"),
        "tilt" to listOf("tilt" to "Tilt"),
        "orbit" to listOf("arc-movement" to "Arc"),
        "tracking" to listOf("trucking" to "Trucking"),
        "handheld" to listOf("shaky-cam" to "Handheld"),
        "parallax" to listOf("parallax" to "Parallax"),
        "low_angle" to listOf("low-angle" to "Low Angle"),
        "high_angle" to listOf("high-angle" to "High Angle"),
        "dutch_angle" to listOf("dutch-angle" to "Dutch Angle"),
        "birds_eye" to listOf("overhead" to "Overhead"),
        "top_down" to listOf("overhead" to "Overhead"),
        "worms_eye" to listOf("worms-eye" to "Worms-Eye"),
        "ots" to listOf("over-the-shoulder" to "Over the Shoulder"),
        "pov" to listOf("first-person-pov" to "First-Person"),
        "macro" to listOf("probe-lens" to "Probe lens", "magnification" to "Magnification"),
        "whip_pan" to listOf("whip-pan" to "Whip Pan", "whip-transition" to "Whip Transition"),
        "match_cut" to listOf("match-cut" to "Match Cut"),
        "movement_cut" to listOf("match-motion" to "Match Motion"),
        "speed_ramp" to listOf("speed-ramping" to "Speed Ramp"),
        "masking" to listOf("masking" to "Masking"),
        "zoom_transition" to listOf("transition" to "Transitions"),
        "object_wipe" to listOf("transition" to "Transitions"),
    )

    /** technique id → (Melies path, page title). */
    internal val melies: Map<String, List<Pair<String, String>>> = linkedMapOf(
        "dolly_in" to listOf("camera-movement/dolly-in" to "Dolly In"),
        "push_in" to listOf("camera-movement/push-in" to "Push In"),
        "dolly_out" to listOf("camera-movement/dolly" to "Dolly"),
        "pull_out" to listOf("camera-movement/dolly" to "Dolly"),
        "orbit" to listOf("camera-movement/arc" to "Arc Shot", "camera-movement/orbit-360" to "360 Orbit"),
        "crane" to listOf("camera-movement/crane-up" to "Crane Up", "camera-movement/crane-down" to "Crane Down"),
        "parallax" to listOf("camera-movement/dolly-left" to "Dolly Left", "camera-movement/dolly-right" to "Dolly Right"),
        "low_angle" to listOf("camera-angles/low-angle" to "Low Angle"),
        "high_angle" to listOf("camera-angles/high-angle" to "High Angle"),
        "birds_eye" to listOf("camera-angles/birds-eye" to "Birds Eye View"),
        "top_down" to listOf("camera-angles/birds-eye" to "Birds Eye View"),
        "cu" to listOf("framing/close-up" to "Close Up"),
        "movement_cut" to listOf("editing/match-action" to "Match On Action"),
    )

    private fun meliesCategory(c: TechniqueCategory): Pair<String, String> = when (c) {
        TechniqueCategory.CAMERA_MOVEMENT -> "camera-movement" to "Camera movement"
        TechniqueCategory.CAMERA_ANGLE -> "camera-angles" to "Camera angles"
        TechniqueCategory.FRAMING -> "framing" to "Shot sizes"
        TechniqueCategory.TRANSITION -> "editing" to "Editing"
        TechniqueCategory.SHOOTING_STYLE -> "" to "All techniques"
    }

    fun forTechnique(t: ShotTechnique): List<SiteLink> {
        val links = ArrayList<SiteLink>()
        eyecannndy[t.id]?.forEach { (slug, title) -> links += SiteLink(ReferenceSite.EYECANNNDY, EC + slug, "$title on EyeCannndy", specific = true) }
            ?: run { links += SiteLink(ReferenceSite.EYECANNNDY, ReferenceSite.EYECANNNDY.homeUrl, "Browse EyeCannndy", specific = false) }
        melies[t.id]?.forEach { (path, title) -> links += SiteLink(ReferenceSite.MELIES, ME + path, "$title on Melies", specific = true) }
            ?: run {
                val (path, title) = meliesCategory(t.category)
                links += SiteLink(ReferenceSite.MELIES, if (path.isEmpty()) ReferenceSite.MELIES.homeUrl else ME + path, "$title on Melies", specific = false)
            }
        links += SiteLink(ReferenceSite.FILMVIBES, ReferenceSite.FILMVIBES.homeUrl, "Search Film Vibes for “${t.name}”", specific = false)
        return links
    }

    /** Specific pages → techniques shown on them, main match first. */
    internal val pageIndex: Map<String, List<String>> by lazy {
        val index = LinkedHashMap<String, MutableList<String>>()
        eyecannndy.forEach { (id, pages) -> pages.forEach { (slug, _) -> index.getOrPut(normalize(EC + slug)) { mutableListOf() } += id } }
        melies.forEach { (id, pages) -> pages.forEach { (path, _) -> index.getOrPut(normalize(ME + path)) { mutableListOf() } += id } }
        index
    }

    internal fun normalize(url: String): String = url.trim().lowercase()
        .substringBefore('#').substringBefore('?')
        .replace("http://", "https://").replace("://www.", "://")
        .trimEnd('/')
}

/** Works out which library technique a reference page shows, from its address and title. */
object TechniqueMatcher {
    private val keywords: Map<String, List<String>> = linkedMapOf(
        "dolly_in" to listOf("dolly in", "dolly zoom", "vertigo"), "dolly_out" to listOf("dolly out"),
        "push_in" to listOf("push in", "zoom in"), "pull_out" to listOf("pull out", "pull back", "pullback", "zoom out"),
        "whip_pan" to listOf("whip pan", "whip transition", "whip"),
        "pan" to listOf("pan", "panning", "pan shot"), "tilt" to listOf("tilt", "tilt shot"),
        "orbit" to listOf("orbit", "arc", "arc shot", "arc movement", "360", "lazy susan", "circling"),
        "tracking" to listOf("tracking", "tracking shot", "trucking", "truck", "follow shot"),
        "crane" to listOf("crane", "jib", "technocrane", "boom", "pedestal", "crane up", "crane down"),
        "handheld" to listOf("handheld", "hand held", "shaky cam", "shaky"),
        "parallax" to listOf("parallax", "dolly left", "dolly right"),
        "eye_level" to listOf("eye level"), "low_angle" to listOf("low angle", "trunk shot"),
        "high_angle" to listOf("high angle"), "dutch_angle" to listOf("dutch angle", "dutch", "canted"),
        "birds_eye" to listOf("birds eye", "bird eye", "birds eye view", "overhead", "aerial"),
        "worms_eye" to listOf("worms eye", "worm eye"),
        "ots" to listOf("over the shoulder", "ots"), "pov" to listOf("pov", "first person", "point of view", "first person pov"),
        "ews" to listOf("extreme wide", "extreme long shot", "establishing shot"),
        "ws" to listOf("wide shot", "long shot", "full shot"), "ms" to listOf("medium shot", "mid shot"),
        "mcu" to listOf("medium close up", "medium close"), "ecu" to listOf("extreme close up", "extreme close"),
        "cu" to listOf("close up", "closeup"), "macro" to listOf("macro", "probe lens", "magnification"),
        "top_down" to listOf("top down", "flat lay"),
        "match_cut" to listOf("match cut"), "movement_cut" to listOf("match on action", "match action", "match motion", "movement cut"),
        "speed_ramp" to listOf("speed ramp", "speed ramping", "ramping"), "masking" to listOf("masking", "mask transition"),
        "object_wipe" to listOf("wipe"), "zoom_transition" to listOf("zoom transition", "crash zoom", "zoom"),
        "broll" to listOf("b roll", "broll"), "travel" to listOf("travel"), "lifestyle" to listOf("lifestyle"),
        "street" to listOf("street"), "product" to listOf("product"),
        "slowmo_style" to listOf("slow motion", "slowmo", "slow mo"), "night_style" to listOf("night"),
    )

    private data class Hit(val id: String, val start: Int, val end: Int, val inPath: Boolean)

    /**
     * @param knownIds library technique ids to consider (unknown ids are ignored).
     * @return up to three matches, best first; empty when nothing in the page points at a technique.
     */
    fun match(url: String, title: String?, knownIds: Set<String>): List<TechniqueMatch> {
        val site = ReferenceSite.forUrl(url)
        ReferenceSiteLinks.pageIndex[ReferenceSiteLinks.normalize(url)]?.let { ids ->
            val name = site?.displayName ?: "this site"
            return ids.filter { it in knownIds }.mapIndexed { i, id ->
                if (i == 0) TechniqueMatch(id, 0.9f, "This is $name's page for this technique")
                else TechniqueMatch(id, 0.55f, "$name uses the same page for this technique")
            }.take(3)
        }
        val path = clean(url.substringAfter("://").substringAfter('/', "").substringBefore('?').substringBefore('#'))
        val titleText = clean(title.orEmpty().substringBefore(" - ").substringBefore(" • ").substringBefore(" | "))
        val hits = ArrayList<Hit>()
        for ((id, phrases) in keywords) {
            if (id !in knownIds) continue
            for (p in phrases) {
                val re = Regex("""(^| )${Regex.escape(clean(p))}( |$)""")
                re.find(path)?.let { hits += Hit(id, it.range.first, it.range.last, inPath = true) }
                re.find(titleText)?.let { hits += Hit(id, it.range.first + 10_000, it.range.last + 10_000, inPath = false) }
            }
        }
        // A phrase inside a longer matched phrase doesn't count on its own ("pan" inside "whip pan").
        val kept = hits.filter { h -> hits.none { o -> o !== h && o.id != h.id && o.start <= h.start && o.end >= h.end && (o.end - o.start) > (h.end - h.start) } }
        return kept.groupBy { it.id }.map { (id, hs) ->
            val inPath = hs.any { it.inPath }
            val longest = hs.maxOf { it.end - it.start }
            val conf = (if (inPath) 0.62f else 0.5f) + (longest.coerceAtMost(20) / 200f)
            val where = if (inPath) "address" else "title"
            TechniqueMatch(id, conf.coerceAtMost(0.75f), "The page $where mentions it")
        }.sortedByDescending { it.confidence }.take(3)
    }

    private fun clean(s: String): String = s.lowercase()
        .replace("'", "").replace("’", "")
        .replace(Regex("[^a-z0-9]+"), " ").trim()
}

/** How well a camera can recreate a library technique, with advice in terms of that camera's own modes. */
object GearAdvisor {
    fun assess(t: ShotTechnique, p: CameraProfile): GearAssessment {
        val gimbal = p.stabilization == StabilizationType.MECHANICAL_3_AXIS
        val fixedFocus = p.focusSystem == FocusSystem.FIXED_FOCUS
        val fov = p.horizontalFovDegrees.roundToInt()
        val wide = p.horizontalFovDegrees >= 100
        val maxFps = p.videoModes.maxOfOrNull { m -> m.frameRates.maxOrNull() ?: 0 } ?: 0
        val minFocus = p.minimumFocusDistanceM?.let { "%.2f m".format(java.util.Locale.US, it) }
        fun mode(id: String, fallback: String) = p.stabilizationModes.firstOrNull { it.id == id }?.name ?: fallback
        val walk = if (gimbal) "Walk it with the gimbal in ${mode("tilt_locked", "Tilt Locked")} mode, heel to toe."
        else "Keep ${mode("rocksteady", "stabilisation")} on and walk heel to toe with bent knees: there's no gimbal to absorb steps."
        val wideNote = "This lens is very wide ($fov°): start closer than the reference and move slower, because wide lenses exaggerate speed."

        fun ready(vararg notes: String?) = GearAssessment(GearFit.READY, notes.filterNotNull())
        fun adapt(vararg notes: String?) = GearAssessment(GearFit.ADAPT, notes.filterNotNull())
        fun limited(vararg notes: String?) = GearAssessment(GearFit.LIMITED, notes.filterNotNull())

        return when (t.id) {
            "dolly_in", "dolly_out", "push_in", "pull_out", "tracking", "parallax" -> ready(walk, if (wide) wideNote else null)
            "orbit" -> ready(
                if (gimbal) "Use ${mode("follow", "Follow")} mode and keep the subject centred; the gimbal smooths the turn."
                else "Keep the subject centred by hand. Shoot a little wider than you need and crop in later.",
                if (wide) wideNote else null,
            )
            "crane" -> adapt(
                "There's no crane on this kit: raise the camera on an extension pole, or rise from a crouch to above your head.",
                if (gimbal) "Tilt the gimbal down as you rise so the subject stays in frame." else "Keep the lens level as you rise; ${mode("horizon_steady", "horizon levelling")} helps.",
            )
            "pan", "tilt" -> ready(
                if (gimbal) "Use the joystick for an even, motorised move, or ${mode("follow", "Follow")} mode for a handheld one."
                else "Turn from your hips, not your wrists. ${mode("horizon_steady", "Horizon levelling")} keeps the horizon straight.",
                if (wide) "Wide lenses bend straight lines at the edges during pans; keep verticals near the centre." else null,
            )
            "handheld" -> if (gimbal) adapt(
                "The gimbal removes the shake this look needs. Switch to ${mode("fpv", "FPV")} mode and let your movement through, or add shake in editing.",
            ) else ready("Lower stabilisation (${mode("off", "Off")}) to keep natural shake.")
            "whip_pan" -> adapt(
                "Use a 180° shutter (for example 1/50 s at 25 fps) so the whip blurs.",
                if (gimbal) "Use ${mode("follow", "Follow")} mode and flick the handle fast; the gimbal limits how fast it can turn, so finish the blur in editing if needed."
                else "Electronic stabilisation fights fast whips: set it to ${mode("off", "Off")} for this shot.",
            )
            "dutch_angle" -> adapt(
                if (gimbal) "${mode("tilt_locked", "Tilt Locked")} keeps the horizon level. Switch to ${mode("fpv", "FPV")} and roll the camera."
                else "${mode("horizon_steady", "Horizon levelling")} straightens the horizon: turn it off, then tilt the camera.",
            )
            "pov" -> ready(if (wide) "Mount it on your chest or head; the wide lens reads naturally as a point of view." else "Hold it at eye height, close to your face.")
            "birds_eye", "top_down" -> ready(
                if (gimbal) "Point the gimbal straight down and raise it on a pole or stand." else "Mount it on a pole pointing down; the wide lens covers a lot of ground.",
            )
            "worms_eye", "low_angle" -> ready("Get the camera low, on the ground for a worm's-eye view.", if (wide) "The wide lens makes low angles more dramatic." else null)
            "high_angle", "eye_level", "ots" -> ready()
            "ews", "ws" -> ready(if (wide) "The wide lens suits this." else null)
            "ms", "mcu" -> ready(if (wide) "At $fov° you'll need to stand closer than with a normal lens; watch for stretched edges." else null)
            "cu" -> if (wide || fixedFocus) adapt(
                if (wide) "At $fov° a close-up means getting very close, which distorts faces. Use the narrowest field of view or crop in editing." else null,
                if (fixedFocus) "Focus is fixed: stay at least ${minFocus ?: "a little"} away or the subject goes soft." else null,
            ) else ready(minFocus?.let { "Autofocus handles it; stay at least $it away." })
            "ecu" -> if (fixedFocus) limited(
                "Fixed focus can't get sharp closer than ${minFocus ?: "its minimum distance"}. Shoot a close-up and crop in, or add a macro lens accessory.",
            ) else adapt("Get to about ${minFocus ?: "the minimum focus distance"} and crop in editing for the extra magnification.")
            "macro" -> if (fixedFocus) limited(
                "True macro needs an add-on lens: this camera's fixed focus is only sharp from ${minFocus ?: "a distance"}.",
            ) else adapt("Closest focus is ${minFocus ?: "limited"}, which is close-up rather than true macro. Crop in, or use a clip-on macro lens.")
            "speed_ramp", "slowmo_style" -> if (maxFps >= 100) ready("Shoot at $maxFps fps (or 120) and ramp the speed in editing.")
            else limited("This camera can't shoot high frame rates for smooth slow motion.")
            "match_cut", "movement_cut", "object_wipe", "masking" -> ready("Plan it in camera, finish it in editing: match position and direction between the two shots.")
            "zoom_transition" -> adapt("This camera has no optical zoom. Fake it with a fast scale in editing, or a quick push-in.")
            "product" -> if (fixedFocus) adapt("Fixed focus: keep products at least ${minFocus ?: "a little"} away and crop in editing.")
            else ready("Autofocus and the gimbal suit slow product moves.")
            else -> ready()
        }
    }
}

package com.eyeshot.domain.model

/** Whether a site itself offers downloads, and on what terms. EyeShot never extracts media a site doesn't offer. */
enum class SiteDownloads { NONE, PERSONAL_REFERENCE }

/**
 * Websites with cinematic technique examples that EyeShot opens in its in-app browser.
 * The examples play in the site's own page; EyeShot doesn't copy, hotlink or re-host them.
 */
enum class ReferenceSite(
    val id: String,
    val displayName: String,
    val homeUrl: String,
    val host: String,
    val tagline: String,
    val about: String,
    val downloads: SiteDownloads,
    val usageNote: String,
) {
    EYECANNNDY(
        id = "eyecannndy", displayName = "EyeCannndy", homeUrl = "https://eyecannndy.com/", host = "eyecannndy.com",
        tagline = "5,000+ technique GIFs from films and music videos",
        about = "A community-built visual library of film techniques. Each clip credits its film and director.",
        downloads = SiteDownloads.NONE,
        usageNote = "Clips are excerpts from other people's films. Watch them on the site; EyeShot doesn't copy them.",
    ),
    MELIES(
        id = "melies", displayName = "Melies", homeUrl = "https://melies.co/cinematic-techniques", host = "melies.co",
        tagline = "424 techniques with definitions and examples",
        about = "A technique glossary from Melies, an AI filmmaking tool: camera movement, angles, framing, light and editing.",
        downloads = SiteDownloads.NONE,
        usageNote = "Browse only. EyeShot doesn't copy the site's examples.",
    ),
    FILMVIBES(
        id = "filmvibes", displayName = "Film Vibes", homeUrl = "https://filmvibes.io/", host = "filmvibes.io",
        tagline = "Search 4M+ film shots by movement, angle and time of day",
        about = "An AI search engine for film, commercial and music-video shots.",
        downloads = SiteDownloads.PERSONAL_REFERENCE,
        usageNote = "Film Vibes lets you download short clips for internal, non-public, non-commercial reference " +
            "(a few free downloads; more on paid plans). EyeShot can analyse a clip you download there, on this phone only.",
    );

    /** True for this site's own pages (including subdomains); other links open in the system browser. */
    fun owns(url: String): Boolean {
        val h = hostOf(url) ?: return false
        return h == host || h.endsWith(".$host")
    }

    companion object {
        fun byId(id: String?): ReferenceSite? = entries.firstOrNull { it.id == id }
        fun forUrl(url: String): ReferenceSite? = entries.firstOrNull { it.owns(url) }

        fun hostOf(url: String): String? =
            Regex("""^[a-zA-Z][a-zA-Z0-9+.-]*://([^/?#:]+)""").find(url.trim())?.groupValues?.get(1)?.lowercase()
    }
}

/** A page on a [ReferenceSite] that shows a technique. [specific] is false for a category or search page. */
data class SiteLink(val site: ReferenceSite, val url: String, val label: String, val specific: Boolean)

/** A library technique that a web page appears to show, with why EyeShot thinks so. */
data class TechniqueMatch(val techniqueId: String, val confidence: Float, val reason: String)

enum class GearFit(val label: String) {
    READY("Your camera can do this"),
    ADAPT("Possible with a workaround"),
    LIMITED("Your camera can't fully do this"),
}

/** How well a camera can recreate a technique, with concrete advice. */
data class GearAssessment(val fit: GearFit, val notes: List<String>)

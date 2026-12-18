package com.eyeshot.core.media

import java.net.URI

sealed interface UrlKind {
    /** A link that points straight at a video file we may download (with the user's consent). */
    data class DirectMedia(val url: String, val fileName: String) : UrlKind
    /** A social/streaming page. EyeShot does not scrape or bypass these platforms. */
    data class Platform(val url: String, val platform: String) : UrlKind
    data class Invalid(val reason: String) : UrlKind
}

object UrlClassifier {
    private val videoExtensions = setOf("mp4", "m4v", "mov", "webm", "mkv", "3gp")
    private val platforms = mapOf(
        "youtube.com" to "YouTube", "youtu.be" to "YouTube", "instagram.com" to "Instagram", "tiktok.com" to "TikTok",
        "vimeo.com" to "Vimeo", "facebook.com" to "Facebook", "fb.watch" to "Facebook", "x.com" to "X", "twitter.com" to "X",
        "pinterest.com" to "Pinterest", "snapchat.com" to "Snapchat", "dailymotion.com" to "Dailymotion",
    )

    fun classify(raw: String): UrlKind {
        val text = raw.trim()
        if (text.isEmpty()) return UrlKind.Invalid("Paste a link first.")
        val uri = runCatching { URI(if ("://" in text) text else "https://$text") }.getOrNull()
            ?: return UrlKind.Invalid("That doesn't look like a valid link.")
        val scheme = uri.scheme?.lowercase()
        if (scheme != "https" && scheme != "http") return UrlKind.Invalid("Only http(s) links are supported.")
        val host = uri.host?.lowercase()?.removePrefix("www.")?.removePrefix("m.") ?: return UrlKind.Invalid("The link has no host.")
        platforms.entries.firstOrNull { host == it.key || host.endsWith("." + it.key) }?.let {
            return UrlKind.Platform(uri.toString(), it.value)
        }
        val path = uri.path.orEmpty()
        val ext = path.substringAfterLast('.', "").lowercase()
        if (ext in videoExtensions) return UrlKind.DirectMedia(uri.toString(), path.substringAfterLast('/').ifBlank { "reference.$ext" })
        return UrlKind.Platform(uri.toString(), host)
    }
}

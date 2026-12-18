package com.eyeshot.core.media

import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test

class UrlClassifierTest {
    @Test fun `platform links are never treated as downloadable`() {
        for (u in listOf("https://www.youtube.com/watch?v=abc", "youtu.be/abc", "https://www.instagram.com/reel/xyz/", "https://vm.tiktok.com/abc", "https://vimeo.com/12345")) {
            assertTrue(u, UrlClassifier.classify(u) is UrlKind.Platform)
        }
        assertEquals("YouTube", (UrlClassifier.classify("https://m.youtube.com/shorts/x") as UrlKind.Platform).platform)
    }

    @Test fun `direct video files are recognised`() {
        val k = UrlClassifier.classify("https://example.com/media/clip.MP4?x=1")
        assertTrue(k is UrlKind.DirectMedia)
        assertEquals("clip.MP4", (k as UrlKind.DirectMedia).fileName)
    }

    @Test fun `invalid input is rejected`() {
        assertTrue(UrlClassifier.classify("") is UrlKind.Invalid)
        assertTrue(UrlClassifier.classify("ftp://example.com/a.mp4") is UrlKind.Invalid)
    }
}

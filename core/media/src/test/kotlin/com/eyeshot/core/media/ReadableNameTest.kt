package com.eyeshot.core.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class ReadableNameTest {
    private val when_ = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 18, 14, 6) }.time

    @Test fun `photo picker ids become a readable name`() {
        val name = VideoImporter.readableName("1185.mp4", "/picker/0/com.android.providers.media.photopicker/media/1185", when_)
        assertTrue(name, name.startsWith("Gallery video · 18 Dec"))
        assertTrue(name, name.endsWith("14:06"))
    }

    @Test fun `real file names are kept`() {
        assertEquals("beach_take3.mp4", VideoImporter.readableName("beach_take3.mp4", "/picker/0/x/media/12", when_))
        assertEquals("1185.mp4", VideoImporter.readableName("1185.mp4", "/document/primary:Movies/1185.mp4", when_))
    }
}

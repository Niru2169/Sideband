package com.sideband.app.domain.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeUrlParserTest {

    private val expected = "https://www.youtube.com/watch?v=dQw4w9WgXcQ"

    @Test
    fun parsesStandardAndVariantUrls() {
        assertEquals(expected, YouTubeUrlParser.normalize("https://www.youtube.com/watch?v=dQw4w9WgXcQ&si=abc123&t=42"))
        assertEquals(expected, YouTubeUrlParser.normalize("https://youtu.be/dQw4w9WgXcQ?si=xyz"))
        assertEquals(expected, YouTubeUrlParser.normalize("https://music.youtube.com/watch?v=dQw4w9WgXcQ&feature=share"))
        assertEquals(expected, YouTubeUrlParser.normalize("https://m.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals(expected, YouTubeUrlParser.normalize("https://www.youtube.com/shorts/dQw4w9WgXcQ?feature=share"))
    }

    @Test
    fun extractsUrlFromSharedText() {
        val shared = "Check this track out: https://youtu.be/dQw4w9WgXcQ?si=track123!"
        assertEquals(expected, YouTubeUrlParser.normalize(shared))
    }

    @Test
    fun rejectsInvalidOrNonYouTubeUrls() {
        assertNull(YouTubeUrlParser.normalize("https://example.com/watch?v=dQw4w9WgXcQ"))
        assertNull(YouTubeUrlParser.normalize("https://www.youtube.com/watch?v=short"))
        assertNull(YouTubeUrlParser.normalize("not a url at all"))
        assertNull(YouTubeUrlParser.normalize(""))
    }
}

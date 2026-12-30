package com.sideband.app.domain.util

import org.junit.Assert.assertEquals
import org.junit.Test

class FileNamesTest {

    @Test
    fun sanitizesIllegalCharactersAndFormatsNames() {
        val base = FileNames.defaultBaseName("Art:ist/Name?", "Song*<One>|\"Two\"")
        assertEquals("Art ist Name - Song One Two", base)
        assertEquals(
            "Art ist Name - Song One Two [Original].m4a",
            FileNames.originalFileName(base, "M4A"),
        )
        assertEquals(
            "Art ist Name - Song One Two [L-R Mono].wav",
            FileNames.lrMonoFileName(base, ".wav"),
        )
    }

    @Test
    fun capsBaseLengthAndHandlesBlank() {
        val long = "a".repeat(200)
        assertEquals(120, FileNames.sanitize(long).length)
        assertEquals("Sideband Track", FileNames.sanitize("///:::*"))
    }
}

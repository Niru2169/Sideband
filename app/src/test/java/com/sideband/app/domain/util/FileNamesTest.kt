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

    @Test
    fun formatsAsHeardFileNameAndOmitsNeutralParts() {
        val neutral = FileNames.asHeardDescriptor(speed = 1.0f, semitones = 0, cents = 0, mixLabel = null)
        assertEquals("", neutral)
        assertEquals(
            "My Track [As heard].wav",
            FileNames.asHeardFileName("My Track", "wav", neutral),
        )

        val active = FileNames.asHeardDescriptor(speed = 0.75f, semitones = 2, cents = 0, mixLabel = "L-R")
        assertEquals("L-R 0.75x +2st", active)
        assertEquals(
            "My Track [As heard L-R 0.75x +2st].mp3",
            FileNames.asHeardFileName("My Track", "mp3", active),
        )
    }
}

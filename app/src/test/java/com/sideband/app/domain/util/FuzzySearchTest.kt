package com.sideband.app.domain.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FuzzySearchTest {

    @Test
    fun matchesExactSubstringWithHighScore() {
        val exact = FuzzySearch.score("amoled", "General", "AMOLED Dark", "black")
        val sub = FuzzySearch.score("oled", "General", "AMOLED Dark")
        assertTrue(exact > sub)
        assertTrue(sub > 0)
    }

    @Test
    fun matchesOrderedSubsequenceQueries() {
        assertTrue(FuzzySearch.matches("amld", "AMOLED Dark"))
        assertTrue(FuzzySearch.matches("rwnd", "Rewind on resume"))
        assertTrue(FuzzySearch.matches("hcnt", "High Contrast"))
    }

    @Test
    fun toleratesSingleCharacterTypos() {
        assertTrue(FuzzySearch.matches("pianno", "Piano reference pitch"))
        assertTrue(FuzzySearch.matches("wavform", "Waveform view"))
    }

    @Test
    fun returnsZeroForNonMatches() {
        assertEquals(0, FuzzySearch.score("zzzzq", "Search", "Player", "General"))
        assertFalse(FuzzySearch.matches("spotify", "AMOLED Dark", "Clear cache"))
    }
}

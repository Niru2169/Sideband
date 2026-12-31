package com.sideband.app.domain.util

import kotlin.math.abs

/**
 * Lightweight case-insensitive fuzzy matcher for filtering Settings items.
 *
 * Combines:
 * - Exact substring match (highest score)
 * - Word-boundary prefix match
 * - Ordered subsequence match (e.g., `"amld"` -> `"AMOLED Dark"`, `"rwnd"` -> `"Rewind on resume"`)
 * - 1-edit Levenshtein distance match on tokens of length >= 3 (e.g., `"pianno"` -> `"piano"`)
 */
object FuzzySearch {

    private val TOKEN_SPLIT = Regex("""[\s\-_/&,.:;()]+""")

    fun score(query: String, vararg fields: String): Int {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return 1

        var best = 0
        for (raw in fields) {
            val field = raw.trim().lowercase()
            if (field.isEmpty()) continue
            val s = scoreField(q, field)
            if (s > best) best = s
        }
        return best
    }

    fun matches(query: String, vararg fields: String): Boolean {
        return query.isBlank() || score(query, *fields) > 0
    }

    private fun scoreField(q: String, field: String): Int {
        if (field == q) return 120

        val subIdx = field.indexOf(q)
        if (subIdx >= 0) {
            val atWordStart = subIdx == 0 || !field[subIdx - 1].isLetterOrDigit()
            return if (atWordStart) 100 else 80
        }

        val tokens = field.split(TOKEN_SPLIT).filter { it.isNotEmpty() }

        // Word-boundary prefix on any query token
        val queryTokens = q.split(TOKEN_SPLIT).filter { it.isNotEmpty() }
        if (queryTokens.size > 1) {
            val allMatch = queryTokens.all { qt -> scoreSingleToken(qt, field, tokens) > 0 }
            if (allMatch) return 65
        }

        return scoreSingleToken(q, field, tokens)
    }

    private fun scoreSingleToken(q: String, field: String, tokens: List<String>): Int {
        val subIdx = field.indexOf(q)
        if (subIdx >= 0) {
            val atWordStart = subIdx == 0 || !field[subIdx - 1].isLetterOrDigit()
            return if (atWordStart) 75 else 60
        }

        // Ordered subsequence match across the field or any token
        val bestTokenSub = tokens.maxOfOrNull { subsequenceScore(q, it) } ?: 0
        if (bestTokenSub > 0) return bestTokenSub

        val fieldSub = subsequenceScore(q, field.replace(" ", ""))
        if (fieldSub > 0) return fieldSub

        // 1-edit Levenshtein typo tolerance on tokens of length >= 3
        if (q.length >= 3) {
            for (token in tokens) {
                if (token.length < 3) continue
                if (isWithinOneEdit(q, token)) return 45
                // Also allow matching a prefix of a longer word with 1 edit (e.g. "pianno" vs "piano")
                if (token.length > q.length && isWithinOneEdit(q, token.substring(0, q.length))) {
                    return 40
                }
            }
        }

        return 0
    }

    private fun subsequenceScore(needle: String, haystack: String): Int {
        if (needle.length < 2 || needle.length > haystack.length) return 0
        var ni = 0
        var firstIdx = -1
        var lastIdx = -1
        var consecutive = 0
        var prevMatchIdx = -2
        for (hi in haystack.indices) {
            if (haystack[hi] == needle[ni]) {
                if (firstIdx == -1) firstIdx = hi
                if (hi == prevMatchIdx + 1) consecutive++
                prevMatchIdx = hi
                lastIdx = hi
                ni++
                if (ni == needle.length) break
            }
        }
        if (ni < needle.length) return 0
        val span = (lastIdx - firstIdx + 1).coerceAtLeast(1)
        val densityBonus = (needle.length * 10) / span
        val startBonus = if (firstIdx == 0) 10 else 0
        return (20 + densityBonus + consecutive * 4 + startBonus).coerceAtMost(58)
    }

    internal fun isWithinOneEdit(a: String, b: String): Boolean {
        val lenDiff = abs(a.length - b.length)
        if (lenDiff > 1) return false
        var i = 0
        var j = 0
        var edits = 0
        while (i < a.length && j < b.length) {
            if (a[i] == b[j]) {
                i++
                j++
            } else {
                edits++
                if (edits > 1) return false
                when {
                    a.length > b.length -> i++
                    b.length > a.length -> j++
                    else -> {
                        i++
                        j++
                    }
                }
            }
        }
        if (i < a.length || j < b.length) edits++
        return edits <= 1
    }
}

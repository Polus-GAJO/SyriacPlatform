package org.syriacplatform.search.presentation

import org.syriacplatform.search.engine.PreparedLinearSearchEngine
import org.syriacplatform.search.models.*
import org.syriacplatform.search.normalization.TextNormalizer

/** UTF-16 offsets, end exclusive, suitable for annotated text. */
data class SearchHighlightRange(val start: Int, val endExclusive: Int)

/** On-demand mapping; never modifies original text or the prepared corpus. */
class SearchMatchHighlighter {
    private val engine = PreparedLinearSearchEngine()

    fun ranges(original: String, language: String, query: SearchQuery): List<SearchHighlightRange> {
        val normalized = TextNormalizer.normalize(original, language, query.precision)
        val needle = TextNormalizer.normalize(query.text, language, query.precision)
        if (needle.isBlank() || !engine.matchesText(normalized, needle, query.matchMode)) return emptyList()

        // Normalize base-plus-mark clusters, retaining their original boundaries.
        // Verify the reconstructed text against the authoritative whole-string normalization.
        val starts = mutableListOf<Int>()
        val ends = mutableListOf<Int>()
        val reconstructed = StringBuilder()
        var pendingStart = -1
        var pendingEnd = -1
        var pos = 0
        while (pos < original.length) {
            val start = pos
            pos += if (original[pos].isHighSurrogate() && pos + 1 < original.length &&
                original[pos + 1].isLowSurrogate()) 2 else 1
            while (pos < original.length && original[pos].category in markCategories) pos++
            val cluster = original.substring(start, pos)
            val part = TextNormalizer.normalize(cluster, language, query.precision)
            if (part.isEmpty()) {
                // A sentinel distinguishes removed marks/joiners from word separators.
                val probe = TextNormalizer.normalize("a" + cluster + "a", language, query.precision)
                if (probe == "a a" && reconstructed.isNotEmpty()) {
                    if (pendingStart < 0) pendingStart = start
                    pendingEnd = pos
                }
                continue
            }
            if (pendingStart >= 0) {
                reconstructed.append(' ')
                starts.add(pendingStart)
                ends.add(pendingEnd)
                pendingStart = -1
            }
            reconstructed.append(part)
            repeat(part.length) {
                starts.add(start)
                ends.add(pos)
            }
        }
        // Context-sensitive casing or unusual Unicode composition may defeat
        // cluster mapping. Never emit inaccurate offsets in that case.
        if (reconstructed.toString() != normalized) return emptyList()

        val terms = if (query.matchMode == SearchMatchMode.ALL_WORDS) needle.split(' ').distinct()
            else listOf(needle)
        val found = mutableListOf<SearchHighlightRange>()
        for (term in terms) {
            var from = 0
            while (from <= normalized.length - term.length) {
                val at = normalized.indexOf(term, from)
                if (at < 0) break
                val end = at + term.length
                if (query.matchMode == SearchMatchMode.SUBSTRING ||
                    ((at == 0 || !engine.isWordChar(normalized[at - 1])) &&
                        (end == normalized.length || !engine.isWordChar(normalized[end])))) {
                    found.add(SearchHighlightRange(starts[at], ends[end - 1]))
                }
                from = at + 1
            }
        }
        val merged = mutableListOf<SearchHighlightRange>()
        for (range in found.sortedBy { it.start }) {
            val last = merged.lastOrNull()
            if (last != null && range.start < last.endExclusive) {
                merged[merged.lastIndex] = last.copy(endExclusive = maxOf(last.endExclusive, range.endExclusive))
            } else merged.add(range)
        }
        return merged
    }

    private val markCategories = setOf(
        CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK,
        CharCategory.ENCLOSING_MARK
    )
}

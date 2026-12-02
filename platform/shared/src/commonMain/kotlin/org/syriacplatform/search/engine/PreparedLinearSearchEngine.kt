package org.syriacplatform.search.engine

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.syriacplatform.search.corpus.PreparedSearchCorpus
import org.syriacplatform.search.models.*
import org.syriacplatform.search.normalization.TextNormalizer

/** Lexical matching only. Context expansion and pagination belong to the service. */
class PreparedLinearSearchEngine {
    suspend fun findMatches(corpus: PreparedSearchCorpus, query: SearchQuery): List<SearchMatch> {
        require(corpus.precision == query.precision)
        val context = currentCoroutineContext()
        val languages = query.languages.map { languageTag(it) }.toSet()
        val preparedQueries = mutableMapOf<String, String>()
        val matches = linkedSetOf<SearchMatch>()
        for (document in corpus.documents) {
            context.ensureActive()
            val match = document.match
            if (match.field !in query.fields) continue
            val tag = languageTag(match.language)
            if (languages.isNotEmpty() && tag !in languages &&
                tag.substringBefore('-') !in languages) continue
            val needle = preparedQueries.getOrPut(tag) {
                TextNormalizer.normalize(query.text, tag, query.precision)
            }
            if (needle.isBlank()) continue
            if (matchesText(document.normalizedText, needle, query.matchMode)) matches.add(match)
        }
        return matches.toList()
    }

    private fun languageTag(value: String) = value.trim().lowercase().replace('_', '-')

    internal fun matchesText(text: String, query: String, mode: SearchMatchMode): Boolean =
        when (mode) {
            SearchMatchMode.SUBSTRING -> text.contains(query)
            SearchMatchMode.WHOLE_WORD -> !query.contains(' ') && boundedContains(text, query)
            SearchMatchMode.PHRASE -> boundedContains(text, query)
            SearchMatchMode.ALL_WORDS -> query.split(' ').all { boundedContains(text, it) }
        }

    internal fun isWordChar(ch: Char): Boolean = ch.isLetterOrDigit() ||
        ch.category == CharCategory.NON_SPACING_MARK ||
        ch.category == CharCategory.COMBINING_SPACING_MARK ||
        ch.category == CharCategory.ENCLOSING_MARK

    private fun boundedContains(text: String, needle: String): Boolean {
        var start = 0
        while (start <= text.length - needle.length) {
            val index = text.indexOf(needle, start)
            if (index < 0) return false
            val end = index + needle.length
            if ((index == 0 || !isWordChar(text[index - 1])) &&
                (end == text.length || !isWordChar(text[end]))) return true
            start = index + 1
        }
        return false
    }
}

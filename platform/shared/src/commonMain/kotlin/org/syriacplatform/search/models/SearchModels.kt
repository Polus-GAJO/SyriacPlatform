package org.syriacplatform.search.models

import org.syriacplatform.common.types.TextId
import org.syriacplatform.common.types.PetgomoId
import org.syriacplatform.common.types.QoloId
import org.syriacplatform.common.types.MelodyId
import org.syriacplatform.common.types.LiturgicalItemId
import org.syriacplatform.common.types.PrayerSequenceId
import org.syriacplatform.common.types.TextOccurrenceId

enum class SearchMatchMode {
    WHOLE_WORD, SUBSTRING, PHRASE, ALL_WORDS
}

enum class SearchPrecision { NORMAL, PRECISE }

enum class SearchResultMode { CANONICAL, LITURGICAL }

enum class SearchField { TEXT, PETGOMO, QOLO_NAME, MELODY_NAME, LOCATION_TITLE }

/** Language tags are open-ended; empty languages means all available languages. */
data class SearchQuery(
    val text: String,
    val languages: Set<String> = emptySet(),
    val fields: Set<SearchField> = SearchField.entries.toSet(),
    val matchMode: SearchMatchMode = SearchMatchMode.PHRASE,
    val precision: SearchPrecision = SearchPrecision.NORMAL,
    val resultMode: SearchResultMode = SearchResultMode.LITURGICAL,
    val offset: Int = 0,
    val limit: Int = 50
) {
    init {
        require(offset >= 0)
        require(limit in 1..200)
    }
}

/** Typed identity of the matched content, independent of display strings. */
sealed interface SearchContentRef {
    data class Text(val id: TextId) : SearchContentRef
    data class Petgomo(val id: PetgomoId) : SearchContentRef
    data class Qolo(val id: QoloId) : SearchContentRef
    data class Melody(val id: MelodyId) : SearchContentRef
    data class Location(val itemId: LiturgicalItemId) : SearchContentRef
}

/** Positions are zero-based and distinguish repeated uses of the same IDs. */
data class SearchLiturgicalContext(
    val sequenceId: PrayerSequenceId,
    val itemId: LiturgicalItemId,
    val itemPosition: Int,
    val occurrenceId: TextOccurrenceId? = null,
    val versePosition: Int? = null
) {
    init {
        require(itemPosition >= 0)
        require(versePosition == null || versePosition >= 0)
        require(occurrenceId == null || versePosition != null)
    }
}

/** A match references original content; it does not copy the original text. */
data class SearchMatch(
    val content: SearchContentRef,
    val field: SearchField,
    val language: String
)

data class SearchHit(
    val match: SearchMatch,
    val context: SearchLiturgicalContext? = null,
    val matchedLanguages: Set<String> = setOf(match.language),
    val equivalentNameMatches: List<SearchMatch> = emptyList()
)

data class SearchPage(
    val hits: List<SearchHit>,
    val nextOffset: Int? = null
)

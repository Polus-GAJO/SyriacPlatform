package org.syriacplatform.search.presentation

import org.syriacplatform.search.models.SearchHit

data class SearchDisplayText(
    val language: String,
    val text: String,
    val highlights: List<SearchHighlightRange> = emptyList()
)

data class SearchContextLabels(
    val prayerName: String?,
    val locationTitle: String?,
    val qoloName: String?,
    val melodyName: String?
)

data class SearchResultPresentation(
    val hit: SearchHit,
    val originalText: String,
    val matchedTexts: List<SearchDisplayText>,
    val labels: SearchContextLabels?
)

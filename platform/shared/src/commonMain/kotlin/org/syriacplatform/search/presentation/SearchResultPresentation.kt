package org.syriacplatform.search.presentation

import org.syriacplatform.common.types.OccasionId
import org.syriacplatform.search.models.SearchHit
import org.syriacplatform.search.navigation.SearchNavigationTarget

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

/** Identity of one admitted immutable package; absent in single-package search. */
data class OccasionSearchScope(
    val packageId: String,
    val contentVersion: String,
    val occasionId: OccasionId,
    val occasionName: String,
    val libraryRevision: Long
)

data class SearchResultPresentation(
    val hit: SearchHit,
    val originalText: String,
    val matchedTexts: List<SearchDisplayText>,
    val labels: SearchContextLabels?,
    val navigationTarget: SearchNavigationTarget? = null,
    val canonicalUses: List<SearchResultPresentation> = emptyList(),
    val dayName: String? = null,
    val occasionScope: OccasionSearchScope? = null
)

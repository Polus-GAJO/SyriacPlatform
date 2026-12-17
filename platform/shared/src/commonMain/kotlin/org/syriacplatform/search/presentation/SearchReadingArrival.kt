package org.syriacplatform.search.presentation

import org.syriacplatform.search.models.SearchField
import org.syriacplatform.search.models.SearchLiturgicalContext
import org.syriacplatform.search.models.SearchQuery

/** Initial anchor and highlight information for the existing shared reader. */
data class SearchReadingArrival(
    val context: SearchLiturgicalContext,
    val query: SearchQuery,
    val field: SearchField,
    val translationTag: String?
)

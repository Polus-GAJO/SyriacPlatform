package org.syriacplatform.search.presentation

import org.syriacplatform.content.runtime.ResolvedLiturgicalItemTarget
import org.syriacplatform.navigation.AppDestination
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

fun searchReadingDestination(target: ResolvedLiturgicalItemTarget): AppDestination =
    when (target) {
        is ResolvedLiturgicalItemTarget.Text,
        is ResolvedLiturgicalItemTarget.UnresolvedQolo -> AppDestination.PRAYER_DETAILS
        else -> AppDestination.HYMN_DETAILS
    }

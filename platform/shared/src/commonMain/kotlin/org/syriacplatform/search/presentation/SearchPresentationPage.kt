package org.syriacplatform.search.presentation

import org.syriacplatform.common.result.Result
import org.syriacplatform.search.models.SearchQuery

data class SearchPresentationPage(
    val results: List<SearchResultPresentation>,
    val nextOffset: Int?
)

fun interface SearchPresentationSource {
    suspend fun search(query: SearchQuery): Result<SearchPresentationPage>
}

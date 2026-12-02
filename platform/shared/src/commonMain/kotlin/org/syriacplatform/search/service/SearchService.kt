package org.syriacplatform.search.service

import org.syriacplatform.search.models.SearchPage
import org.syriacplatform.search.models.SearchQuery

interface SearchService {
    suspend fun search(query: SearchQuery): SearchPage
    suspend fun clearPreparedContent()
}

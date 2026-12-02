package org.syriacplatform.search.service

import org.syriacplatform.common.result.Result
import org.syriacplatform.kernel.PlatformService
import org.syriacplatform.search.models.SearchPage
import org.syriacplatform.search.models.SearchQuery

import org.syriacplatform.search.presentation.SearchPresentationPage

interface PlatformSearchService : PlatformService {
    suspend fun search(query: SearchQuery): Result<SearchPage>
    suspend fun searchPresentation(query: SearchQuery): Result<SearchPresentationPage>
    suspend fun clearPreparedContent()
}

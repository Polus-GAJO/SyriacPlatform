package org.syriacplatform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import org.syriacplatform.audio.contracts.AudioService
import org.syriacplatform.audio.PerformanceTextOccurrencePlaybackController
import org.syriacplatform.common.types.LiturgicalItemId
import org.syriacplatform.common.types.QintoId
import org.syriacplatform.content.repository.ContentRepository
import org.syriacplatform.content.repository.ApplicationPackageContentRepository
import org.syriacplatform.content.services.DefaultContentService
import org.syriacplatform.packageformat.loading.ApplicationPackageLoader
import org.syriacplatform.packageformat.loading.PackageSource
import org.syriacplatform.packagevalidation.compatibility.CoreCompatibilityDefaults
import org.syriacplatform.user.services.DefaultPreferencesService
import org.syriacplatform.user.storage.InMemoryUserPreferencesStore

/**
 * Shhimo adapter: provides the existing hymn UI with package-backed content.
 * Does not depend on the Occasion navigation or PlatformContext.
 */
@Composable
fun ShhimoHymnDetails(
    source: PackageSource,
    audioService: AudioService,
    itemId: Long,
    notationOpen: Boolean,
    notationPage: Int,
    onNotationChanged: (Boolean, Int) -> Unit,
    onBack: () -> Unit,
    onNextItem: (() -> Unit)? = null,
    weeklyQintoId: Long = 1L,
    onPreviousItem: (() -> Unit)? = null,
    sharedRepository: ApplicationPackageContentRepository? = null,
    onSearch: (() -> Unit)? = null,
    favoriteControl: @Composable () -> Unit = {},
    searchContext: org.syriacplatform.search.models.SearchLiturgicalContext? = null,
    searchQuery: org.syriacplatform.search.models.SearchQuery? = null,
    searchField: org.syriacplatform.search.models.SearchField? = null,
    searchTranslationTag: String? = null,
    searchArrival: Int = 0
) {
    val repository = remember(source, sharedRepository) {
        sharedRepository ?: ApplicationPackageContentRepository(ApplicationPackageLoader(source), CoreCompatibilityDefaults.CURRENT)
    }
    val services = remember(repository, audioService, weeklyQintoId) {
        val selectedQinto = QintoId(weeklyQintoId)
        val scopedRepository = object : ContentRepository by repository {
            override suspend fun loadLiturgicalItem(id: LiturgicalItemId) =
                repository.loadLiturgicalItemForQinto(id, selectedQinto)
            override suspend fun loadPerformanceMedia(liturgicalItemId: LiturgicalItemId) =
                repository.loadPerformanceMediaForQinto(liturgicalItemId, selectedQinto)
        }
        val contentService = DefaultContentService(scopedRepository).also { it.initialize() }
        val preferencesService = DefaultPreferencesService(
            InMemoryUserPreferencesStore()
        ).also { it.initialize() }
        object : HymnDetailsServices {
            override val content = contentService
            override val preferences = preferencesService
            override val performanceTextPlayback = PerformanceTextOccurrencePlaybackController(contentService, audioService)
            override val loadNotationBytes: (suspend (String) -> ByteArray?) = { path -> source.readBytesOrNull(path) }
        }
    }
    HymnDetailsScreen(
        services = services,
        audioService = audioService,
        liturgicalItemId = LiturgicalItemId(itemId),
        notationOpen = notationOpen,
        notationPage = notationPage,
        onNotationChanged = onNotationChanged,
        onBack = onBack,
        onNextItem = onNextItem,
        onPreviousItem = onPreviousItem,
        onSearch = onSearch,
        favoriteControl = favoriteControl,
        searchContext = searchContext,
        searchQuery = searchQuery,
        searchField = searchField,
        searchTranslationTag = searchTranslationTag,
        searchArrival = searchArrival
    )
}

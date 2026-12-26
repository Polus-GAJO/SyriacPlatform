package org.syriacplatform

import android.content.Context
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.syriacplatform.audio.android.AndroidAudioPlayerBackend
import org.syriacplatform.audio.contracts.MediaResourceResolver
import org.syriacplatform.bootstrap.PlatformBootstrap
import org.syriacplatform.bootstrap.PlatformDependencies
import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.OccasionId
import org.syriacplatform.content.library.InstalledOccasionRecord
import org.syriacplatform.content.library.LocalOccasionLibrary
import org.syriacplatform.content.library.OccasionLibraryEntry
import org.syriacplatform.content.library.OccasionPackageSession
import org.syriacplatform.content.library.OccasionReaderMediaLease
import org.syriacplatform.content.library.AndroidOccasionCommerceReaderHost
import org.syriacplatform.content.library.OccasionCatalogRow
import org.syriacplatform.content.library.OccasionLibraryManager
import org.syriacplatform.content.library.OccasionPackageRevision
import org.syriacplatform.context.PlatformContext
import org.syriacplatform.navigation.AppDestination
import org.syriacplatform.navigation.AppSessionState
import org.syriacplatform.presentation.library.OccasionLibraryPreviewHome
import org.syriacplatform.presentation.library.OccasionLibraryManagementDialog
import org.syriacplatform.presentation.library.OccasionLibraryPresentationTheme
import org.syriacplatform.presentation.library.OccasionLibrarySearchOverlay
import org.syriacplatform.presentation.search.SearchNavigationFailure
import org.syriacplatform.presentation.favorites.FavoritesDialog
import org.syriacplatform.presentation.favorites.FavoritesErrorDialog
import org.syriacplatform.presentation.favorites.UserServiceMenu
import org.syriacplatform.presentation.favorites.UserSettingsErrorDialog
import org.syriacplatform.presentation.shhimo.UserReadingSettingsDialog
import org.syriacplatform.search.navigation.SearchOccasionPath
import org.syriacplatform.search.presentation.SearchReadingArrival
import org.syriacplatform.search.presentation.SearchResultPresentation
import org.syriacplatform.search.service.OccasionLibrarySearchSource
import org.syriacplatform.search.session.SearchSessionController
import org.syriacplatform.presentation.theme.LandscapeFontScale
import org.syriacplatform.user.storage.AndroidUserPreferencesStore
import org.syriacplatform.user.storage.AndroidFavoritesPersistence
import org.syriacplatform.user.storage.JsonFavoritesStore
import org.syriacplatform.user.contracts.FavoritesService
import org.syriacplatform.user.services.DefaultFavoritesService
import org.syriacplatform.user.models.FavoriteEntry
import org.syriacplatform.user.models.UserPreferences
import org.syriacplatform.user.navigation.OccasionLibraryFavoriteNavigator
import org.syriacplatform.user.navigation.OccasionLibraryFavoritesPresentation

internal class LibraryPreviewReader(
    val session: OccasionPackageSession,
    val platform: PlatformContext,
    var snapshot: AppSessionState,
    private val mediaLease: OccasionReaderMediaLease,
    var searchArrival: SearchReadingArrival? = null
) {
    val notationBytes: suspend (String) -> ByteArray? = { path ->
        if (!mediaLease.isActive) null else {
            val bytes = session.readDeclaredMediaPath(path)
            if (mediaLease.isActive) bytes else null
        }
    }

    fun retireMedia() = mediaLease.retire()
}

internal data class LibraryPreviewState(
    val loading: Boolean = true,
    val opening: Boolean = false,
    val entries: List<OccasionLibraryEntry> = emptyList(),
    val errors: List<String> = emptyList(),
    val reader: LibraryPreviewReader? = null,
    val searchOpen: Boolean = false,
    val searchFailed: Boolean = false,
    val favoritesOpen: Boolean = false,
    val favoritesPresentation: OccasionLibraryFavoritesPresentation? = null,
    val favoritesFailed: Boolean = false,
    val settingsSaving: Boolean = false,
    val settingsFailed: Boolean = false,
    val managementEnabled: Boolean = false,
    val managementOpen: Boolean = false,
    val catalogRows: List<OccasionCatalogRow> = emptyList(),
    val installing: OccasionPackageRevision? = null,
    val replacing: Boolean = false,
    val removing: Boolean = false,
    val managementError: String? = null,
    val remoteManagement: Boolean = false,
    val downloadProgress: Float? = null
)

/** Debug sandbox binds the shared manager and the existing installed-media resolver. */
internal class PreviewRemoteManagement(
    val manager: OccasionLibraryManager,
    val resolverFor: (InstalledOccasionRecord) -> (OccasionPackageSession) -> MediaResourceResolver,
    val onResult: suspend (OccasionPackageRevision, InstalledOccasionRecord?, Boolean, Result<InstalledOccasionRecord>) -> Unit
)

/**
 * Device smoke-test coordinator: one active PlatformContext/audio backend at a time.
 * The registry and reader survive configuration changes with this ViewModel.
 * Process death deliberately returns to the library index in this milestone.
 */
internal class OccasionLibraryPreviewModel : ViewModel() {
    private var library = LocalOccasionLibrary()
    private var favoriteNavigator = OccasionLibraryFavoriteNavigator(library)
    var commerceHost: AndroidOccasionCommerceReaderHost? = null
        private set
    lateinit var favorites: FavoritesService
        private set
    private val mutableState = MutableStateFlow(LibraryPreviewState())
    val state = mutableState.asStateFlow()
    private val mediaResolvers = mutableMapOf<OccasionId, (OccasionPackageSession) -> MediaResourceResolver>()
    private lateinit var context: Context
    private lateinit var preferencesStore: AndroidUserPreferencesStore
    val preferences get() = preferencesStore.preferences
    private var started = false
    private var searchSource: OccasionLibrarySearchSource? = null
    private var management: OccasionLibraryManager? = null
    private var resolverFor: ((InstalledOccasionRecord) -> (OccasionPackageSession) -> MediaResourceResolver)? = null
    private var remote: PreviewRemoteManagement? = null
    var searchController: SearchSessionController? = null
        private set

    fun start(
        appContext: Context,
        commerceBinding: AndroidOccasionCommerceReaderHost? = null,
        remoteOverride: (suspend (
            LocalOccasionLibrary,
            MutableMap<OccasionId, (OccasionPackageSession) -> MediaResourceResolver>,
            MutableList<String>,
            (Float?) -> Unit
        ) -> PreviewRemoteManagement)? = null
    ) {
        if (started) return
        require(commerceBinding == null || remoteOverride == null)
        started = true
        commerceHost = commerceBinding
        if (commerceBinding != null) {
            // Use the guarded owner itself, never copy its sessions into an
            // ordinary preview library. Search, home and favorites share it.
            library = commerceBinding.library
            favoriteNavigator = OccasionLibraryFavoriteNavigator(library)
        }
        context = appContext.applicationContext
        preferencesStore = AndroidUserPreferencesStore(context)
        // Same existing Occasions file. One owner for the entire retained library.
        favorites = DefaultFavoritesService(JsonFavoritesStore(AndroidFavoritesPersistence(context)))
        viewModelScope.launch {
            val errors = mutableListOf<String>()
            val managementEnabled = commerceBinding != null || remoteOverride != null ||
                AndroidDurableOccasionPreview.managementEnabled(context)
            var rows: List<OccasionCatalogRow> = emptyList()
            var managementError: String? = null
            try {
                if (commerceBinding != null) {
                    // The authenticated owner already restored its registry.
                    // No bundled/default package and no second admission.
                    check(library === commerceBinding.library)
                } else if (remoteOverride != null) {
                    val binding = withContext(Dispatchers.IO) {
                        remoteOverride(library, mediaResolvers, errors) { progress ->
                            mutableState.update { current ->
                                if (current.installing != null && !current.removing)
                                    current.copy(downloadProgress = progress) else current
                            }
                        }
                    }
                    remote = binding
                    management = binding.manager
                    resolverFor = binding.resolverFor
                    rows = binding.manager.rows()
                } else {
                    val ids = withContext(Dispatchers.IO) {
                        context.assets.open(CATALOG).bufferedReader(Charsets.UTF_8).use { reader ->
                            reader.readLines().filter { it.isNotBlank() }.map { line ->
                                val id = line.trim().toLongOrNull()
                                require(id != null && id > 0L) { "Invalid Occasion ID in preview catalog." }
                                OccasionId(id)
                            }.also { require(it.isNotEmpty() && it.distinct().size == it.size) {
                                "Empty or duplicate preview catalog."
                            } }
                        }
                    }
                    if (AndroidDurableOccasionPreview.enabled(context)) {
                        val adapter = AndroidDurableOccasionPreview.get(context)
                        resolverFor = adapter::resolverFor
                        if (managementEnabled) {
                            val manager = withContext(Dispatchers.Default) { adapter.manager(ids, library, errors) }
                            management = manager
                            val restored = withContext(Dispatchers.Default) { manager.restore() }
                            for ((record, result) in restored) {
                                when (result) {
                                    is Result.Success -> {
                                        mediaResolvers[OccasionId(record.revision.occasionId)] = adapter.resolverFor(record)
                                        android.util.Log.i("OccasionDurablePreview",
                                            "MANAGEMENT RESTORED: OccN=${record.revision.occasionId}; token=${record.rootToken}")
                                    }
                                    is Result.Failure -> errors += "Occasion ${record.revision.occasionId}: ${result.error.message ?: result.error.code}"
                                }
                            }
                            rows = manager.rows()
                        } else withContext(Dispatchers.Default) {
                            adapter.restore(ids, library, mediaResolvers, errors)
                        }
                    } else for (id in ids) {
                        val source = AndroidLibraryPreviewPackageSource(context, id)
                        val result = withContext(Dispatchers.Default) {
                            library.admit("org.syriacplatform.preview.occasion${id.value}", id, source)
                        }
                        when (result) {
                            is Result.Success -> mediaResolvers[id] = source::mediaResolver
                            is Result.Failure -> errors += "Occasion ${id.value}: ${result.error.message ?: result.error.code}"
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val message = if (commerceBinding != null) "Commerce library verification failed."
                    else if (remoteOverride != null) "R2 sandbox: library verification or restoration failed."
                    else error.message ?: "Unable to load preview."
                errors += "Library: $message"
                if (managementEnabled) managementError = message
            }
            val entries = library.entries()
            refreshSearch(errors)
            mutableState.value = LibraryPreviewState(loading = false, entries = entries, errors = errors,
                managementEnabled = managementEnabled, catalogRows = rows, managementError = managementError,
                remoteManagement = commerceBinding != null || remoteOverride != null)
        }
    }

    /** Membership is immutable for each search owner; retire it before installing a new session. */
    private fun closeSearch() {
        searchController?.close()
        searchController = null
        searchSource?.close()
        searchSource = null
    }

    private suspend fun refreshSearch(errors: MutableList<String>) {
        closeSearch()
        if (library.entries().isEmpty()) return
        try {
            val source = OccasionLibrarySearchSource.create(library)
            searchSource = source
            searchController = SearchSessionController(source, viewModelScope)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            closeSearch()
            errors += "Search: ${error.message ?: "Unable to initialize."}"
        }
    }

    fun showManagement() {
        val current = mutableState.value
        if (!current.managementEnabled || current.loading || current.opening ||
            current.reader != null || current.searchOpen || current.favoritesOpen) return
        if (commerceHost != null) {
            closeSearch()
            mutableState.value = current.copy(managementOpen = true, entries = emptyList(),
                favoritesPresentation = null)
        } else mutableState.value = current.copy(managementOpen = true)
    }

    /** Called by the shared management UI before every potentially mutating
     * operation. The real reader must be closed, not merely visually hidden. */
    suspend fun retireCommerceContentLeases() {
        val current = mutableState.value
        check(commerceHost != null && current.managementOpen && current.reader == null &&
            !current.searchOpen && !current.favoritesOpen && !current.opening)
        closeSearch()
        mutableState.value = current.copy(entries = emptyList(), favoritesPresentation = null)
    }

    fun dismissManagement() {
        val current = mutableState.value
        if (commerceHost == null) {
            if (current.installing == null) mutableState.value = current.copy(managementOpen = false)
            return
        }
        if (!current.managementOpen || current.opening) return
        mutableState.value = current.copy(managementOpen = false, opening = true, entries = emptyList())
        viewModelScope.launch {
            val errors = current.errors.toMutableList()
            try {
                val entries = requireNotNull(commerceHost).refreshedEntries()
                refreshSearch(errors)
                mutableState.value = mutableState.value.copy(entries = entries, opening = false, errors = errors)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                closeSearch()
                mutableState.value = mutableState.value.copy(entries = emptyList(), opening = false,
                    errors = errors + "Commerce library could not be refreshed.")
            }
        }
    }

    fun addOccasion(revision: OccasionPackageRevision) = changeOccasion(revision, null)

    fun replaceOccasion(previous: InstalledOccasionRecord, revision: OccasionPackageRevision) =
        changeOccasion(revision, previous)

    fun removeOccasion(previous: InstalledOccasionRecord) =
        changeOccasion(previous.revision, previous, remove = true)

    private fun changeOccasion(
        revision: OccasionPackageRevision, previous: InstalledOccasionRecord?, remove: Boolean = false
    ) {
        val current = mutableState.value
        val manager = management ?: return
        val resolve = resolverFor ?: return
        val remoteBinding = remote
        if (!current.managementOpen || current.loading || current.opening || current.reader != null ||
            current.searchOpen || current.favoritesOpen || current.installing != null) return
        mutableState.value = current.copy(installing = revision, replacing = previous != null && !remove,
            removing = remove, opening = true, managementError = null,
            downloadProgress = if (remoteBinding != null && !remove) 0f else null)
        closeSearch()
        viewModelScope.launch {
            val errors = current.errors.toMutableList()
            var failure: String? = null
            var rows = current.catalogRows
            try {
                val result = withContext(Dispatchers.Default) {
                    when {
                        remove -> manager.remove(requireNotNull(previous))
                        previous == null -> manager.add(revision)
                        else -> manager.replace(previous, revision)
                    }
                }
                when (result) {
                    is Result.Success -> {
                        if (remove) mediaResolvers.remove(OccasionId(revision.occasionId))
                        else mediaResolvers[OccasionId(revision.occasionId)] = resolve(result.data)
                        errors.removeAll { it.startsWith("Occasion ${revision.occasionId}:") }
                        android.util.Log.i("OccasionDurablePreview",
                            if (remove) "USER REMOVED: OccN=${revision.occasionId}; token=${result.data.rootToken}; cleanup pending"
                            else if (previous == null) "USER INSTALLED: OccN=${revision.occasionId}; token=${result.data.rootToken}"
                            else "USER UPDATED: OccN=${revision.occasionId}; old=${previous.rootToken}; new=${result.data.rootToken}; cleanup pending")
                    }
                    is Result.Failure -> failure = if (remoteBinding != null) {
                        if (result.error.message?.contains("A fresh sandbox download grant is required.") == true)
                            "R2 sandbox: a fresh download grant is required."
                        else "R2 sandbox: operation refused (${result.error.code})."
                    } else result.error.message ?: result.error.code.toString()
                }
                if (remoteBinding != null) {
                    try {
                        withContext(Dispatchers.IO) { remoteBinding.onResult(revision, previous, remove, result) }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // Test diagnostics must not change the operation outcome.
                        android.util.Log.w("R2DeviceSandbox", "R2 DEVICE USER ACTION DIAGNOSTIC FAILED")
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                failure = if (remoteBinding != null) "R2 sandbox: operation failed."
                    else error.message ?: "Library operation failed."
            }
            try {
                rows = manager.rows()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                // Never leave a stale available action after an ambiguous storage failure.
                rows = emptyList()
                failure = if (remoteBinding != null) "R2 sandbox: registry unavailable."
                    else error.message ?: "Registry unavailable."
            }
            refreshSearch(errors)
            mutableState.value = mutableState.value.copy(
                opening = false, installing = null, replacing = false, removing = false, catalogRows = rows,
                entries = library.entries(), errors = errors, managementError = failure, downloadProgress = null
            )
        }
    }

    fun open(id: OccasionId) {
        val before = mutableState.value
        if (before.loading || before.opening || before.managementOpen || before.searchOpen || before.favoritesOpen || before.reader != null) return
        mutableState.value = before.copy(opening = true)
        viewModelScope.launch {
            try {
                val session = when (val opened = library.open(id)) {
                    is Result.Success -> opened.data
                    is Result.Failure -> error(opened.error.message ?: "Occasion unavailable.")
                }
                val snapshot = AppSessionState(destination = AppDestination.OCCASION_DETAILS, occasionId = id)
                val reader = createReader(session, snapshot)
                mutableState.value = mutableState.value.copy(opening = false, reader = reader)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val current = mutableState.value
                mutableState.value = current.copy(opening = false,
                    errors = current.errors + "Occasion ${id.value}: ${error.message ?: "Unable to open."}")
            }
        }
    }

    private suspend fun createReader(
        session: OccasionPackageSession,
        snapshot: AppSessionState,
        arrival: SearchReadingArrival? = null
    ): LibraryPreviewReader {
        require(library.isCurrentReadable(session)) { "Occasion is no longer available." }
        val resolvedMedia = commerceHost?.mediaResolver(session)
            ?: requireNotNull(mediaResolvers[session.entry.occasion.id])(session)
        require(library.isCurrentReadable(session)) { "Occasion is no longer available." }
        val mediaResolver = OccasionReaderMediaLease(resolvedMedia)
        // A new backend belongs to this session only. Platform shutdown owns release.
        val backend = AndroidAudioPlayerBackend(context)
        val platform = PlatformBootstrap.create(PlatformDependencies(
            contentRepository = session.repository,
            audioPlayerBackend = backend,
            userPreferencesStore = preferencesStore,
            mediaResourceResolver = mediaResolver,
            searchEnabled = false
        ))
        try {
            platform.navigation.navigateTo(snapshot.destination)
            return LibraryPreviewReader(session, platform, snapshot, mediaResolver, arrival)
        } catch (error: Exception) {
            mediaResolver.retire()
            platform.shutdown()
            throw error
        }
    }

    fun showSearch() {
        val current = mutableState.value
        if (!current.loading && !current.opening && !current.managementOpen && !current.favoritesOpen && searchController != null) {
            mutableState.value = current.copy(searchOpen = true, searchFailed = false)
        }
    }

    fun dismissSearch() {
        val current = mutableState.value
        if (!current.opening) mutableState.value = current.copy(searchOpen = false, searchFailed = false)
    }

    fun reportSearchFailure() {
        if (!mutableState.value.opening) mutableState.value = mutableState.value.copy(searchFailed = true)
    }

    fun dismissSearchFailure() {
        mutableState.value = mutableState.value.copy(searchFailed = false)
    }

    fun openSearchResult(result: SearchResultPresentation, path: SearchOccasionPath) {
        val current = mutableState.value
        val controller = searchController ?: return
        val source = searchSource ?: return
        if (!current.searchOpen || current.loading || current.opening) return
        val searchState = controller.state.value
        val query = searchState.submitted
        if (query == null || searchState.results.none { it == result || result in it.canonicalUses }) {
            reportSearchFailure()
            return
        }
        mutableState.value = current.copy(opening = true, searchFailed = false)
        viewModelScope.launch {
            try {
                val target = when (val prepared = source.prepareReading(result, query, path)) {
                    is Result.Success -> prepared.data
                    is Result.Failure -> error(prepared.error.message ?: "Search result unavailable.")
                }
                val session = when (val opened = library.open(target.route.scope.occasionId)) {
                    is Result.Success -> opened.data
                    is Result.Failure -> error(opened.error.message ?: "Occasion unavailable.")
                }
                require(session.entry.packageId == target.route.scope.packageId &&
                    session.entry.contentVersion == target.route.scope.contentVersion)
                // Do not navigate to a result from a query replaced during route preparation.
                val latest = controller.state.value
                if (latest.submitted != query ||
                    latest.results.none { it == result || result in it.canonicalUses }) {
                    mutableState.value = mutableState.value.copy(opening = false)
                    return@launch
                }

                // Resolve before retiring the old reader. Stop and close it before creating any backend.
                mutableState.value.reader?.let { old ->
                    if (!withdrawReader(old)) return@launch
                }
                val reader = createReader(session, target.session, target.arrival)
                mutableState.value = mutableState.value.copy(
                    reader = reader, opening = false, searchOpen = false
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                android.util.Log.w("OccasionLibraryPreview", "Unable to open scoped search result", error)
                mutableState.value = mutableState.value.copy(opening = false, searchFailed = true)
            }
        }
    }

    private suspend fun readFavoritesPresentation(): OccasionLibraryFavoritesPresentation {
        favorites.initialize()
        return when (val result = favoriteNavigator.present(favorites.entries.value)) {
            is Result.Success -> result.data
            is Result.Failure -> error(result.error.message ?: "Favorites unavailable.")
        }
    }

    fun showFavorites() {
        val current = mutableState.value
        if (current.loading || current.opening || current.managementOpen || current.searchOpen || current.favoritesOpen) return
        mutableState.value = current.copy(opening = true, favoritesFailed = false)
        viewModelScope.launch {
            try {
                val presentation = readFavoritesPresentation()
                mutableState.value = mutableState.value.copy(
                    opening = false, favoritesOpen = true, favoritesPresentation = presentation
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                reportFavoritesFailure(error)
            }
        }
    }

    fun dismissFavorites() {
        val current = mutableState.value
        if (!current.opening) mutableState.value = current.copy(
            favoritesOpen = false, favoritesPresentation = null, favoritesFailed = false
        )
    }

    /** Update the existing library-wide preferences, independently of any reader. */
    fun saveUserPreferences(updated: UserPreferences) {
        if (mutableState.value.settingsSaving) return
        mutableState.value = mutableState.value.copy(settingsSaving = true, settingsFailed = false)
        viewModelScope.launch {
            try {
                // This dialog edits interface language and font scale only.
                // Preserve the current translation preference and use the same store as readers.
                val current = preferencesStore.preferences.value
                val next = current.copy(
                    interfaceLanguage = updated.interfaceLanguage,
                    fontScale = updated.fontScale
                )
                withContext(Dispatchers.IO) { preferencesStore.save(next) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                android.util.Log.w("OccasionLibraryPreview", "Unable to save settings", error)
                mutableState.value = mutableState.value.copy(settingsFailed = true)
            } finally {
                mutableState.value = mutableState.value.copy(settingsSaving = false)
            }
        }
    }

    fun dismissSettingsFailure() {
        mutableState.value = mutableState.value.copy(settingsFailed = false)
    }

    fun dismissFavoritesFailure() {
        mutableState.value = mutableState.value.copy(favoritesFailed = false)
    }

    private fun reportFavoritesFailure(error: Exception) {
        android.util.Log.w("OccasionLibraryPreview", "Unable to complete favorites operation", error)
        mutableState.value = mutableState.value.copy(opening = false, favoritesFailed = true)
    }

    fun removeFavorite(entry: FavoriteEntry) {
        val current = mutableState.value
        if (!current.favoritesOpen || current.opening) return
        mutableState.value = current.copy(opening = true, favoritesFailed = false)
        viewModelScope.launch {
            try {
                // Only an explicit user action removes a target; no automatic cleanup.
                favorites.remove(entry.target)
                val presentation = readFavoritesPresentation()
                mutableState.value = mutableState.value.copy(
                    opening = false, favoritesPresentation = presentation
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                // Reopen from the actual stored state in case removal succeeded but presentation failed.
                mutableState.value = mutableState.value.copy(favoritesOpen = false, favoritesPresentation = null)
                reportFavoritesFailure(error)
            }
        }
    }

    fun openFavorite(entry: FavoriteEntry) {
        val current = mutableState.value
        if (!current.favoritesOpen || current.opening ||
            current.favoritesPresentation?.unavailableTargets?.contains(entry.target) == true) return
        mutableState.value = current.copy(opening = true, favoritesFailed = false)
        viewModelScope.launch {
            try {
                require(favorites.entries.value.any { it.target == entry.target })
                val target = when (val prepared = favoriteNavigator.prepareReading(entry.target)) {
                    is Result.Success -> prepared.data
                    is Result.Failure -> error(prepared.error.message ?: "Favorite unavailable.")
                }
                val session = when (val opened = library.open(target.entry.occasion.id)) {
                    is Result.Success -> opened.data
                    is Result.Failure -> error(opened.error.message ?: "Occasion unavailable.")
                }
                require(session.entry == target.entry)
                // Never create a second audio owner while the previous reader is active.
                mutableState.value.reader?.let { old ->
                    if (!withdrawReader(old)) return@launch
                }
                val reader = createReader(session, target.session)
                mutableState.value = mutableState.value.copy(
                    reader = reader, opening = false, favoritesOpen = false, favoritesPresentation = null
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                reportFavoritesFailure(error)
            }
        }
    }

    fun updateSearchArrival(reader: LibraryPreviewReader, arrival: SearchReadingArrival?) {
        if (mutableState.value.reader === reader) reader.searchArrival = arrival
    }

    fun updateSnapshot(reader: LibraryPreviewReader, snapshot: AppSessionState) {
        if (mutableState.value.reader === reader) reader.snapshot = snapshot
    }

    fun leave(reader: LibraryPreviewReader) {
        if (withdrawReader(reader)) {
            mutableState.value = mutableState.value.copy(opening = false)
        }
    }

    private fun withdrawReader(reader: LibraryPreviewReader): Boolean {
        val current = mutableState.value
        if (current.reader !== reader) return false
        // Freeze late media callbacks before withdrawing the context.
        // An already delivered native URI is handled by stop/shutdown below.
        reader.retireMedia()
        mutableState.value = current.copy(reader = null, opening = true)
        return try {
            try { reader.platform.audio?.stop() } finally { reader.platform.shutdown() }
            true
        } catch (error: Exception) {
            // Don't allow a second audio owner if shutdown couldn't be confirmed.
            mutableState.value = mutableState.value.copy(searchOpen = false, favoritesOpen = false,
                favoritesPresentation = null, errors = current.errors +
                "Reader shutdown failed; restart the app. ${error.message.orEmpty()}")
            false
        }
    }

    override fun onCleared() {
        mutableState.value.reader?.retireMedia()
        try {
            searchController?.close()
            searchSource?.close()
            mutableState.value.reader?.let { reader ->
                try { reader.platform.audio?.stop() } finally { reader.platform.shutdown() }
            }
        } catch (error: Exception) {
            android.util.Log.w("OccasionLibraryPreview", "Reader cleanup failed", error)
        } finally {
            super.onCleared()
        }
    }

    companion object {
        private const val CATALOG = "occasion-library/catalog.txt"
        fun hasPreviewCatalog(context: Context): Boolean =
            context.assets.list("occasion-library")?.contains("catalog.txt") == true
    }
}

@Composable
internal fun OccasionLibraryPreviewContent(model: OccasionLibraryPreviewModel) {
    val state by model.state.collectAsState()
    val preferences by model.preferences.collectAsState()
    val landscapeScale = if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE)
        LandscapeFontScale else 1f
    var userMenuOpen by rememberSaveable { mutableStateOf(false) }
    var userSettingsOpen by rememberSaveable { mutableStateOf(false) }
    val reader = state.reader
    val controller = model.searchController
    val openSearch: (() -> Unit)? = if (controller != null) model::showSearch else null
    if (reader == null) {
        DarkBookCoverSystemBarAppearance()
        // The index is not a reading page: retain user font scale without the extra landscape reading magnification.
        OccasionLibraryPreviewHome(state.entries, state.loading, state.opening, state.errors,
            preferences, 1f, model::open, openSearch, { userMenuOpen = true },
            if (state.managementEnabled) model::showManagement else null)
    } else key(reader) {
        val navigation by reader.platform.navigation.state.collectAsState()
        // New composition after rotation resumes the retained reader's latest snapshot.
        val initial = remember(reader) { reader.snapshot }
        val arrival = remember(reader) { reader.searchArrival }
        val exit = remember(reader) { { model.leave(reader) } }
        BackHandler(enabled = navigation.currentDestination == AppDestination.OCCASION_DETAILS, onBack = exit)
        ParchmentHymnBackground(enabled = when (navigation.currentDestination) {
            AppDestination.OCCASION_DETAILS, AppDestination.PRAYER_DETAILS, AppDestination.HYMN_DETAILS -> true
            else -> false
        }) {
            App(
                platform = reader.platform,
                initialSession = initial,
                onSessionChanged = { snapshot -> model.updateSnapshot(reader, snapshot) },
                landscapeFontScale = landscapeScale,
                favorites = model.favorites,
                favoriteContent = reader.session.repository,
                favoriteClock = { System.currentTimeMillis() },
                onOpenLibraryFavorites = model::showFavorites,
                loadPackageNotationBytes = reader.notationBytes,
                onReturnToLibrary = exit,
                onOpenLibrarySearch = openSearch,
                initialSearchArrival = arrival,
                onSearchArrivalChanged = { model.updateSearchArrival(reader, it) }
            )
        }
    }
    if ((state.searchOpen && controller != null) || state.searchFailed || state.favoritesOpen || state.favoritesFailed ||
        userMenuOpen || userSettingsOpen || state.settingsFailed || state.managementOpen) {
        OccasionLibraryPresentationTheme(preferences, landscapeScale) {
            if (userMenuOpen) {
                UserServiceMenu(
                    appName = "SyriacPlatform — Occasions",
                    onFavorites = { userMenuOpen = false; model.showFavorites() },
                    onSettings = { userMenuOpen = false; userSettingsOpen = true },
                    onDismiss = { userMenuOpen = false },
                    onManageLibrary = if (state.managementEnabled && reader == null) {
                        { userMenuOpen = false; model.showManagement() }
                    } else null
                )
            }
            if (state.managementOpen) {
                val commerce = model.commerceHost
                if (commerce != null) {
                    commerce.Management(model::retireCommerceContentLeases, model::dismissManagement)
                } else {
                    val admitted = state.entries.map {
                        OccasionPackageRevision(it.packageId, it.occasion.id.value, it.contentVersion)
                    }.toSet()
                    OccasionLibraryManagementDialog(state.catalogRows, admitted, state.installing, state.replacing, state.removing,
                        state.managementError, model::addOccasion, model::replaceOccasion, model::removeOccasion, model::dismissManagement,
                        remoteDownload = state.remoteManagement, downloadProgress = state.downloadProgress)
                }
            }
            if (userSettingsOpen) {
                UserReadingSettingsDialog(
                    preferences = preferences,
                    saving = state.settingsSaving,
                    onSave = model::saveUserPreferences,
                    onDismiss = { userSettingsOpen = false }
                )
            }
            if (state.settingsFailed) UserSettingsErrorDialog(model::dismissSettingsFailure)
            if (state.searchOpen && controller != null) {
                OccasionLibrarySearchOverlay(
                    controller, model::dismissSearch, model::openSearchResult, model::reportSearchFailure
                )
            }
            if (state.searchFailed) SearchNavigationFailure(model::dismissSearchFailure)
            if (state.favoritesOpen) state.favoritesPresentation?.let { presentation ->
                FavoritesDialog(
                    presentation.entries, model::openFavorite, model::removeFavorite, model::dismissFavorites,
                    presentation.unavailableTargets, state.opening
                )
            }
            if (state.favoritesFailed) FavoritesErrorDialog(model::dismissFavoritesFailure)
        }
    }
}

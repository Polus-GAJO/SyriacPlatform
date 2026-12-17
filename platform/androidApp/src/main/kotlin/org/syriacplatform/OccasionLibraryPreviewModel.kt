package org.syriacplatform

import android.content.Context
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.syriacplatform.audio.android.AndroidAudioPlayerBackend
import org.syriacplatform.bootstrap.PlatformBootstrap
import org.syriacplatform.bootstrap.PlatformDependencies
import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.OccasionId
import org.syriacplatform.content.library.LocalOccasionLibrary
import org.syriacplatform.content.library.OccasionLibraryEntry
import org.syriacplatform.content.library.OccasionPackageSession
import org.syriacplatform.context.PlatformContext
import org.syriacplatform.navigation.AppDestination
import org.syriacplatform.navigation.AppSessionState
import org.syriacplatform.presentation.library.OccasionLibraryPreviewHome
import org.syriacplatform.presentation.theme.LandscapeFontScale
import org.syriacplatform.user.storage.AndroidUserPreferencesStore

internal class LibraryPreviewReader(
    val session: OccasionPackageSession,
    val platform: PlatformContext,
    var snapshot: AppSessionState
) {
    val notationBytes: suspend (String) -> ByteArray? = { path -> session.readDeclaredMediaPath(path) }
}

internal data class LibraryPreviewState(
    val loading: Boolean = true,
    val opening: Boolean = false,
    val entries: List<OccasionLibraryEntry> = emptyList(),
    val errors: List<String> = emptyList(),
    val reader: LibraryPreviewReader? = null
)

/**
 * Device smoke-test coordinator: one active PlatformContext/audio backend at a time.
 * The registry and reader survive configuration changes with this ViewModel.
 * Process death deliberately returns to the library index in this milestone.
 */
internal class OccasionLibraryPreviewModel : ViewModel() {
    private val library = LocalOccasionLibrary()
    private val mutableState = MutableStateFlow(LibraryPreviewState())
    val state = mutableState.asStateFlow()
    private val sources = mutableMapOf<OccasionId, AndroidLibraryPreviewPackageSource>()
    private lateinit var context: Context
    private lateinit var preferencesStore: AndroidUserPreferencesStore
    val preferences get() = preferencesStore.preferences
    private var started = false

    fun start(appContext: Context) {
        if (started) return
        started = true
        context = appContext.applicationContext
        preferencesStore = AndroidUserPreferencesStore(context)
        viewModelScope.launch {
            val errors = mutableListOf<String>()
            try {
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
                for (id in ids) {
                    val source = AndroidLibraryPreviewPackageSource(context, id)
                    val result = withContext(Dispatchers.Default) {
                        library.admit("org.syriacplatform.preview.occasion${id.value}", id, source)
                    }
                    when (result) {
                        is Result.Success -> sources[id] = source
                        is Result.Failure -> errors += "Occasion ${id.value}: ${result.error.message ?: result.error.code}"
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                errors += "Library: ${error.message ?: "Unable to load preview."}"
            }
            mutableState.value = LibraryPreviewState(loading = false, entries = library.entries(), errors = errors)
        }
    }

    fun open(id: OccasionId) {
        val before = mutableState.value
        if (before.loading || before.opening || before.reader != null) return
        mutableState.value = before.copy(opening = true)
        viewModelScope.launch {
            try {
                val session = when (val opened = library.open(id)) {
                    is Result.Success -> opened.data
                    is Result.Failure -> error(opened.error.message ?: "Occasion unavailable.")
                }
                val source = requireNotNull(sources[id])
                // A new backend belongs to this session only. Platform shutdown owns release.
                val backend = AndroidAudioPlayerBackend(context)
                val platform = PlatformBootstrap.create(PlatformDependencies(
                    contentRepository = session.repository,
                    audioPlayerBackend = backend,
                    userPreferencesStore = preferencesStore,
                    mediaResourceResolver = source.mediaResolver(session),
                    searchEnabled = false
                ))
                val snapshot = AppSessionState(destination = AppDestination.OCCASION_DETAILS, occasionId = id)
                platform.navigation.navigateTo(snapshot.destination)
                mutableState.value = mutableState.value.copy(opening = false,
                    reader = LibraryPreviewReader(session, platform, snapshot))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val current = mutableState.value
                mutableState.value = current.copy(opening = false,
                    errors = current.errors + "Occasion ${id.value}: ${error.message ?: "Unable to open."}")
            }
        }
    }

    fun updateSnapshot(reader: LibraryPreviewReader, snapshot: AppSessionState) {
        if (mutableState.value.reader === reader) reader.snapshot = snapshot
    }

    fun leave(reader: LibraryPreviewReader) {
        val current = mutableState.value
        if (current.reader !== reader) return
        // Withdraw the old context before allowing another entry to open.
        mutableState.value = current.copy(reader = null, opening = true)
        try {
            try { reader.platform.audio?.stop() } finally { reader.platform.shutdown() }
            mutableState.value = mutableState.value.copy(opening = false)
        } catch (error: Exception) {
            // Don't allow a second audio owner if shutdown couldn't be confirmed.
            mutableState.value = mutableState.value.copy(errors = current.errors +
                "Reader shutdown failed; restart the app. ${error.message.orEmpty()}")
        }
    }

    override fun onCleared() {
        try {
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
    val reader = state.reader
    if (reader == null) {
        OccasionLibraryPreviewHome(state.entries, state.loading, state.opening, state.errors,
            preferences, landscapeScale, model::open)
    } else key(reader) {
        val navigation by reader.platform.navigation.state.collectAsState()
        // New composition after rotation resumes the retained reader's latest snapshot.
        val initial = remember(reader) { reader.snapshot }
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
                loadPackageNotationBytes = reader.notationBytes,
                onReturnToLibrary = exit
            )
        }
    }
}

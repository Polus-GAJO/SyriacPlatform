package org.syriacplatform

import android.os.Bundle
import org.syriacplatform.resources.search_failed
import android.content.res.Configuration
import androidx.compose.ui.platform.LocalConfiguration
import org.syriacplatform.presentation.theme.LandscapeFontScale
import org.syriacplatform.presentation.theme.PlatformTypographyTheme
import org.syriacplatform.audio.queue.PlaybackQueueStatus
import org.syriacplatform.presentation.shhimo.ShhimoPrayerPlaybackControls
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.Modifier
import org.syriacplatform.presentation.shhimo.shhimoRecordingLabel
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import org.syriacplatform.presentation.shhimo.ShhimoQintoSelector
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.launch
import org.syriacplatform.presentation.locale.LocalAppLocale
import org.syriacplatform.presentation.shhimo.ShhimoReadingSettings
import org.syriacplatform.user.storage.AndroidUserPreferencesStore
import androidx.lifecycle.ViewModelProvider
import org.syriacplatform.audio.models.PlaybackStatus
import org.syriacplatform.packageformat.loading.PackageSource
import org.syriacplatform.presentation.audio.CompactAudioPlayer
import org.syriacplatform.presentation.shhimo.ShhimoDailyScreen

/** Shhimo uses the same hymn detail UI as the Occasion app. */
class ShhimoActivity : ComponentActivity() {
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        enableEdgeToEdge()
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (android.os.Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (android.os.Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        val session = ViewModelProvider(this)[ShhimoSessionViewModel::class.java]
        val qintoPreferences = getSharedPreferences("syriacplatform.shhimo.user.preferences.v1", MODE_PRIVATE)
        session.selectWeeklyQinto(qintoPreferences.getLong("weekly_qinto_id", 1L).coerceIn(1L, 8L))
        val audio = session.audio(applicationContext)
        val packageAssets = applicationContext.assets
        val source = object : PackageSource {
            override suspend fun readBytesOrNull(path: String): ByteArray? =
                try {
                    packageAssets.open("shhimo/$path").use { it.readBytes() }
                } catch (_: java.io.FileNotFoundException) {
                    null
                }
        }
        val repository = session.repository(source)
        val searchController = session.searchController(source)
        setContent {
            val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
            SideEffect {
                window.navigationBarColor = android.graphics.Color.TRANSPARENT
                if (android.os.Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
            }
            val preferenceStore = remember { AndroidUserPreferencesStore(applicationContext) }
            val preferences by preferenceStore.preferences.collectAsState()
            val scope = rememberCoroutineScope()
            var choices by remember { mutableStateOf<List<org.syriacplatform.search.presentation.SearchResultPresentation>>(emptyList()) }
            var choiceLabels by remember { mutableStateOf<List<String>>(emptyList()) }
            var navigationFailed by remember { mutableStateOf(false) }
            fun openResult(result: org.syriacplatform.search.presentation.SearchResultPresentation) {
                scope.launch {
                    try {
                        val context = requireNotNull(result.hit.context)
                        val daily = session.dailyNavigation(source)
                        val day = daily.days.single { d -> d.prayers.any { it.sequenceId == context.sequenceId.value } }
                        val store = (repository.loadRuntimeStore() as? org.syriacplatform.common.result.Result.Success)?.data
                            ?: error("Content unavailable")
                        val sequence = store.index.prayerSequencesById.getValue(context.sequenceId)
                        require(sequence.liturgicalItemIds.getOrNull(context.itemPosition) == context.itemId)
                        session.stopPrayer()
                        audio.stop()
                        session.navigation.selectedDay = day.dayId
                        session.navigation.selectedSequence = context.sequenceId.value
                        session.prayerItemIds = sequence.liturgicalItemIds.map { it.value }
                        session.selectedItemPosition = context.itemPosition
                        session.selectedMelodyId = null
                        session.notationOpen = false
                        session.notationPage = 0
                        session.searchContext = context
                        session.searchQuery = searchController.state.value.submitted
                        session.searchField = result.hit.match.field
                        session.searchTranslationTag = result.matchedTexts.firstOrNull { it.language != "syr" }?.language
                        session.searchArrival++
                        session.selectedHymnId = context.itemId.value
                        choices = emptyList()
                        session.searchOpen = false
                    } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (e: Exception) { navigationFailed = true }
                }
            }
            fun chooseResult(result: org.syriacplatform.search.presentation.SearchResultPresentation) {
                if (result.hit.context != null) { openResult(result); return }
                scope.launch {
                    try {
                        val daily = session.dailyNavigation(source)
                        val uses = result.canonicalUses.filter { use ->
                            daily.days.any { day -> day.prayers.any { it.sequenceId == use.hit.context?.sequenceId?.value } }
                        }
                        if (uses.size == 1) { openResult(uses.single()); return@launch }
                        if (uses.isEmpty()) return@launch
                        choiceLabels = uses.map { use ->
                            val context = requireNotNull(use.hit.context)
                            val day = daily.days.single { d -> d.prayers.any { it.sequenceId == context.sequenceId.value } }
                            listOfNotNull(day.dayName ?: day.dayId.toString(), use.labels?.prayerName,
                                use.labels?.locationTitle, use.labels?.qoloName, "#${context.itemPosition + 1}",
                                context.versePosition?.let { "#${it + 1}" }).joinToString(" - ")
                        }
                        choices = uses
                    } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (e: Exception) { navigationFailed = true }
                }
            }
            val systemDensity = LocalDensity.current
            val landscapeFontScale = if (isLandscape) LandscapeFontScale else 1f
            val scaledDensity = remember(systemDensity, preferences.fontScale, landscapeFontScale) {
                Density(systemDensity.density, systemDensity.fontScale * preferences.fontScale * landscapeFontScale)
            }
            val deviceDirection = LocalLayoutDirection.current
            val direction = when (preferences.interfaceLanguage) {
                "ar" -> LayoutDirection.Rtl
                "en", "fr", "de" -> LayoutDirection.Ltr
                else -> deviceDirection
            }
            val playback by audio.state.collectAsState()
            val queueState by session.queue.state.collectAsState()
            val queueActive = queueState.status in listOf(
                PlaybackQueueStatus.Loading, PlaybackQueueStatus.Playing, PlaybackQueueStatus.Paused
            )
            CompositionLocalProvider(
                LocalNotationCache provides session.notationCache,
                LocalDensity provides scaledDensity,
                LocalAppLocale provides preferences.interfaceLanguage,
                LocalLayoutDirection provides direction
            ) {
            PlatformTypographyTheme {
            Column {
                val hymnId = session.selectedHymnId
                if (hymnId != null) {
                    ParchmentHymnBackground {
                    androidx.compose.foundation.layout.Box(
                        Modifier
                    ) {
                    val position = session.selectedItemPosition?.takeIf { session.prayerItemIds.getOrNull(it) == hymnId } ?: session.prayerItemIds.indexOf(hymnId)
                    key(hymnId, position) {
                    ShhimoHymnDetails(
                        source = source,
                        sharedRepository = repository,
                        onSearch = { session.searchOpen = true },
                        audioService = audio,
                        itemId = hymnId,
                        searchContext = session.searchContext,
                        searchQuery = session.searchQuery,
                        searchField = session.searchField,
                        searchTranslationTag = session.searchTranslationTag,
                        searchArrival = session.searchArrival,
                        weeklyQintoId = session.weeklyQintoId,
                        selectedMelodyId = session.selectedMelodyId,
                        notationOpen = session.notationOpen,
                        notationPage = session.notationPage,
                        recordingIds = session.recordingIds,
                        onMelodyChanged = { session.selectedMelodyId = it },
                        onNotationChanged = { open, page ->
                            session.notationOpen = open
                            session.notationPage = page
                        },
                        onRecordingSelected = { melody, recording ->
                            session.recordingIds[melody] = recording
                        },
                        onPreviousItem = session.prayerItemIds.getOrNull(position - 1)?.let { previousId ->
                            {
                                audio.stop()
                                session.selectedMelodyId = null
                                session.notationOpen = false
                                session.notationPage = 0
                                session.clearSearchAnchor()
                                session.selectedItemPosition = position - 1
                                session.selectedHymnId = previousId
                            }
                        },
                        onNextItem = session.prayerItemIds.getOrNull(position + 1)?.let { nextId ->
                            {
                                audio.stop()
                                session.selectedMelodyId = null
                                session.notationOpen = false
                                session.notationPage = 0
                                session.clearSearchAnchor()
                                session.selectedItemPosition = position + 1
                                session.selectedHymnId = nextId
                            }
                        },
                        onBack = {
                            session.notationOpen = false
                            session.notationPage = 0
                            session.clearSearchAnchor()
                            session.selectedItemPosition = null
                            session.selectedHymnId = null
                        }
                    )
                    }
                    }
                    }
                } else {
                    ShhimoDailyScreen(
                        source = source,
                        sharedRepository = repository,
                        onSearch = { session.searchOpen = true },
                        navigationState = session.navigation,
                        onOpenLiturgicalItem = { _, _ -> },
                        onOpenPosition = { id, prayerItems, position ->
                            session.clearSearchAnchor()
                            session.selectedItemPosition = position
                            session.prayerItemIds = prayerItems
                            session.stopPrayer()
                            audio.stop()
                            session.selectedMelodyId = null
                            session.notationOpen = false
                            session.notationPage = 0
                            session.selectedHymnId = id
                        },
                        qintoSelector = {
                            ShhimoQintoSelector(session.weeklyQintoId) { id ->
                                if (session.weeklyQintoId != id) {
                                    qintoPreferences.edit().putLong("weekly_qinto_id", id).apply()
                                    session.stopPrayer()
                                    audio.stop()
                                    session.selectWeeklyQinto(id)
                                }
                            }
                        },
                        settings = {
                            ShhimoReadingSettings(preferences) { updated ->
                                scope.launch { preferenceStore.save(updated) }
                            }
                        },
                        queueActive = queueActive,
                        queuePreparing = session.queuePreparing,
                        onPlayPrayer = { session.playPrayer(source, it) },
                        onStopPrayer = { session.stopPrayer() },
                        queueControls = {
                            ShhimoPrayerPlaybackControls(
                                state = queueState,
                                preparing = session.queuePreparing,
                                message = session.queueMessage,
                                onPrevious = { session.queue.previous() },
                                onNext = { session.queue.next() }
                            )
                        },
                        modifier = androidx.compose.ui.Modifier.weight(1f)
                            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))
                    )
                    if (queueActive || (queueState.status == PlaybackQueueStatus.Idle && playback.status != PlaybackStatus.Idle)) {
                        CompactAudioPlayer(
                            title = if (queueActive) "${shhimoRecordingLabel()} ${(queueState.currentIndex ?: 0) + 1} / ${queueState.entries.size}" else shhimoRecordingLabel(),
                            status = playback.status,
                            positionMs = playback.positionMs,
                            durationMs = playback.durationMs,
                            onTogglePlayback = {
                                when (playback.status) {
                                    PlaybackStatus.Playing -> audio.pause()
                                    PlaybackStatus.Ready, PlaybackStatus.Paused,
                                    PlaybackStatus.Ended -> audio.play()
                                    else -> Unit
                                }
                            },
                            onSeek = { audio.seekTo(it) },
                            onClose = { session.stopPrayer(); audio.stop() },
                            modifier = androidx.compose.ui.Modifier.navigationBarsPadding()
                        )
                    }
                }
            }
            if (session.searchOpen) {
                org.syriacplatform.presentation.search.SearchOverlay(
                    searchController,
                    onDismiss = { session.searchOpen = false },
                    onResultClick = ::chooseResult
                )
            }
            if (choices.isNotEmpty()) {
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { choices = emptyList() },
                    confirmButton = {},
                    text = {
                        androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 480.dp)) {
                            items(choices.indices.toList()) { i ->
                                androidx.compose.material3.TextButton(onClick = { openResult(choices[i]) }) {
                                    androidx.compose.material3.Text(choiceLabels[i], style = org.syriacplatform.presentation.theme.SyriacTextStyles.reading(choiceLabels[i]))
                                }
                            }
                        }
                    }
                )
            }
            if (navigationFailed) {
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { navigationFailed = false },
                    confirmButton = { androidx.compose.material3.TextButton(onClick = { navigationFailed = false }) { androidx.compose.material3.Text("OK") } },
                    text = { androidx.compose.material3.Text(org.jetbrains.compose.resources.stringResource(org.syriacplatform.resources.Res.string.search_failed)) }
                )
            }
            }
            }
        }
    }
}

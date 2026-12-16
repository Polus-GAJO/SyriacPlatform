package org.syriacplatform.presentation.shhimo

import org.syriacplatform.presentation.theme.LocalizedControlText
import org.syriacplatform.presentation.components.glass.GlassDesignTokens
import org.syriacplatform.presentation.components.glass.GlassListContentPadding
import org.syriacplatform.presentation.components.glass.GlassNavigationHeader
import org.syriacplatform.presentation.components.glass.LiturgicalNavigationItem
import org.syriacplatform.presentation.components.glass.withNavigationItemShadow
import org.syriacplatform.presentation.components.glass.GlassTextButton

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.text.style.TextAlign
import org.jetbrains.compose.resources.stringResource
import org.syriacplatform.resources.Res
import org.syriacplatform.resources.loading
import org.syriacplatform.resources.back
import org.syriacplatform.resources.play_all
import org.syriacplatform.resources.stop_playback
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import org.syriacplatform.presentation.theme.LiturgicalTextStyles
import org.syriacplatform.presentation.theme.LiturgicalTitleLevel
import androidx.compose.ui.unit.dp
import org.syriacplatform.packageformat.loading.ApplicationPackageLoader
import org.syriacplatform.packageformat.loading.PackageLoadResult
import org.syriacplatform.packageformat.loading.PackageSource
import org.syriacplatform.packageformat.loading.ShhimoDailyNavigationLoader
import org.syriacplatform.packageformat.models.PackageProfile
import org.syriacplatform.packagevalidation.compatibility.CoreCompatibilityDefaults
import org.syriacplatform.content.runtime.RuntimeContentStore
import org.syriacplatform.content.models.LiturgicalItemTarget

class ShhimoNavigationState {
    var selectedDay by mutableStateOf<Long?>(null)
    var selectedSequence by mutableStateOf<Long?>(null)
}

/** A Shhima-specific entry screen; the existing Occasion App remains untouched. */
@Composable
fun ShhimoDailyScreen(
    source: PackageSource,
    onOpenLiturgicalItem: (Long, List<Long>) -> Unit,
    navigationState: ShhimoNavigationState = remember { ShhimoNavigationState() },
    modifier: Modifier = Modifier,
    settings: @Composable () -> Unit = {},
    qintoSelector: @Composable () -> Unit = {},
    queueActive: Boolean = false,
    queuePreparing: Boolean = false,
    onPlayPrayer: (List<Long>) -> Unit = {},
    onStopPrayer: () -> Unit = {},
    queueControls: @Composable () -> Unit = {},
    onSearch: (() -> Unit)? = null,
    serviceControl: @Composable () -> Unit = {},
    sharedRepository: org.syriacplatform.content.repository.ApplicationPackageContentRepository? = null,
    onOpenPosition: ((Long, List<Long>, Int) -> Unit)? = null
) {
    var state by remember(source) { mutableStateOf<ShhimoScreenState>(ShhimoScreenState.Loading) }


    LaunchedEffect(source) {
        state = try {
            val loaded = if (sharedRepository == null) ApplicationPackageLoader(source).load(CoreCompatibilityDefaults.CURRENT) else null
            val success = loaded as? PackageLoadResult.Success
            if (sharedRepository == null && success == null) error(when (loaded) {
                    is PackageLoadResult.ValidationFailed ->
                        loaded.validationReport.issues.joinToString { it.message }
                    is PackageLoadResult.Failure -> loaded.error.toString()
                    else -> "Package loading failed"
                })
            require(success == null || success.packageData.manifest.profile == PackageProfile.SHHIMA) {
                "Expected a Shhima package"
            }
            val navigation = ShhimoDailyNavigationLoader(source).load()
            val store = if (sharedRepository != null) {
                when (val result = sharedRepository.loadRuntimeStore()) {
                    is org.syriacplatform.common.result.Result.Success -> result.data
                    is org.syriacplatform.common.result.Result.Failure -> error(result.error.toString())
                }
            } else RuntimeContentStore.from(requireNotNull(success).packageData)
            val content = store.content
            val sequences = content.prayerSequences.associateBy { it.id.value }
            val prayers = content.prayers.associateBy { it.id.value }
            val items = content.liturgicalItems.associateBy { it.id.value }
            val qoloNames = content.qolos.associate { it.id to it.name }
            require(navigation.days.flatMap { it.prayers }.all {
                val sequence = sequences[it.sequenceId]
                sequence != null && sequence.prayerId.value == it.prayerId &&
                    it.prayerId in prayers && sequence.liturgicalItemIds.all { id -> id.value in items }
            }) { "Shhimo navigation references missing or mismatched content" }
            ShhimoScreenState.Ready(
                navigation.days.mapNotNull { day ->
                    val available = day.prayers.mapNotNull { prayer ->
                        val sequence = requireNotNull(sequences[prayer.sequenceId])
                        if (sequence.liturgicalItemIds.isEmpty()) return@mapNotNull null
                        ShhimoPrayerUi(
                            prayer.prayerId,
                            prayer.sequenceId,
                            requireNotNull(prayers[prayer.prayerId]).name,
                            sequence.liturgicalItemIds.map { it.value }
                        )
                    }
                    if (available.isEmpty()) null else ShhimoDayUi(day.dayId, day.dayName, available)
                },
                items.mapValues { (_, item) ->
                    val locationTitle = item.locationTitle?.takeIf { it.isNotBlank() }
                    val qoloTitle = (item.target as? LiturgicalItemTarget.Qolo)
                        ?.qoloId?.let(qoloNames::get)?.takeIf { it.isNotBlank() }
                    listOfNotNull(locationTitle, qoloTitle)
                        .joinToString(": ")
                        .ifBlank { "ܩܳܠܳܐ" }
                },

            )
        } catch (e: Exception) {
            ShhimoScreenState.Error(e.message ?: "Unable to load Shhima")
        }
    }

    Column(
        modifier.fillMaxSize().safeDrawingPadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val ready = state as? ShhimoScreenState.Ready
        val day = ready?.days?.firstOrNull { it.id == navigationState.selectedDay }
        val prayer = day?.prayers?.firstOrNull { it.sequenceId == navigationState.selectedSequence }

        if (day == null) {
            // Preserve the existing home page until its independent design is approved.
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val compact = maxWidth < 380.dp
                val title = "ܫܚܺܝܡܳܐ"
                val titleStyle = LiturgicalTextStyles.title(LiturgicalTitleLevel.Occasion)
                Column {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            Row(verticalAlignment = Alignment.CenterVertically) { qintoSelector() }
                        }
                        if (!compact) {
                            Text(title, style = titleStyle, textAlign = TextAlign.Center,
                                modifier = Modifier.weight(1f))
                        }
                        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                serviceControl()
                                onSearch?.let { org.syriacplatform.presentation.search.SearchEntryButton(it) }
                            }
                        }
                    }
                    if (compact) Text(title, style = titleStyle, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth())
                }
            }
            settings()
            HorizontalDivider(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )
        } else {
            GlassNavigationHeader(
                title = prayer?.name ?: day.dayName ?: dayLabel(day.id),
                onBack = {
                    if (prayer != null) {
                        onStopPrayer()
                        navigationState.selectedSequence = null
                    } else navigationState.selectedDay = null
                },
                onSearch = onSearch,
                auxiliaryControl = qintoSelector
            )
        }

        when (val current = state) {
            ShhimoScreenState.Loading -> Text(stringResource(Res.string.loading))
            is ShhimoScreenState.Error -> Text(current.message, color = MaterialTheme.colorScheme.error)
            is ShhimoScreenState.Ready -> when {
                prayer != null -> {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        GlassTextButton(
                            onClick = { if (queueActive || queuePreparing) onStopPrayer() else onPlayPrayer(prayer.itemIds) }
                        ) {
                            LocalizedControlText(stringResource(if (queueActive || queuePreparing) Res.string.stop_playback else Res.string.play_all))
                        }
                    }
                    queueControls()
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = GlassListContentPadding,
                        verticalArrangement = Arrangement.spacedBy(GlassDesignTokens.listItemSpacing)
                    ) {
                        itemsIndexed(prayer.itemIds) { position, id ->
                            LiturgicalNavigationItem(
                                onClick = {
                                    if (onOpenPosition != null) onOpenPosition(id, prayer.itemIds, position)
                                    else onOpenLiturgicalItem(id, prayer.itemIds)
                                }
                            ) {
                                Text(
                                    text = current.itemTitles[id] ?: "ܩܳܠܳܐ",
                                    style = LiturgicalTextStyles.section().withNavigationItemShadow(),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
                day != null -> {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = GlassListContentPadding,
                        verticalArrangement = Arrangement.spacedBy(GlassDesignTokens.listItemSpacing)
                    ) {
                        items(day.prayers) { entry ->
                            LiturgicalNavigationItem(
                                onClick = { navigationState.selectedSequence = entry.sequenceId },
                                verticalPadding = 10.dp
                            ) {
                                Text(
                                    entry.name,
                                    style = LiturgicalTextStyles.title(LiturgicalTitleLevel.Prayer).withNavigationItemShadow(),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
                else -> {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(current.days) { entry ->
                            Text(
                                entry.dayName ?: dayLabel(entry.id),
                                style = LiturgicalTextStyles.title(LiturgicalTitleLevel.Prayer),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                                    .clickable { navigationState.selectedDay = entry.id }
                                    .padding(12.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

fun dayLabel(id: Long): String = when (id) {
    1L -> "ܚܰܕ ܒܫܰܒܳܐ"
    2L -> "ܬܪܶܝܢ ܒܫܰܒܳܐ"
    3L -> "ܬܠܳܬܳܐ ܒܫܰܒܳܐ"
    4L -> "ܐܰܪܒܥܳܐ ܒܫܰܒܳܐ"
    5L -> "ܚܰܡܫܳܐ ܒܫܰܒܳܐ"
    6L -> "ܥܪܽܘܒܬܳܐ"
    7L -> "ܫܰܒܬܳܐ"
    else -> "اليوم $id"
}

private sealed interface ShhimoScreenState {
    data object Loading : ShhimoScreenState
    data class Error(val message: String) : ShhimoScreenState
    data class Ready(val days: List<ShhimoDayUi>, val itemTitles: Map<Long, String>) : ShhimoScreenState
}
private data class ShhimoDayUi(val id: Long, val dayName: String?, val prayers: List<ShhimoPrayerUi>)
private data class ShhimoPrayerUi(
    val prayerId: Long,
    val sequenceId: Long,
    val name: String,
    val itemIds: List<Long>
)


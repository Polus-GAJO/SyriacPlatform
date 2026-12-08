package org.syriacplatform.packagevalidation

import org.syriacplatform.content.models.*
import org.syriacplatform.common.types.QintoId
import org.syriacplatform.packageformat.parsed.ParsedApplicationPackage
import org.syriacplatform.packageformat.loading.ShhimoDailyNavigation

/** Published package coverage, not a claim about the complete authoring corpus. */
internal class PackageCoverageAudit(private val content: ParsedApplicationPackage) {
    private val texts = content.texts.associateBy { it.id }
    private val petgomos = content.petgomos.associateBy { it.id }
    private val items = content.liturgicalItems.associateBy { it.id }
    private val assets = content.mediaAssets.associateBy { it.id }
    private val melodies = content.melodies.associateBy { it.id }
    private val media = content.melodyMedia.groupBy { it.melodyId }
    private val performances = content.performanceMedia.groupBy { it.liturgicalItemId }
    private val assignments = content.melodyQintoAssignments.groupBy { it.melodyId }
    private val segments = content.mediaSegments.associateBy { it.id }
    private val links = content.textOccurrenceMediaSegments.groupBy { it.textOccurrenceId }
    private val languages = (setOf("ar", "en", "fr", "de") +
        (content.texts.flatMap { it.translations } + content.petgomos.flatMap { it.translations })
            .map { it.language }).sorted()

    private fun verses(item: LiturgicalItem): List<TextOccurrence> = when (val t = item.target) {
        is LiturgicalItemTarget.Text -> emptyList()
        is LiturgicalItemTarget.NonMelodicText -> t.verses
        is LiturgicalItemTarget.Qolo -> t.verses
        is LiturgicalItemTarget.UnresolvedQolo -> t.verses
    }

    private fun candidates(item: LiturgicalItem, tone: QintoId?) =
        (item.target as? LiturgicalItemTarget.Qolo)?.let { t ->
            (listOfNotNull(t.effectiveMelodyId) + t.melodyCandidateIds).distinct()
                .filter { id -> melodies.containsKey(id) &&
                    (!item.usesWeeklyQinto || tone == null ||
                        assignments[id].orEmpty().any { it.qintoId == tone }) }
        }.orEmpty()

    private fun recordings(item: LiturgicalItem, tone: QintoId?) =
        performances[item.id].orEmpty().filter {
            it.role == "PERFORMANCE" && assets[it.mediaAssetId]?.type == "AUDIO" &&
                (tone == null || it.qintoId == null || it.qintoId == tone)
        }

    private fun timed(item: LiturgicalItem, performance: PerformanceMedia): Boolean {
        val refs = verses(item)
        val set = performance.mediaTimingSetId ?: return false
        return refs.isNotEmpty() && refs.all { ref ->
            links[ref.id].orEmpty().any { link ->
                segments[link.mediaSegmentId]?.let {
                    it.mediaTimingSetId == set && it.startMs != null && it.endMs != null &&
                        it.startMs >= 0 && it.endMs > it.startMs
                } == true
            }
        }
    }

    private fun translated(translations: List<TextTranslation>, language: String) =
        translations.any { it.language == language && it.content.isNotBlank() }

    internal fun scope(label: String, selected: List<LiturgicalItem>, tone: QintoId? = null): List<String> {
        val chants = selected.filter { it.target is LiturgicalItemTarget.Qolo || it.target is LiturgicalItemTarget.UnresolvedQolo }
        val refs = selected.flatMap { item ->
            when (val t = item.target) {
                is LiturgicalItemTarget.Text -> listOf(t.textId)
                else -> verses(item).map { it.textId }
            }
        }
        val petRefs = selected.flatMap { item ->
            when (val t = item.target) {
                is LiturgicalItemTarget.Text -> listOfNotNull(t.petgomoId)
                else -> verses(item).mapNotNull { it.petgomoId }
            }
        }
        val available = chants.filter { candidates(it, tone).isNotEmpty() }
        val explicitlyResolved = chants.count { item ->
            val target = item.target as? LiturgicalItemTarget.Qolo
            target?.effectiveMelodyId != null && target.effectiveMelodyId in candidates(item, tone)
        }
        val unknownQolo = chants.count { it.target is LiturgicalItemTarget.UnresolvedQolo }
        val weeklyDeferred = available.count { it.usesWeeklyQinto && tone == null }
        val singleCandidate = available.count { candidates(it, tone).size == 1 }
        val multipleCandidates = available.size - singleCandidate
        val noCandidate = chants.size - available.size - unknownQolo
        fun hasMedia(item: LiturgicalItem, role: String, type: String) =
            candidates(item, tone).any { id -> media[id].orEmpty().any {
                it.role == role && assets[it.mediaAssetId]?.type == type
            } || (role == "RECORDING" && melodies[id]?.recordingIds.orEmpty().any { assets[it]?.type == type }) }
        return buildList {
            add("COVERAGE scope=$label items=${selected.size} chants=${chants.size} candidateAvailable=${available.size} noCandidate=$noCandidate unknownQolo=$unknownQolo explicitlyResolved=$explicitlyResolved weeklyDeferred=$weeklyDeferred singleCandidate=$singleCandidate multipleCandidates=$multipleCandidates textPositions=${refs.size} explicitOccurrences=${selected.sumOf { verses(it).size }} nonblankTexts=${refs.count { texts[it]?.syriac?.isNotBlank() == true }}")
            add("COVERAGE_MEDIA scope=$label candidateRecordingItems=${available.count { hasMedia(it, "RECORDING", "AUDIO") }}/${available.size} candidateNotationItems=${available.count { hasMedia(it, "NOTATION", "NOTATION") }}/${available.size} performanceItems=${chants.count { recordings(it,tone).isNotEmpty() }}/${chants.size} fullyTimedPerformanceItems=${chants.count { item -> recordings(item,tone).any { timed(item,it) } }}/${chants.count { recordings(it,tone).isNotEmpty() }}")
            for (language in languages) {
                add("COVERAGE_TRANSLATION scope=$label language=$language textPositions=${refs.count { texts[it]?.let { t -> translated(t.translations,language) } == true }}/${refs.size} petgomoPositions=${petRefs.count { petgomos[it]?.let { p -> translated(p.translations,language) } == true }}/${petRefs.size}")
            }
        }
    }

    fun report(navigation: ShhimoDailyNavigation?): List<String> = buildList {
        add("COVERAGE_INVENTORY texts=${texts.size} petgomos=${petgomos.size} qolos=${content.qolos.size} melodies=${melodies.size} notes=${content.notes.size} sequences=${content.prayerSequences.size} assets=${assets.size}")
        add("COVERAGE_INVENTORY_MEDIA melodyLinks=${content.melodyMedia.size} performanceLinks=${content.performanceMedia.size} timingSets=${content.mediaTimingSets.size} segments=${segments.size} occurrenceLinks=${content.textOccurrenceMediaSegments.size}")
        for (language in languages) {
            add("COVERAGE_UNIQUE_TRANSLATION language=$language texts=${texts.values.count { translated(it.translations,language) }}/${texts.size} petgomos=${petgomos.values.count { translated(it.translations,language) }}/${petgomos.size}")
        }
        addAll(scope("package", content.liturgicalItems))
        val sequences = content.prayerSequences.associateBy { it.id.value }
        if (navigation != null) {
            add("COVERAGE_WEEK days=${navigation.days.size}/7")
            for (day in navigation.days) {
                val dayItems = day.prayers.flatMap { sequences[it.sequenceId]?.liturgicalItemIds.orEmpty() }.mapNotNull { items[it] }
                addAll(scope("day:${day.dayId}",dayItems))
                for (prayer in day.prayers) {
                    val selected = sequences[prayer.sequenceId]?.liturgicalItemIds.orEmpty().mapNotNull { items[it] }
                    addAll(scope("day:${day.dayId}/prayer:${prayer.prayerId}",selected))
                }
            }
            for (tone in 1L..8L) {
                addAll(scope("weekly/qinto:$tone",content.liturgicalItems.filter { it.usesWeeklyQinto },QintoId(tone)))
            }
        } else {
            for (sequence in content.prayerSequences) {
                addAll(scope("sequence:${sequence.id.value}/prayer:${sequence.prayerId.value}",sequence.liturgicalItemIds.mapNotNull { items[it] }))
            }
        }
    }
}

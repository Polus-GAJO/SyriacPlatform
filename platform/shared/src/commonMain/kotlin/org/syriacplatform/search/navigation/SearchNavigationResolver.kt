package org.syriacplatform.search.navigation

import org.syriacplatform.common.types.OccasionId
import org.syriacplatform.content.models.LiturgicalItemTarget
import org.syriacplatform.content.runtime.RuntimeContentIndex
import org.syriacplatform.search.models.SearchContentRef
import org.syriacplatform.search.models.SearchHit
import org.syriacplatform.search.models.SearchLiturgicalContext

data class SearchOccasionPath(
    val occasionId: OccasionId,
    val occasionName: String,
    val sequencePosition: Int
)

data class SearchNavigationTarget(
    val context: SearchLiturgicalContext,
    val occasionPaths: List<SearchOccasionPath>
)

/** Resolve authored identities without choosing an arbitrary occasion or verse. */
class SearchNavigationResolver(private val index: RuntimeContentIndex) {
    fun resolve(hit: SearchHit): SearchNavigationTarget? {
        val context = hit.context ?: return null
        val sequence = index.prayerSequencesById[context.sequenceId] ?: return null
        if (sequence.liturgicalItemIds.getOrNull(context.itemPosition) != context.itemId) return null
        val item = index.liturgicalItemsById[context.itemId] ?: return null
        val target = item.target
        val verses = when (target) {
            is LiturgicalItemTarget.Qolo -> target.verses
            is LiturgicalItemTarget.UnresolvedQolo -> target.verses
            is LiturgicalItemTarget.NonMelodicText -> target.verses
            is LiturgicalItemTarget.Text -> emptyList()
        }
        val verse = context.versePosition?.let { verses.getOrNull(it) ?: return null }
        if (verse?.id != context.occurrenceId) return null
        val matches = when (val ref = hit.match.content) {
            is SearchContentRef.Text -> if (target is LiturgicalItemTarget.Text)
                verse == null && target.textId == ref.id else verse?.textId == ref.id
            is SearchContentRef.Petgomo -> if (target is LiturgicalItemTarget.Text)
                verse == null && target.petgomoId == ref.id else verse?.petgomoId == ref.id
            is SearchContentRef.Qolo -> verse == null && target is LiturgicalItemTarget.Qolo && target.qoloId == ref.id
            is SearchContentRef.Melody -> verse == null && target is LiturgicalItemTarget.Qolo && (if (item.usesWeeklyQinto) {
                (target.effectiveMelodyId == ref.id || ref.id in target.melodyCandidateIds) &&
                    index.melodyQintoAssignmentsByMelodyId[ref.id].orEmpty().any { it.qintoId.value in 1L..8L }
            } else target.effectiveMelodyId == ref.id)
            is SearchContentRef.Location -> verse == null && item.id == ref.itemId
        }
        if (!matches) return null
        val paths = index.occasionsById.values.flatMap { occasion ->
            occasion.prayerSequenceIds.mapIndexedNotNull { position, id ->
                if (id == context.sequenceId) SearchOccasionPath(occasion.id, occasion.name, position) else null
            }
        }
        return SearchNavigationTarget(context, paths)
    }
}

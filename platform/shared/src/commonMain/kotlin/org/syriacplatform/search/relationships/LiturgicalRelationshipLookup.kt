package org.syriacplatform.search.relationships

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.syriacplatform.content.models.LiturgicalItemTarget
import org.syriacplatform.content.models.TextOccurrence
import org.syriacplatform.content.runtime.RuntimeContent
import org.syriacplatform.search.models.*

/** Reverse lookup of authored sequence uses, without copying searchable strings. */
class LiturgicalRelationshipLookup private constructor(
    private val contexts: Map<SearchContentRef, List<SearchLiturgicalContext>>
) {
    fun contextsFor(ref: SearchContentRef): List<SearchLiturgicalContext> =
        contexts[ref].orEmpty()

    companion object {
        suspend fun prepare(content: RuntimeContent): LiturgicalRelationshipLookup {
            val coroutine = currentCoroutineContext()
            val items = content.liturgicalItems.associateBy { it.id }
            val weeklyAssignments = content.melodyQintoAssignments
                .filter { it.qintoId.value in 1L..8L }
                .map { it.melodyId }.toSet()
            val result = mutableMapOf<SearchContentRef, MutableList<SearchLiturgicalContext>>()
            fun add(ref: SearchContentRef, context: SearchLiturgicalContext) {
                result.getOrPut(ref) { mutableListOf() }.add(context)
            }
            for (sequence in content.prayerSequences) {
                for ((position, itemId) in sequence.liturgicalItemIds.withIndex()) {
                    coroutine.ensureActive()
                    val item = requireNotNull(items[itemId]) { "Missing liturgical item: $itemId" }
                    val context = SearchLiturgicalContext(sequence.id, itemId, position)
                    if (!item.locationTitle.isNullOrBlank()) {
                        add(SearchContentRef.Location(itemId), context)
                    }
                    fun addVerses(verses: List<TextOccurrence>) {
                        for ((versePosition, verse) in verses.withIndex()) {
                            coroutine.ensureActive()
                            val verseContext = context.copy(
                                occurrenceId = verse.id, versePosition = versePosition
                            )
                            add(SearchContentRef.Text(verse.textId), verseContext)
                            verse.petgomoId?.let { add(SearchContentRef.Petgomo(it), verseContext) }
                        }
                    }
                    when (val target = item.target) {
                        is LiturgicalItemTarget.Text -> {
                            add(SearchContentRef.Text(target.textId), context)
                            target.petgomoId?.let { add(SearchContentRef.Petgomo(it), context) }
                        }
                        is LiturgicalItemTarget.NonMelodicText -> addVerses(target.verses)
                        is LiturgicalItemTarget.UnresolvedQolo -> addVerses(target.verses)
                        is LiturgicalItemTarget.Qolo -> {
                            add(SearchContentRef.Qolo(target.qoloId), context)
                            // Only a resolved effective melody is an actual use.
                            if (item.usesWeeklyQinto) {
                                (listOfNotNull(target.effectiveMelodyId) + target.melodyCandidateIds)
                                    .distinct().filter { it in weeklyAssignments }
                                    .forEach { add(SearchContentRef.Melody(it), context) }
                            } else {
                                target.effectiveMelodyId?.let { add(SearchContentRef.Melody(it), context) }
                            }
                            addVerses(target.verses)
                        }
                    }
                }
            }
            return LiturgicalRelationshipLookup(result.mapValues { it.value.toList() })
        }
    }
}

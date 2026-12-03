package org.syriacplatform.search.navigation

import kotlin.test.*
import kotlinx.coroutines.test.runTest
import org.syriacplatform.common.types.*
import org.syriacplatform.content.models.*
import org.syriacplatform.content.runtime.RuntimeContent
import org.syriacplatform.content.runtime.RuntimeContentIndex
import org.syriacplatform.search.relationships.LiturgicalRelationshipLookup
import org.syriacplatform.search.models.*

class SearchNavigationResolverTest {
    private val text = TextId(1)
    private val petgomo = PetgomoId(1)
    private val qolo = QoloId(1)
    private val melody = MelodyId(1)
    private val candidate = MelodyId(2)
    private val first = LiturgicalItemId(1)
    private val second = LiturgicalItemId(2)
    private val third = LiturgicalItemId(3)
    private val fourth = LiturgicalItemId(4)

    private fun fixture() = RuntimeContent(
        entryPoints = emptyList(), occasions = listOf(Occasion(OccasionId(1), "A", null, listOf(PrayerSequenceId(1), PrayerSequenceId(1))), Occasion(OccasionId(2), "B", null, listOf(PrayerSequenceId(1)))), prayers = emptyList(),
        prayerSequences = listOf(
            PrayerSequence(PrayerSequenceId(1), PrayerId(1), listOf(first, second, first, third, fourth)),
            PrayerSequence(PrayerSequenceId(2), PrayerId(1), listOf(first))
        ),
        liturgicalItems = listOf(
            LiturgicalItem(first, LiturgicalItemTarget.Qolo(qolo, melody, listOf(melody, candidate),
                listOf(TextOccurrence(TextOccurrenceId(1), text, petgomo),
                    TextOccurrence(TextOccurrenceId(2), text))), locationTitle = "ܩܠܐ"),
            LiturgicalItem(second, LiturgicalItemTarget.Text(text, petgomo)),
            LiturgicalItem(third, LiturgicalItemTarget.UnresolvedQolo(
                listOf(TextOccurrence(TextOccurrenceId(3), text)))),
            LiturgicalItem(fourth, LiturgicalItemTarget.NonMelodicText(
                listOf(TextOccurrence(TextOccurrenceId(4), text))))
        ),
        texts = emptyList(), petgomos = emptyList(), qolos = emptyList(),
        melodies = emptyList(), qintos = emptyList(), melodyQintoAssignments = emptyList()
    )

    private fun hit(ref: SearchContentRef, field: SearchField, context: SearchLiturgicalContext?) =
        SearchHit(SearchMatch(ref, field, "syr"), context)

    @Test fun preservesEveryRepeatedOccurrenceAndOccasionPath() = runTest {
        val content = fixture()
        val resolver = SearchNavigationResolver(RuntimeContentIndex.from(content))
        val ref = SearchContentRef.Text(text)
        val contexts = LiturgicalRelationshipLookup.prepare(content).contextsFor(ref)
        assertEquals(9, contexts.size)
        for (context in contexts) {
            val resolved = assertNotNull(resolver.resolve(hit(ref, SearchField.TEXT, context)))
            assertEquals(context, resolved.context)
            if (context.sequenceId == PrayerSequenceId(1)) {
                assertEquals(listOf(OccasionId(1), OccasionId(1), OccasionId(2)), resolved.occasionPaths.map { it.occasionId })
                assertEquals(listOf(0, 1, 0), resolved.occasionPaths.map { it.sequencePosition })
            } else assertTrue(resolved.occasionPaths.isEmpty())
        }
    }

    @Test fun rejectsWrongPositionOccurrenceAndContent() {
        val resolver = SearchNavigationResolver(RuntimeContentIndex.from(fixture()))
        val context = SearchLiturgicalContext(PrayerSequenceId(1), first, 2, TextOccurrenceId(2), 1)
        val ref = SearchContentRef.Text(text)
        assertNotNull(resolver.resolve(hit(ref, SearchField.TEXT, context)))
        assertNull(resolver.resolve(hit(ref, SearchField.TEXT, context.copy(itemPosition = 1))))
        assertNull(resolver.resolve(hit(ref, SearchField.TEXT, context.copy(versePosition = 0))))
        assertNull(resolver.resolve(hit(ref, SearchField.TEXT, context.copy(occurrenceId = TextOccurrenceId(99)))))
        assertNull(resolver.resolve(hit(SearchContentRef.Text(TextId(99)), SearchField.TEXT, context)))
        assertNull(resolver.resolve(hit(ref, SearchField.TEXT, null)))
    }

    @Test fun validatesAllSearchFieldsAndRejectsCandidateMelody() = runTest {
        val content = fixture()
        val resolver = SearchNavigationResolver(RuntimeContentIndex.from(content))
        val lookup = LiturgicalRelationshipLookup.prepare(content)
        val refs = listOf(
            SearchContentRef.Petgomo(petgomo) to SearchField.PETGOMO,
            SearchContentRef.Qolo(qolo) to SearchField.QOLO_NAME,
            SearchContentRef.Melody(melody) to SearchField.MELODY_NAME,
            SearchContentRef.Location(first) to SearchField.LOCATION_TITLE
        )
        for ((ref, field) in refs) {
            val contexts = lookup.contextsFor(ref)
            assertTrue(contexts.isNotEmpty())
            contexts.forEach { assertNotNull(resolver.resolve(hit(ref, field, it))) }
        }
        val context = lookup.contextsFor(SearchContentRef.Melody(melody)).first()
        assertNull(resolver.resolve(hit(SearchContentRef.Melody(candidate), SearchField.MELODY_NAME, context)))
    }
}

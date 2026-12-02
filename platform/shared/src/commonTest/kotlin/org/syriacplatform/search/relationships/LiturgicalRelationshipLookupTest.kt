package org.syriacplatform.search.relationships

import kotlin.test.*
import kotlinx.coroutines.test.runTest
import org.syriacplatform.common.types.*
import org.syriacplatform.content.models.*
import org.syriacplatform.content.runtime.RuntimeContent
import org.syriacplatform.search.models.*

class LiturgicalRelationshipLookupTest {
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
        entryPoints = emptyList(), occasions = emptyList(), prayers = emptyList(),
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

    @Test fun preservesRepeatedItemsAndVersesInSequenceOrder() = runTest {
        val lookup = LiturgicalRelationshipLookup.prepare(fixture())
        val contexts = lookup.contextsFor(SearchContentRef.Text(text))
        assertEquals(9, contexts.size)
        assertEquals(listOf(0, 0, 1, 2, 2, 3, 4, 0, 0), contexts.map { it.itemPosition })
        assertEquals(listOf(0, 1, null, 0, 1, 0, 0, 0, 1), contexts.map { it.versePosition })
        assertEquals(PrayerSequenceId(2), contexts.last().sequenceId)
        assertEquals(TextOccurrenceId(1), contexts.first().occurrenceId)
        assertNull(contexts[2].occurrenceId)
    }

    @Test fun petgomoUsesAreContextual() = runTest {
        val lookup = LiturgicalRelationshipLookup.prepare(fixture())
        val contexts = lookup.contextsFor(SearchContentRef.Petgomo(petgomo))
        assertEquals(4, contexts.size)
        assertEquals(listOf(0, 1, 2, 0), contexts.map { it.itemPosition })
    }

    @Test fun qoloMelodyAndLocationUseItemContext() = runTest {
        val lookup = LiturgicalRelationshipLookup.prepare(fixture())
        val contexts = lookup.contextsFor(SearchContentRef.Qolo(qolo))
        assertEquals(3, contexts.size)
        assertTrue(contexts.all { it.versePosition == null })
        assertEquals(contexts, lookup.contextsFor(SearchContentRef.Melody(melody)))
        assertEquals(contexts, lookup.contextsFor(SearchContentRef.Location(first)))
        assertTrue(lookup.contextsFor(SearchContentRef.Melody(candidate)).isEmpty())
    }

    @Test fun unreferencedContentHasNoInventedContext() = runTest {
        val lookup = LiturgicalRelationshipLookup.prepare(fixture().copy(prayerSequences = emptyList()))
        assertTrue(lookup.contextsFor(SearchContentRef.Text(text)).isEmpty())
    }
}

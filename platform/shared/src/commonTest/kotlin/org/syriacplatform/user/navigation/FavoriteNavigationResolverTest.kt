package org.syriacplatform.user.navigation

import kotlin.test.*
import org.syriacplatform.common.types.*
import org.syriacplatform.content.models.*
import org.syriacplatform.content.runtime.*
import org.syriacplatform.packageformat.loading.*
import org.syriacplatform.user.models.*
import org.syriacplatform.user.storage.*
import kotlinx.coroutines.test.runTest

class FavoriteNavigationResolverTest {
    private val item = LiturgicalItemId(10)
    private val other = LiturgicalItemId(11)
    private fun index(sequence: Long, items: List<LiturgicalItemId>, text: String = "original") =
        RuntimeContentIndex.from(RuntimeContent(
            entryPoints = emptyList(),
            occasions = listOf(Occasion(OccasionId(1), "A", null, listOf(PrayerSequenceId(sequence))),
                Occasion(OccasionId(2), "B", null, listOf(PrayerSequenceId(sequence)))),
            prayers = emptyList(),
            prayerSequences = listOf(PrayerSequence(PrayerSequenceId(sequence), PrayerId(3), items)),
            liturgicalItems = listOf(item, other).map { LiturgicalItem(it, LiturgicalItemTarget.Text(TextId(1), null)) },
            texts = listOf(TextContent(TextId(1), text, emptyList())), petgomos = emptyList(), qolos = emptyList(),
            melodies = emptyList(), qintos = emptyList(), melodyQintoAssignments = emptyList()
        ))

    private fun daily(sequence: Long) = ShhimoDailyNavigation(1,
        listOf(ShhimoDailyNavigationDay(2, prayers = listOf(ShhimoDailyNavigationPrayer(3, sequence)))))

    @Test fun occasionReorderAndRemoval() {
        val target = FavoriteTarget.OccasionPrayer(1, 3, 10)
        assertEquals(0, FavoriteNavigationResolver(index(1, listOf(item, other))).resolve(target)?.itemPosition)
        assertEquals(1, FavoriteNavigationResolver(index(1, listOf(other, item))).resolve(target)?.itemPosition)
        assertNull(FavoriteNavigationResolver(index(1, listOf(other))).resolve(target))
        assertNotNull(FavoriteNavigationResolver(index(1, listOf(item))).resolve(target))
    }

    @Test fun sharedOccurrenceHasSeparateOccasionIdentity() {
        val first = FavoriteTarget.OccasionPrayer(1, 3, 10)
        val second = first.copy(occasionId = 2)
        assertNotEquals(first, second)
        val resolver = FavoriteNavigationResolver(index(1, listOf(item)))
        assertNotNull(resolver.resolve(first))
        assertNotNull(resolver.resolve(second))
        assertNull(resolver.resolve(first.copy(occasionId = 99)))
    }

    @Test fun dailySequenceRenumberingAndWrongContext() {
        val target = FavoriteTarget.BookPrayer(1, 2, 3, 10)
        assertEquals(PrayerSequenceId(1), FavoriteNavigationResolver(index(1, listOf(item)), daily(1)).resolve(target)?.sequenceId)
        val resolver = FavoriteNavigationResolver(index(9, listOf(other, item)), daily(9))
        assertEquals(FavoriteNavigationTarget(PrayerSequenceId(9), item, 1), resolver.resolve(target))
        assertNull(resolver.resolve(target.copy(dayId = 3)))
        assertNull(resolver.resolve(target.copy(bookId = 2)))
        assertNull(resolver.resolve(target.copy(prayerId = 4)))
    }

    @Test fun favoritesFollowCurrentOrderAndKeepMissingEntries() {
        fun entry(id: Long) = org.syriacplatform.user.models.FavoriteEntry(
            FavoriteTarget.OccasionPrayer(1, 3, id), id,
            org.syriacplatform.user.models.FavoriteDisplaySnapshot("saved title", "saved path"))
        val entries = listOf(entry(99), entry(10), entry(11))
        val resolver = FavoriteNavigationResolver(index(1, listOf(other, item)))
        val ordered = resolver.ordered(entries)
        assertEquals(listOf(11L, 10L, 99L), ordered.map { it.target.liturgicalItemId })
        assertEquals(entries.first(), ordered.last())
        assertEquals("A", ordered.first().displaySnapshot.path)
        assertEquals(listOf(10L, 11L, 99L),
            FavoriteNavigationResolver(index(1, listOf(item, other))).ordered(entries).map { it.target.liturgicalItemId })
    }

    @Test fun ambiguousRepeatedReferenceDoesNotResolve() {
        val resolver = FavoriteNavigationResolver(index(1, listOf(item, item)))
        assertNull(resolver.resolve(FavoriteTarget.OccasionPrayer(1, 3, 10)))
    }

    @Test fun persistedBookFavoriteSurvivesMissingAmbiguousAndRestoredContent() = runTest {
        val persistence = object : FavoritesPersistence {
            var raw: String? = null
            override suspend fun read() = raw
            override suspend fun writeAtomically(content: String) { raw = content }
        }
        val target = FavoriteTarget.BookPrayer(1, 2, 3, 10)
        val entry = FavoriteEntry(target, 123L, FavoriteDisplaySnapshot("original", "saved path"))
        JsonFavoritesStore(persistence).add(entry)
        val originalBytes = persistence.raw
        val missing = FavoriteNavigationResolver(index(9, listOf(other)), daily(9))
        val ambiguous = FavoriteNavigationResolver(index(9, listOf(item,item)), daily(9))
        val restored = FavoriteNavigationResolver(index(12, listOf(other,item), "edited text"), daily(12))
        for (resolver in listOf(missing, ambiguous)) {
            val store = JsonFavoritesStore(persistence)
            store.initialize()
            assertNull(resolver.resolve(target))
            assertEquals(listOf(entry),resolver.ordered(store.entries.value))
            assertEquals(originalBytes,persistence.raw)
        }
        val reopened = JsonFavoritesStore(persistence)
        reopened.initialize()
        assertEquals(FavoriteNavigationTarget(PrayerSequenceId(12),item,1),restored.resolve(target))
        val refreshed = restored.refreshed(reopened.entries.value.single())
        assertEquals("edited text",refreshed.displaySnapshot.title)
        assertEquals(entry.target,refreshed.target)
        assertEquals(entry.addedAtEpochMillis,refreshed.addedAtEpochMillis)
        assertEquals(originalBytes,persistence.raw)
    }
}

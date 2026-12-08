package org.syriacplatform.packagevalidation

import kotlin.test.*
import org.syriacplatform.content.runtime.*
import org.syriacplatform.packageformat.parsed.ParsedApplicationPackage
import org.syriacplatform.packageformat.loading.ShhimoDailyNavigation
import org.syriacplatform.user.models.*
import org.syriacplatform.user.navigation.FavoriteNavigationResolver
import org.syriacplatform.user.storage.*

/** Exhaustive old book-context favorites, using isolated in-memory persistence. */
internal object FavoriteUpdateAudit {
    suspend fun verify(old: ParsedApplicationPackage, new: ParsedApplicationPackage,
                       oldNav: ShhimoDailyNavigation, newNav: ShhimoDailyNavigation) {
        fun targets(p: ParsedApplicationPackage, nav: ShhimoDailyNavigation) =
            nav.days.flatMap { day -> day.prayers.flatMap { prayer ->
                val sequence = p.prayerSequences.single { it.id.value == prayer.sequenceId }
                sequence.liturgicalItemIds.mapIndexed { position, id ->
                    FavoriteTarget.BookPrayer(nav.bookId,day.dayId,prayer.prayerId,id.value) to
                        org.syriacplatform.user.navigation.FavoriteNavigationTarget(sequence.id,id,position)
                }
            } }.groupBy({ it.first }, { it.second })
        val before = targets(old,oldNav)
        val after = targets(new,newNav)
        val oldResolver = FavoriteNavigationResolver(RuntimeContentIndex.from(RuntimeContent.from(old)),oldNav)
        val newResolver = FavoriteNavigationResolver(RuntimeContentIndex.from(RuntimeContent.from(new)),newNav)
        val persistence = object : FavoritesPersistence {
            var raw: String? = null
            override suspend fun read() = raw
            override suspend fun writeAtomically(content: String) { raw = content }
        }
        val store = JsonFavoritesStore(persistence)
        for ((i,target) in before.keys.withIndex()) {
            assertEquals(before.getValue(target).singleOrNull(),oldResolver.resolve(target))
            store.add(FavoriteEntry(target,i.toLong(),FavoriteDisplaySnapshot("saved title","saved path")))
        }
        val saved = store.entries.value
        val raw = persistence.raw
        val reopened = JsonFavoritesStore(persistence)
        reopened.initialize()
        assertEquals(saved,reopened.entries.value)
        var retained = 0
        var missing = 0
        var ambiguous = 0
        var renumbered = 0
        var reordered = 0
        for (entry in reopened.entries.value) {
            val target = entry.target as FavoriteTarget.BookPrayer
            val matches = after[target].orEmpty()
            val expected = matches.singleOrNull()
            val actual = newResolver.resolve(target)
            assertEquals(expected,actual,"Favorite target: $target")
            val refreshed = newResolver.refreshed(entry)
            assertEquals(entry.target,refreshed.target)
            assertEquals(entry.addedAtEpochMillis,refreshed.addedAtEpochMillis)
            if (actual == null) {
                assertEquals(entry,refreshed)
                if (matches.isEmpty()) missing++ else ambiguous++
            } else {
                retained++
                val previous = before.getValue(target).singleOrNull()
                if (previous != null && previous.sequenceId != actual.sequenceId) renumbered++
                if (previous != null && previous.itemPosition != actual.itemPosition) reordered++
            }
        }
        assertEquals(saved.map { it.target }.toSet(),newResolver.ordered(saved).map { it.target }.toSet())
        assertEquals(saved,reopened.entries.value)
        assertEquals(raw,persistence.raw)
        val restored = JsonFavoritesStore(persistence)
        restored.initialize()
        for (entry in restored.entries.value) {
            assertEquals(before.getValue(entry.target as FavoriteTarget.BookPrayer).singleOrNull(),oldResolver.resolve(entry.target))
        }
        println("FAVORITE_UPDATE saved=${saved.size} retained=$retained missing=$missing ambiguous=$ambiguous renumbered=$renumbered reordered=$reordered persistenceUnchanged=true")
    }
}

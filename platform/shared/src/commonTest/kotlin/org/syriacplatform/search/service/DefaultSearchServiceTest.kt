package org.syriacplatform.search.service

import kotlin.test.*
import kotlinx.coroutines.test.runTest
import org.syriacplatform.common.types.*
import org.syriacplatform.content.models.*
import org.syriacplatform.content.runtime.RuntimeContent
import org.syriacplatform.search.models.*

class DefaultSearchServiceTest {
    private val item = LiturgicalItemId(1)
    private fun service() = DefaultSearchService(RuntimeContent(
        entryPoints = emptyList(), occasions = emptyList(), prayers = emptyList(),
        prayerSequences = listOf(PrayerSequence(PrayerSequenceId(1), PrayerId(1), listOf(item, item))),
        liturgicalItems = listOf(
            LiturgicalItem(
                item,
                LiturgicalItemTarget.NonMelodicText(
                    listOf(
                        TextOccurrence(TextOccurrenceId(1), TextId(1)),
                        TextOccurrence(TextOccurrenceId(2), TextId(1))
                    )
                )
            )
        ),
        texts = listOf(TextContent(TextId(1), "ܡܰܠܟܳܐ", listOf(TextTranslation("en", "Amen"), TextTranslation("fr", "Amen"))),
            TextContent(TextId(2), "ܡܠܟܐ", emptyList())),
        petgomos = emptyList(), qolos = emptyList(), melodies = emptyList(),
        qintos = emptyList(), melodyQintoAssignments = emptyList()
    ))

    @Test fun contextualPaginationPreservesRepeatedUses() = runTest {
        val service = service()
        val query = SearchQuery("ܡܠܟܐ", limit = 3)
        val first = service.search(query)
        assertEquals(3, first.hits.size)
        assertEquals(3, first.nextOffset)
        val second = service.search(query.copy(offset = 3))
        assertEquals(1, second.hits.size)
        assertNull(second.nextOffset)
        val contexts = (first.hits + second.hits).map { requireNotNull(it.context) }
        assertEquals(listOf(0, 0, 1, 1), contexts.map { it.itemPosition })
        assertEquals(listOf(0, 1, 0, 1), contexts.map { it.versePosition })
    }

    @Test fun canonicalModeIncludesUnreferencedContent() = runTest {
        val page = service().search(SearchQuery("ܡܠܟܐ", resultMode = SearchResultMode.CANONICAL))
        assertEquals(2, page.hits.size)
        assertTrue(page.hits.all { it.context == null })
    }

    @Test fun exactPageBoundaryAndOutOfRangeOffset() = runTest {
        val service = service()
        val query = SearchQuery("ܡܠܟܐ", limit = 4)
        assertNull(service.search(query).nextOffset)
        assertTrue(service.search(query.copy(offset = 4)).hits.isEmpty())
    }

    @Test fun precisionAndCacheClearingPreserveResults() = runTest {
        val service = service()
        val query = SearchQuery("ܡܠܟܐ")
        val first = service.search(query)
        assertTrue(service.search(query.copy(precision = SearchPrecision.PRECISE)).hits.isEmpty())
        service.clearPreparedContent()
        assertEquals(first, service.search(query))
    }

    @Test fun emptyQueryReturnsNoResults() = runTest {
        assertEquals(SearchPage(emptyList()), service().search(SearchQuery("  ")))
    }

    @Test fun multilingualCanonicalHitPreservesLanguages() = runTest {
        val page = service().search(SearchQuery("Amen", resultMode = SearchResultMode.CANONICAL))
        assertEquals(1, page.hits.size)
        assertEquals(setOf("en", "fr"), page.hits.single().matchedLanguages)
        assertNull(page.nextOffset)
    }

    @Test fun multilingualContextualHitsPreservePositionsAndPagination() = runTest {
        val service = service()
        val query = SearchQuery("Amen", limit = 3)
        val first = service.search(query)
        val second = service.search(query.copy(offset = 3))
        val hits = first.hits + second.hits
        assertEquals(4, hits.size)
        assertEquals(3, first.nextOffset)
        assertNull(second.nextOffset)
        assertTrue(hits.all { it.matchedLanguages == setOf("en", "fr") })
        assertEquals(listOf(0, 0, 1, 1), hits.map { it.context!!.itemPosition })
        assertEquals(listOf(0, 1, 0, 1), hits.map { it.context!!.versePosition })
        val french = service.search(query.copy(languages = setOf("fr")))
        assertTrue(french.hits.all { it.matchedLanguages == setOf("fr") })
        assertEquals(3, french.hits.size)
    }
}

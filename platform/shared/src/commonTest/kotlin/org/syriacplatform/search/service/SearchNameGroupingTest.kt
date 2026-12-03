package org.syriacplatform.search.service

import kotlin.test.*
import kotlinx.coroutines.test.runTest
import org.syriacplatform.common.types.*
import org.syriacplatform.common.result.Result
import org.syriacplatform.content.models.*
import org.syriacplatform.content.runtime.*
import org.syriacplatform.search.models.*

class SearchNameGroupingTest {
    private val first = LiturgicalItemId(1)
    private val second = LiturgicalItemId(2)
    private val sequence = PrayerSequenceId(1)
    private val name = "ܡܠܟܐ"
    private fun content() = RuntimeContent(
        entryPoints = emptyList(), occasions = emptyList(),
        prayers = listOf(Prayer(PrayerId(1), "Prayer", null)),
        prayerSequences = listOf(PrayerSequence(sequence, PrayerId(1), listOf(first, second, first))),
        liturgicalItems = listOf(
            LiturgicalItem(first, LiturgicalItemTarget.Qolo(QoloId(1), MelodyId(1), emptyList(), emptyList()), locationTitle = name),
            LiturgicalItem(second, LiturgicalItemTarget.Qolo(QoloId(2), MelodyId(2), emptyList(), emptyList()), locationTitle = name)
        ),
        texts = listOf(TextContent(TextId(1), name, emptyList())),
        petgomos = emptyList(),
        qolos = listOf(Qolo(QoloId(1), GroupId(1), 1, name, name, null),
            Qolo(QoloId(2), GroupId(1), 2, name, name, null)),
        melodies = listOf(Melody(MelodyId(1), QoloId(1), name, name, false),
            Melody(MelodyId(2), QoloId(2), name, name, false)),
        qintos = emptyList(), melodyQintoAssignments = emptyList()
    )
    private fun bridge(): RepositorySearchService {
        val snapshot = content()
        return RepositorySearchService(object : RuntimeContentSource {
            override suspend fun loadRuntimeContent(): Result<RuntimeContent> = Result.Success(snapshot)
        })
    }
    private val query = SearchQuery(name, resultMode = SearchResultMode.CANONICAL, limit = 1)

    @Test fun canonicalNamesMergeBeforePaginationAndKeepAllUses() = runTest {
        val service = bridge()
        try {
            val firstPage = assertIs<Result.Success<*>>(service.searchPresentation(query))
            val page = firstPage.data as org.syriacplatform.search.presentation.SearchPresentationPage
            assertEquals(SearchField.TEXT, page.results.single().hit.match.field)
            assertEquals(1, page.nextOffset)
            val names = (service.searchPresentation(query.copy(offset = 1)) as Result.Success).data
            assertNull(names.nextOffset)
            val result = names.results.single()
            assertEquals(name, result.originalText)
            assertEquals(setOf(0, 1, 2), result.canonicalUses.map { it.hit.context!!.itemPosition }.toSet())
            assertEquals(3, result.canonicalUses.size)
            assertTrue(result.canonicalUses.all { it.navigationTarget != null })
        } finally { service.shutdown() }
    }

    @Test fun contextualNamesKeepRepeatedPositionsButNotDuplicateFields() = runTest {
        val service = bridge()
        try {
            val contextual = query.copy(resultMode = SearchResultMode.LITURGICAL, limit = 2)
            val firstPage = (service.searchPresentation(contextual) as Result.Success).data
            assertEquals(2, firstPage.nextOffset)
            val secondPage = (service.searchPresentation(contextual.copy(offset = 2)) as Result.Success).data
            assertNull(secondPage.nextOffset)
            val results = firstPage.results + secondPage.results
            assertEquals(3, results.size)
            assertEquals(setOf(0, 1, 2), results.map { it.hit.context!!.itemPosition }.toSet())
        } finally { service.shutdown() }
    }

    @Test fun rawCanonicalIdentitiesAndExplicitScopeRemainAvailable() = runTest {
        val service = DefaultSearchService(content())
        assertEquals(7, service.search(query.copy(limit = 50)).hits.size)
        val scoped = service.searchForPresentation(query.copy(fields = setOf(SearchField.MELODY_NAME)))
        assertEquals(SearchField.MELODY_NAME, scoped.hits.single().match.field)
        assertEquals(1, scoped.hits.single().equivalentNameMatches.size)
        assertNull(scoped.nextOffset)
    }
}

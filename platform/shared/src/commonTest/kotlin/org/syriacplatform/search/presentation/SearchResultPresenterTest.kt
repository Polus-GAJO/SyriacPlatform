package org.syriacplatform.search.presentation

import kotlin.test.*
import kotlinx.coroutines.test.runTest
import org.syriacplatform.common.types.*
import org.syriacplatform.content.models.*
import org.syriacplatform.content.runtime.*
import org.syriacplatform.search.models.*
import org.syriacplatform.search.service.DefaultSearchService

class SearchResultPresenterTest {
    private val item = LiturgicalItemId(1)
    private val content = RuntimeContent(
        entryPoints = emptyList(), occasions = emptyList(),
        prayers = listOf(Prayer(PrayerId(1), "Evening", null)),
        prayerSequences = listOf(PrayerSequence(PrayerSequenceId(1), PrayerId(1), listOf(item, item))),
        liturgicalItems = listOf(LiturgicalItem(item, LiturgicalItemTarget.NonMelodicText(
            listOf(TextOccurrence(TextOccurrenceId(1), TextId(1)),
                TextOccurrence(TextOccurrenceId(2), TextId(1)))
        ), locationTitle = "ܩܠܐ")),
        texts = listOf(TextContent(TextId(1), "ܫܠܳܡܳܐ", listOf(
            TextTranslation("en", "Peace"), TextTranslation("en", "Other"),
            TextTranslation("fr", "Paix")
        ))),
        petgomos = emptyList(), qolos = emptyList(), melodies = emptyList(),
        qintos = emptyList(), melodyQintoAssignments = emptyList()
    )
    private val presenter = SearchResultPresenter(RuntimeContentIndex.from(content))

    @Test fun translationResultsPreserveOriginalAndExactEvidence() = runTest {
        val query = SearchQuery("peace", resultMode = SearchResultMode.CANONICAL)
        val result = presenter.present(DefaultSearchService(content).search(query), query).single()
        assertEquals("ܫܠܳܡܳܐ", result.originalText)
        assertEquals(listOf(SearchDisplayText("en", "Peace", listOf(SearchHighlightRange(0, 5)))), result.matchedTexts)
        assertNull(result.labels)
    }

    @Test fun contextualResultsPreserveOrderAndLabels() = runTest {
        val query = SearchQuery("ܫܠܡܐ")
        val results = presenter.present(DefaultSearchService(content).search(query), query)
        assertEquals(4, results.size)
        assertEquals(listOf(0, 0, 1, 1), results.map { it.hit.context!!.itemPosition })
        assertEquals(listOf(0, 1, 0, 1), results.map { it.hit.context!!.versePosition })
        assertTrue(results.all { it.labels?.prayerName == "Evening" && it.labels.locationTitle == "ܩܠܐ" })
        assertTrue(results.all { it.matchedTexts == listOf(SearchDisplayText("syr", "ܫܠܳܡܳܐ", listOf(SearchHighlightRange(0, "ܫܠܳܡܳܐ".length)))) })
    }

    @Test fun missingReferenceIsNotAnEmptyResult() {
        val hit = SearchHit(SearchMatch(SearchContentRef.Text(TextId(999)), SearchField.TEXT, "syr"))
        assertFailsWith<NoSuchElementException> { presenter.present(hit, SearchQuery("ܫܠܡܐ")) }
    }
}

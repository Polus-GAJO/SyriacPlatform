package org.syriacplatform.search.engine

import kotlin.test.*
import kotlinx.coroutines.test.runTest
import org.syriacplatform.common.types.TextId
import org.syriacplatform.content.models.TextContent
import org.syriacplatform.content.models.TextTranslation
import org.syriacplatform.content.runtime.RuntimeContent
import org.syriacplatform.search.corpus.PreparedSearchCorpus
import org.syriacplatform.search.models.*

class PreparedLinearSearchEngineTest {
    private val engine = PreparedLinearSearchEngine()
    private suspend fun corpus(precision: SearchPrecision = SearchPrecision.NORMAL) =
        PreparedSearchCorpus.prepare(RuntimeContent(
            entryPoints = emptyList(), occasions = emptyList(), prayers = emptyList(),
            prayerSequences = emptyList(), liturgicalItems = emptyList(),
            texts = listOf(
                TextContent(TextId(1), "ܡܰܠܟܳܐ ܛܒܐ", listOf(TextTranslation("en", "Good king"))),
                TextContent(TextId(2), "ܛܒܐ ܡܠܟܐ", listOf(TextTranslation("de", "Guter König"))),
                TextContent(TextId(3), "ܡܠܟ", emptyList())
            ), petgomos = emptyList(), qolos = emptyList(), melodies = emptyList(),
            qintos = emptyList(), melodyQintoAssignments = emptyList()
        ), precision)

    @Test fun wholeWordAndSubstringDiffer() = runTest {
        val corpus = corpus()
        val query = SearchQuery("ܡܠܟ", matchMode = SearchMatchMode.WHOLE_WORD)
        assertEquals(listOf(SearchContentRef.Text(TextId(3))), engine.findMatches(corpus, query).map { it.content })
        assertEquals(3, engine.findMatches(corpus, query.copy(matchMode = SearchMatchMode.SUBSTRING)).size)
    }

    @Test fun phraseAndAllWordsDiffer() = runTest {
        val corpus = corpus()
        val query = SearchQuery("ܡܠܟܐ ܛܒܐ")
        assertEquals(1, engine.findMatches(corpus, query).size)
        assertEquals(2, engine.findMatches(corpus, query.copy(matchMode = SearchMatchMode.ALL_WORDS)).size)
    }

    @Test fun languagesAndFieldsFilter() = runTest {
        val corpus = corpus()
        val query = SearchQuery("KÖNIG", languages = setOf("de"))
        assertEquals("de", engine.findMatches(corpus, query).single().language)
        assertTrue(engine.findMatches(corpus, query.copy(languages = setOf("en"))).isEmpty())
        assertTrue(engine.findMatches(corpus, query.copy(fields = setOf(SearchField.QOLO_NAME))).isEmpty())
    }

    @Test fun emptyAndMisspelledQueriesDoNotMatch() = runTest {
        val corpus = corpus()
        for (query in listOf("", "  ", "܀", "ܡܠܩܐ", "konig")) {
            assertTrue(engine.findMatches(corpus, SearchQuery(query)).isEmpty())
        }
    }

    @Test fun preciseMatchingPreservesVowels() = runTest {
        val corpus = corpus(SearchPrecision.PRECISE)
        val query = SearchQuery("ܡܠܟܐ", precision = SearchPrecision.PRECISE)
        assertEquals(SearchContentRef.Text(TextId(2)), engine.findMatches(corpus, query).single().content)
        assertFailsWith<IllegalArgumentException> { engine.findMatches(corpus, query.copy(precision = SearchPrecision.NORMAL)) }
    }
}

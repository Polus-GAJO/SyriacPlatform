package org.syriacplatform.search.presentation

import kotlin.test.*
import org.syriacplatform.search.models.*

class SearchMatchHighlighterTest {
    private val highlighter = SearchMatchHighlighter()
    private fun marked(text: String, language: String, query: SearchQuery) =
        highlighter.ranges(text, language, query).map { text.substring(it.start, it.endExclusive) }

    @Test fun syriacMarksAndRepeatedWords() {
        assertEquals(listOf("ܡܰܠܟܳܐ", "ܡܠܟܐ"), marked("ܡܰܠܟܳܐ ܀ ܡܠܟܐ", "syr", SearchQuery("ܡܠܟܐ")))
    }

    @Test fun arabicMarksAndTatweel() {
        assertEquals(listOf("السَّلَـامُ"), marked("السَّلَـامُ معكم", "ar", SearchQuery("السلام")))
        assertEquals(listOf("أمل"), marked("أمل", "ar", SearchQuery("امل")))
        assertTrue(marked("أمل", "ar", SearchQuery("امل", precision = SearchPrecision.PRECISE)).isEmpty())
        assertEquals(listOf("مُؤْمِن"), marked("مُؤْمِن", "ar", SearchQuery("مومن")))
        assertEquals(listOf("السَّمَاء"), marked("السَّمَاء", "ar", SearchQuery("السماء")))
        assertTrue(marked("السَّمَاء", "ar", SearchQuery("السما")).isEmpty())
        assertEquals(listOf("إِيمَان"), marked("ܡܠܟܐ إِيمَان", "syr", SearchQuery("ايمان")))
    }

    @Test fun westernCaseAndCanonicalComposition() {
        assertEquals(listOf("Lumie\u0300re"), marked("La Lumie\u0300re", "fr", SearchQuery("lumière")))
        assertEquals(listOf("KÖNIG"), marked("KÖNIG", "de", SearchQuery("könig")))
        assertTrue(marked("schön", "de", SearchQuery("schon")).isEmpty())
    }

    @Test fun phraseAcrossSeparators() {
        assertEquals(listOf("peace,  hope"), marked("peace,  hope!", "en", SearchQuery("peace hope")))
    }

    @Test fun allWordsAndWordBoundaries() {
        val query = SearchQuery("peace hope", matchMode = SearchMatchMode.ALL_WORDS)
        assertEquals(listOf("Peace", "hope"), marked("Peace and hope", "en", query))
        assertTrue(marked("Peace and love", "en", query).isEmpty())
        assertTrue(marked("peaceful", "en", SearchQuery("peace")).isEmpty())
        assertEquals(listOf("peace"), marked("peaceful", "en", SearchQuery("peace", matchMode = SearchMatchMode.SUBSTRING)))
    }

    @Test fun preciseAndOverlappingMatches() {
        assertTrue(marked("ܡܰܠܟܳܐ", "syr", SearchQuery("ܡܠܟܐ", precision = SearchPrecision.PRECISE)).isEmpty())
        assertEquals(listOf("ܡܰܠܟܳܐ"), marked("ܡܰܠܟܳܐ", "syr", SearchQuery("ܡܰܠܟܳܐ", precision = SearchPrecision.PRECISE)))
        assertEquals(listOf("anana"), marked("banana", "en", SearchQuery("ana", matchMode = SearchMatchMode.SUBSTRING)))
    }
}

package org.syriacplatform.search.corpus

import kotlin.test.*
import kotlinx.coroutines.test.runTest
import org.syriacplatform.common.types.*
import org.syriacplatform.content.models.*
import org.syriacplatform.content.runtime.RuntimeContent
import org.syriacplatform.search.models.*

class PreparedSearchCorpusTest {
    private fun fixture() = RuntimeContent(
        entryPoints = emptyList(), occasions = emptyList(), prayers = emptyList(),
        prayerSequences = emptyList(),
        liturgicalItems = listOf(
            LiturgicalItem(LiturgicalItemId(1), LiturgicalItemTarget.Text(TextId(1)), locationTitle = "ܩܠܐ"),
            LiturgicalItem(LiturgicalItemId(2), LiturgicalItemTarget.Text(TextId(1)))
        ),
        texts = listOf(TextContent(TextId(1), "ܡܰܠܟܳܐ", listOf(
            TextTranslation("de", "König"), TextTranslation("fr", "  ")
        ))),
        petgomos = listOf(Petgomo(PetgomoId(1), "ܫܠܡܐ", emptyList())),
        qolos = listOf(Qolo(QoloId(1), GroupId(1), 1L, "ܩܠܐ", "legacy", null)),
        melodies = listOf(Melody(MelodyId(1), QoloId(1), "ܢܥܝܡ", "legacy", false)),
        qintos = emptyList(), melodyQintoAssignments = emptyList()
    )

    @Test fun preparesCanonicalContentWithoutExpandingOccurrences() = runTest {
        val content = fixture()
        val corpus = PreparedSearchCorpus.prepare(content)
        assertEquals(6, corpus.documents.size)
        val texts = corpus.documents.filter { it.match.field == SearchField.TEXT }
        assertEquals(2, texts.size)
        assertEquals(listOf("ܡܠܟܐ", "könig"), texts.map { it.normalizedText })
        assertTrue(texts.all { it.match.content == SearchContentRef.Text(TextId(1)) })
        assertEquals("ܡܰܠܟܳܐ", content.texts.single().syriac)
        assertFalse(corpus.documents.any { it.normalizedText == "legacy" })
        assertEquals(1, corpus.documents.count { it.match.field == SearchField.LOCATION_TITLE })
    }

    @Test fun preciseCorpusIsPreparedSeparately() = runTest {
        val corpus = PreparedSearchCorpus.prepare(fixture(), SearchPrecision.PRECISE)
        assertEquals(SearchPrecision.PRECISE, corpus.precision)
        assertEquals("ܡܰܠܟܳܐ", corpus.documents.first().normalizedText)
    }

    @Test fun emptyContentProducesEmptyCorpus() = runTest {
        val content = fixture().copy(texts = emptyList(), petgomos = emptyList(),
            qolos = emptyList(), melodies = emptyList(), liturgicalItems = emptyList())
        assertTrue(PreparedSearchCorpus.prepare(content).documents.isEmpty())
    }
}

package org.syriacplatform.buildtools.packagebuilder

import org.syriacplatform.buildtools.source.AuthorSourceData
import org.syriacplatform.buildtools.source.models.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ShhimoPackageNotesTest {
    private fun source(notes: List<NoteSource>) = AuthorSourceData(
        occasion = OccasionSource(null, 1, "Test", null, null),
        prayers = listOf(PrayerSource(1, "Prayer")),
        occasionLinks = emptyList(),
        existsIn = listOf(
            ExistsInSource(1, 1, 1, 1, null, null, null, 10, 1),
            ExistsInSource(2, 2, 1, 1, null, null, null, 10, 1),
            ExistsInSource(3, 3, 1, 1, null, null, null, 20, 1),
            ExistsInSource(4, 4, 1, 1, null, null, null, 40, 1),
            ExistsInSource(5, 1, 2, 1, null, null, null, 50, 1)
        ),
        existsInTexts = (1L..5L).map { ExistsInTextSource(it, 1, it, 1) },
        petExis = emptyList(),
        qolos = emptyList(),
        texts = listOf(TextSource(1, "Text", null, null, null, null)),
        petgomos = emptyList(),
        melodies = emptyList(),
        qintos = emptyList(),
        notes = notes
    )

    @Test
    fun includesOnlyReferencedPublishedNotesOnce() {
        val content = ShhimoDailyPackageBuilder().build(source(listOf(
            NoteSource(10, "Published note", "PUBLISHED"),
            NoteSource(20, "Private note", "ARCHIVE"),
            NoteSource(30, "Unreferenced note", "PUBLISHED"),
            NoteSource(50, "Other book", "PUBLISHED")
        )), 1).content
        assertEquals(listOf(SchemaV1PackageNote(10, "Published note")), content.notes)
        assertEquals(listOf(10L, 10L, null, null), content.liturgicalItems.map { it.noteId })
        assertTrue(content.occasions.isEmpty())
    }

    @Test
    fun supportsSourceWithoutNotes() {
        val content = ShhimoDailyPackageBuilder().build(source(emptyList()), 1).content
        assertTrue(content.notes.isEmpty())
        assertTrue(content.liturgicalItems.all { it.noteId == null })
    }
}

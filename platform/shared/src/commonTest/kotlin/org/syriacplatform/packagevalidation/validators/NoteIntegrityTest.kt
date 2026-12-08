package org.syriacplatform.packagevalidation.validators

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.syriacplatform.common.types.OccasionId
import org.syriacplatform.common.types.PrayerId
import org.syriacplatform.common.types.PrayerSequenceId
import org.syriacplatform.content.models.Note
import org.syriacplatform.content.models.Occasion
import org.syriacplatform.content.models.PrayerSequence
import org.syriacplatform.packagevalidation.PackageValidationTestFixture.packageWith
import org.syriacplatform.packagevalidation.ValidationSeverity
import org.syriacplatform.packagevalidation.validators.references.NoteReferenceRule

class NoteIntegrityTest {
    private val occasion = Occasion(OccasionId(1), "Test", null, emptyList(), 7L)
    private val sequence = PrayerSequence(PrayerSequenceId(1), PrayerId(1), emptyList(), listOf(7L))

    @Test
    fun sharedNoteIsAllowed() {
        val content = packageWith(occasions = listOf(occasion), prayerSequences = listOf(sequence))
            .copy(notes = listOf(Note(7L, "Note")))
        assertTrue(NoteReferenceRule().validate(content).isEmpty())
    }

    @Test
    fun absentNotesAreWarnings() {
        val issues = NoteReferenceRule().validate(packageWith(occasions = listOf(occasion), prayerSequences = listOf(sequence)))
        assertEquals(2, issues.size)
        assertTrue(issues.all { it.severity == ValidationSeverity.WARNING })
    }

    @Test
    fun absentOptionalReferenceIsAllowed() {
        assertTrue(NoteReferenceRule().validate(packageWith(occasions = listOf(occasion.copy(noteId = null)))).isEmpty())
    }

    @Test
    fun duplicateNoteIdentityIsFatal() {
        val issues = IntegrityValidator().validate(packageWith().copy(notes = listOf(Note(7L, "A"), Note(7L, "B"))))
        assertEquals("notes[id=7]", issues.single().location)
        assertEquals(ValidationSeverity.FATAL, issues.single().severity)
    }

    @Test
    fun referenceValidatorIncludesNoteRule() {
        val issues = ReferenceValidator().validate(packageWith(occasions = listOf(occasion)))
        assertEquals("occasions[id=1].noteId", issues.single().location)
    }
}

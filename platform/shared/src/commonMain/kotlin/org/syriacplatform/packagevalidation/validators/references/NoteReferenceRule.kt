package org.syriacplatform.packagevalidation.validators.references

import org.syriacplatform.common.types.ErrorCode
import org.syriacplatform.packageformat.parsed.ParsedApplicationPackage
import org.syriacplatform.packagevalidation.PackageValidationRule
import org.syriacplatform.packagevalidation.ValidationIssue
import org.syriacplatform.packagevalidation.ValidationSeverity

/** Unpublished editorial notes may be absent from a package. */
class NoteReferenceRule : PackageValidationRule<ParsedApplicationPackage> {
    override fun validate(value: ParsedApplicationPackage): List<ValidationIssue> = buildList {
        val ids = value.notes.map { it.id }.toSet()
        fun check(id: Long?, location: String) {
            if (id != null && id !in ids) {
                add(ValidationIssue(ValidationSeverity.WARNING, ErrorCode.INVALID_REFERENCE,
                    "Referenced note $id is not included in the package.", location))
            }
        }
        value.occasions.forEach { check(it.noteId, "occasions[id=${it.id.value}].noteId") }
        value.prayerSequences.forEach { sequence ->
            sequence.noteIds.forEachIndexed { index, id ->
                check(id, "prayerSequences[id=${sequence.id.value}].noteIds[$index]")
            }
        }
        value.liturgicalItems.forEach { check(it.noteId, "liturgicalItems[id=${it.id.value}].noteId") }
    }
}

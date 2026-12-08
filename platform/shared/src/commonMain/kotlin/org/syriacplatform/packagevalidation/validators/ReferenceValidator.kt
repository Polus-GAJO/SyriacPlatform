package org.syriacplatform.packagevalidation.validators

import org.syriacplatform.packageformat.parsed.ParsedApplicationPackage
import org.syriacplatform.packagevalidation.PackageValidationRule
import org.syriacplatform.packagevalidation.ValidationIssue
import org.syriacplatform.packagevalidation.validators.references.NoteReferenceRule
import org.syriacplatform.packagevalidation.validators.references.EntryPointReferenceRule
import org.syriacplatform.packagevalidation.validators.references.OccasionReferenceRule
import org.syriacplatform.packagevalidation.validators.references.PrayerSequenceReferenceRule
import org.syriacplatform.packagevalidation.validators.references.PrayerSequenceLiturgicalItemReferenceRule
import org.syriacplatform.packagevalidation.validators.references.LiturgicalItemTextReferenceRule
import org.syriacplatform.packagevalidation.validators.references.LiturgicalItemPetgomoReferenceRule
import org.syriacplatform.packagevalidation.validators.references.LiturgicalItemQoloReferenceRule
import org.syriacplatform.packagevalidation.validators.references.MelodyQoloReferenceRule
import org.syriacplatform.packagevalidation.validators.references.MelodyQintoAssignmentMelodyReferenceRule
import org.syriacplatform.packagevalidation.validators.references.MelodyQintoAssignmentQintoReferenceRule
import org.syriacplatform.packagevalidation.validators.references.PerformanceMediaReferenceRule
import org.syriacplatform.packagevalidation.validators.references.MediaTimingSetReferenceRule
import org.syriacplatform.packagevalidation.validators.references.MediaSegmentReferenceRule
import org.syriacplatform.packagevalidation.validators.references.TextOccurrenceMediaSegmentReferenceRule

/**
 * منسق قواعد التحقق من المراجع بين كيانات الحزمة.
 */
class ReferenceValidator(
    private val rules:
    List<PackageValidationRule<ParsedApplicationPackage>> =
        listOf(
            EntryPointReferenceRule(),
            OccasionReferenceRule(),
            PrayerSequenceReferenceRule(),
            PrayerSequenceLiturgicalItemReferenceRule(),
            LiturgicalItemTextReferenceRule(),
            LiturgicalItemPetgomoReferenceRule(),
            LiturgicalItemQoloReferenceRule(),
            MelodyQoloReferenceRule(),
            MelodyQintoAssignmentMelodyReferenceRule(),
            MelodyQintoAssignmentQintoReferenceRule(),
            PerformanceMediaReferenceRule(),
            MediaTimingSetReferenceRule(),
            MediaSegmentReferenceRule(),
            TextOccurrenceMediaSegmentReferenceRule(),
            NoteReferenceRule()
        )
) : PackageValidationRule<ParsedApplicationPackage> {

    override fun validate(
        value: ParsedApplicationPackage
    ): List<ValidationIssue> {
        return buildList {
            rules.forEach { rule ->
                addAll(
                    rule.validate(value)
                )
            }
        }
    }
}
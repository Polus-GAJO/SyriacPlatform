package org.syriacplatform.packagevalidation

import org.syriacplatform.common.types.ErrorCode
import org.syriacplatform.packageformat.loading.ShhimoDailyNavigation
import org.syriacplatform.packageformat.parsed.ParsedApplicationPackage

/** Cross-check already decoded navigation and canonical content without reading files. */
class ShhimoNavigationContentValidator {
    fun validate(navigation: ShhimoDailyNavigation, content: ParsedApplicationPackage): List<ValidationIssue> = buildList {
        fun invalid(location: String, message: String) {
            add(ValidationIssue(ValidationSeverity.FATAL, ErrorCode.INVALID_PACKAGE_DATA, message, location))
        }
        val sequences = content.prayerSequences.groupBy { it.id.value }
        val referenced = mutableSetOf<Long>()
        for (day in navigation.days) {
            for (prayer in day.prayers) {
                val location = "book-daily-navigation.days[id=${day.dayId}].prayers[id=${prayer.prayerId}]"
                if (!referenced.add(prayer.sequenceId)) {
                    invalid(location, "Repeated navigation sequence ${prayer.sequenceId}.")
                }
                val matches = sequences[prayer.sequenceId].orEmpty()
                if (matches.size != 1) {
                    invalid(location, "Expected one canonical sequence ${prayer.sequenceId}, found ${matches.size}.")
                } else if (matches.single().prayerId.value != prayer.prayerId) {
                    invalid(location, "Navigation prayer ${prayer.prayerId} differs from canonical sequence ${prayer.sequenceId} prayer ${matches.single().prayerId.value}.")
                }
            }
        }
        for (id in sequences.keys.sorted()) {
            if (id !in referenced) {
                invalid("prayerSequences[id=$id]", "Canonical sequence is absent from daily navigation.")
            }
        }
    }
}

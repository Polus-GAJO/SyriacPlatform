package org.syriacplatform.packagevalidation.validators.media

import org.syriacplatform.common.types.ErrorCode
import org.syriacplatform.packageformat.parsed.ParsedApplicationPackage
import org.syriacplatform.packagevalidation.PackageValidationRule
import org.syriacplatform.packagevalidation.ValidationIssue
import org.syriacplatform.packagevalidation.ValidationSeverity

/** Package timestamps are elapsed milliseconds, not author database MMSSmmm values. */
class MediaTimingIntegrityRule : PackageValidationRule<ParsedApplicationPackage> {
    override fun validate(value: ParsedApplicationPackage): List<ValidationIssue> = buildList {
        fun invalid(location: String, message: String) {
            add(ValidationIssue(ValidationSeverity.FATAL, ErrorCode.INVALID_PACKAGE_DATA, message, location))
        }
        val sequences = mutableSetOf<Pair<Long, Long>>()
        for (segment in value.mediaSegments) {
            val location = "mediaSegments[id=${segment.id.value}]"
            if (segment.sequence <= 0L) {
                invalid("$location.sequence", "Segment sequence must be positive.")
            } else if (!sequences.add(segment.mediaTimingSetId.value to segment.sequence)) {
                invalid("$location.sequence", "Duplicate segment sequence ${segment.sequence} in timing set ${segment.mediaTimingSetId.value}.")
            }
            val start = segment.startMs
            val end = segment.endMs
            if (start != null && start < 0L) invalid("$location.startMs", "Start must be nonnegative.")
            if (end != null && end < 0L) invalid("$location.endMs", "End must be nonnegative.")
            if (start != null && end != null && start >= 0L && end >= 0L && end <= start) {
                invalid(location, "End must be greater than start.")
            }
        }
        val sets = value.mediaTimingSets.groupBy { it.id }
        for (performance in value.performanceMedia) {
            val id = performance.mediaTimingSetId ?: continue
            val set = sets[id]?.singleOrNull() ?: continue
            if (set.mediaAssetId != performance.mediaAssetId) {
                invalid("performanceMedia[id=${performance.id.value}].mediaTimingSetId",
                    "Timing set ${id.value} belongs to media asset ${set.mediaAssetId.value}, not ${performance.mediaAssetId.value}.")
            }
        }
    }
}

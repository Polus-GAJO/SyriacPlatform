package org.syriacplatform.packagevalidation.validators

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.syriacplatform.common.types.*
import org.syriacplatform.content.models.MediaSegment
import org.syriacplatform.content.models.MediaTimingSet
import org.syriacplatform.content.models.PerformanceMedia
import org.syriacplatform.packagevalidation.PackageValidationTestFixture.packageWith
import org.syriacplatform.packagevalidation.ValidationSeverity
import org.syriacplatform.packagevalidation.validators.media.MediaTimingIntegrityRule

class MediaTimingIntegrityTest {
    private val rule = MediaTimingIntegrityRule()
    private val segment = MediaSegment(MediaSegmentId(1), MediaTimingSetId(1), 1L, 60000L, 61000L)
    private val set = MediaTimingSet(MediaTimingSetId(1), MediaAssetId(1))
    private val performance = PerformanceMedia(PerformanceMediaId(1), LiturgicalItemId(1),
        MediaAssetId(1), "PERFORMANCE", 1L, MediaTimingSetId(1))

    @Test
    fun elapsedMillisecondsAndIncompleteIntervalsAreAllowed() {
        assertTrue(rule.validate(packageWith(mediaSegments = listOf(
            segment, segment.copy(id = MediaSegmentId(2), sequence = 2L, startMs = null),
            segment.copy(id = MediaSegmentId(3), sequence = 3L, endMs = null)
        ), performanceMedia = listOf(performance.copy(mediaTimingSetId = null)))).isEmpty())
    }

    @Test
    fun negativeAndReversedOrEqualBoundsAreFatal() {
        val issues = rule.validate(packageWith(mediaSegments = listOf(
            segment.copy(startMs = -1L, endMs = -1L),
            segment.copy(id = MediaSegmentId(2), sequence = 2L, endMs = 59999L),
            segment.copy(id = MediaSegmentId(3), sequence = 3L, endMs = 60000L)
        )))
        assertEquals(4, issues.size)
        assertTrue(issues.all { it.severity == ValidationSeverity.FATAL })
    }

    @Test
    fun sequenceMustBePositiveAndUniqueWithinSet() {
        val issues = rule.validate(packageWith(mediaSegments = listOf(
            segment, segment.copy(id = MediaSegmentId(2)),
            segment.copy(id = MediaSegmentId(3), sequence = 0L),
            segment.copy(id = MediaSegmentId(4), mediaTimingSetId = MediaTimingSetId(2))
        )))
        assertEquals(2, issues.size)
    }

    @Test
    fun sharedTimingSetIsAllowedButDifferentAssetIsFatal() {
        val issues = rule.validate(packageWith(mediaTimingSets = listOf(set), performanceMedia = listOf(
            performance, performance.copy(id = PerformanceMediaId(2)),
            performance.copy(id = PerformanceMediaId(3), mediaAssetId = MediaAssetId(2))
        )))
        assertEquals("performanceMedia[id=3].mediaTimingSetId", issues.single().location)
        assertEquals(ValidationSeverity.FATAL, issues.single().severity)
    }

    @Test
    fun mediaValidatorIncludesTimingRule() {
        val issues = MediaValidator().validate(packageWith(mediaSegments = listOf(segment.copy(sequence = 0L))))
        assertEquals("mediaSegments[id=1].sequence", issues.single().location)
    }
}

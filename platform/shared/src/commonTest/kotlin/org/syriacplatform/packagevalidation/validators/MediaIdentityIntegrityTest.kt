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

class MediaIdentityIntegrityTest {
    private val validator = IntegrityValidator()
    private val performance = PerformanceMedia(
        PerformanceMediaId(1), LiturgicalItemId(1), MediaAssetId(1),
        "PERFORMANCE", 1L, MediaTimingSetId(1)
    )
    private val timingSet = MediaTimingSet(MediaTimingSetId(1), MediaAssetId(1))
    private val segment = MediaSegment(MediaSegmentId(1), MediaTimingSetId(1), 1L, 0L, 1000L)

    @Test
    fun duplicatePerformanceIdsAreFatal() {
        val issues = validator.validate(packageWith(performanceMedia = listOf(performance, performance)))
        assertEquals("performanceMedia[id=1]", issues.single().location)
        assertEquals(ValidationSeverity.FATAL, issues.single().severity)
    }

    @Test
    fun duplicateTimingSetIdsAreFatal() {
        val issues = validator.validate(packageWith(mediaTimingSets = listOf(timingSet, timingSet)))
        assertEquals("mediaTimingSets[id=1]", issues.single().location)
        assertEquals(ValidationSeverity.FATAL, issues.single().severity)
    }

    @Test
    fun duplicateSegmentIdsAreFatal() {
        val issues = validator.validate(packageWith(mediaSegments = listOf(segment, segment)))
        assertEquals("mediaSegments[id=1]", issues.single().location)
        assertEquals(ValidationSeverity.FATAL, issues.single().severity)
    }

    @Test
    fun sharedReferencesAndEqualIdsAcrossCollectionsAreAllowed() {
        val issues = validator.validate(packageWith(
            performanceMedia = listOf(performance, performance.copy(id = PerformanceMediaId(2), liturgicalItemId = LiturgicalItemId(2))),
            mediaTimingSets = listOf(timingSet),
            mediaSegments = listOf(segment, segment.copy(id = MediaSegmentId(2), sequence = 2L))
        ))
        assertTrue(issues.isEmpty())
    }
}

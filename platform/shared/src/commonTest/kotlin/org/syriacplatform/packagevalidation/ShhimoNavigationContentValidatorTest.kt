package org.syriacplatform.packagevalidation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.syriacplatform.common.types.PrayerId
import org.syriacplatform.common.types.PrayerSequenceId
import org.syriacplatform.content.models.PrayerSequence
import org.syriacplatform.packageformat.loading.ShhimoDailyNavigation
import org.syriacplatform.packageformat.loading.ShhimoDailyNavigationDay
import org.syriacplatform.packageformat.loading.ShhimoDailyNavigationPrayer
import org.syriacplatform.packagevalidation.PackageValidationTestFixture.packageWith

class ShhimoNavigationContentValidatorTest {
    private val validator = ShhimoNavigationContentValidator()
    private val sequence = PrayerSequence(PrayerSequenceId(1), PrayerId(10), emptyList())
    private val prayer = ShhimoDailyNavigationPrayer(10L, 1L)
    private val day = ShhimoDailyNavigationDay(1L, prayers = listOf(prayer))
    private val navigation = ShhimoDailyNavigation(1L, listOf(day))

    @Test
    fun matchingPartialWeekIsAllowed() {
        assertTrue(validator.validate(navigation, packageWith(prayerSequences = listOf(sequence))).isEmpty())
    }

    @Test
    fun mismatchedPrayerIsFatal() {
        val issues = validator.validate(navigation, packageWith(prayerSequences = listOf(sequence.copy(prayerId = PrayerId(11)))))
        assertEquals(ValidationSeverity.FATAL, issues.single().severity)
    }

    @Test
    fun missingAndUnreferencedSequencesAreReported() {
        val issues = validator.validate(navigation, packageWith(prayerSequences = listOf(sequence.copy(id = PrayerSequenceId(2)))))
        assertEquals(2, issues.size)
        assertTrue(issues.all { it.severity == ValidationSeverity.FATAL })
    }

    @Test
    fun ambiguousCanonicalSequenceIsRejected() {
        assertEquals(1, validator.validate(navigation, packageWith(prayerSequences = listOf(sequence, sequence))).size)
    }

    @Test
    fun repeatedNavigationSequenceIsRejected() {
        assertEquals(1, validator.validate(navigation.copy(days = listOf(day, day.copy(dayId = 2L))),
            packageWith(prayerSequences = listOf(sequence))).size)
    }
}

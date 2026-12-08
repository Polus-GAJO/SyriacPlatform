package org.syriacplatform.buildtools.packagebuilder

import kotlin.test.Test
import kotlin.test.assertFailsWith
import org.syriacplatform.buildtools.schema.SchemaV1PrayerSequence

class ShhimoNavigationIntegrityTest {
    private val prayer = ShhimoDailyPackagePrayer(10L, 1L)
    private val day = ShhimoDailyPackageDay(1L, listOf(prayer))
    private val sequence = SchemaV1PrayerSequence(1L, 10L, listOf(100L))

    @Test
    fun partialWeekIsAllowed() {
        ShhimoNavigationIntegrity.validate(listOf(day), listOf(sequence))
    }

    @Test
    fun duplicatePrayerInDayIsRejected() {
        assertFailsWith<IllegalArgumentException> {
            ShhimoNavigationIntegrity.validate(listOf(day.copy(prayers = listOf(prayer, prayer.copy(sequenceId = 2L)))),
                listOf(sequence, sequence.copy(id = 2L)))
        }
    }

    @Test
    fun repeatedSequenceAcrossDaysIsRejected() {
        assertFailsWith<IllegalArgumentException> {
            ShhimoNavigationIntegrity.validate(listOf(day, day.copy(dayId = 2L)), listOf(sequence))
        }
    }

    @Test
    fun nonpositiveSequenceIsRejected() {
        assertFailsWith<IllegalArgumentException> {
            ShhimoNavigationIntegrity.validate(listOf(day.copy(prayers = listOf(prayer.copy(sequenceId = 0L)))),
                listOf(sequence.copy(id = 0L)))
        }
    }

    @Test
    fun missingOrDuplicateCanonicalSequenceIsRejected() {
        assertFailsWith<IllegalArgumentException> {
            ShhimoNavigationIntegrity.validate(listOf(day), emptyList())
        }
        assertFailsWith<IllegalArgumentException> {
            ShhimoNavigationIntegrity.validate(listOf(day), listOf(sequence, sequence))
        }
    }

    @Test
    fun mismatchedPrayerIsRejected() {
        assertFailsWith<IllegalArgumentException> {
            ShhimoNavigationIntegrity.validate(listOf(day), listOf(sequence.copy(prayerId = 11L)))
        }
    }
}

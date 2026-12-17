package org.syriacplatform.presentation.shhimo

import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals

class CurrentCivilWeekdayTest {
    @Test
    fun mapsTheEntireWeekToTheAuthoredSundayFirstIds() {
        val calendar = GregorianCalendar(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(2026, Calendar.DECEMBER, 13, 12, 0, 0)
        }
        val days = (1L..7L).map {
            val id = civilWeekdayId(calendar)
            calendar.add(Calendar.DATE, 1)
            id
        }
        assertEquals((1L..7L).toList(), days)
        assertEquals(1L, civilWeekdayId(calendar))
    }

    @Test
    fun readsLocalCivilDateAtTheSameInstantAcrossTimeZones() {
        val utc = GregorianCalendar(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(2026, Calendar.DECEMBER, 17, 0, 15, 0)
        }
        val newYork = GregorianCalendar(TimeZone.getTimeZone("America/New_York")).apply {
            timeInMillis = utc.timeInMillis
        }
        assertEquals(5L, civilWeekdayId(utc))
        assertEquals(4L, civilWeekdayId(newYork))
    }
}

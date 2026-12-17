package org.syriacplatform.presentation.shhimo

import java.util.Calendar

/** Calendar.DAY_OF_WEEK already uses the authored Shhimo Sunday-to-Saturday numbering. */
internal actual fun currentCivilWeekdayId(): Long =
    civilWeekdayId(Calendar.getInstance())

internal fun civilWeekdayId(calendar: Calendar): Long =
    calendar.get(Calendar.DAY_OF_WEEK).toLong()

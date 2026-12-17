package org.syriacplatform.presentation.shhimo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

/**
 * The device's local civil weekday in Shhimo order (Sunday = 1, Saturday = 7).
 * This is a presentation hint only, not a liturgical-calendar or qinto rule.
 */
internal expect fun currentCivilWeekdayId(): Long

/** Refresh immediately on entry/resume and near midnight while the cover is visible. */
@Composable
internal fun rememberCurrentCivilWeekdayId(): Long {
    var dayId by remember { mutableLongStateOf(currentCivilWeekdayId()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                dayId = currentCivilWeekdayId()
                delay(30_000L)
            }
        }
    }
    return dayId
}

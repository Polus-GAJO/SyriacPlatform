package org.syriacplatform.navigation

import org.syriacplatform.content.runtime.ResolvedLiturgicalItemTarget

/** Shared destination for contextual search and saved authored favorite targets. */
fun liturgicalReadingDestination(target: ResolvedLiturgicalItemTarget): AppDestination =
    when (target) {
        is ResolvedLiturgicalItemTarget.Text,
        is ResolvedLiturgicalItemTarget.UnresolvedQolo -> AppDestination.PRAYER_DETAILS
        else -> AppDestination.HYMN_DETAILS
    }

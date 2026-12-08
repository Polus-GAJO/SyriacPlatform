package org.syriacplatform.buildtools.schema

import org.syriacplatform.buildtools.source.models.ExistsInSource
import org.syriacplatform.buildtools.source.models.OccaExisSource

/**
 * Selects authored weekly membership (OccN = 0).
 * Preserves source rows and order; book/day/prayer selection remains
 * the responsibility of the daily planner and item selector.
 */
class ShhimoWeeklyContentSelector {
    fun select(
        items: List<ExistsInSource>,
        occasionLinks: List<OccaExisSource>
    ): List<ExistsInSource> {
        val weeklyIds = occasionLinks.filter { it.occasionId == 0L }
            .mapNotNull { it.existsInId }.toSet()
        return items.filter { it.id in weeklyIds }
    }
}

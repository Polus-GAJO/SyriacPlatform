package org.syriacplatform.buildtools.schema

import org.syriacplatform.buildtools.source.models.ExistsInSource
import org.syriacplatform.buildtools.source.models.OccaExisSource
import kotlin.test.Test
import kotlin.test.assertEquals

class ShhimoWeeklyContentSelectorTest {
    private val selector = ShhimoWeeklyContentSelector()

    @Test
    fun selectsOnlyExplicitWeeklyMembershipInSourceOrder() {
        val items = listOf(item(3), item(2), item(1), item(4), item(5))
        val links = listOf(
            OccaExisSource(1, 1, 0),
            OccaExisSource(2, 2, 379),
            OccaExisSource(3, 3, 0),
            OccaExisSource(4, 3, 379),
            OccaExisSource(5, 3, 0),
            OccaExisSource(6, 4, null),
            OccaExisSource(7, null, 0),
            OccaExisSource(8, 999, 0)
        )
        assertEquals(listOf(items[0], items[2]), selector.select(items, links))
    }

    @Test
    fun emptyMembershipDoesNotInferWeeklyItems() {
        assertEquals(emptyList(), selector.select(listOf(item(1)), emptyList()))
    }

    @Test
    fun leavesBookAndDaySelectionToPlanner() {
        val items = listOf(item(1), item(2, day = 0), item(3, book = 2))
        val links = items.map { OccaExisSource(it.id, it.id, 0) }
        val selected = selector.select(items, links)
        assertEquals(items, selected)
        val plan = ShhimoDailySequencePlanner().plan(selected, 1)
        assertEquals(1, plan.size)
        assertEquals(1L, plan.single().dayId)
        assertEquals(1, plan.single().itemCount)
    }

    @Test
    fun preservesDuplicateSourceRowsForDownstreamValidation() {
        val items = listOf(item(1), item(1))
        assertEquals(items, selector.select(items, listOf(OccaExisSource(1, 1, 0))))
    }

    private fun item(id: Long, day: Long = 1, book: Long = 1) =
        ExistsInSource(
            id = id, sort = id, bookId = book, prayerId = 1,
            locationId = null, qoloId = null, qintoId = null,
            noteId = null, dayId = day
        )
}

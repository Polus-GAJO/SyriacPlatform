package org.syriacplatform.presentation.shhimo

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShhimoHomeWheelLayoutTest {
    // Representative Serto labels at 24sp, including the touch padding.
    private val labels = listOf(69f, 77f, 94f, 86f, 90f, 61f, 48f)
        .mapIndexed { index, width -> ShhimoWheelLabel(index + 1L, width, 48f) }

    @Test
    fun sevenDaysKeepTheirIdentityAndPhysicalOrder() {
        val plan = assertNotNull(planShhimoWheel(328f, labels))
        assertEquals((1L..7L).toList(), plan.labels.map { it.dayId })
        assertEquals(4, plan.labels.count { it.x > 0 })
        assertEquals(3, plan.labels.count { it.x < 0 })
        assertTrue(plan.labels.all { abs(it.rotation) < 90f && it.rotation != 0f })
        assertTrue(plan.labels.first().y < 0)
        assertTrue(plan.iconDiameter > 100f)
    }

    @Test
    fun rotatedTouchRectanglesStayInsideSquare() {
        val side = 328f
        val plan = assertNotNull(planShhimoWheel(side, labels))
        for (day in plan.labels) {
            val angle = day.rotation * 0.017453292519943295
            val halfWidth = abs(cos(angle)) * day.width / 2 + abs(sin(angle)) * day.height / 2
            val halfHeight = abs(sin(angle)) * day.width / 2 + abs(cos(angle)) * day.height / 2
            assertTrue(abs(day.x) + halfWidth <= side / 2)
            assertTrue(abs(day.y) + halfHeight <= side / 2)
            assertTrue(day.width >= 48f && day.height >= 48f)
        }
    }

    @Test
    fun incompleteContentDoesNotShiftSlots() {
        val first = assertNotNull(planShhimoWheel(328f, labels))
        val missing = assertNotNull(planShhimoWheel(328f, labels.filter { it.dayId != 2L }))
        assertEquals(first.labels.filter { it.dayId != 2L }.map { it.rotation }, missing.labels.map { it.rotation })
        assertEquals(listOf(1L, 3L, 4L, 5L, 6L, 7L), missing.labels.map { it.dayId })
    }

    @Test
    fun oversizedOrOverlappingTargetsUseLinearFallback() {
        assertNull(planShhimoWheel(240f, labels))
        assertNull(planShhimoWheel(328f, labels.map { it.copy(width = 170f, height = 72f) }))
        assertNull(planShhimoWheel(328f, labels + labels.first()))
    }

    @Test
    fun landscapeUsesShallowSideRaysAndKeepsAllTouchTargetsInBounds() {
        val width = 740f
        val height = 280f
        val plan = assertNotNull(planShhimoLandscapeWheel(width, height, labels))
        assertEquals((1L..7L).toList(), plan.labels.map { it.dayId })
        assertEquals(4, plan.labels.count { it.x > 0 })
        assertEquals(3, plan.labels.count { it.x < 0 })
        assertTrue(plan.labels.all { abs(it.rotation) in 1f..12f })
        assertTrue(plan.iconDiameter >= 180f)
        for (day in plan.labels) {
            val angle = day.rotation * 0.017453292519943295
            val halfWidth = abs(cos(angle)) * day.width / 2 + abs(sin(angle)) * day.height / 2
            val halfHeight = abs(sin(angle)) * day.width / 2 + abs(cos(angle)) * day.height / 2
            assertTrue(abs(day.x) + halfWidth <= width / 2)
            assertTrue(abs(day.y) + halfHeight <= height / 2)
            assertTrue(abs(day.x) - halfWidth >= plan.iconDiameter / 2)
        }
    }

    @Test
    fun compactLandscapeAdaptsAngleOrFallsBackWithoutClipping() {
        val compact = assertNotNull(planShhimoLandscapeWheel(600f, 240f, labels))
        assertTrue(compact.labels.all { abs(it.rotation) <= 5f })
        assertNull(planShhimoLandscapeWheel(600f, 150f, labels))
        assertNull(planShhimoLandscapeWheel(740f, 280f, labels.map { it.copy(height = 100f) }))
    }
}

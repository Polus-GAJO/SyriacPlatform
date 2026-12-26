package org.syriacplatform.presentation.shhimo

import kotlin.math.abs
import kotlin.math.atan2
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
    fun sevenDaysFollowAnOpenUpperArcFromPhysicalRightToLeft() {
        val plan = assertNotNull(planShhimoWheel(328f, labels))
        assertEquals((1L..7L).toList(), plan.labels.map { it.dayId })
        assertTrue(plan.labels.first().x > 0)
        assertTrue(plan.labels.last().x < 0)
        assertTrue(plan.labels.zipWithNext().all { (a, b) -> a.rotation > b.rotation })
        assertTrue(plan.labels.any { it.y < plan.iconCenterY })
        assertTrue(plan.iconDiameter >= 200f)
        assertEquals(plan, planShhimoWheel(328f, labels.reversed()))
    }

    @Test
    fun rotatedTouchRectanglesStayInsideSquareAndOutsideIcon() {
        for (side in listOf(328f, 360f, 400f, 420f)) {
            val plan = assertNotNull(planShhimoWheel(side, labels))
            val radius = plan.iconDiameter / 2
            assertTrue(abs(plan.iconCenterY) + radius <= side / 2)
            for (day in plan.labels) {
                val angle = day.rotation * 0.017453292519943295
                val halfWidth = abs(cos(angle)) * day.width / 2 + abs(sin(angle)) * day.height / 2
                val halfHeight = abs(sin(angle)) * day.width / 2 + abs(cos(angle)) * day.height / 2
                assertTrue(abs(day.x) + halfWidth <= side / 2)
                assertTrue(abs(day.y) + halfHeight <= side / 2)
                assertTrue(day.width >= 48f && day.height >= 48f)
                // Tangent: the inward normal points at the medallion centre.
                val radialDistance = day.x * sin(angle) - (day.y - plan.iconCenterY) * cos(angle)
                assertTrue(radialDistance - day.height / 2 >= radius + 2.9f)
            }
            // Adjacent measured touch sectors have a positive gap, regardless
            // of unequal label widths.
            for ((first, second) in plan.labels.zipWithNext()) {
                val angularDistance = (first.rotation - second.rotation) * 0.017453292519943295
                val firstHalf = atan2(first.width / 2.0, (radius + 3f).toDouble())
                val secondHalf = atan2(second.width / 2.0, (radius + 3f).toDouble())
                assertTrue(angularDistance > firstHalf + secondHalf)
            }
        }
    }

    @Test
    fun slightlyLargerArtworkKeepsDayPositionsAndMeasuredTextClear() {
        for (side in listOf(328f, 360f, 400f, 420f)) {
            val original = assertNotNull(planShhimoWheel(side, labels))
            val measured = labels.map { it.copy(textHeight = 32f) }
            val polished = assertNotNull(planShhimoWheel(side, measured))
            assertEquals(original.labels, polished.labels)
            assertEquals(original.iconCenterY, polished.iconCenterY)
            assertEquals(original.iconDiameter, polished.iconDiameter)
            assertTrue(polished.artworkDiameter > original.artworkDiameter)
            assertTrue(polished.artworkDiameter <= original.iconDiameter + 12f)
            val radius = polished.artworkDiameter / 2f
            assertTrue(abs(polished.iconCenterY) + radius <= side / 2f)
            for (position in polished.labels) {
                val angle = position.rotation * 0.017453292519943295
                val distance = position.x * sin(angle) - (position.y - polished.iconCenterY) * cos(angle)
                val textHeight = measured.first { it.dayId == position.dayId }.textHeight
                assertTrue(distance - textHeight / 2f >= radius + 4.9f)
            }
        }
    }

    @Test
    fun littleOrNoTextPaddingDoesNotEnlargeArtwork() {
        val measured = labels.map { it.copy(textHeight = 32f) }.toMutableList()
        measured[3] = measured[3].copy(textHeight = 46f)
        val plan = assertNotNull(planShhimoWheel(360f, measured))
        assertEquals(plan.iconDiameter, plan.artworkDiameter)
        assertNull(planShhimoWheel(360f, measured.map { it.copy(textHeight = 60f) }))
    }

    @Test
    fun incompleteContentKeepsDayIdentityAndOrder() {
        val missing = assertNotNull(planShhimoWheel(328f, labels.filter { it.dayId != 2L }))
        assertEquals(listOf(1L, 3L, 4L, 5L, 6L, 7L), missing.labels.map { it.dayId })
        assertTrue(missing.labels.zipWithNext().all { (a, b) -> a.rotation > b.rotation })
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
        assertEquals(plan.iconDiameter, plan.artworkDiameter)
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

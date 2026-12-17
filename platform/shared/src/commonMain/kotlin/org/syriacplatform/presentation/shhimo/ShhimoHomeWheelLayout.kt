package org.syriacplatform.presentation.shhimo

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Pure common geometry in dp. Angles are physical, independent of interface direction. */
internal data class ShhimoWheelLabel(val dayId: Long, val width: Float, val height: Float)
internal data class ShhimoWheelPosition(
    val dayId: Long,
    val x: Float,
    val y: Float,
    val rotation: Float,
    val width: Float,
    val height: Float
)
internal data class ShhimoWheelLayout(val iconDiameter: Float, val labels: List<ShhimoWheelPosition>)

// Sunday starts above and to the right. Four days on the right, three on the
// left, clockwise in existing day-ID order. No vertical or inverted labels.
private val dayAngles = listOf(-65f, -22f, 22f, 65f, 130f, 177f, 230f)
private const val radians = 0.017453292519943295
private const val gap = 2f
private const val edge = 2f

/**
 * Maximize the central icon, subject to the available square, measured labels
 * and independent 48 dp touch targets. A null result asks the caller to use
 * the accessible linear layout rather than clip or overlap any day.
 */
internal fun planShhimoWheel(side: Float, labels: List<ShhimoWheelLabel>): ShhimoWheelLayout? {
    if (!side.isFinite() || side <= 0f || labels.isEmpty() ||
        labels.map { it.dayId }.distinct().size != labels.size ||
        labels.any { it.dayId !in 1L..7L || !it.width.isFinite() || !it.height.isFinite() ||
            it.width < 48f || it.height < 48f }) return null

    var radius = side * 0.225f
    val half = side / 2f - edge
    for (label in labels) {
        val angle = dayAngles[(label.dayId - 1).toInt()] * radians
        val c = abs(cos(angle)).toFloat()
        val s = abs(sin(angle)).toFloat()
        // Outer edge of the rotated touch rectangle, not just its text center.
        if (c > 0.0001f) radius = minOf(radius, (half - s * label.height / 2f) / c - gap - label.width)
        if (s > 0.0001f) radius = minOf(radius, (half - c * label.height / 2f) / s - gap - label.width)
    }
    if (radius < maxOf(38f, side * 0.12f)) return null

    val positions = labels.map { label ->
        val angle = dayAngles[(label.dayId - 1).toInt()]
        val distance = radius + gap + label.width / 2f
        ShhimoWheelPosition(
            dayId = label.dayId,
            x = (cos(angle * radians) * distance).toFloat(),
            y = (sin(angle * radians) * distance).toFloat(),
            rotation = if (angle > 90f) angle - 180f else angle,
            width = label.width,
            height = label.height
        )
    }
    // Separating-axis check of all actual rotated hit rectangles.
    for (i in positions.indices) {
        for (j in i + 1 until positions.size) {
            if (overlap(positions[i], positions[j])) return null
        }
    }
    return ShhimoWheelLayout(radius * 2f, positions)
}

private fun overlap(a: ShhimoWheelPosition, b: ShhimoWheelPosition): Boolean {
    fun extent(rect: ShhimoWheelPosition, axis: Float): Double {
        val delta = (rect.rotation - axis) * radians
        return abs(cos(delta)) * rect.width / 2.0 + abs(sin(delta)) * rect.height / 2.0
    }
    for (axis in listOf(a.rotation, a.rotation + 90f, b.rotation, b.rotation + 90f)) {
        val theta = axis * radians
        val separation = abs((a.x - b.x) * cos(theta) + (a.y - b.y) * sin(theta))
        if (separation >= extent(a, axis) + extent(b, axis)) return false
    }
    return true
}

/**
 * Wide-window variant: keep the original weekday slots but move the four and
 * three rays to the sides of the icon. Left/right are physical, not RTL-relative.
 * Label rotation is deliberately shallow. Bounds include the full touch targets.
 */
internal fun planShhimoLandscapeWheel(
    width: Float,
    height: Float,
    labels: List<ShhimoWheelLabel>
): ShhimoWheelLayout? {
    if (!width.isFinite() || !height.isFinite() || width <= 0f || height <= 0f ||
        labels.isEmpty() || labels.map { it.dayId }.distinct().size != labels.size ||
        labels.any { it.dayId !in 1L..7L || !it.width.isFinite() || !it.height.isFinite() ||
            it.width < 48f || it.height < 48f }) return null
    val rotations = if (height < 270f) {
        listOf(-5f, -2f, 2f, 5f, -5f, 2f, 5f)
    } else listOf(-12f, -4f, 4f, 12f, -12f, 3f, 12f)
    val rows = listOf(-1.5f, -0.5f, 0.5f, 1.5f, 1f, 0f, -1f)
    fun halfWidth(label: ShhimoWheelLabel): Float {
        val theta = rotations[(label.dayId - 1).toInt()] * radians
        return (abs(cos(theta)) * label.width / 2.0 +
            abs(sin(theta)) * label.height / 2.0).toFloat()
    }
    fun halfHeight(label: ShhimoWheelLabel): Float {
        val theta = rotations[(label.dayId - 1).toInt()] * radians
        return (abs(sin(theta)) * label.width / 2.0 +
            abs(cos(theta)) * label.height / 2.0).toFloat()
    }
    val maxHalfHeight = labels.maxOf(::halfHeight)
    val pitch = maxHalfHeight * 2f + 2f
    if (labels.any { abs(rows[(it.dayId - 1).toInt()]) * pitch + halfHeight(it) > height / 2f - edge }) return null
    val maxHalfWidth = labels.maxOf(::halfWidth)
    val radius = minOf(height * 0.43f, width * 0.17f,
        width / 2f - edge - 10f - 2f * maxHalfWidth)
    if (radius < 38f) return null

    val positions = labels.map { label ->
        val index = (label.dayId - 1).toInt()
        val direction = if (index < 4) 1f else -1f
        ShhimoWheelPosition(
            dayId = label.dayId,
            x = direction * (radius + 10f + halfWidth(label)),
            y = rows[index] * pitch,
            rotation = rotations[index],
            width = label.width,
            height = label.height
        )
    }
    // The extra side clearance is intentional; reject rather than clip.
    if (positions.zip(labels).any { (p, l) ->
            abs(p.x) + halfWidth(l) > width / 2f - edge
        }) return null
    for (i in positions.indices) for (j in i + 1 until positions.size) {
        if (overlap(positions[i], positions[j])) return null
    }
    return ShhimoWheelLayout(radius * 2f, positions)
}

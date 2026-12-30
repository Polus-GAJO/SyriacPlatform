package org.syriacplatform.presentation.shhimo

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Pure common geometry in dp. Angles are physical, independent of interface direction. */
internal data class ShhimoWheelLabel(
    val dayId: Long,
    val width: Float,
    val height: Float,
    val textHeight: Float = height
)
internal data class ShhimoWheelPosition(
    val dayId: Long,
    val x: Float,
    val y: Float,
    val rotation: Float,
    val width: Float,
    val height: Float
)
internal data class ShhimoWheelLayout(
    val iconDiameter: Float,
    val labels: List<ShhimoWheelPosition>,
    val iconCenterY: Float = 0f,
    // The decoration may enter unused touch padding, but never the label text.
    val artworkDiameter: Float = iconDiameter
)

private const val radians = 0.017453292519943295
private const val edge = 2f
private const val iconGap = 3f
private const val dayGap = 6f
private const val maxArtworkGrowth = 6f // radial, in dp
private const val artworkTextGap = 5f

/**
 * Open upper arc: Sunday starts on the physical right, Saturday ends on the
 * left. Each intact RTL label is tangent to the medallion and occupies an
 * angular sector based on its measured width (including its touch target).
 * Search from the largest possible icon down, rather than shrinking the text.
 * Return null when the independent targets cannot fit.
 */
internal fun planShhimoWheel(side: Float, labels: List<ShhimoWheelLabel>): ShhimoWheelLayout? {
    if (!side.isFinite() || side <= 0f || labels.isEmpty() ||
        labels.map { it.dayId }.distinct().size != labels.size ||
        labels.any { it.dayId !in 1L..7L || !it.width.isFinite() || !it.height.isFinite() ||
            it.width < 48f || it.height < 48f ||
            !it.textHeight.isFinite() || it.textHeight <= 0f || it.textHeight > it.height }) return null

    val ordered = labels.sortedBy { it.dayId }
    val half = side / 2f - edge
    val minRadius = maxOf(38f, side * 0.24f)
    var radius = half
    while (radius >= minRadius) {
        val plan = planArcAtRadius(half, radius, ordered)
        if (plan != null) return plan
        radius -= 0.5f
    }
    return null
}

private fun planArcAtRadius(
    half: Float,
    radius: Float,
    labels: List<ShhimoWheelLabel>
): ShhimoWheelLayout? {
    // The nearest edge of every tangent rectangle lies at radius + iconGap.
    // Include half the desired gap on each side when reserving its sector.
    val halfAngles = labels.map {
        atan2((it.width + dayGap) / 2.0, (radius + iconGap).toDouble())
    }
    val sweep = 2.0 * halfAngles.sum()
    // Leave a genuine opening below the medallion even on compact screens.
    if (sweep > PI * 1.65) return null
    var cursor = -PI / 2.0 + sweep / 2.0
    var minY = -radius
    var maxY = radius
    val positions = labels.mapIndexed { index, label ->
        val angle = cursor - halfAngles[index]
        cursor -= 2.0 * halfAngles[index]
        val distance = radius + iconGap + label.height / 2f
        val rotation = angle + PI / 2.0
        val x = (cos(angle) * distance).toFloat()
        val y = (sin(angle) * distance).toFloat()
        val halfWidth = (abs(cos(rotation)) * label.width / 2.0 +
            abs(sin(rotation)) * label.height / 2.0).toFloat()
        val halfHeight = (abs(sin(rotation)) * label.width / 2.0 +
            abs(cos(rotation)) * label.height / 2.0).toFloat()
        if (abs(x) + halfWidth > half) return null
        minY = minOf(minY, y - halfHeight)
        maxY = maxOf(maxY, y + halfHeight)
        ShhimoWheelPosition(label.dayId, x, y, (rotation / radians).toFloat(), label.width, label.height)
    }
    if (maxY - minY > 2f * half) return null
    for (i in positions.indices) for (j in i + 1 until positions.size) {
        if (overlap(positions[i], positions[j])) return null
    }

    // Centre the complete asymmetric composition, not just the medallion.
    val shiftY = -(minY + maxY) / 2f
    // Keep the accepted day positions and 48dp touch targets exactly as they
    // were. Only enlarge the decorative artwork into known empty padding.
    // Use the tightest measured label (including at accessibility font sizes)
    // and keep the circle inside the same square.
    val textClearance = labels.minOf { iconGap + (it.height - it.textHeight) / 2f }
    val artworkGrowth = minOf(
        maxArtworkGrowth,
        textClearance - artworkTextGap,
        half - radius - abs(shiftY)
    ).coerceAtLeast(0f)
    return ShhimoWheelLayout(
        iconDiameter = radius * 2f,
        labels = positions.map { it.copy(y = it.y + shiftY) },
        iconCenterY = shiftY,
        artworkDiameter = (radius + artworkGrowth) * 2f
    )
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

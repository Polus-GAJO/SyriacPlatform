package org.syriacplatform.presentation.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp

/** A pair of beamed eighth notes, drawn independently of the system font. */
@Composable
internal fun NotationIcon() {
    val color = LocalContentColor.current
    Canvas(Modifier.size(24.dp)) {
        val u = size.minDimension / 24f
        fun point(x: Float, y: Float) = Offset(x * u, y * u)

        drawOval(color, topLeft = point(2.5f, 15.5f), size = Size(7f * u, 5f * u))
        drawOval(color, topLeft = point(14f, 12.5f), size = Size(7f * u, 5f * u))
        drawLine(color, point(8.5f, 18f), point(8.5f, 6f), 1.8f * u, StrokeCap.Round)
        drawLine(color, point(20f, 15f), point(20f, 3f), 1.8f * u, StrokeCap.Round)
        drawPath(
            path = Path().apply {
                moveTo(7.6f * u, 5.3f * u)
                lineTo(20.9f * u, 2.2f * u)
                lineTo(20.9f * u, 5.4f * u)
                lineTo(7.6f * u, 8.5f * u)
                close()
            },
            color = color
        )
    }
}

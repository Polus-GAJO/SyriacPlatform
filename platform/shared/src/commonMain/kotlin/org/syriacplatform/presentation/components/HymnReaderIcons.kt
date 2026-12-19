package org.syriacplatform.presentation.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.syriacplatform.resources.Res
import org.syriacplatform.resources.listen_recording
import org.syriacplatform.resources.pause_recording
import org.syriacplatform.resources.previous_liturgical_item
import org.syriacplatform.resources.next_liturgical_item

/** Preserve theme contrast and the inherited disabled/content alpha. */
@Composable
private fun hymnIconInk(): Color {
    val inherited = LocalContentColor.current
    return if (inherited.luminance() > 0.45f) inherited
    else Color(0xFF593B35).copy(alpha = inherited.alpha)
}

/** A monochrome ear with two sound waves; two rounded bars mean pause. */
@Composable
internal fun ListeningPlaybackIcon(playing: Boolean) {
    val ink = hymnIconInk()
    val description = stringResource(if (playing) Res.string.pause_recording else Res.string.listen_recording)
    Canvas(Modifier.size(28.dp).semantics { contentDescription = description }) {
        val unit = size.minDimension / 100f
        scale(unit, pivot = Offset.Zero) {
            if (playing) {
                drawLine(ink, Offset(36f, 24f), Offset(36f, 76f), 10f, StrokeCap.Round)
                drawLine(ink, Offset(64f, 24f), Offset(64f, 76f), 10f, StrokeCap.Round)
            } else {
                val ear = Path().apply {
                    moveTo(40f, 38f)
                    cubicTo(36f, 5f, 88f, 6f, 88f, 40f)
                    cubicTo(88f, 57f, 70f, 58f, 65f, 71f)
                    cubicTo(61f, 83f, 57f, 91f, 46f, 88f)
                    cubicTo(37f, 86f, 35f, 78f, 37f, 72f)
                    moveTo(50f, 38f)
                    cubicTo(47f, 19f, 74f, 20f, 76f, 38f)
                    cubicTo(77f, 49f, 64f, 53f, 60f, 45f)
                    cubicTo(56f, 40f, 61f, 34f, 66f, 36f)
                    moveTo(26f, 35f)
                    quadraticBezierTo(15f, 48f, 26f, 61f)
                    moveTo(15f, 27f)
                    quadraticBezierTo(1f, 48f, 15f, 69f)
                }
                drawPath(ear, ink, style = Stroke(4.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

/** Manicule-inspired pointing hand; the vertical direction is independent of RTL. */
@Composable
internal fun HymnDirectionIcon(previous: Boolean) {
    val ink = hymnIconInk()
    val description = stringResource(if (previous) Res.string.previous_liturgical_item else Res.string.next_liturgical_item)
    Canvas(Modifier.size(32.dp).semantics { contentDescription = description }) {
        val unit = size.minDimension / 110f
        fun y(value: Float) = if (previous) value else 110f - value
        scale(unit, pivot = Offset.Zero) {
            val hand = Path().apply {
                moveTo(34f, y(92f))
                lineTo(30f, y(75f))
                lineTo(17f, y(55f))
                quadraticBezierTo(13f, y(47f), 19f, y(43f))
                quadraticBezierTo(24f, y(40f), 30f, y(48f))
                lineTo(36f, y(56f))
                lineTo(36f, y(17f))
                quadraticBezierTo(36f, y(9f), 42f, y(9f))
                quadraticBezierTo(48f, y(9f), 48f, y(17f))
                lineTo(48f, y(43f))
                quadraticBezierTo(57f, y(34f), 64f, y(44f))
                quadraticBezierTo(72f, y(38f), 78f, y(46f))
                quadraticBezierTo(86f, y(43f), 87f, y(53f))
                lineTo(86f, y(73f))
                lineTo(75f, y(92f))
                close()
                moveTo(34f, y(92f))
                lineTo(34f, y(102f))
                lineTo(75f, y(102f))
                lineTo(75f, y(92f))
                moveTo(48f, y(43f))
                lineTo(48f, y(58f))
                moveTo(64f, y(44f))
                lineTo(64f, y(58f))
                moveTo(78f, y(48f))
                lineTo(78f, y(61f))
            }
            drawPath(hand, ink, style = Stroke(3.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

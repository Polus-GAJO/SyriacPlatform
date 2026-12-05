package org.syriacplatform.presentation.navigation

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.syriacplatform.resources.Res
import org.syriacplatform.resources.back

@Composable
fun BackNavigationButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val color = MaterialTheme.colorScheme.onSurface
    val description = stringResource(Res.string.back)
    IconButton(onClick = onClick, modifier = modifier.semantics { contentDescription = description }) {
        Canvas(Modifier.size(24.dp)) {
            val u = size.width / 24f
            fun point(x: Float, y: Float) = Offset((if (rtl) 24f - x else x) * u, y * u)
            fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
                drawLine(color, point(x1,y1), point(x2,y2), 2f*u, StrokeCap.Round)
            line(4f,12f,20f,12f)
            line(4f,12f,11f,5f)
            line(4f,12f,11f,19f)
        }
    }
}

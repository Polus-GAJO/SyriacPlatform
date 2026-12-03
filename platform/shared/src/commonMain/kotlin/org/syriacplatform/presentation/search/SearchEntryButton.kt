package org.syriacplatform.presentation.search

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.syriacplatform.resources.Res
import org.syriacplatform.resources.search_title

@Composable
fun SearchEntryButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(Res.string.search_title)
    val color = LocalContentColor.current
    IconButton(onClick = onClick, modifier = modifier.semantics { contentDescription = label }) {
        Canvas(Modifier.size(24.dp)) {
            val width = 2.dp.toPx()
            drawCircle(color, radius = size.minDimension * 0.29f,
                center = Offset(size.width * 0.40f, size.height * 0.40f),
                style = Stroke(width))
            drawLine(color, Offset(size.width * 0.61f, size.height * 0.61f),
                Offset(size.width * 0.86f, size.height * 0.86f), width, StrokeCap.Round)
        }
    }
}

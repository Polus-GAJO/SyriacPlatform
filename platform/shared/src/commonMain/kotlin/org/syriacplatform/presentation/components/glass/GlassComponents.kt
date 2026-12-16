package org.syriacplatform.presentation.components.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * The surface follows the size of its content: a square control becomes a
 * circle, while horizontally arranged controls share a capsule. No full-width
 * background or interaction handler is installed here.
 */
@Composable
internal fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    appearance: GlassSurfaceAppearance = GlassDesignTokens.controlAppearance,
    content: @Composable () -> Unit
) {
    val surface = appearance.tintColor ?: MaterialTheme.colorScheme.surface
    val onSurface = MaterialTheme.colorScheme.onSurface
    val tint = Brush.verticalGradient(
        0f to surface.copy(alpha = appearance.topTintAlpha),
        0.48f to surface.copy(alpha = appearance.middleTintAlpha),
        1f to surface.copy(alpha = appearance.bottomTintAlpha)
    )
    val rim = Brush.verticalGradient(
        0f to Color.White.copy(alpha = appearance.topRimAlpha),
        0.48f to Color.White.copy(alpha = appearance.middleRimAlpha),
        1f to (appearance.bottomRimColor ?: onSurface).copy(alpha = appearance.bottomRimAlpha)
    )
    androidx.compose.foundation.layout.Box(
        modifier = modifier
            .then(
                if (appearance.shadowElevation > 0.dp)
                    Modifier.shadow(appearance.shadowElevation, shape, clip = false)
                else Modifier
            )
            .clip(shape)
            .background(tint, shape)
            .border(appearance.rimWidth, rim, shape),
        contentAlignment = Alignment.Center
    ) {
        CompositionLocalProvider(LocalContentColor provides onSurface) {
            content()
        }
    }
}

/** A shared glass capsule for related, independently clickable controls. */
@Composable
internal fun GlassButtonGroup(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    GlassSurface(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            content()
        }
    }
}

/** A single, accessible circular glass control for an icon. */
@Composable
internal fun GlassIconButton(
    description: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    GlassSurface(modifier) {
        IconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.semantics { contentDescription = description },
            colors = IconButtonDefaults.iconButtonColors(
                contentColor = MaterialTheme.colorScheme.onSurface,
                disabledContentColor = MaterialTheme.colorScheme.onSurface
                    .copy(alpha = GlassDesignTokens.disabledContentAlpha)
            )
        ) {
            content()
        }
    }
}

/** Keep Material's button semantics, ripple and enabled/disabled behavior. */
@Composable
internal fun GlassTextButton(
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    GlassSurface(modifier) {
        TextButton(
            onClick = onClick,
            enabled = enabled,
            colors = ButtonDefaults.textButtonColors(
                contentColor = MaterialTheme.colorScheme.onSurface,
                disabledContentColor = MaterialTheme.colorScheme.onSurface
                    .copy(alpha = GlassDesignTokens.disabledContentAlpha)
            ),
            contentPadding = PaddingValues(
                horizontal = GlassDesignTokens.textHorizontalPadding,
                vertical = GlassDesignTokens.textVerticalPadding
            )
        ) {
            content()
        }
    }
}

/**
 * Transparent toolbar with content-sized floating groups. Narrow screens or
 * larger system fonts can wrap controls instead of overlapping them.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GlassFloatingToolbar(
    modifier: Modifier = Modifier,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.SpaceBetween,
    content: @Composable () -> Unit
) {
    FlowRow(
        modifier = modifier.fillMaxWidth().padding(
            horizontal = GlassDesignTokens.toolbarHorizontalPadding,
            vertical = GlassDesignTokens.toolbarVerticalPadding
        ),
        horizontalArrangement = horizontalArrangement,
        verticalArrangement = Arrangement.spacedBy(GlassDesignTokens.wrappedRowGap)
    ) {
        content()
    }
}

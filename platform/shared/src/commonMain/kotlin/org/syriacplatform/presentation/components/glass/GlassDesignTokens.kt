package org.syriacplatform.presentation.components.glass

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Visual parameters for independent glass surfaces, sharing one renderer. */
internal data class GlassSurfaceAppearance(
    val topTintAlpha: Float,
    val middleTintAlpha: Float,
    val bottomTintAlpha: Float,
    val topRimAlpha: Float,
    val middleRimAlpha: Float,
    val bottomRimAlpha: Float,
    val shadowElevation: Dp,
    val rimWidth: Dp,
    val tintColor: Color? = null,
    val bottomRimColor: Color? = null
)

/**
 * Shared liturgical glass style. Keep tuning values here so that the same
 * controls can be shared by Shhimo and Occasions, and later by iOS.
 *
 * This lightweight treatment uses translucent tint and reflected light;
 * it deliberately does not sample or blur the content behind the controls.
 */
internal object GlassDesignTokens {
    val toolbarHorizontalPadding = 5.dp
    val toolbarVerticalPadding = 4.dp
    val controlHorizontalGap = 3.dp
    val wrappedRowGap = 6.dp
    val textHorizontalPadding = 10.dp
    val textVerticalPadding = 8.dp
    val shadowElevation = 5.dp
    val rimWidth = 0.8.dp

    // Shared navigation lists and headers. Reserve room for shadows and
    // allow longer entries to wrap without clipping.
    val listHorizontalPadding = 5.dp
    val listVerticalPadding = 6.dp
    val listItemSpacing = 8.dp
    val listItemCornerRadius = 24.dp
    val listItemHorizontalPadding = 18.dp
    val listItemMinHeight = 48.dp
    val listItemMinWidth = 48.dp
    val navigationHeaderCompactWidth = 380.dp
    val navigationHeaderSideWidth = 48.dp
    val navigationHeaderGap = 6.dp

    // A denser core mutes scrolling glyphs under the controls without
    // turning the transparent toolbar gaps into a continuous scrim.
    const val topTintAlpha = 0.74f
    const val middleTintAlpha = 0.86f
    const val bottomTintAlpha = 0.72f
    const val topRimAlpha = 0.88f
    const val middleRimAlpha = 0.28f
    const val bottomRimAlpha = 0.16f
    const val disabledContentAlpha = 0.48f

    // Preserve the accepted toolbar, qinto, and audio control appearance.
    val controlAppearance = GlassSurfaceAppearance(
        topTintAlpha = topTintAlpha,
        middleTintAlpha = middleTintAlpha,
        bottomTintAlpha = bottomTintAlpha,
        topRimAlpha = topRimAlpha,
        middleRimAlpha = middleRimAlpha,
        bottomRimAlpha = bottomRimAlpha,
        shadowElevation = shadowElevation,
        rimWidth = rimWidth
    )

    // Keep the parchment visible through a warm, near-white tint. Avoid
    // drawing an elevation shadow beneath this highly translucent surface:
    // it can show through as a gray fill, rather than as an outer shadow.
    val listItemAppearance = GlassSurfaceAppearance(
        topTintAlpha = 0.36f,
        middleTintAlpha = 0.28f,
        bottomTintAlpha = 0.22f,
        topRimAlpha = 0.65f,
        middleRimAlpha = 0.25f,
        bottomRimAlpha = 0.26f,
        shadowElevation = 0.dp,
        rimWidth = 0.6.dp,
        tintColor = Color(0xFFFFFCF4),
        bottomRimColor = Color(0xFFB4AA94)
    )
}

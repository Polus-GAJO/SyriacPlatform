package org.syriacplatform.presentation.components.glass

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.syriacplatform.presentation.navigation.BackNavigationButton
import org.syriacplatform.presentation.search.SearchEntryButton
import org.syriacplatform.presentation.theme.LiturgicalTextStyles
import org.syriacplatform.presentation.theme.LiturgicalTitleLevel

/** Space at the viewport edges keeps the list-item shadows visible. */
internal val GlassListContentPadding = PaddingValues(
    horizontal = GlassDesignTokens.listHorizontalPadding,
    vertical = GlassDesignTokens.listVerticalPadding
)

/**
 * A navigation surface. Typical single-line items are capsules; longer
 * descriptions can wrap with a capped corner radius. Continuous prayer
 * text remains directly on the parchment.
 */
@Composable
internal fun GlassNavigationItem(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    verticalPadding: Dp = 8.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    // Only the transparent alignment box fills the list width. The glass
    // and its touch target wrap their actual content, bounded by the viewport.
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        GlassSurface(
            shape = RoundedCornerShape(GlassDesignTokens.listItemCornerRadius),
            appearance = GlassDesignTokens.listItemAppearance
        ) {
            Column(
                modifier = Modifier
                    .defaultMinSize(
                        minWidth = GlassDesignTokens.listItemMinWidth,
                        minHeight = GlassDesignTokens.listItemMinHeight
                    )
                    .clickable(role = Role.Button, onClick = onClick)
                    .padding(
                        horizontal = GlassDesignTokens.listItemHorizontalPadding,
                        vertical = verticalPadding
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                content = content
            )
        }
    }
}

/**
 * A transparent header with symmetric back/search positions and room for
 * the localized title. Shhimo may supply its existing weekly qinto selector.
 */
@Composable
internal fun GlassNavigationHeader(
    title: String?,
    onBack: () -> Unit,
    onSearch: (() -> Unit)? = null,
    auxiliaryControl: (@Composable () -> Unit)? = null
) {
    BoxWithConstraints(
        Modifier.fillMaxWidth().padding(
            horizontal = GlassDesignTokens.toolbarHorizontalPadding,
            vertical = GlassDesignTokens.toolbarVerticalPadding
        )
    ) {
        val compact = maxWidth < GlassDesignTokens.navigationHeaderCompactWidth
        val titleStyle = LiturgicalTextStyles.title(LiturgicalTitleLevel.Prayer)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(GlassDesignTokens.navigationHeaderGap)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.width(GlassDesignTokens.navigationHeaderSideWidth),
                    contentAlignment = Alignment.CenterStart) {
                    GlassSurface { BackNavigationButton(onClick = onBack) }
                }
                Box(
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (!compact && title != null) {
                        Text(title, style = titleStyle, textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth())
                    } else if (compact && auxiliaryControl != null) {
                        GlassSurface(shape = RoundedCornerShape(GlassDesignTokens.listItemCornerRadius)) {
                            auxiliaryControl()
                        }
                    }
                }
                Box(Modifier.width(GlassDesignTokens.navigationHeaderSideWidth),
                    contentAlignment = Alignment.CenterEnd) {
                    onSearch?.let { action ->
                        GlassSurface { SearchEntryButton(action) }
                    }
                }
            }
            if (compact && title != null) {
                Text(title, style = titleStyle, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth())
            }
            if (!compact && auxiliaryControl != null) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                    GlassSurface(shape = RoundedCornerShape(GlassDesignTokens.listItemCornerRadius)) {
                        auxiliaryControl()
                    }
                }
            }
        }
    }
}

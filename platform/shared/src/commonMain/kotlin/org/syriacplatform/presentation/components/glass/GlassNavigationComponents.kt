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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.syriacplatform.presentation.navigation.BackNavigationButton
import org.syriacplatform.presentation.search.SearchEntryButton
import org.syriacplatform.presentation.theme.LiturgicalTextStyles
import org.syriacplatform.presentation.theme.LiturgicalTitleLevel

/** Keep long list labels comfortably inset from the viewport edges. */
internal val GlassListContentPadding = PaddingValues(
    horizontal = GlassDesignTokens.listHorizontalPadding,
    vertical = GlassDesignTokens.listVerticalPadding
)

/**
 * A clickable list entry directly on the parchment, with no visible surface.
 * Keep the previous content-sized touch target and spacing while retaining
 * accessibility semantics and click feedback.
 */
@Composable
internal fun LiturgicalNavigationItem(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    verticalPadding: Dp = 8.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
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

/** A subtle, warm glyph shadow for clickable list labels only. */
@Composable
internal fun TextStyle.withNavigationItemShadow(): TextStyle {
    val density = LocalDensity.current
    return copy(
        shadow = with(density) {
            Shadow(
                color = GlassDesignTokens.listTextShadowColor,
                offset = Offset(
                    GlassDesignTokens.listTextShadowOffsetX.toPx(),
                    GlassDesignTokens.listTextShadowOffsetY.toPx()
                ),
                blurRadius = GlassDesignTokens.listTextShadowBlur.toPx()
            )
        }
    )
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
                    } else if ((compact || title == null) && auxiliaryControl != null) {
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
            if (!compact && title != null && auxiliaryControl != null) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                    GlassSurface(shape = RoundedCornerShape(GlassDesignTokens.listItemCornerRadius)) {
                        auxiliaryControl()
                    }
                }
            }
        }
    }
}

/**
 * Floating action controls over the full scrolling viewport. Only the first
 * item's initial clearance is reserved; as the list scrolls it can pass
 * behind the transparent gaps, just like the hymn reader.
 */
@Composable
internal fun GlassScrollingList(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onSearch: (() -> Unit)? = null,
    auxiliaryControl: (@Composable () -> Unit)? = null,
    state: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit
) {
    val density = LocalDensity.current
    var headerHeightPx by remember { mutableIntStateOf(0) }
    val headerHeight = with(density) { headerHeightPx.toDp() }
    Box(modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = state,
            contentPadding = PaddingValues(
                start = GlassDesignTokens.listHorizontalPadding,
                end = GlassDesignTokens.listHorizontalPadding,
                top = headerHeight + GlassDesignTokens.listVerticalPadding,
                bottom = GlassDesignTokens.listVerticalPadding
            ),
            verticalArrangement = Arrangement.spacedBy(GlassDesignTokens.listItemSpacing),
            content = content
        )
        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth()
            .onSizeChanged { headerHeightPx = it.height }) {
            GlassNavigationHeader(
                title = null, onBack = onBack, onSearch = onSearch,
                auxiliaryControl = auxiliaryControl
            )
        }
    }
}

/** The heading belongs to the scrolling liturgical page, not the action bar. */
@Composable
internal fun LiturgicalPageHeading(title: String?) {
    if (title.isNullOrBlank()) return
    Column(
        Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            title,
            style = LiturgicalTextStyles.title(LiturgicalTitleLevel.Occasion).copy(fontSize = 34.sp),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        HorizontalDivider(
            modifier = Modifier.fillMaxWidth(0.72f),
            thickness = 0.7.dp,
            color = GlassDesignTokens.listTextShadowColor
        )
    }
}

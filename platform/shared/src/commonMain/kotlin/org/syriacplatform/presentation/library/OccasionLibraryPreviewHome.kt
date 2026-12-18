package org.syriacplatform.presentation.library

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.syriacplatform.common.types.OccasionId
import org.syriacplatform.content.library.OccasionLibraryEntry
import org.syriacplatform.presentation.locale.LocalAppLocale
import org.syriacplatform.presentation.search.SearchEntryButton
import org.syriacplatform.presentation.favorites.UserServiceMenuButton
import org.syriacplatform.presentation.components.glass.GlassFloatingToolbar
import org.syriacplatform.presentation.components.glass.GlassSurface
import org.syriacplatform.presentation.theme.LiturgicalFontFamilies
import org.syriacplatform.presentation.theme.LiturgicalTextStyles
import org.syriacplatform.presentation.theme.LiturgicalTitleLevel
import org.syriacplatform.presentation.theme.PlatformTypographyTheme
import org.syriacplatform.presentation.theme.localizedControlFont
import org.syriacplatform.resources.Res
import org.syriacplatform.resources.loading
import org.syriacplatform.resources.occasions_empty
import org.syriacplatform.resources.occasions_library_contents
import org.syriacplatform.resources.shhimo_home_velvet
import org.syriacplatform.user.models.UserPreferences

private val CoverGreen = Color(0xFF123728)
private val CoverGold = Color(0xFFC5A05D)
private val CoverSecondaryGold = Color(0xFFDBC49A)
private val CoverError = Color(0xFFFFB4AB)
private const val CoverBookName = "ܡܥܰܕܥܕܳܢܳܐ"

/**
 * Recolor the approved flat velvet texture without changing its light/shadow
 * pattern or storing a duplicate drawable. The red channel of the source
 * carries the cloth luminance; the matrix maps it to a deep forest green.
 */
private val GreenVelvetFilter = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
    0.26f, 0f, 0f, 0f, 1f,
    0.79f, 0f, 0f, 0f, 3f,
    0.54f, 0f, 0f, 0f, 2f,
    0f,    0f, 0f, 1f, 0f
)))

/** Book cover and scrollable contents of the actual admitted local library. */
@Composable
fun OccasionLibraryPreviewHome(
    entries: List<OccasionLibraryEntry>,
    loading: Boolean,
    opening: Boolean,
    errors: List<String>,
    preferences: UserPreferences,
    landscapeFontScale: Float = 1f,
    onOpen: (OccasionId) -> Unit,
    onSearch: (() -> Unit)? = null,
    onOpenMenu: (() -> Unit)? = null,
    onManageLibrary: (() -> Unit)? = null
) {
    OccasionLibraryPresentationTheme(preferences, landscapeFontScale) {
        Box(Modifier.fillMaxSize().background(CoverGreen)) {
            Image(
                painter = painterResource(Res.drawable.shhimo_home_velvet),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                colorFilter = GreenVelvetFilter,
                modifier = Modifier.fillMaxSize()
            )
            BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
                val compact = maxWidth > maxHeight
                val density = LocalDensity.current
                var toolbarHeightPx by remember { mutableIntStateOf(0) }
                val hasControls = onSearch != null || onOpenMenu != null
                val toolbarHeight = if (hasControls) {
                    with(density) { toolbarHeightPx.toDp() }.coerceAtLeast(56.dp)
                } else 0.dp
                val titleStyle = TextStyle(
                    fontFamily = LiturgicalFontFamilies.syriac(),
                    fontSize = if (compact) 36.sp else 44.sp,
                    lineHeight = if (compact) 46.sp else 56.sp,
                    color = CoverGold,
                    textDirection = TextDirection.Rtl,
                    textAlign = TextAlign.Center
                )
                val entryStyle = LiturgicalTextStyles.title(LiturgicalTitleLevel.Prayer).copy(
                    color = CoverGold,
                    fontSize = if (compact) 26.sp else 29.sp,
                    lineHeight = if (compact) 36.sp else 40.sp
                )
                LazyColumn(
                    modifier = Modifier.align(Alignment.TopCenter).widthIn(max = 660.dp).fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 18.dp,
                        end = 18.dp,
                        top = toolbarHeight + if (compact) 8.dp else 38.dp,
                        bottom = 28.dp
                    ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item(key = "cover-heading") {
                        val contents = stringResource(Res.string.occasions_library_contents)
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                CoverBookName,
                                style = titleStyle,
                                modifier = Modifier.fillMaxWidth().semantics { heading() }
                            )
                            Text(
                                contents,
                                style = MaterialTheme.typography.titleLarge,
                                color = CoverSecondaryGold,
                                fontFamily = localizedControlFont(contents),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                                    .padding(top = if (compact) 12.dp else 24.dp, bottom = 8.dp)
                                    .semantics { heading() }
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(bottom = if (compact) 4.dp else 14.dp)
                                    .widthIn(max = 200.dp).fillMaxWidth(),
                                color = CoverGold.copy(alpha = 0.55f)
                            )
                        }
                    }
                    if (loading || opening) item(key = "loading") {
                        CoverStatus(stringResource(Res.string.loading))
                    }
                    if (!loading && entries.isEmpty() && errors.isEmpty()) item(key = "empty") {
                        CoverStatus(stringResource(Res.string.occasions_empty))
                    }
                    if (!loading && !opening && entries.isEmpty() && onManageLibrary != null) {
                        item(key = "manage-empty") {
                            TextButton(onClick = onManageLibrary) {
                                Text(libraryManagementTitle(), color = CoverSecondaryGold,
                                    fontFamily = localizedControlFont(libraryManagementTitle()))
                            }
                        }
                    }
                    items(entries, key = { it.occasion.id.value }) { entry ->
                        Column(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .clickable(enabled = !loading && !opening, role = Role.Button) {
                                    onOpen(entry.occasion.id)
                                }
                                .padding(horizontal = 12.dp, vertical = if (compact) 6.dp else 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(entry.occasion.name, style = entryStyle,
                                modifier = Modifier.fillMaxWidth())
                            entry.occasion.description?.let {
                                Text(it, style = LiturgicalTextStyles.secondary(MaterialTheme.typography.bodyMedium)
                                    .copy(color = CoverSecondaryGold),
                                    textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                    }
                    items(errors) { error ->
                        CoverStatus(error, CoverError)
                    }
                }
                // Only the floating capsule overlays the scrolling page. No
                // opaque strip clips the contents at the toolbar boundary.
                if (!loading && !opening && hasControls) {
                    GlassFloatingToolbar(
                        modifier = Modifier.align(Alignment.TopCenter)
                            .onSizeChanged { toolbarHeightPx = it.height },
                        horizontalArrangement = Arrangement.End
                    ) {
                        GlassSurface(shape = RoundedCornerShape(24.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                onOpenMenu?.let { UserServiceMenuButton(it) }
                                onSearch?.let { SearchEntryButton(it) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CoverStatus(text: String, color: Color = CoverSecondaryGold) {
    Text(
        text,
        color = color,
        fontFamily = localizedControlFont(text),
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(8.dp)
    )
}

/** Same locale, direction and typography for the book index and its search overlay. */
@Composable
fun OccasionLibraryPresentationTheme(
    preferences: UserPreferences,
    landscapeFontScale: Float,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val scaledDensity = remember(density, preferences.fontScale, landscapeFontScale) {
        Density(density.density, density.fontScale * preferences.fontScale * landscapeFontScale)
    }
    val deviceDirection = LocalLayoutDirection.current
    val direction = when (preferences.interfaceLanguage) {
        "ar" -> LayoutDirection.Rtl
        "en", "fr", "de" -> LayoutDirection.Ltr
        else -> deviceDirection
    }
    CompositionLocalProvider(
        LocalDensity provides scaledDensity,
        LocalAppLocale provides preferences.interfaceLanguage,
        LocalLayoutDirection provides direction
    ) {
        PlatformTypographyTheme {
            content()
        }
    }
}

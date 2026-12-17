package org.syriacplatform.presentation.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.syriacplatform.common.types.OccasionId
import org.syriacplatform.content.library.OccasionLibraryEntry
import org.syriacplatform.presentation.locale.LocalAppLocale
import org.syriacplatform.presentation.search.SearchEntryButton
import org.syriacplatform.presentation.favorites.UserServiceMenuButton
import org.syriacplatform.presentation.components.glass.GlassFloatingToolbar
import org.syriacplatform.presentation.components.glass.GlassSurface
import org.syriacplatform.presentation.theme.LiturgicalTextStyles
import org.syriacplatform.presentation.theme.LiturgicalTitleLevel
import org.syriacplatform.presentation.theme.PlatformTypographyTheme
import org.syriacplatform.presentation.theme.localizedControlFont
import org.syriacplatform.resources.Res
import org.syriacplatform.resources.loading
import org.syriacplatform.resources.occasions_empty
import org.syriacplatform.resources.occasions_title
import org.syriacplatform.user.models.UserPreferences

/** Functional library index; the green book-cover design intentionally waits for MO.4. */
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
    onOpenMenu: (() -> Unit)? = null
) {
    OccasionLibraryPresentationTheme(preferences, landscapeFontScale) {
        Column(
            modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)
                .safeDrawingPadding().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (!loading && !opening && (onSearch != null || onOpenMenu != null)) {
                GlassFloatingToolbar(horizontalArrangement = Arrangement.End) {
                    GlassSurface(shape = RoundedCornerShape(24.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            onOpenMenu?.let { UserServiceMenuButton(it) }
                            onSearch?.let { SearchEntryButton(it) }
                        }
                    }
                }
            }
            val title = stringResource(Res.string.occasions_title)
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                fontFamily = localizedControlFont(title),
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (loading || opening) item {
                    Text(stringResource(Res.string.loading), Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                }
                if (!loading && entries.isEmpty() && errors.isEmpty()) item {
                    Text(stringResource(Res.string.occasions_empty), Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                }
                items(entries, key = { it.occasion.id.value }) { entry ->
                    Column(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .clickable(enabled = !loading && !opening) { onOpen(entry.occasion.id) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(entry.occasion.name, style = LiturgicalTextStyles.title(LiturgicalTitleLevel.Prayer),
                            textAlign = TextAlign.Center)
                        entry.occasion.description?.let {
                            Text(it, style = LiturgicalTextStyles.secondary(MaterialTheme.typography.bodyMedium),
                                textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
                items(errors) { error ->
                    Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(8.dp))
                }
            }
        }
    }
}

/** Same locale, direction and typography for the neutral index and its search overlay. */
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

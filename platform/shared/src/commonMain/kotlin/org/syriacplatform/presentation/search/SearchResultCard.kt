package org.syriacplatform.presentation.search

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.syriacplatform.resources.*
import org.syriacplatform.presentation.theme.SyriacTextStyles
import org.syriacplatform.presentation.theme.LiturgicalFontFamilies
import org.syriacplatform.search.presentation.SearchDisplayText
import org.syriacplatform.search.presentation.SearchResultPresentation

@Composable
fun SearchResultCard(result: SearchResultPresentation, onClick: (() -> Unit)?) {
    val content: @Composable () -> Unit = {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            (listOfNotNull(result.dayName, result.occasionScope?.occasionName) + result.navigationTarget?.occasionPaths.orEmpty()
                .map { it.occasionName }).distinct().forEach { name ->
                    Text(name, color = searchPathColor(), style = if (name.any { it in '\u0700'..'\u074F' })
                        SyriacTextStyles.body() else MaterialTheme.typography.labelLarge)
                }
            result.labels?.let { labels ->
                listOfNotNull(labels.prayerName, labels.locationTitle, labels.qoloName, labels.melodyName)
                    .filter { it.isNotBlank() && !(result.hit.match.field in setOf(
                        org.syriacplatform.search.models.SearchField.QOLO_NAME,
                        org.syriacplatform.search.models.SearchField.MELODY_NAME,
                        org.syriacplatform.search.models.SearchField.LOCATION_TITLE
                    ) && it.trim() == result.originalText.trim()) }.distinct().forEach { label ->
                        Text(label, color = searchPathColor(), style = if (label.any { it in '\u0700'..'\u074F' })
                            SyriacTextStyles.body() else MaterialTheme.typography.bodySmall)
                    }
            }
            val original = result.matchedTexts.firstOrNull { it.language == "syr" && it.text == result.originalText }
                ?: SearchDisplayText("syr", result.originalText)
            HighlightedSearchText(original)
            result.matchedTexts.filter { it != original }.forEach { HighlightedSearchText(it) }
            result.hit.context?.versePosition?.let {
                Text(stringResource(Res.string.search_verse, it + 1), color = searchPathColor(), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
    if (onClick == null) OutlinedCard(modifier = Modifier.fillMaxWidth()) { content() }
    else OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) { content() }
}

@Composable
private fun HighlightedSearchText(display: SearchDisplayText) {
    val tag = display.language.substringBefore('-')
    val style = when (tag) {
        "syr" -> SyriacTextStyles.reading(display.text)
        "ar" -> MaterialTheme.typography.bodyLarge.copy(
            fontFamily = LiturgicalFontFamilies.arabic(), textDirection = TextDirection.Rtl)
        else -> MaterialTheme.typography.bodyLarge.copy(
            fontFamily = androidx.compose.ui.text.font.FontFamily.Default, textDirection = TextDirection.Ltr)
    }
    val highlight = MaterialTheme.colorScheme.tertiaryContainer
    val foreground = MaterialTheme.colorScheme.onTertiaryContainer
    val annotated = buildAnnotatedString {
        append(display.text)
        display.highlights.forEach { range ->
            if (range.start >= 0 && range.endExclusive <= display.text.length && range.start < range.endExclusive) {
                addStyle(SpanStyle(background = highlight, color = foreground), range.start, range.endExclusive)
            }
        }
    }
    Text(annotated, style = style, modifier = Modifier.fillMaxWidth())
}

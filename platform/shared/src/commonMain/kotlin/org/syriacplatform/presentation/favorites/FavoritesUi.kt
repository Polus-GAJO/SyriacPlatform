package org.syriacplatform.presentation.favorites

import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import org.syriacplatform.presentation.locale.LocalAppLocale
import org.syriacplatform.user.models.FavoriteEntry
import org.syriacplatform.presentation.theme.LiturgicalFontFamilies
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.sp

@Composable
private fun FavoriteLabel(value: String, secondary: Boolean = false) {
    val syriac = LiturgicalFontFamilies.syriac()
    val arabic = LiturgicalFontFamilies.arabic()
    val latin = LiturgicalFontFamilies.latin()
    val annotated = buildAnnotatedString {
        val runs = Regex("[\\u0700-\\u074F\\u0860-\\u086F]+|[\\u0600-\\u06FF\\u0750-\\u077F\\u08A0-\\u08FF]+|[^\\u0700-\\u074F\\u0860-\\u086F\\u0600-\\u06FF\\u0750-\\u077F\\u08A0-\\u08FF]+")
        runs.findAll(value).forEach { run ->
            val first = run.value.first()
            val family = when (first) {
                in '\u0700'..'\u074F', in '\u0860'..'\u086F' -> syriac
                in '\u0600'..'\u06FF', in '\u0750'..'\u077F', in '\u08A0'..'\u08FF' -> arabic
                else -> latin
            }
            withStyle(SpanStyle(fontFamily = family)) { append(run.value) }
        }
    }
    Text(annotated,
        style = (if (secondary) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyLarge)
            .copy(textDirection = TextDirection.Content, fontSize = if (secondary) 16.sp else 24.sp),
        color = if (secondary) {
            if (isSystemInDarkTheme()) Color(0xFFAAAAAA) else Color(0xFF777777)
        } else Color.Unspecified)
}


@Composable
private fun words(ar: String, en: String, fr: String, de: String): String =
    when (LocalAppLocale.current) { "ar" -> ar; "fr" -> fr; "de" -> de; else -> en }

@Composable
fun FavoriteStar(saved: Boolean, onClick: () -> Unit) {
    val description = if (saved) words("إزالة من المفضلة", "Remove favorite", "Retirer des favoris", "Favorit entfernen")
        else words("إضافة إلى المفضلة", "Add favorite", "Ajouter aux favoris", "Favorit hinzufügen")
    IconButton(onClick = onClick, modifier = Modifier.semantics { contentDescription = description }) {
        Text(if (saved) "★" else "☆", style = MaterialTheme.typography.headlineSmall,
            color = if (saved) Color(0xFFB88B2D) else MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
fun FavoritesEntryButton(onClick: () -> Unit) {
    TextButton(onClick = onClick) { Text(words("المفضلة", "Favorites", "Favoris", "Favoriten")) }
}

@Composable
fun FavoritesDialog(entries: List<FavoriteEntry>, onOpen: (FavoriteEntry) -> Unit,
                    onRemove: (FavoriteEntry) -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.large,
            color = if (isSystemInDarkTheme()) MaterialTheme.colorScheme.surface else Color(0xFFF6F0E2),
            contentColor = if (isSystemInDarkTheme()) MaterialTheme.colorScheme.onSurface else Color(0xFF30291E)) {
            Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).padding(16.dp)) {
                Text(words("المفضلة", "Favorites", "Favoris", "Favoriten"), style = MaterialTheme.typography.titleLarge)
                if (entries.isEmpty()) Text(words("لا توجد مفضلات", "No favorites", "Aucun favori", "Keine Favoriten"))
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    items(entries, key = { it.target.toString() }) { entry ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).clickable { onOpen(entry) }.padding(vertical = 12.dp)) {
                                FavoriteLabel(entry.displaySnapshot.title)
                                FavoriteLabel(entry.displaySnapshot.path, secondary = true)
                            }
                            TextButton(onClick = { onRemove(entry) }) { Text(words("حذف", "Remove", "Retirer", "Entfernen")) }
                        }
                        HorizontalDivider()
                    }
                }
                TextButton(onClick = onDismiss) { Text(words("إغلاق", "Close", "Fermer", "Schließen")) }
            }
        }
    }
}

@Composable
fun FavoritesErrorDialog(onDismiss: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text(words("المفضلة", "Favorites", "Favoris", "Favoriten")) },
        text = { Text(words("تعذر إتمام العملية. قد يكون التواجد غير متاح أو تعذر الوصول إلى التخزين.",
            "The operation could not be completed. The item or storage may be unavailable.",
            "Impossible de terminer l’opération. Le contenu ou le stockage peut être indisponible.",
            "Der Vorgang konnte nicht abgeschlossen werden. Inhalt oder Speicher sind möglicherweise nicht verfügbar.")) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(words("إغلاق", "Close", "Fermer", "Schließen")) } })
}

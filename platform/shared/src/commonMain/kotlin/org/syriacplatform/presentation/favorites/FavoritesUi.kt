package org.syriacplatform.presentation.favorites

import androidx.compose.foundation.clickable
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

@Composable
private fun words(ar: String, en: String, fr: String, de: String): String =
    when (LocalAppLocale.current) { "ar" -> ar; "fr" -> fr; "de" -> de; else -> en }

@Composable
fun FavoriteStar(saved: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Text(if (saved) "★" else "☆", style = MaterialTheme.typography.headlineSmall,
            color = if (saved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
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
        Surface(shape = MaterialTheme.shapes.large) {
            Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).padding(16.dp)) {
                Text(words("المفضلة", "Favorites", "Favoris", "Favoriten"), style = MaterialTheme.typography.titleLarge)
                if (entries.isEmpty()) Text(words("لا توجد مفضلات", "No favorites", "Aucun favori", "Keine Favoriten"))
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    items(entries, key = { it.target.toString() }) { entry ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).clickable { onOpen(entry) }.padding(vertical = 12.dp)) {
                                Text(entry.displaySnapshot.title)
                                Text(entry.displaySnapshot.path, style = MaterialTheme.typography.bodySmall)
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

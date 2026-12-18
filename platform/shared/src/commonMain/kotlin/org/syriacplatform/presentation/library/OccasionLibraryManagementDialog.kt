package org.syriacplatform.presentation.library

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import org.syriacplatform.content.library.OccasionCatalogRow
import org.syriacplatform.content.library.OccasionCatalogStatus
import org.syriacplatform.content.library.OccasionPackageRevision
import org.syriacplatform.presentation.locale.LocalAppLocale
import org.syriacplatform.presentation.theme.LiturgicalTextStyles
import org.syriacplatform.presentation.theme.LiturgicalTitleLevel

@Composable
private fun words(ar: String, en: String, fr: String, de: String): String =
    when (LocalAppLocale.current) { "ar" -> ar; "fr" -> fr; "de" -> de; else -> en }

@Composable
internal fun libraryManagementTitle(): String =
    words("إدارة المكتبة", "Manage library", "Gérer la bibliothèque", "Bibliothek verwalten")

@Composable
fun OccasionLibraryManagementDialog(
    rows: List<OccasionCatalogRow>,
    admitted: Set<OccasionPackageRevision>,
    installing: OccasionPackageRevision?,
    error: String?,
    onAdd: (OccasionPackageRevision) -> Unit,
    onDismiss: () -> Unit
) {
    val busy = installing != null
    Dialog(onDismissRequest = { if (!busy) onDismiss() }) {
        Surface(shape = MaterialTheme.shapes.large,
            color = if (isSystemInDarkTheme()) MaterialTheme.colorScheme.surface else Color(0xFFF6F0E2),
            contentColor = if (isSystemInDarkTheme()) MaterialTheme.colorScheme.onSurface else Color(0xFF30291E)) {
            Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(libraryManagementTitle(), style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f))
                    TextButton(onClick = onDismiss, enabled = !busy) {
                        Text(words("إغلاق", "Close", "Fermer", "Schließen"))
                    }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 6.dp))
                if (error != null) {
                    Text(words("تعذر إتمام العملية. تحقق من الحزمة أو مساحة التخزين.",
                        "The operation could not be completed. Check the package or storage.",
                        "Opération impossible. Vérifiez le paquet ou le stockage.",
                        "Vorgang fehlgeschlagen. Paket oder Speicher prüfen."),
                        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                if (rows.isEmpty() && error == null) {
                    Text(words("لا توجد رتب متاحة حالياً", "No rites currently available",
                        "Aucun rite disponible actuellement", "Derzeit keine Riten verfügbar"))
                }
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    items(rows, key = { row ->
                        row.available?.let { "available:${it.revision.packageId}" }
                            ?: "installed:${requireNotNull(row.installed).rootToken}"
                    }) { row ->
                        val ready = row.installed?.revision?.let { it in admitted } == true
                        val selected = row.available?.revision == installing && busy
                        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(row.available?.title ?: requireNotNull(row.installed).displayTitle,
                                    style = LiturgicalTextStyles.title(LiturgicalTitleLevel.Prayer))
                                val status = when {
                                    selected -> words("جارٍ التثبيت", "Installing", "Installation", "Installation")
                                    row.status == OccasionCatalogStatus.IdentityConflict ->
                                        words("تعارض في الهوية", "Identity conflict", "Conflit d’identité", "Identitätskonflikt")
                                    row.installed != null && !ready ->
                                        words("مثبتة، غير متاحة", "Installed, unavailable", "Installé, indisponible", "Installiert, nicht verfügbar")
                                    row.status == OccasionCatalogStatus.DifferentRevision ->
                                        words("مثبتة · نسخة مختلفة", "Installed · different revision", "Installé · version différente", "Installiert · andere Revision")
                                    ready -> words("مثبتة", "Installed", "Installé", "Installiert")
                                    else -> null
                                }
                                status?.let { Text(it, style = MaterialTheme.typography.bodySmall,
                                    color = if (!ready && row.status != OccasionCatalogStatus.Available && !selected)
                                        MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) }
                            }
                            if (row.status == OccasionCatalogStatus.Available) {
                                TextButton(enabled = !busy, onClick = { onAdd(requireNotNull(row.available).revision) }) {
                                    Text(words("إضافة", "Add", "Ajouter", "Hinzufügen"))
                                }
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

package org.syriacplatform.presentation.library

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import org.syriacplatform.content.library.InstalledOccasionRecord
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
    replacing: Boolean,
    removing: Boolean,
    error: String?,
    onAdd: (OccasionPackageRevision) -> Unit,
    onReplace: (InstalledOccasionRecord, OccasionPackageRevision) -> Unit,
    onRemove: (InstalledOccasionRecord) -> Unit,
    onDismiss: () -> Unit
) {
    val busy = installing != null
    var pendingReplacement by remember { mutableStateOf<OccasionCatalogRow?>(null) }
    var pendingRemoval by remember { mutableStateOf<InstalledOccasionRecord?>(null) }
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
                        val selected = busy && (if (removing) row.installed?.revision else row.available?.revision) == installing
                        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(row.available?.title ?: requireNotNull(row.installed).displayTitle,
                                    style = LiturgicalTextStyles.title(LiturgicalTitleLevel.Prayer))
                                val status = when {
                                    selected && removing -> words("جارٍ الإزالة", "Removing", "Suppression", "Entfernen")
                                    selected && replacing -> words("جارٍ التحديث", "Updating", "Mise à jour", "Aktualisierung")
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
                            Column(horizontalAlignment = Alignment.End) {
                                if (row.status == OccasionCatalogStatus.Available) {
                                    TextButton(enabled = !busy, onClick = { onAdd(requireNotNull(row.available).revision) }) {
                                        Text(words("إضافة", "Add", "Ajouter", "Hinzufügen"))
                                    }
                                } else if (row.status == OccasionCatalogStatus.DifferentRevision) {
                                    TextButton(enabled = !busy, onClick = { pendingReplacement = row }) {
                                        Text(words("تحديث", "Update", "Mettre à jour", "Aktualisieren"))
                                    }
                                }
                                row.installed?.let { record ->
                                    TextButton(enabled = !busy, onClick = { pendingRemoval = record }) {
                                        Text(words("إزالة", "Remove", "Retirer", "Entfernen"),
                                            color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
    pendingReplacement?.let { row ->
        val previous = requireNotNull(row.installed)
        val replacement = requireNotNull(row.available)
        AlertDialog(
            onDismissRequest = { if (!busy) pendingReplacement = null },
            title = { Text(words("تحديث الرتبة الطقسية", "Update liturgical rite",
                "Mettre à jour le rite", "Ritus aktualisieren")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(replacement.title, style = LiturgicalTextStyles.title(LiturgicalTitleLevel.Prayer))
                    Text(words(
                        "ستحل النسخة المتاحة محل النسخة المستخدمة حالياً بعد التحقق منها. تُحذف ملفات النسخة السابقة عند تشغيل التطبيق من جديد بالكامل. تبقى باقي الرتب والمفضلة والإعدادات محفوظة.",
                        "The available revision will replace the current one after validation. Previous installed files are deleted at the next full app restart. Other rites, favorites and settings are retained.",
                        "La version disponible remplacera la version actuelle après validation. Les anciens fichiers installés seront supprimés au prochain redémarrage complet de l’application. Les autres rites, favoris et réglages sont conservés.",
                        "Die verfügbare Revision ersetzt die aktuelle nach der Prüfung. Die bisherigen installierten Dateien werden beim nächsten vollständigen App-Neustart gelöscht. Andere Riten, Favoriten und Einstellungen bleiben erhalten."
                    ))
                }
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    pendingReplacement = null
                    onReplace(previous, replacement.revision)
                }) {
                    Text(words("تحديث", "Update", "Mettre à jour", "Aktualisieren"))
                }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { pendingReplacement = null }) {
                    Text(words("إلغاء", "Cancel", "Annuler", "Abbrechen"))
                }
            }
        )
    }
    pendingRemoval?.let { record ->
        AlertDialog(
            onDismissRequest = { if (!busy) pendingRemoval = null },
            title = { Text(words("إزالة الرتبة الطقسية", "Remove liturgical rite",
                "Retirer le rite", "Ritus entfernen")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(record.displayTitle, style = LiturgicalTextStyles.title(LiturgicalTitleLevel.Prayer))
                    Text(words(
                        "ستُزال من المكتبة فوراً. تُحذف ملفات النسخة المثبتة من التخزين الخاص عند تشغيل التطبيق من جديد بالكامل. تبقى المفضلة والإعدادات محفوظة، ويمكن إعادة إضافتها إن كانت متاحة.",
                        "The rite will be removed from the library immediately. Its installed files are deleted at the next full app restart. Favorites and settings are retained; you may add the rite again if available.",
                        "Le rite sera retiré immédiatement. Ses fichiers installés seront supprimés au prochain redémarrage complet de l’application. Les favoris et réglages sont conservés. Le rite pourra être ajouté s’il reste disponible.",
                        "Der Ritus wird sofort entfernt. Seine installierten Dateien werden beim nächsten vollständigen App-Neustart gelöscht. Favoriten und Einstellungen bleiben erhalten. Der Ritus kann erneut hinzugefügt werden, sofern verfügbar."
                    ))
                }
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    pendingRemoval = null
                    onRemove(record)
                }) {
                    Text(words("إزالة", "Remove", "Retirer", "Entfernen"), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { pendingRemoval = null }) {
                    Text(words("إلغاء", "Cancel", "Annuler", "Abbrechen"))
                }
            }
        )
    }
}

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
import org.syriacplatform.content.library.OccasionCommerceManagementAction
import org.syriacplatform.content.library.OccasionCommerceManagementRow
import org.syriacplatform.content.library.RemoteOccasionReadAccess
import org.syriacplatform.content.library.RemoteOccasionDownloadTarget
import org.syriacplatform.presentation.locale.LocalAppLocale
import org.syriacplatform.presentation.theme.LiturgicalTextStyles
import org.syriacplatform.presentation.theme.LiturgicalTitleLevel

@Composable
internal fun libraryManagementWords(ar: String, en: String, fr: String, de: String): String =
    when (LocalAppLocale.current) { "ar" -> ar; "fr" -> fr; "de" -> de; else -> en }

@Composable
internal fun libraryManagementTitle(): String =
    libraryManagementWords("إدارة المكتبة", "Manage library", "Gérer la bibliothèque", "Bibliothek verwalten")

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
    onDismiss: () -> Unit,
    remoteDownload: Boolean = false,
    downloadProgress: Float? = null
) {
    LibraryManagementDialogBody(rows, admitted, installing, replacing, removing, error,
        onAdd, onReplace, onRemove, onDismiss, remoteDownload, downloadProgress)
}

/** Internal commerce mode reuses the normal library window without changing
 * its existing public or bundled/free preview behavior. */
@Composable
internal fun LibraryManagementDialogBody(
    rows: List<OccasionCatalogRow>,
    admitted: Set<OccasionPackageRevision>,
    installing: OccasionPackageRevision?,
    replacing: Boolean,
    removing: Boolean,
    error: String?,
    onAdd: (OccasionPackageRevision) -> Unit,
    onReplace: (InstalledOccasionRecord, OccasionPackageRevision) -> Unit,
    onRemove: (InstalledOccasionRecord) -> Unit,
    onDismiss: () -> Unit,
    remoteDownload: Boolean = false,
    downloadProgress: Float? = null,
    commerceRows: List<OccasionCommerceManagementRow>? = null,
    commerceBusy: Boolean = false,
    commerceNotice: String? = null,
    onCommerceAction: (OccasionCommerceManagementAction) -> Unit = {},
    checkoutTargets: Set<RemoteOccasionDownloadTarget> = emptySet(),
    onCheckoutQuote: (RemoteOccasionDownloadTarget) -> Unit = {},
    productionPriceTargets: Set<RemoteOccasionDownloadTarget> = emptySet(),
    onProductionPriceRead: (RemoteOccasionDownloadTarget) -> Unit = {},
    productionCheckout: Boolean = false
) {
    val busy = installing != null || commerceBusy
    var pendingReplacement by remember { mutableStateOf<OccasionCatalogRow?>(null) }
    var pendingRemoval by remember { mutableStateOf<InstalledOccasionRecord?>(null) }
    var pendingCommerceAction by remember { mutableStateOf<OccasionCommerceManagementAction?>(null) }
    Dialog(onDismissRequest = { if (!busy) onDismiss() }) {
        Surface(shape = MaterialTheme.shapes.large,
            color = if (isSystemInDarkTheme()) MaterialTheme.colorScheme.surface else Color(0xFFF6F0E2),
            contentColor = if (isSystemInDarkTheme()) MaterialTheme.colorScheme.onSurface else Color(0xFF30291E)) {
            Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(libraryManagementTitle(), style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f))
                    TextButton(onClick = onDismiss, enabled = !busy) {
                        Text(libraryManagementWords("إغلاق", "Close", "Fermer", "Schließen"))
                    }
                }
                if (busy) {
                    val progress = downloadProgress
                    if (remoteDownload && !removing && progress != null) {
                        LinearProgressIndicator(progress = { progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
                        Text("${(progress.coerceIn(0f, 1f) * 100).toInt()}%",
                            style = MaterialTheme.typography.bodySmall)
                    } else LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 6.dp))
                }
                if (error != null) {
                    Text(if (remoteDownload) libraryManagementWords(
                        "تعذر إتمام العملية. تحقق من الاتصال والتصريح ومساحة التخزين.",
                        "The operation could not be completed. Check the connection, grant and storage.",
                        "Opération impossible. Vérifiez la connexion, l’autorisation et le stockage.",
                        "Vorgang fehlgeschlagen. Verbindung, Berechtigung und Speicher prüfen.")
                    else libraryManagementWords("تعذر إتمام العملية. تحقق من الحزمة أو مساحة التخزين.",
                        "The operation could not be completed. Check the package or storage.",
                        "Opération impossible. Vérifiez le paquet ou le stockage.",
                        "Vorgang fehlgeschlagen. Paket oder Speicher prüfen."),
                        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                commerceNotice?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (rows.isEmpty() && error == null && !busy) {
                    Text(libraryManagementWords("لا توجد رتب متاحة حالياً", "No rites currently available",
                        "Aucun rite disponible actuellement", "Derzeit keine Riten verfügbar"))
                }
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    items(rows, key = { row ->
                        row.available?.let { "available:${it.revision.packageId}" }
                            ?: "installed:${requireNotNull(row.installed).rootToken}"
                    }) { row ->
                        val commerce = commerceRows?.singleOrNull { it.row == row }
                        val commerceMode = commerceRows != null
                        val ready = row.installed?.revision?.let { it in admitted } == true
                        val selected = busy && (if (removing) row.installed?.revision else row.available?.revision) == installing
                        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(row.available?.title ?: requireNotNull(row.installed).displayTitle,
                                    style = LiturgicalTextStyles.title(LiturgicalTitleLevel.Prayer))
                                val status = when {
                                    selected && removing -> libraryManagementWords("جارٍ الإزالة", "Removing", "Suppression", "Entfernen")
                                    selected && remoteDownload && downloadProgress != null ->
                                        libraryManagementWords("جارٍ التنزيل", "Downloading", "Téléchargement", "Herunterladen")
                                    selected && remoteDownload ->
                                        libraryManagementWords("جارٍ التحقق والتثبيت", "Verifying and installing", "Vérification et installation", "Prüfen und installieren")
                                    selected && replacing -> libraryManagementWords("جارٍ التحديث", "Updating", "Mise à jour", "Aktualisierung")
                                    selected -> libraryManagementWords("جارٍ التثبيت", "Installing", "Installation", "Installation")
                                    row.status == OccasionCatalogStatus.IdentityConflict ->
                                        libraryManagementWords("تعارض في الهوية", "Identity conflict", "Conflit d’identité", "Identitätskonflikt")
                                    row.installed != null && !ready ->
                                        libraryManagementWords("مثبتة، غير متاحة", "Installed, unavailable", "Installé, indisponible", "Installiert, nicht verfügbar")
                                    row.status == OccasionCatalogStatus.DifferentRevision ->
                                        libraryManagementWords("مثبتة · نسخة مختلفة", "Installed · different revision", "Installé · version différente", "Installiert · andere Revision")
                                    ready -> libraryManagementWords("مثبتة", "Installed", "Installé", "Installiert")
                                    else -> null
                                }
                                if (remoteDownload && (row.status == OccasionCatalogStatus.Available ||
                                        row.status == OccasionCatalogStatus.DifferentRevision)) {
                                    row.available?.byteSize?.let { bytes ->
                                        val tenths = bytes / 100_000L
                                        val size = if (tenths == 0L) "<0.1 MB" else "${tenths / 10}.${tenths % 10} MB"
                                        Text(size, style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                commerce?.let {
                                    val access = when (it.source.access) {
                                        RemoteOccasionReadAccess.FREE -> libraryManagementWords("مجانية", "Free", "Gratuit", "Kostenlos")
                                        RemoteOccasionReadAccess.OWNED -> libraryManagementWords("الملكية مؤكدة", "Ownership verified", "Achat vérifié", "Kauf bestätigt")
                                        RemoteOccasionReadAccess.UNKNOWN -> libraryManagementWords("الملكية غير مؤكدة", "Ownership not verified", "Achat non vérifié", "Kauf nicht bestätigt")
                                        RemoteOccasionReadAccess.SUSPENDED -> libraryManagementWords("الوصول معلّق", "Access suspended", "Accès suspendu", "Zugriff gesperrt")
                                        RemoteOccasionReadAccess.REVALIDATION_REQUIRED -> libraryManagementWords("يلزم التحقق", "Verification required", "Vérification requise", "Prüfung erforderlich")
                                    }
                                    Text(access, style = MaterialTheme.typography.bodySmall)
                                }
                                status?.let { Text(it, style = MaterialTheme.typography.bodySmall,
                                    color = if (!ready && row.status != OccasionCatalogStatus.Available && !selected)
                                        MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                val acquisition = commerce?.acquisition
                                val verify = commerce?.verify
                                val checkoutTarget = commerce?.source?.target?.takeIf { it in checkoutTargets }
                                if (checkoutTarget != null) {
                                    TextButton(enabled = !busy, onClick = { onCheckoutQuote(checkoutTarget) }) {
                                        Text(if (productionCheckout) libraryManagementWords("عرض السعر والشراء", "View price and buy", "Prix et achat", "Preis und Kauf")
                                            else libraryManagementWords("عرض سعر الاختبار", "View test price", "Prix de test", "Testpreis anzeigen"))
                                    }
                                }
                                val priceTarget = commerce?.source?.target?.takeIf { it in productionPriceTargets }
                                if (priceTarget != null && checkoutTarget == null) {
                                    TextButton(enabled = !busy, onClick = { onProductionPriceRead(priceTarget) }) {
                                        Text(libraryManagementWords("عرض السعر", "View price", "Voir le prix", "Preis anzeigen"))
                                    }
                                }
                                if (verify != null) {
                                    TextButton(enabled = !busy, onClick = { onCommerceAction(verify) }) {
                                        Text(libraryManagementWords("تحقق من الملكية", "Verify ownership", "Vérifier l’achat", "Kauf prüfen"))
                                    }
                                }
                                if (row.status == OccasionCatalogStatus.Available &&
                                    (!commerceMode || acquisition is OccasionCommerceManagementAction.Download)) {
                                    TextButton(enabled = !busy, onClick = {
                                        if (acquisition is OccasionCommerceManagementAction.Download) onCommerceAction(acquisition)
                                        else if (!commerceMode) onAdd(requireNotNull(row.available).revision)
                                    }) {
                                        Text(if (remoteDownload) libraryManagementWords("تنزيل", "Download", "Télécharger", "Herunterladen")
                                            else libraryManagementWords("إضافة", "Add", "Ajouter", "Hinzufügen"))
                                    }
                                } else if (row.status == OccasionCatalogStatus.DifferentRevision &&
                                    (!commerceMode || acquisition is OccasionCommerceManagementAction.Update)) {
                                    TextButton(enabled = !busy, onClick = {
                                        pendingCommerceAction = acquisition
                                        pendingReplacement = row
                                    }) {
                                        Text(libraryManagementWords("تحديث", "Update", "Mettre à jour", "Aktualisieren"))
                                    }
                                }
                                row.installed?.let { record ->
                                    if (!commerceMode || commerce?.remove != null) {
                                        TextButton(enabled = !busy, onClick = {
                                            pendingCommerceAction = commerce?.remove
                                            pendingRemoval = record
                                        }) {
                                            Text(libraryManagementWords("إزالة", "Remove", "Retirer", "Entfernen"),
                                                color = MaterialTheme.colorScheme.error)
                                        }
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
            onDismissRequest = { if (!busy) { pendingReplacement = null; pendingCommerceAction = null } },
            title = { Text(libraryManagementWords("تحديث الرتبة الطقسية", "Update liturgical rite",
                "Mettre à jour le rite", "Ritus aktualisieren")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(replacement.title, style = LiturgicalTextStyles.title(LiturgicalTitleLevel.Prayer))
                    Text(libraryManagementWords(
                        "ستحل النسخة المتاحة محل النسخة المستخدمة حالياً بعد التحقق منها. تُحذف ملفات النسخة السابقة عند تشغيل التطبيق من جديد بالكامل. تبقى باقي الرتب والمفضلة والإعدادات محفوظة.",
                        "The available revision will replace the current one after validation. Previous installed files are deleted at the next full app restart. Other rites, favorites and settings are retained.",
                        "La version disponible remplacera la version actuelle après validation. Les anciens fichiers installés seront supprimés au prochain redémarrage complet de l’application. Les autres rites, favoris et réglages sont conservés.",
                        "Die verfügbare Revision ersetzt die aktuelle nach der Prüfung. Die bisherigen installierten Dateien werden beim nächsten vollständigen App-Neustart gelöscht. Andere Riten, Favoriten und Einstellungen bleiben erhalten."
                    ))
                }
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    val selected = pendingCommerceAction
                    pendingReplacement = null
                    pendingCommerceAction = null
                    if (selected is OccasionCommerceManagementAction.Update) onCommerceAction(selected)
                    else if (commerceRows == null) onReplace(previous, replacement.revision)
                }) {
                    Text(libraryManagementWords("تحديث", "Update", "Mettre à jour", "Aktualisieren"))
                }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { pendingReplacement = null; pendingCommerceAction = null }) {
                    Text(libraryManagementWords("إلغاء", "Cancel", "Annuler", "Abbrechen"))
                }
            }
        )
    }
    pendingRemoval?.let { record ->
        AlertDialog(
            onDismissRequest = { if (!busy) { pendingRemoval = null; pendingCommerceAction = null } },
            title = { Text(libraryManagementWords("إزالة الرتبة الطقسية", "Remove liturgical rite",
                "Retirer le rite", "Ritus entfernen")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(record.displayTitle, style = LiturgicalTextStyles.title(LiturgicalTitleLevel.Prayer))
                    Text(libraryManagementWords(
                        "ستُزال من المكتبة فوراً. تُحذف ملفات النسخة المثبتة من التخزين الخاص عند تشغيل التطبيق من جديد بالكامل. تبقى المفضلة والإعدادات محفوظة، ويمكن إعادة إضافتها إن كانت متاحة.",
                        "The rite will be removed from the library immediately. Its installed files are deleted at the next full app restart. Favorites and settings are retained; you may add the rite again if available.",
                        "Le rite sera retiré immédiatement. Ses fichiers installés seront supprimés au prochain redémarrage complet de l’application. Les favoris et réglages sont conservés. Le rite pourra être ajouté s’il reste disponible.",
                        "Der Ritus wird sofort entfernt. Seine installierten Dateien werden beim nächsten vollständigen App-Neustart gelöscht. Favoriten und Einstellungen bleiben erhalten. Der Ritus kann erneut hinzugefügt werden, sofern verfügbar."
                    ))
                }
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    val selected = pendingCommerceAction
                    pendingRemoval = null
                    pendingCommerceAction = null
                    if (selected is OccasionCommerceManagementAction.Remove) onCommerceAction(selected)
                    else if (commerceRows == null) onRemove(record)
                }) {
                    Text(libraryManagementWords("إزالة", "Remove", "Retirer", "Entfernen"), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { pendingRemoval = null; pendingCommerceAction = null }) {
                    Text(libraryManagementWords("إلغاء", "Cancel", "Annuler", "Abbrechen"))
                }
            }
        )
    }
}


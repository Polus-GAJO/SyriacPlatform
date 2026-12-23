package org.syriacplatform.presentation.library

import androidx.compose.runtime.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.syriacplatform.content.library.AndroidOccasionCommerceRuntime
import org.syriacplatform.content.library.OccasionCommerceManagementAction
import org.syriacplatform.content.library.OccasionCommerceManagementOutcome
import org.syriacplatform.content.library.OccasionCommerceManagementSnapshot

/**
 * Opt-in sandbox screen adapter. The host retains one started runtime for the
 * process and must retire active reader, audio, notation, search and favorites
 * leases BEFORE opening this dialog and before every mutation (including
 * reconciliation); only rebuild those surfaces from freshly guarded sessions.
 * No credentials, store checkout, pricing, or ordinary app startup wiring.
 */
@Composable
internal fun AndroidOccasionCommerceManagementDialog(
    runtime: AndroidOccasionCommerceRuntime,
    retireContentLeases: suspend () -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var snapshot by remember(runtime) { mutableStateOf<OccasionCommerceManagementSnapshot?>(null) }
    var busy by remember(runtime) { mutableStateOf(true) }
    var outcome by remember(runtime) { mutableStateOf<OccasionCommerceManagementOutcome?>(null) }
    var unavailable by remember(runtime) { mutableStateOf(false) }
    val retire by rememberUpdatedState(retireContentLeases)

    LaunchedEffect(runtime) {
        try {
            retire()
            snapshot = runtime.managementSnapshot()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            unavailable = true
            snapshot = null
        } finally {
            busy = false
        }
    }

    fun submit(action: OccasionCommerceManagementAction) {
        if (busy || snapshot?.permits(action) != true) return
        busy = true
        outcome = null
        unavailable = false
        scope.launch {
            try {
                retire()
                outcome = runtime.performManagementAction(action)
                snapshot = runtime.managementSnapshot()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Never display stale affordances after uncertain execution.
                unavailable = true
                snapshot = null
            } finally {
                busy = false
            }
        }
    }

    val rows = snapshot?.rows.orEmpty()
    val notice = when (outcome) {
        OccasionCommerceManagementOutcome.NO_NEW_DECISION -> libraryManagementWords(
            "لم يصل قرار جديد من الخادم.", "No new server decision.", "Aucune nouvelle décision du serveur.", "Keine neue Serverentscheidung.")
        OccasionCommerceManagementOutcome.REFUSED -> libraryManagementWords(
            "تعذّر تنفيذ الطلب.", "Request not completed.", "Demande non aboutie.", "Anfrage nicht abgeschlossen.")
        OccasionCommerceManagementOutcome.COMPLETED, null -> null
    }
    val testLabel = libraryManagementWords("اختبار داخلي — لا شراء حقيقي", "Internal test — no real purchase",
        "Test interne — aucun achat réel", "Interner Test — kein echter Kauf")
    LibraryManagementDialogBody(
        rows = rows.map { it.row }, admitted = snapshot?.admitted.orEmpty(),
        installing = null, replacing = false, removing = false,
        error = if (unavailable) libraryManagementWords("تعذر فتح مكتبة الاختبار.", "Test library unavailable.",
            "Bibliothèque de test indisponible.", "Testbibliothek nicht verfügbar.") else null,
        onAdd = {}, onReplace = { _, _ -> }, onRemove = {}, onDismiss = onDismiss,
        remoteDownload = true, commerceRows = rows, commerceBusy = busy,
        commerceNotice = listOfNotNull(testLabel, notice).joinToString("\n"),
        onCommerceAction = ::submit
    )
}

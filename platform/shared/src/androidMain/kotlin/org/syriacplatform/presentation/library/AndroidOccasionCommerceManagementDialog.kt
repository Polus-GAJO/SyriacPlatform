package org.syriacplatform.presentation.library

import androidx.compose.runtime.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.syriacplatform.content.library.AndroidOccasionCommerceRuntime
import org.syriacplatform.content.library.OccasionCommerceManagementAction
import org.syriacplatform.content.library.OccasionCommerceManagementOutcome
import org.syriacplatform.content.library.OccasionCommerceManagementSnapshot
import org.syriacplatform.content.library.OccasionCommerceCheckoutQuote
import org.syriacplatform.content.library.OccasionCheckoutLaunchOutcome
import org.syriacplatform.content.library.RemoteOccasionDownloadTarget

/**
 * Opt-in sandbox screen adapter. The host retains one started runtime for the
 * process and must retire active reader, audio, notation, search and favorites
 * leases BEFORE opening this dialog and before every mutation (including
 * reconciliation); only rebuild those surfaces from freshly guarded sessions.
 * Price/checkout only through an explicitly enabled sandbox runtime port.
 * No credentials or ordinary app startup wiring.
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
    var pendingQuote by remember(runtime) { mutableStateOf<OccasionCommerceCheckoutQuote?>(null) }
    var checkoutOutcome by remember(runtime) { mutableStateOf<OccasionCheckoutLaunchOutcome?>(null) }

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
        if (busy || pendingQuote != null || snapshot?.permits(action) != true) return
        busy = true
        outcome = null
        checkoutOutcome = null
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

    fun requestQuote(target: RemoteOccasionDownloadTarget) {
        if (busy || pendingQuote != null || snapshot?.checkoutTargets?.contains(target) != true) return
        busy = true
        outcome = null
        checkoutOutcome = null
        scope.launch {
            try {
                retire()
                pendingQuote = runtime.quoteCheckout(target)
                if (pendingQuote == null) checkoutOutcome = OccasionCheckoutLaunchOutcome.REFUSED
                snapshot = runtime.managementSnapshot()
                if (pendingQuote?.target?.let { snapshot?.checkoutTargets?.contains(it) } == false) {
                    pendingQuote = null
                    checkoutOutcome = OccasionCheckoutLaunchOutcome.REFUSED
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                pendingQuote = null
                unavailable = true
                snapshot = null
            } finally {
                busy = false
            }
        }
    }

    fun confirmQuote(quote: OccasionCommerceCheckoutQuote) {
        if (busy || pendingQuote !== quote) return
        pendingQuote = null
        busy = true
        scope.launch {
            try {
                retire()
                checkoutOutcome = runtime.launchCheckout(quote)
                // Reconciliation is explicit. A launch or a purchase update
                // does not grant ownership, download or an acknowledgement.
                snapshot = runtime.managementSnapshot()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                checkoutOutcome = OccasionCheckoutLaunchOutcome.LAUNCH_OUTCOME_UNKNOWN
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
    val checkoutNotice = when (checkoutOutcome) {
        OccasionCheckoutLaunchOutcome.REFUSED -> libraryManagementWords(
            "تعذّر عرض السعر أو بدء الاختبار. تحقق من الملكية.", "Test price or checkout unavailable. Verify ownership.",
            "Prix ou achat test indisponible. Vérifiez l’achat.", "Testpreis oder Kauf nicht verfügbar. Kauf prüfen.")
        OccasionCheckoutLaunchOutcome.LAUNCH_INVOCATION_RETURNED -> libraryManagementWords(
            "طُلب فتح Google Play. تحقق من الملكية للحصول على القرار.", "Google Play checkout requested. Verify ownership for a decision.",
            "Achat test demandé. Vérifiez l’achat pour obtenir une décision.", "Google-Play-Kauf angefordert. Kauf prüfen.")
        OccasionCheckoutLaunchOutcome.LAUNCH_OUTCOME_UNKNOWN -> libraryManagementWords(
            "نتيجة فتح الشراء غير مؤكدة. لا تكرر الشراء؛ تحقق من الملكية.", "Checkout outcome uncertain. Do not buy again; verify ownership.",
            "Résultat incertain. Ne rachetez pas; vérifiez l’achat.", "Kaufstatus unklar. Nicht erneut kaufen; Kauf prüfen.")
        null -> null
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
        commerceNotice = listOfNotNull(testLabel, notice, checkoutNotice).joinToString("\n"),
        onCommerceAction = ::submit, checkoutTargets = snapshot?.checkoutTargets.orEmpty(),
        onCheckoutQuote = ::requestQuote
    )
    pendingQuote?.let { quote ->
        val title = rows.singleOrNull { it.source.target == quote.target }?.row?.available?.title
        AlertDialog(
            onDismissRequest = { pendingQuote = null },
            title = { Text(libraryManagementWords("تأكيد الاختبار", "Confirm test checkout",
                "Confirmer l’achat test", "Testkauf bestätigen")) },
            text = {
                Text(listOfNotNull(title, quote.approval.price.formattedPrice,
                    libraryManagementWords(
                        "استعمل حساب الاختبار وبطاقة الاختبار فقط. إذا ظهر دفع حقيقي فألغِ العملية.",
                        "Use the approved license tester and test card only. Cancel if real payment is shown.",
                        "Utilisez uniquement le compte testeur et la carte test. Annulez si un paiement réel apparaît.",
                        "Nur Testkonto und Testkarte verwenden. Bei echter Zahlung abbrechen.")).joinToString("\n\n"))
            },
            confirmButton = {
                TextButton(onClick = { confirmQuote(quote) }, enabled = !busy && title != null) {
                    Text(libraryManagementWords("فتح شراء الاختبار", "Open test checkout",
                        "Ouvrir l’achat test", "Testkauf öffnen"))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingQuote = null }) {
                    Text(libraryManagementWords("إلغاء", "Cancel", "Annuler", "Abbrechen"))
                }
            }
        )
    }
}

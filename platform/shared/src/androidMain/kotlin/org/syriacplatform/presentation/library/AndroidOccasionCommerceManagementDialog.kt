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
import org.syriacplatform.content.library.ProductionOccasionDisplayedPrice

/**
 * Opt-in sandbox screen adapter. The host retains one started runtime for the
 * process and must retire active reader, audio, notation, search and favorites
 * leases BEFORE opening this dialog and before every mutation (including
 * reconciliation); only rebuild those surfaces from freshly guarded sessions.
 * Production display-only price is separate from the isolated sandbox checkout.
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
    var displayedPrice by remember(runtime) { mutableStateOf<ProductionOccasionDisplayedPrice?>(null) }
    var priceUnavailable by remember(runtime) { mutableStateOf(false) }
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
        if (busy || pendingQuote != null || displayedPrice != null || snapshot?.permits(action) != true) return
        busy = true
        outcome = null
        checkoutOutcome = null
        priceUnavailable = false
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
        if (busy || pendingQuote != null || displayedPrice != null || snapshot?.checkoutTargets?.contains(target) != true) return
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

    fun requestProductionPrice(target: RemoteOccasionDownloadTarget) {
        if (busy || !runtime.isProduction || pendingQuote != null || displayedPrice != null ||
            snapshot?.productionPriceTargets?.contains(target) != true) return
        busy = true
        outcome = null
        checkoutOutcome = null
        priceUnavailable = false
        unavailable = false
        scope.launch {
            try {
                retire()
                val price = runtime.readProductionPrice(target)
                snapshot = runtime.managementSnapshot()
                displayedPrice = price?.takeIf { it.target in snapshot?.productionPriceTargets.orEmpty() }
                priceUnavailable = displayedPrice == null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                displayedPrice = null
                snapshot = null
                unavailable = true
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
                // Production attempts one fresh reconciliation; the test
                // host retains its explicit verification behavior.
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
    val realCheckout = runtime.isProduction && !runtime.isInternalPaidTest
    val checkoutNotice = when (checkoutOutcome) {
        OccasionCheckoutLaunchOutcome.REFUSED -> if (realCheckout) libraryManagementWords(
            "تعذّر بدء الشراء أو تغيّر السعر. تحقق من الملكية أو اطلب السعر مجددًا.",
            "Checkout unavailable or price changed. Verify ownership or request a fresh price.",
            "Achat indisponible ou prix modifié. Vérifiez l’achat ou actualisez le prix.",
            "Kauf nicht verfügbar oder Preis geändert. Kauf prüfen oder Preis neu abrufen.")
        else libraryManagementWords(
            "تعذّر عرض السعر أو بدء الاختبار. تحقق من الملكية.", "Test price or checkout unavailable. Verify ownership.",
            "Prix ou achat test indisponible. Vérifiez l’achat.", "Testpreis oder Kauf nicht verfügbar. Kauf prüfen.")
        OccasionCheckoutLaunchOutcome.LAUNCH_INVOCATION_RETURNED -> if (realCheckout) libraryManagementWords(
            "إذا تأكدت الملكية يمكنك التنزيل. وإلا تحقق من الملكية قبل إعادة المحاولة.",
            "Download when ownership is verified. Otherwise verify ownership before trying again.",
            "Téléchargez si l’achat est vérifié. Sinon, vérifiez l’achat avant de réessayer.",
            "Bei bestätigtem Kauf herunterladen. Sonst Kauf vor erneutem Versuch prüfen.")
        else libraryManagementWords(
            "طُلب فتح Google Play. تحقق من الملكية للحصول على القرار.", "Google Play checkout requested. Verify ownership for a decision.",
            "Achat test demandé. Vérifiez l’achat pour obtenir une décision.", "Google-Play-Kauf angefordert. Kauf prüfen.")
        OccasionCheckoutLaunchOutcome.LAUNCH_OUTCOME_UNKNOWN -> libraryManagementWords(
            "نتيجة فتح الشراء غير مؤكدة. لا تكرر الشراء؛ تحقق من الملكية.", "Checkout outcome uncertain. Do not buy again; verify ownership.",
            "Résultat incertain. Ne rachetez pas; vérifiez l’achat.", "Kaufstatus unklar. Nicht erneut kaufen; Kauf prüfen.")
        null -> null
    }
    val testLabel = if (runtime.isInternalPaidTest) libraryManagementWords(
        "اختبار داخلي مؤقت — استخدم بطاقة الاختبار فقط. لا تدفع فعلياً.",
        "Temporary internal licence test — use a test card only. Do not pay real money.",
        "Test interne temporaire — carte test uniquement. Aucun paiement réel.",
        "Befristeter interner Test — nur Testkarte. Keine echte Zahlung.")
    else if (runtime.isProduction) null else libraryManagementWords("اختبار داخلي — لا شراء حقيقي", "Internal test — no real purchase",
        "Test interne — aucun achat réel", "Interner Test — kein echter Kauf")
    val priceNotice = if (priceUnavailable) libraryManagementWords(
        "السعر غير متاح.", "Price unavailable.", "Prix indisponible.", "Preis nicht verfügbar.") else null
    LibraryManagementDialogBody(
        rows = rows.map { it.row }, admitted = snapshot?.admitted.orEmpty(),
        installing = null, replacing = false, removing = false,
        error = if (!unavailable) null else if (runtime.isProduction) libraryManagementWords(
            "تعذر فتح المكتبة.", "Library unavailable.", "Bibliothèque indisponible.", "Bibliothek nicht verfügbar.")
            else libraryManagementWords("تعذر فتح مكتبة الاختبار.", "Test library unavailable.",
                "Bibliothèque de test indisponible.", "Testbibliothek nicht verfügbar."),
        onAdd = {}, onReplace = { _, _ -> }, onRemove = {}, onDismiss = onDismiss,
        remoteDownload = true, commerceRows = rows, commerceBusy = busy,
        commerceNotice = listOfNotNull(testLabel, notice, checkoutNotice, priceNotice).joinToString("\n").takeIf { it.isNotEmpty() },
        onCommerceAction = ::submit, checkoutTargets = snapshot?.checkoutTargets.orEmpty(),
        onCheckoutQuote = ::requestQuote,
        productionPriceTargets = snapshot?.productionPriceTargets.orEmpty(),
        onProductionPriceRead = ::requestProductionPrice, productionCheckout = realCheckout
    )
    displayedPrice?.let { displayed ->
        val title = rows.singleOrNull { it.source.target == displayed.target }?.row?.available?.title
        AlertDialog(
            onDismissRequest = { displayedPrice = null },
            title = { Text(libraryManagementWords("السعر", "Price", "Prix", "Preis")) },
            text = {
                Text(listOfNotNull(title, displayed.price.formattedPrice,
                    libraryManagementWords("عرض السعر فقط — الشراء غير متاح بعد.",
                        "Price display only — purchase not yet available.",
                        "Prix indicatif — achat pas encore disponible.",
                        "Nur Preisanzeige — Kauf noch nicht verfügbar.")).joinToString("\n\n"))
            },
            confirmButton = {
                TextButton(onClick = { displayedPrice = null }) {
                    Text(libraryManagementWords("إغلاق", "Close", "Fermer", "Schließen"))
                }
            }
        )
    }
    pendingQuote?.let { quote ->
        val title = rows.singleOrNull { it.source.target == quote.target }?.row?.available?.title
        AlertDialog(
            onDismissRequest = { pendingQuote = null },
            title = { Text(if (realCheckout) libraryManagementWords("تأكيد الشراء", "Confirm purchase",
                "Confirmer l’achat", "Kauf bestätigen") else libraryManagementWords("تأكيد الاختبار", "Confirm test checkout",
                "Confirmer l’achat test", "Testkauf bestätigen")) },
            text = {
                Text(listOfNotNull(title, quote.approval.price.formattedPrice,
                    if (realCheckout) libraryManagementWords(
                        "سيتم فتح Google Play لإتمام الشراء. لن يتاح التنزيل إلا بعد التحقق من الملكية.",
                        "Google Play will complete the purchase. Download is available after ownership verification.",
                        "Google Play finalise l’achat. Le téléchargement est disponible après vérification.",
                        "Google Play schließt den Kauf ab. Download erst nach Kaufbestätigung.")
                    else libraryManagementWords(
                        "استعمل حساب الاختبار وبطاقة الاختبار فقط. إذا ظهر دفع حقيقي فألغِ العملية.",
                        "Use the approved license tester and test card only. Cancel if real payment is shown.",
                        "Utilisez uniquement le compte testeur et la carte test. Annulez si un paiement réel apparaît.",
                        "Nur Testkonto und Testkarte verwenden. Bei echter Zahlung abbrechen.")).joinToString("\n\n"))
            },
            confirmButton = {
                TextButton(onClick = { confirmQuote(quote) }, enabled = !busy && title != null) {
                    Text(if (realCheckout) libraryManagementWords("المتابعة إلى Google Play", "Continue to Google Play",
                        "Continuer vers Google Play", "Weiter zu Google Play")
                    else libraryManagementWords("فتح شراء الاختبار", "Open test checkout",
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

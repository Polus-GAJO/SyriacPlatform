package org.syriacplatform.content.library

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.File

/**
 * Only built for the explicit Play diagnostic APK. No content, price query,
 * entitlement or launch path. The fingerprint and product are synthetic.
 * Real SDK events are typed; the private trace contains fixed labels only.
 */
class PlayReadOnlyDeviceDiagnostic(
    context: Context,
    private val phase: String,
    private val runId: String,
    private val display: (String) -> Unit
) {
    private val app = requireNotNull(context.applicationContext)
    private val handler = Handler(Looper.getMainLooper())
    private val file = File(app.noBackupFilesDir, "play-read-only-device-status.txt")
    private enum class Stage { CONNECT, INITIAL, REFRESH }
    private var stage = Stage.CONNECT
    private var attempt = 0
    private var deadline = 0L
    private var bridge: AndroidPlayReadOnlyBridge? = null
    private var started = false
    private var terminal = false
    private var lineCount = 0
    private var traceBroken = false
    private var queryReplies = 0
    private var refreshBaseline = 0
    private var initialUsable = false
    private var closeReturned = false
    private var closeFailed = false
    private var connectFailed = false
    private var connectReturned = false
    private val tick = Runnable { guarded { poll() } }
    private val next = Runnable { guarded { beginAttempt() } }

    private val scope = PaidOccasionInstallationScope(
        OccasionPurchaseBinding(
            CommerceStoreProduct(DistributionChannel.SANDBOX, CommerceStore.GOOGLE_PLAY,
                PLAY_READ_ONLY_FIXTURE_CONTEXT.storeAppId, "fixture_occasion_370", StorePurchaseKind.NON_CONSUMABLE),
            "org.syriacplatform.sandbox.occasion.370", 370L, "fixture-right-370"),
        "sha256:" + "a".repeat(64)
    )

    init {
        checkOwner()
        require(phase in setOf("online", "offline", "recovery") && runId.matches(Regex("[0-9a-f]{32}"))) {
            "Invalid diagnostic invocation."
        }
    }

    private fun checkOwner() {
        check(Looper.myLooper() === Looper.getMainLooper()) { "Diagnostic owner must be main." }
    }

    private fun append(marker: String) {
        checkOwner()
        if (lineCount >= 120) {
            traceBroken = true
            return
        }
        try {
            file.appendText("PLAY DEVICE $marker\n", Charsets.UTF_8)
            lineCount++
        } catch (_: Exception) { traceBroken = true }
    }

    private fun terminalMarker(label: String) {
        try {
            file.appendText("PLAY DEVICE $label phase=$phase run=$runId\n", Charsets.UTF_8)
        } catch (_: Exception) { /* No raw diagnostic output. */ }
        try { display("Play read-only diagnostics: $label ($phase)") } catch (_: Exception) { }
    }

    private fun guarded(action: () -> Unit) {
        checkOwner()
        if (terminal) return
        try {
            if (traceBroken) error("Trace failure.")
            action()
            if (traceBroken && !terminal) fail("TRACE_FAILURE")
        } catch (_: Exception) {
            fail("DIAGNOSTIC_FAILURE")
        }
    }

    fun start() {
        checkOwner()
        if (started || terminal) return
        started = true
        guarded {
            app.noBackupFilesDir.mkdirs()
            file.writeText("PLAY DEVICE START phase=$phase run=$runId\n", Charsets.UTF_8)
            lineCount = 1
            val flags = app.applicationInfo.flags
            @Suppress("DEPRECATION")
            val permissions = app.packageManager.getPackageInfo(app.packageName,
                PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().toSet()
            check(isPlayReadOnlyFixtureHost(app.packageName,
                flags and ApplicationInfo.FLAG_DEBUGGABLE != 0, scope))
            check(flags and ApplicationInfo.FLAG_ALLOW_BACKUP == 0)
            check("android.permission.INTERNET" !in permissions &&
                "com.android.vending.BILLING" in permissions)
            append("FIXTURE DEBUG / NO BACKUP / BILLING DECLARED / NO DIRECT INTERNET OK")
            display("Play read-only diagnostics: running ($phase)")
            beginAttempt()
        }
    }

    private fun onTrace(sourceAttempt: Int, event: PlayReadOnlyTrace) {
        checkOwner()
        if (terminal || sourceAttempt != attempt) return
        when (event.kind) {
            PlayReadOnlyTraceKind.CONNECT_RETURNED -> connectReturned = true
            PlayReadOnlyTraceKind.CONNECT_FAILED -> connectFailed = true
            PlayReadOnlyTraceKind.INVENTORY_REPLY -> queryReplies++
            PlayReadOnlyTraceKind.CLOSE_RETURNED -> closeReturned = true
            PlayReadOnlyTraceKind.CLOSE_FAILED -> closeFailed = true
            else -> Unit
        }
        val code = event.code?.name
        append("ATTEMPT $attempt ${event.kind.name}" + if (code == null) "" else " $code")
    }

    private fun beginAttempt() {
        check(attempt in 0..1 && bridge == null)
        attempt++
        stage = Stage.CONNECT
        queryReplies = 0
        refreshBaseline = 0
        initialUsable = false
        closeReturned = false
        closeFailed = false
        connectFailed = false
        connectReturned = false
        append("ATTEMPT $attempt BEGIN")
        val exactAttempt = attempt
        val active = createAndroidPlayReadOnlyBridge(app, scope) { onTrace(exactAttempt, it) }
        bridge = active
        deadline = SystemClock.elapsedRealtime() + 12_000L
        if (!active.connect()) {
            finishAttempt("SUBMISSION_REFUSED")
            return
        }
        schedule()
    }

    private fun schedule() {
        handler.postDelayed(tick, 100L)
    }

    private fun classify(observation: GooglePlayOccasionObservation, label: String): Boolean {
        val marker = when (observation) {
            GooglePlayOccasionObservation.NoMatchingInventory -> "NO_MATCHING_FIXTURE_ITEM"
            GooglePlayOccasionObservation.Pending -> "PENDING_UNVERIFIED"
            is GooglePlayOccasionObservation.NeedsAuthorityVerification -> "PURCHASE_CANDIDATE_UNVERIFIED"
            else -> "INDETERMINATE"
        }
        append("ATTEMPT $attempt $label $marker")
        return marker != "INDETERMINATE"
    }

    private fun poll() {
        val active = checkNotNull(bridge)
        val state = active.connectionState
        if (state == GooglePlayOccasionConnectionState.DISCONNECTED) {
            finishAttempt("CONNECTION_RETIRED")
            return
        }
        check(state != GooglePlayOccasionConnectionState.CLOSED)
        if (SystemClock.elapsedRealtime() >= deadline) {
            append("ATTEMPT $attempt TIMEOUT ${stage.name}")
            if (stage != Stage.CONNECT) active.cancelInventoryWait()
            finishAttempt("BOUNDED_TIMEOUT")
            return
        }

        if (stage == Stage.CONNECT && state == GooglePlayOccasionConnectionState.READY) {
            append("ATTEMPT $attempt READY")
            stage = Stage.INITIAL
            deadline = SystemClock.elapsedRealtime() + 12_000L
        }
        if (stage == Stage.INITIAL && !active.inventoryInFlight && queryReplies > 0) {
            initialUsable = classify(active.inventory, "INITIAL")
            refreshBaseline = queryReplies
            stage = Stage.REFRESH
            deadline = SystemClock.elapsedRealtime() + 12_000L
            append("ATTEMPT $attempt EXPLICIT_REFRESH")
            if (!active.refreshInventory()) {
                finishAttempt("SUBMISSION_REFUSED")
                return
            }
        } else if (stage == Stage.REFRESH && !active.inventoryInFlight && queryReplies > refreshBaseline) {
            val refreshed = classify(active.inventory, "REFRESH")
            finishAttempt(if (initialUsable && refreshed) "INVENTORY_OBSERVED" else "INVENTORY_INDETERMINATE")
            return
        }
        schedule()
    }

    private fun finishAttempt(outcome: String) {
        val active = checkNotNull(bridge)
        handler.removeCallbacks(tick)
        active.close()
        check(active.connectionState == GooglePlayOccasionConnectionState.CLOSED && !active.connect())
        bridge = null
        // A failed create may not have produced a client. A returned connect
        // always requires a returned SDK close, even if setup was refused.
        if (closeFailed || (connectReturned && !closeReturned) ||
            (!closeReturned && !connectFailed) || traceBroken) {
            fail("CLOSE_OR_TRACE_FAILURE")
            return
        }
        append("ATTEMPT $attempt LOCAL_OWNER_TERMINAL")
        append("ATTEMPT $attempt OUTCOME $outcome")
        if (attempt < 2 && !traceBroken) {
            handler.postDelayed(next, 350L) // new owner/client, no automatic billing retry
        } else if (traceBroken) {
            fail("TRACE_FAILURE")
        } else {
            append("READ ONLY / NO PURCHASE / NO ENTITLEMENT")
            if (traceBroken) {
                fail("TRACE_FAILURE")
            } else {
                terminal = true
                terminalMarker("COMPLETE")
            }
        }
    }

    private fun fail(reason: String) {
        if (terminal) return
        handler.removeCallbacksAndMessages(null)
        try { bridge?.close() } catch (_: Exception) { }
        bridge = null
        append(reason)
        terminal = true
        terminalMarker("FAIL")
    }

    /** Never keep a service connection when this fixture leaves the foreground. */
    fun stop() {
        checkOwner()
        if (!started || terminal) return
        handler.removeCallbacksAndMessages(null)
        try { bridge?.close() } catch (_: Exception) { }
        bridge = null
        terminal = true
        terminalMarker("ABORTED")
    }
}

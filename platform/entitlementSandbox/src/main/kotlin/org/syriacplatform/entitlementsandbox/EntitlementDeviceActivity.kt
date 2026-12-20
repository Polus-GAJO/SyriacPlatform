package org.syriacplatform.entitlementsandbox

import android.app.Activity
import android.os.Bundle
import android.widget.TextView
import org.syriacplatform.content.library.EntitlementDeviceSandbox
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/** Explicit ADB-only debug diagnostic; not the user-facing Occasions UI. */
class EntitlementDeviceActivity : Activity() {
    companion object { private val running = AtomicBoolean() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val view = TextView(this).apply {
            text = "Entitlement diagnostics"
            textSize = 18f
            setPadding(28, 60, 28, 28)
        }
        setContentView(view)
        val phase = intent.getStringExtra("phase")
        val runId = intent.getStringExtra("runId")
        if (phase !in listOf("initialize", "reopen") || runId == null ||
            !runId.matches(Regex("[0-9a-f]{32}"))) {
            view.text = "Invalid diagnostic request."
            return
        }
        if (!running.compareAndSet(false, true)) return
        val verifiedPhase = requireNotNull(phase)
        Thread {
            val status = File(noBackupFilesDir, "entitlement-device-status.txt")
            try {
                status.writeText("ENTITLEMENT DEVICE START phase=$verifiedPhase run=$runId\n")
                EntitlementDeviceSandbox.run(applicationContext, verifiedPhase, runId) { line ->
                    status.appendText("$line\n")
                    runOnUiThread { view.text = line }
                }
                status.appendText("ENTITLEMENT DEVICE PASS phase=$verifiedPhase run=$runId\n")
                runOnUiThread { view.text = "Entitlement diagnostics: PASS ($verifiedPhase)" }
            } catch (_: Exception) {
                // No raw error, key, signed payload or filesystem details.
                status.appendText("ENTITLEMENT DEVICE FAIL phase=$verifiedPhase run=$runId\n")
                runOnUiThread { view.text = "Entitlement diagnostics: FAIL ($verifiedPhase)" }
            } finally {
                running.set(false)
            }
        }.start()
    }
}

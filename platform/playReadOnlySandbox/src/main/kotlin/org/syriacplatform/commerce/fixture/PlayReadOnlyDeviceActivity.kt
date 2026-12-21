package org.syriacplatform.commerce.fixture

import android.app.Activity
import android.os.Bundle
import android.view.WindowManager
import android.widget.TextView
import org.syriacplatform.content.library.PlayReadOnlyDeviceDiagnostic

class PlayReadOnlyDeviceActivity : Activity() {
    private var diagnostic: PlayReadOnlyDeviceDiagnostic? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val status = TextView(this).apply {
            textSize = 21f
            setPadding(24, 32, 24, 24)
            text = "Play read-only diagnostics: waiting"
        }
        setContentView(status)
        val phase = intent.getStringExtra("phase")
        val runId = intent.getStringExtra("runId")
        try {
            require(phase != null && runId != null)
            val runner = PlayReadOnlyDeviceDiagnostic(this, phase, runId) { status.text = it }
            diagnostic = runner
            runner.start()
        } catch (_: Exception) {
            status.text = "Play read-only diagnostics: invocation refused"
        }
    }

    override fun onStop() {
        diagnostic?.stop()
        super.onStop()
    }

    override fun onDestroy() {
        diagnostic?.stop()
        diagnostic = null
        super.onDestroy()
    }
}

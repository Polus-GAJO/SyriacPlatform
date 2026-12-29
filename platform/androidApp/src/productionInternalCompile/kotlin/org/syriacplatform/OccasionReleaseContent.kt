package org.syriacplatform

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.syriacplatform.content.library.createNativeInternalAppIntegrityTokenSource

// Dedicated temporary verification ingress, NOT the private commerce host.
// The service is not deployed yet; source-only endpoint, fixed at compilation.
private const val origin = "https://syriac-occasion-integrity-internal-879756913301.europe-west1.run.app"

/** Inside the real app's release launcher, not a second app. The capability
 * is not saveable or persisted; no automatic request, enrollment, content
 * download, purchase or restore. Only the explicit action contacts the host. */
@Composable
internal fun OccasionReleaseContent() {
    val app = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var capability by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var attempted by remember { mutableStateOf(false) }
    var observation by remember { mutableStateOf<ProductionInternalIntegrityClient.Observation?>(null) }
    val format = remember { Regex("[a-f0-9]{64}") }
    Column(
        Modifier.fillMaxSize().background(Color(0xFFF6F0E2)).safeDrawingPadding()
            .verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        BasicText("ܡܥܕܥܕܢܐ - M'ad'dono", style = TextStyle(fontSize = 26.sp))
        BasicText("The library is not available yet.")
        if (!attempted) {
            BasicText("Internal verification code")
            BasicTextField(
                value = capability,
                onValueChange = { if (it.length <= 64 && it.all { c -> c in '0'..'9' || c in 'a'..'f' }) capability = it },
                modifier = Modifier.fillMaxWidth().background(Color.White).padding(12.dp),
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                textStyle = TextStyle(fontSize = 17.sp)
            )
            val enabled = format.matches(capability) && !busy
            BasicText("Verify installation",
                modifier = Modifier.fillMaxWidth().background(if (enabled) Color(0xFFE6D9BC) else Color(0xFFE5E1D9))
                    .clickable(enabled = enabled, role = Role.Button) {
                        if (!attempted && format.matches(capability)) {
                            attempted = true
                            busy = true
                            val oneTime = capability
                            capability = ""
                            scope.launch {
                                try {
                                    val source = createNativeInternalAppIntegrityTokenSource(app)
                                    observation = ProductionInternalIntegrityClient(origin, source).check(oneTime)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    observation = ProductionInternalIntegrityClient.Observation(
                                        ProductionInternalIntegrityClient.Status.LOCAL_PROVIDER_REFUSED)
                                } finally { busy = false }
                            }
                        }
                    }.padding(16.dp),
                style = TextStyle(fontSize = 17.sp))
        }
        if (busy) BasicText("Verifying installation…")
        observation?.let { result ->
            BasicText(result.status.name)
            result.httpStatus?.let { BasicText("Provider HTTP $it") }
            result.observedCertificateSha256.forEach { BasicText(it, style = TextStyle(fontSize = 14.sp)) }
            BasicText("No production admission or commerce enabled.")
        }
    }
}

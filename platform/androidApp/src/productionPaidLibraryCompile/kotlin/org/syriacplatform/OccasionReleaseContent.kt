package org.syriacplatform

import android.content.Context
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.syriacplatform.content.library.openInternalPaidLibraryReader
import java.lang.ref.WeakReference
import java.security.MessageDigest

private data class PaidPublicConfig(val spki: ByteArray, val pin: String, val expiry: Long)

private fun readPaidPublicConfig(app: Context): PaidPublicConfig {
    val bytes = app.assets.open("maddono-internal-paid.properties").use { input ->
        val buffer = ByteArray(1025)
        var count = 0
        while (count < buffer.size) {
            val n = input.read(buffer, count, buffer.size - count)
            if (n == -1) break
            require(n > 0)
            count += n
        }
        require(count in 1..1024)
        buffer.copyOf(count)
    }
    val lines = bytes.toString(Charsets.US_ASCII).split('\n')
    require(lines.size == 8 && lines.last().isEmpty() &&
        lines[0] == "schema=1" && lines[1] == "versionCode=7" &&
        lines[2] == "host=syriac-occasion-library-paid-test-879756913301.europe-west1.run.app" &&
        lines[3] == "tester=sha256:8036d66ecd68bd6a80b5ef403a59f2055fd6b3e7fefe2f8b97e7a06e58c4627c" &&
        lines[4].matches(Regex("receiptSpkiHex=3059301306072a8648ce3d020106082a8648ce3d03010703420004[0-9a-f]{128}")) &&
        lines[5].matches(Regex("receiptPin=sha256:[0-9a-f]{64}")) &&
        lines[6].matches(Regex("expiresAtMs=[0-9]{13}")))
    val spki = lines[4].substringAfter('=').chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    val pin = MessageDigest.getInstance("SHA-256").digest(spki)
        .joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
    require(lines[5] == "receiptPin=sha256:$pin" &&
        lines[3] != "tester=sha256:$pin" && pin != "f70adb3d0e7def5e0be86f980ba9fe4b03c525da96b9b4c495aef528777dd3cd" &&
        pin != "65a269838b6e7f301fe95284387d9386a564678911382325369746bf51338dbc")
    // A valid but expired lease does not block the retained free reader.
    return PaidPublicConfig(spki, "sha256:$pin", lines[6].substringAfter('=').toLong())
}

internal class PaidLibraryStartupModel : ViewModel() {
    var ready by mutableStateOf(false)
        private set
    var busy by mutableStateOf(true)
        private set
    private var started = false
    @Volatile private var activityRef: WeakReference<ComponentActivity>? = null

    fun attach(activity: ComponentActivity) { activityRef = WeakReference(activity) }
    fun detach(activity: ComponentActivity) {
        if (activityRef?.get() === activity) activityRef = null
    }

    fun start(app: Context, reader: OccasionLibraryPreviewModel) {
        if (started) return
        started = true
        viewModelScope.launch {
            try {
                val host = withContext(Dispatchers.IO) {
                    val config = readPaidPublicConfig(app)
                    openInternalPaidLibraryReader(app, config.spki, config.pin, config.expiry) {
                        activityRef?.get()?.takeUnless { it.isFinishing || it.isDestroyed }
                    }
                }
                reader.start(app, commerceBinding = host)
                ready = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // No raw errors, key material, token, or second owner.
            } finally {
                busy = false
            }
        }
    }
}

private fun Context.paidActivity(): ComponentActivity = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.paidActivity()
    else -> error("Activity required.")
}

@Composable
internal fun OccasionReleaseContent() {
    val activity = LocalContext.current.paidActivity()
    val app = activity.applicationContext
    val startup = remember(activity) { ViewModelProvider(activity)[PaidLibraryStartupModel::class.java] }
    val reader = remember(activity) { ViewModelProvider(activity)[OccasionLibraryPreviewModel::class.java] }
    DisposableEffect(startup, activity) {
        startup.attach(activity)
        onDispose { startup.detach(activity) }
    }
    LaunchedEffect(startup, reader) { startup.start(app, reader) }
    if (startup.ready) {
        OccasionLibraryPreviewContent(reader)
        return
    }
    Column(Modifier.fillMaxSize().background(Color(0xFFF6F0E2)).safeDrawingPadding().padding(24.dp)) {
        BasicText("ܡܥܕܥܕܢܐ - M'ad'dono", style = TextStyle(fontSize = 26.sp))
        BasicText(if (startup.busy) "Opening library…" else "Library unavailable. Restart the app.")
    }
}

package org.syriacplatform

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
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
import org.syriacplatform.content.library.firstFreeLibraryInstallationId
import org.syriacplatform.content.library.openFirstFreeLibraryReader

/** Same Play application and existing actual reader. The ViewModel owns
 * startup across rotations; the real reader model retains the commerce owner.
 * No new app, diagnostic token, proof file or automatic enrollment. */
internal class FirstFreeLibraryStartupModel : ViewModel() {
    var fingerprint by mutableStateOf<String?>(null)
        private set
    var ready by mutableStateOf(false)
        private set
    var busy by mutableStateOf(true)
        private set
    var unavailable by mutableStateOf(false)
        private set
    private var started = false
    var readerBindingAttempted by mutableStateOf(false)
        private set

    fun start(app: Context, reader: OccasionLibraryPreviewModel) {
        if (started) return
        started = true
        run(app, reader, enroll = false, open = true)
    }

    fun initialize(app: Context, reader: OccasionLibraryPreviewModel) {
        if (busy || ready || fingerprint != null || readerBindingAttempted) return
        run(app, reader, enroll = true, open = false)
    }

    fun open(app: Context, reader: OccasionLibraryPreviewModel) {
        if (busy || ready || fingerprint == null || readerBindingAttempted) return
        run(app, reader, enroll = false, open = true)
    }

    private fun run(app: Context, reader: OccasionLibraryPreviewModel, enroll: Boolean, open: Boolean) {
        busy = true
        unavailable = false
        viewModelScope.launch {
            try {
                fingerprint = withContext(Dispatchers.IO) { firstFreeLibraryInstallationId(app, enroll) }
                if (open && fingerprint != null) {
                    val host = withContext(Dispatchers.IO) { openFirstFreeLibraryReader(app) }
                    // Once the reader's startup was invoked, do not construct
                    // another owner in this process on an ambiguous failure.
                    readerBindingAttempted = true
                    reader.start(app, commerceBinding = host)
                    ready = true
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                unavailable = true
            } finally {
                busy = false
            }
        }
    }
}

private fun Context.activity(): ComponentActivity =
    when (this) {
        is ComponentActivity -> this
        is ContextWrapper -> baseContext.activity()
        else -> error("Activity required.")
    }

@Composable
internal fun OccasionReleaseContent() {
    val activity = LocalContext.current.activity()
    val app = activity.applicationContext
    val startup = remember(activity) { ViewModelProvider(activity)[FirstFreeLibraryStartupModel::class.java] }
    val reader = remember(activity) { ViewModelProvider(activity)[OccasionLibraryPreviewModel::class.java] }
    LaunchedEffect(startup, reader) { startup.start(app, reader) }
    if (startup.ready) {
        OccasionLibraryPreviewContent(reader)
        return
    }
    var copied by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().background(Color(0xFFF6F0E2)).safeDrawingPadding()
            .verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        BasicText("ܡܥܕܥܕܢܐ - M'ad'dono", style = TextStyle(fontSize = 26.sp))
        if (startup.busy) BasicText("Opening library…")
        else {
            if (startup.unavailable) BasicText("Library unavailable. Check the connection or restart the app.")
            if (startup.readerBindingAttempted) {
                BasicText("Restart the app before opening the library again.")
            } else if (startup.fingerprint == null) {
                LibraryStartAction("Initialize library") { startup.initialize(app, reader) }
            } else {
                BasicText("Internal tester installation ID (public)")
                BasicText(requireNotNull(startup.fingerprint), style = TextStyle(fontSize = 14.sp))
                LibraryStartAction(if (copied) "Copied" else "Copy tester ID") {
                    val clipboard = requireNotNull(app.getSystemService(ClipboardManager::class.java))
                    clipboard.setPrimaryClip(ClipData.newPlainText("M'ad'dono tester installation ID", requireNotNull(startup.fingerprint)))
                    copied = true
                }
                LibraryStartAction("Open library") { startup.open(app, reader) }
            }
        }
    }
}

@Composable
private fun LibraryStartAction(label: String, action: () -> Unit) {
    BasicText(label,
        modifier = Modifier.fillMaxWidth().background(Color(0xFFE6D9BC))
            .clickable(role = Role.Button, onClick = action).padding(16.dp),
        style = TextStyle(fontSize = 17.sp))
}

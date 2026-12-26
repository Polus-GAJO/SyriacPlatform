package org.syriacplatform.content.library

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.OccasionId
import org.syriacplatform.presentation.library.AndroidOccasionCommerceManagementDialog

/** Public only in the explicit offline test source set. The normal Occasions
 * app has no reference to this screen. All content leases are scoped to a
 * short read; no native audio/notation/search handles are opened. */
@Composable
fun OfflineCommerceSandbox(context: Context, onClose: () -> Unit) {
    val app = context.applicationContext
    require(app.packageName == OCCASION_COMMERCE_OFFLINE_APP && isOfflineCommerceFixtureHost(app))
    val scope = rememberCoroutineScope()
    var runtime by remember { mutableStateOf<AndroidOccasionCommerceRuntime?>(null) }
    var busy by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var management by remember { mutableStateOf(false) }
    var installedTitle by remember { mutableStateOf<String?>(null) }
    var installedReadFailed by remember { mutableStateOf(false) }

    suspend fun start(enroll: Boolean) {
        busy = true
        try {
            runtime = OfflineCommerceOwner.open(app, enroll)
            // Startup restores the library, not the management dialog.
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        } finally {
            busy = false
        }
    }
    LaunchedEffect(app) { start(false) }

    val active = runtime
    LaunchedEffect(active, management) {
        installedTitle = null
        installedReadFailed = false
        if (active != null && !management) {
            try {
                // Read the admitted package via the actual guarded library,
                // not from the packaged ZIP or the catalog title.
                installedTitle = withContext(Dispatchers.IO) {
                    val library = active.readableLibrary()
                    val entries = library.entries()
                    if (entries.isEmpty()) return@withContext null
                    val entry = entries.single()
                    require(entry.occasion.id == OccasionId(OFFLINE_COMMERCE_FREE_ID))
                    val session = (library.open(OccasionId(OFFLINE_COMMERCE_FREE_ID)) as? Result.Success<OccasionPackageSession>)?.data
                        ?: error("Installed fixture unavailable.")
                    require(library.isCurrentReadable(session) &&
                        session.readDeclaredMediaPath("media/notation/test.png")?.isNotEmpty() == true &&
                        library.isCurrentReadable(session))
                    session.entry.occasion.name
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                installedReadFailed = true
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Occasions — Offline Test")
        Text("Synthetic catalog and local archive only. No network, billing or paid right.")
        when {
            busy -> CircularProgressIndicator()
            failed -> Text("Test library refused. Existing data and keys were not reset.")
            active == null -> Button(onClick = {
                if (!busy) {
                    busy = true
                    scope.launch { start(true) }
                }
            }) { Text("Initialize local test library") }
            else -> {
                if (!management) {
                    when {
                        installedReadFailed -> Text("Installed test package could not be reopened.")
                        installedTitle != null -> {
                            Text(requireNotNull(installedTitle))
                            Text("INSTALLED TEST PACKAGE READ OK")
                        }
                        else -> Text("No installed test rite.")
                    }
                }
                Button(enabled = !management, onClick = {
                    installedTitle = null
                    installedReadFailed = false
                    management = true
                }) { Text("Manage library") }
            }
        }
        Button(enabled = !busy && !management, onClick = onClose) { Text("Close") }
    }

    if (management && active != null) {
        AndroidOccasionCommerceManagementDialog(
            runtime = active,
            retireContentLeases = {
                // No retained reader, media, search or favorite handle exists
                // in this host. Withdraw the short-read presentation before
                // any library mutation. The dialog reloads authoritative rows.
                installedTitle = null
                installedReadFailed = false
            },
            onDismiss = { management = false }
        )
    }
}

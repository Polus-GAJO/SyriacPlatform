package org.syriacplatform

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.syriacplatform.content.library.AndroidOccasionCommerceReaderHost

/** Registered only by the explicit reader-integration debug manifest. */
class CommerceReaderIntegrationActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (packageName != "org.syriacplatform.commerceintegration" ||
            applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0 ||
            checkSelfPermission(android.Manifest.permission.INTERNET) == PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission("com.android.vending.BILLING") == PackageManager.PERMISSION_GRANTED) {
            finish()
            return
        }
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (android.os.Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        val model = ViewModelProvider(this)[OccasionLibraryPreviewModel::class.java]
        val app = applicationContext
        setContent {
            val scope = rememberCoroutineScope()
            var ready by remember { mutableStateOf(false) }
            var busy by remember { mutableStateOf(true) }
            var failed by remember { mutableStateOf(false) }
            suspend fun open(enroll: Boolean) {
                busy = true
                try {
                    val host = AndroidOccasionCommerceReaderHost.openOfflineIntegration(app, enroll)
                    if (host != null) {
                        model.start(app, commerceBinding = host)
                        ready = true
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    failed = true
                } finally {
                    busy = false
                }
            }
            LaunchedEffect(app) { open(false) }
            if (ready) OccasionLibraryPreviewContent(model)
            else Column(Modifier.fillMaxSize().background(Color(0xFFF6F0E2))
                .safeDrawingPadding().padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                BasicText("Occasions — Reader Integration", style = TextStyle(fontSize = 22.sp))
                BasicText("Internal offline test only. No purchase or paid content.")
                when {
                    failed -> BasicText("Test library refused. Existing files and keys were retained.")
                    busy -> BasicText("Loading library…")
                    else -> BasicText("Initialize local test library",
                        modifier = Modifier.background(Color(0xFFE6D9BC))
                            .clickable(role = Role.Button) {
                                if (!busy) {
                                    busy = true
                                    scope.launch { open(true) }
                                }
                            }.padding(16.dp),
                        style = TextStyle(fontSize = 17.sp))
                }
            }
        }
    }
}

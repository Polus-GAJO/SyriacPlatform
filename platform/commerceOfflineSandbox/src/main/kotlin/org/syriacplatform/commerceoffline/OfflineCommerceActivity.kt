package org.syriacplatform.commerceoffline

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import org.syriacplatform.content.library.OfflineCommerceSandbox

/** Only the opt-in offline APK includes this entry point. */
class OfflineCommerceActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                OfflineCommerceSandbox(applicationContext, onClose = { finish() })
            }
        }
    }
}

package org.syriacplatform.sandbox.commerce

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import org.syriacplatform.content.library.NetworkCommerceSandbox

class NetworkCommerceActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                NetworkCommerceSandbox(this, onClose = { finish() })
            }
        }
    }
}

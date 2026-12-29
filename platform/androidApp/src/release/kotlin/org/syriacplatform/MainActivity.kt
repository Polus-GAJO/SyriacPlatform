package org.syriacplatform

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge

/** Actual release entry point. The explicit compile-only source set provides
 * the internal verification action; ordinary release remains held.
 * No debug/preview fallback. Packaging remains refused. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { OccasionReleaseContent() }
    }
}

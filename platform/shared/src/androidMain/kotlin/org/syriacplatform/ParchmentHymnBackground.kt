package org.syriacplatform

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.BitmapFactory
import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowInsetsController
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext

/** Shared parchment layer for internal liturgical pages in both Android apps. */
@Composable
fun ParchmentHymnBackground(enabled: Boolean = true, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val parchment = remember(context, enabled) {
        if (!enabled) return@remember null
        try {
            context.assets.open("shhimo-parchment.jpg").use { stream ->
                BitmapFactory.decodeStream(stream)?.asImageBitmap()
            }
        } catch (_: java.io.IOException) {
            null
        }
    }
    Box(Modifier.fillMaxSize()) {
        if (parchment != null) {
            // The activity already makes the system navigation bar transparent.
            // Let the parchment continue behind it instead of drawing a dark strip.
            ParchmentNavigationBarAppearance()
            Image(
                bitmap = parchment,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        CompositionLocalProvider(
            LocalParchmentHymnBackground provides (enabled && parchment != null)
        ) {
            content()
        }
    }
}

/**
 * The current parchment backgrounds are light, so request dark system
 * navigation icons while reading. Restore the activity's original setting
 * on exit. Reapply on configuration changes because Shhimo re-enables
 * edge-to-edge when rotating. The status bar and inset spacing are untouched.
 */
@Composable
private fun ParchmentNavigationBarAppearance() {
    val context = LocalContext.current
    val window = remember(context) { context.findActivity()?.window } ?: return
    val configuration = LocalConfiguration.current

    DisposableEffect(
        window,
        configuration.orientation,
        configuration.screenWidthDp,
        configuration.screenHeightDp,
        configuration.uiMode
    ) {
        val previous = window.hasDarkNavigationIcons()
        if (previous != null) window.setDarkNavigationIcons(true)
        onDispose {
            if (previous != null) window.setDarkNavigationIcons(previous)
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> if (baseContext === this) null else baseContext.findActivity()
    else -> null
}

// Android minSdk is 26. Use only the navigation appearance bit, preserving
// status-bar settings and other system UI flags.
@Suppress("DEPRECATION")
private fun Window.hasDarkNavigationIcons(): Boolean? =
    if (Build.VERSION.SDK_INT >= 30) {
        insetsController?.let {
            (it.systemBarsAppearance and WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS) != 0
        }
    } else {
        (decorView.systemUiVisibility and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR) != 0
    }

@Suppress("DEPRECATION")
private fun Window.setDarkNavigationIcons(dark: Boolean) {
    if (Build.VERSION.SDK_INT >= 30) {
        val flag = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        insetsController?.setSystemBarsAppearance(if (dark) flag else 0, flag)
    } else {
        val flag = View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        val previous = decorView.systemUiVisibility
        decorView.systemUiVisibility = if (dark) previous or flag else previous and flag.inv()
    }
}

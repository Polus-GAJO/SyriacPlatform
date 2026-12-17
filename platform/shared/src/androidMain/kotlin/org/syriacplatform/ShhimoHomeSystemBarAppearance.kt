package org.syriacplatform

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.View
import android.view.WindowInsetsController
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext

/** Keep the approved Shhimo call site unchanged. */
@Composable
fun ShhimoHomeSystemBarAppearance() = DarkBookCoverSystemBarAppearance()

/** Dark book covers need light native icons; leave the parchment policy unchanged. */
@Composable
@Suppress("DEPRECATION")
fun DarkBookCoverSystemBarAppearance() {
    val context = LocalContext.current
    val window = remember(context) { context.homeActivity()?.window } ?: return
    val configuration = LocalConfiguration.current
    DisposableEffect(
        window, configuration.orientation, configuration.screenWidthDp,
        configuration.screenHeightDp, configuration.uiMode
    ) {
        if (Build.VERSION.SDK_INT >= 30) {
            val controller = window.insetsController
            val flags = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            val previous = controller?.systemBarsAppearance?.and(flags)
            controller?.setSystemBarsAppearance(0, flags)
            onDispose { if (previous != null) controller?.setSystemBarsAppearance(previous, flags) }
        } else {
            val decor = window.decorView
            val flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            val previous = decor.systemUiVisibility and flags
            decor.systemUiVisibility = decor.systemUiVisibility and flags.inv()
            onDispose { decor.systemUiVisibility = (decor.systemUiVisibility and flags.inv()) or previous }
        }
    }
}

private tailrec fun Context.homeActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> if (baseContext === this) null else baseContext.homeActivity()
    else -> null
}

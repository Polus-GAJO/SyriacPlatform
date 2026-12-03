package org.syriacplatform.presentation.search

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.syriacplatform.search.presentation.SearchResultPresentation
import org.syriacplatform.search.session.SearchSessionController

/** The caller owns the session and keeps its reading screen composed underneath. */
@Composable
fun SearchOverlay(
    controller: SearchSessionController,
    onDismiss: () -> Unit,
    onResultClick: ((SearchResultPresentation) -> Unit)?
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false
        )
    ) {
        SearchScreen(controller, onDismiss, onResultClick, Modifier.fillMaxSize())
    }
}

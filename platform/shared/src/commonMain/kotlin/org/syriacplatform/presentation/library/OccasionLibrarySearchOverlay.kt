package org.syriacplatform.presentation.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import org.syriacplatform.presentation.search.SearchNavigationChoices
import org.syriacplatform.presentation.search.SearchOverlay
import org.syriacplatform.search.navigation.SearchOccasionPath
import org.syriacplatform.search.presentation.SearchResultPresentation
import org.syriacplatform.search.session.SearchSessionController

/** Common UI for the library's one retained search session. */
@Composable
fun OccasionLibrarySearchOverlay(
    controller: SearchSessionController,
    onDismiss: () -> Unit,
    onOpen: (SearchResultPresentation, SearchOccasionPath) -> Unit,
    onUnavailable: () -> Unit
) {
    var selected by remember { mutableStateOf<SearchResultPresentation?>(null) }

    SearchOverlay(controller, onDismiss, onResultClick = { result ->
        val uses = result.canonicalUses.ifEmpty { listOf(result) }
        val choices = uses.flatMap { use ->
            use.navigationTarget?.occasionPaths.orEmpty().map { path -> use to path }
        }
        when (choices.size) {
            0 -> onUnavailable()
            1 -> onOpen(choices.single().first, choices.single().second)
            else -> selected = result
        }
    })

    selected?.let { result ->
        val choices = result.canonicalUses.ifEmpty { listOf(result) }.flatMap { use ->
            use.navigationTarget?.occasionPaths.orEmpty().map { path -> use to path }
        }
        val labels = choices.map { (use, path) ->
            listOfNotNull(path.occasionName, use.labels?.prayerName, use.labels?.locationTitle,
                use.labels?.qoloName).joinToString(" - ")
        }
        SearchNavigationChoices(labels, onSelect = { index ->
            val choice = choices.getOrNull(index)
            selected = null
            if (choice == null) onUnavailable() else onOpen(choice.first, choice.second)
        }, onDismiss = { selected = null })
    }
}

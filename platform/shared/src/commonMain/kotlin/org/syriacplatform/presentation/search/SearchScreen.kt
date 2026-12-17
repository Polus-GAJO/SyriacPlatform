package org.syriacplatform.presentation.search

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.syriacplatform.resources.*
import org.syriacplatform.presentation.navigation.BackNavigationButton
import org.syriacplatform.search.presentation.SearchResultPresentation
import org.syriacplatform.search.session.SearchSessionController
import org.syriacplatform.search.session.SearchSessionStatus

private val SearchPaper = Color(0xFFF8F0D9)
private val SearchInk = Color(0xFF30271B)

/** Shared screen; session and navigation ownership remain with the application. */
@Composable
fun SearchScreen(
    controller: SearchSessionController,
    onBack: () -> Unit,
    onResultClick: ((SearchResultPresentation) -> Unit)?,
    modifier: Modifier = Modifier
) {
    val state by controller.state.collectAsState()
    val focus = LocalFocusManager.current
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = state.scrollIndex,
        initialFirstVisibleItemScrollOffset = state.scrollOffset
    )
    fun submit() {
        focus.clearFocus()
        controller.submit()
    }

    LaunchedEffect(listState, controller) {
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collect { (index, offset) -> controller.saveScroll(index, offset) }
    }
    LaunchedEffect(state.submitted, state.status == SearchSessionStatus.LOADING) {
        if (state.status == SearchSessionStatus.LOADING) listState.scrollToItem(0)
    }

    // Scope the warm reading-paper palette to search only. Preserve the
    // existing accent colors and the search-match highlight palette.
    MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(
        surface = SearchPaper,
        background = SearchPaper,
        onSurface = SearchInk,
        onBackground = SearchInk
    )) {
        Surface(modifier = modifier.fillMaxSize(), color = SearchPaper, contentColor = SearchInk) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BackNavigationButton(onClick = {
                        controller.saveScroll(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
                        onBack()
                    })
                    Text(stringResource(Res.string.search_title), style = MaterialTheme.typography.titleLarge)
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = state.draft.text,
                                onValueChange = { controller.updateDraft(state.draft.copy(text = it)) },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text(stringResource(Res.string.search_input)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { submit() })
                            )
                            SearchFilters(state.draft, controller::updateDraft)
                            Button(
                                onClick = { submit() },
                                enabled = state.draft.text.isNotBlank() && state.draft.fields.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(stringResource(Res.string.search_action)) }
                        }
                    }
                    if (state.status == SearchSessionStatus.LOADING) {
                        item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    }
                    if (state.results.isNotEmpty()) {
                        item {
                            Text(stringResource(Res.string.search_results_count, state.results.size),
                                style = MaterialTheme.typography.titleMedium)
                        }
                        items(state.results) { result ->
                            SearchResultCard(result, onResultClick?.let { callback ->
                                {
                                    controller.saveScroll(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
                                    callback(result)
                                }
                            })
                        }
                    } else if (state.status == SearchSessionStatus.READY) {
                        item { Text(stringResource(Res.string.search_empty)) }
                    }
                    if (state.status == SearchSessionStatus.FAILED) {
                        item {
                            Column {
                                Text(stringResource(Res.string.search_failed), color = MaterialTheme.colorScheme.error)
                                TextButton(onClick = controller::retry) { Text(stringResource(Res.string.search_retry)) }
                            }
                        }
                    }
                    if (state.status == SearchSessionStatus.LOADING_MORE) {
                        item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    } else if (state.status == SearchSessionStatus.READY && state.nextOffset != null) {
                        item {
                            OutlinedButton(onClick = controller::loadMore, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(Res.string.search_more))
                            }
                        }
                    }
                }
            }
        }
    }
}

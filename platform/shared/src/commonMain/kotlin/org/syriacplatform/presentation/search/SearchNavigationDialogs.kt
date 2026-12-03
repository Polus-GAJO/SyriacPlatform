package org.syriacplatform.presentation.search

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.syriacplatform.presentation.theme.SyriacTextStyles
import org.syriacplatform.resources.Res
import org.syriacplatform.resources.search_failed

@Composable
fun SearchNavigationChoices(labels: List<String>, onSelect: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        text = {
            LazyColumn(Modifier.heightIn(max = 480.dp)) {
                itemsIndexed(labels) { index, label ->
                    TextButton(onClick = { onSelect(index) }) {
                        SearchPathText(label)
                    }
                }
            }
        }
    )
}

@Composable
fun SearchNavigationFailure(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
        text = { Text(stringResource(Res.string.search_failed)) }
    )
}

/** Keep separators in the system font rather than the Syriac font. */
@Composable
fun SearchPathText(label: String) {
    val annotated = androidx.compose.ui.text.buildAnnotatedString {
        append(label)
        var start = label.indexOf(" - ")
        while (start >= 0) {
            addStyle(androidx.compose.ui.text.SpanStyle(
                fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
                baselineShift = androidx.compose.ui.text.style.BaselineShift.None
            ), start, start + 3)
            start = label.indexOf(" - ", start + 3)
        }
    }
    Text(annotated, color = searchPathColor(), style = SyriacTextStyles.reading(label))
}

@Composable
internal fun searchPathColor(): androidx.compose.ui.graphics.Color =
    if (androidx.compose.foundation.isSystemInDarkTheme())
        androidx.compose.ui.graphics.Color(0xFFAAAAAA)
    else androidx.compose.ui.graphics.Color(0xFF777777)

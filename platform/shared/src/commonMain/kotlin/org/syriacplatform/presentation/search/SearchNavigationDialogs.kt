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
                        Text(label, color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant, style = SyriacTextStyles.reading(label))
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

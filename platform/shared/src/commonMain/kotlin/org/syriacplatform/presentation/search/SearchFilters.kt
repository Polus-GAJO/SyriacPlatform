package org.syriacplatform.presentation.search

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.syriacplatform.resources.*
import org.syriacplatform.search.models.*

@Composable
fun SearchFilters(query: SearchQuery, onChange: (SearchQuery) -> Unit) {
    var advanced by rememberSaveable { mutableStateOf(false) }
    val languages = listOf(
        emptySet<String>() to stringResource(Res.string.search_all_languages),
        setOf("syr") to stringResource(Res.string.search_syr),
        setOf("ar") to stringResource(Res.string.search_ar),
        setOf("en") to stringResource(Res.string.search_en),
        setOf("fr") to stringResource(Res.string.search_fr),
        setOf("de") to stringResource(Res.string.search_de)
    )
    val scopes = listOf(
        SearchField.entries.toSet() to stringResource(Res.string.search_all_content),
        setOf(SearchField.TEXT) to stringResource(Res.string.search_text),
        setOf(SearchField.PETGOMO) to stringResource(Res.string.search_petgomo),
        setOf(SearchField.QOLO_NAME) to stringResource(Res.string.search_qolo),
        setOf(SearchField.MELODY_NAME) to stringResource(Res.string.search_melody),
        setOf(SearchField.LOCATION_TITLE) to stringResource(Res.string.search_location)
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SearchChoice(stringResource(Res.string.search_language), query.languages, languages,
                { onChange(query.copy(languages = it)) }, Modifier.weight(1f))
            SearchChoice(stringResource(Res.string.search_scope), query.fields, scopes,
                { onChange(query.copy(fields = it)) }, Modifier.weight(1f))
        }
        TextButton(onClick = { advanced = !advanced }) {
            Text(stringResource(Res.string.search_advanced) + if (advanced) " ▴" else " ▾")
        }
        if (advanced) {
            SearchChoice(stringResource(Res.string.search_match), query.matchMode, listOf(
                SearchMatchMode.WHOLE_WORD to stringResource(Res.string.search_whole),
                SearchMatchMode.SUBSTRING to stringResource(Res.string.search_substring),
                SearchMatchMode.PHRASE to stringResource(Res.string.search_phrase),
                SearchMatchMode.ALL_WORDS to stringResource(Res.string.search_all_words)
            ), { onChange(query.copy(matchMode = it)) })
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = query.precision == SearchPrecision.PRECISE,
                    onCheckedChange = { onChange(query.copy(precision = if (it) SearchPrecision.PRECISE else SearchPrecision.NORMAL)) })
                Text(stringResource(Res.string.search_precise))
            }
            SearchChoice(stringResource(Res.string.search_result_mode), query.resultMode, listOf(
                SearchResultMode.CANONICAL to stringResource(Res.string.search_canonical),
                SearchResultMode.LITURGICAL to stringResource(Res.string.search_liturgical)
            ), { onChange(query.copy(resultMode = it)) })
        }
    }
}

@Composable
private fun <T> SearchChoice(label: String, selected: T, options: List<Pair<T, String>>,
    onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    var expanded by remember { mutableStateOf(false) }
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Box {
            OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                Text((options.firstOrNull { it.first == selected }?.second ?: label) + " ▾")
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { (value, title) ->
                    DropdownMenuItem(text = { Text(title) }, onClick = {
                        expanded = false
                        onSelect(value)
                    })
                }
            }
        }
    }
}

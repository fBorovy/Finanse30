package com.fborowy.finanse30.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.fborowy.finanse30.R
import com.fborowy.finanse30.domain.model.Transaction

/**
 * Entries to choose from, as [candidates] gives them, narrowed by a search of their titles.
 * [supporting] is the line under each title.
 */
@Composable
fun <T> EntryPicker(
    title: String,
    noneText: String,
    candidates: List<T>,
    entryOf: (T) -> Transaction,
    supporting: @Composable (T) -> String,
    search: String,
    onSearchChange: (String) -> Unit,
    onChoose: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    val query = search.trim()
    val shown = if (query.isEmpty()) {
        candidates
    } else {
        candidates.filter { entryOf(it).title.contains(query, ignoreCase = true) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = search,
                    onValueChange = onSearchChange,
                    singleLine = true,
                    label = { Text(stringResource(R.string.refund_search)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (shown.isEmpty()) {
                    Text(noneText)
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                        items(shown, key = { entryOf(it).id }) { candidate ->
                            ListItem(
                                modifier = Modifier.clickable { onChoose(candidate) },
                                headlineContent = { Text(entryOf(candidate).title) },
                                supportingContent = { Text(supporting(candidate)) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

package com.fborowy.finanse30.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.fborowy.finanse30.R
import com.fborowy.finanse30.domain.model.Source

/** A chip narrowing what's shown to one source, chosen from a menu. With none chosen, every source counts. */
@Composable
fun SourceFilterChip(sources: List<Source>, selectedId: Long?, onChoose: (Long?) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    val selected = sources.firstOrNull { it.id == selectedId }
    Box {
        FilterChip(
            selected = selected != null,
            onClick = { isOpen = true },
            label = { Text(selected?.name ?: stringResource(R.string.filter_all_sources), maxLines = 1) },
            trailingIcon = { Icon(Icons.Default.KeyboardArrowDown, contentDescription = null) },
        )
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.filter_all_sources)) },
                onClick = {
                    isOpen = false
                    onChoose(null)
                },
            )
            sources.forEach { source ->
                DropdownMenuItem(
                    text = { Text(source.name) },
                    onClick = {
                        isOpen = false
                        onChoose(source.id)
                    },
                )
            }
        }
    }
}

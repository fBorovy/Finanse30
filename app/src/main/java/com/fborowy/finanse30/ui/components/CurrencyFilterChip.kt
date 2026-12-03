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
import androidx.compose.ui.Modifier

/**
 * A chip choosing one of [codes] from a menu. With an [allLabel], the menu starts with an item for
 * every currency, which a null [selected] stands for. Without one, a currency is always chosen.
 */
@Composable
fun CurrencyFilterChip(
    codes: List<String>,
    selected: String?,
    onChoose: (String?) -> Unit,
    allLabel: String? = null,
    modifier: Modifier = Modifier,
) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = selected != null,
            onClick = { isOpen = true },
            label = { Text(selected ?: allLabel.orEmpty(), maxLines = 1) },
            trailingIcon = { Icon(Icons.Default.KeyboardArrowDown, contentDescription = null) },
            modifier = modifier,
        )
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            if (allLabel != null) {
                DropdownMenuItem(
                    text = { Text(allLabel) },
                    onClick = {
                        isOpen = false
                        onChoose(null)
                    },
                )
            }
            codes.forEach { code ->
                DropdownMenuItem(
                    text = { Text(code) },
                    onClick = {
                        isOpen = false
                        onChoose(code)
                    },
                )
            }
        }
    }
}

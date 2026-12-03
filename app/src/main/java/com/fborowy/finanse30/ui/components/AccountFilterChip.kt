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
import androidx.compose.ui.res.stringResource
import com.fborowy.finanse30.R
import com.fborowy.finanse30.domain.model.Account

/** A chip narrowing what's shown to one account, chosen from a menu. With none chosen, every account counts. */
@Composable
fun AccountFilterChip(accounts: List<Account>, selectedId: Long?, onChoose: (Long?) -> Unit, modifier: Modifier = Modifier) {
    var isOpen by remember { mutableStateOf(false) }
    val selected = accounts.firstOrNull { it.id == selectedId }
    Box {
        FilterChip(
            selected = selected != null,
            onClick = { isOpen = true },
            label = { Text(selected?.name ?: stringResource(R.string.filter_all_accounts), maxLines = 1) },
            trailingIcon = { Icon(Icons.Default.KeyboardArrowDown, contentDescription = null) },
            modifier = modifier,
        )
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.filter_all_accounts)) },
                onClick = {
                    isOpen = false
                    onChoose(null)
                },
            )
            accounts.forEach { account ->
                DropdownMenuItem(
                    text = { Text(account.name) },
                    onClick = {
                        isOpen = false
                        onChoose(account.id)
                    },
                )
            }
        }
    }
}

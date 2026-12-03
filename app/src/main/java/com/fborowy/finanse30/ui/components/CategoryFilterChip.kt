package com.fborowy.finanse30.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.fborowy.finanse30.R
import com.fborowy.finanse30.domain.model.Category

/**
 * A chip that narrows a list or chart to the categories ticked in its dialog, expense and income
 * categories in their own sections. Ticking none means every category.
 */
@Composable
fun CategoryFilterChip(
    expenseCategories: List<Category>,
    incomeCategories: List<Category>,
    selectedIds: Set<Long>,
    onChoose: (Set<Long>) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val all = expenseCategories + incomeCategories
    val label = when (selectedIds.size) {
        0 -> stringResource(R.string.filter_all_categories)
        1 -> all.firstOrNull { it.id in selectedIds }?.name.orEmpty()
        else -> pluralStringResource(R.plurals.filter_categories_count, selectedIds.size, selectedIds.size)
    }
    FilterChip(
        selected = selectedIds.isNotEmpty(),
        onClick = { isOpen = true },
        label = { Text(label, maxLines = 1) },
        trailingIcon = { Icon(Icons.Default.KeyboardArrowDown, contentDescription = null) },
        modifier = modifier,
    )
    if (isOpen) {
        CategoryFilterDialog(
            expenseCategories = expenseCategories,
            incomeCategories = incomeCategories,
            initial = selectedIds,
            onDismiss = { isOpen = false },
            onConfirm = {
                isOpen = false
                onChoose(it)
            },
        )
    }
}

@Composable
private fun CategoryFilterDialog(
    expenseCategories: List<Category>,
    incomeCategories: List<Category>,
    initial: Set<Long>,
    onDismiss: () -> Unit,
    onConfirm: (Set<Long>) -> Unit,
) {
    var ticked by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.filter_categories_title)) },
        text = {
            LazyColumn {
                listOf(
                    R.string.totals_expenses to expenseCategories,
                    R.string.totals_incomes to incomeCategories,
                ).forEach { (heading, categories) ->
                    if (categories.isNotEmpty()) {
                        item(key = "h$heading") {
                            Text(
                                stringResource(heading),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
                            )
                        }
                        items(categories, key = { it.id }) { category ->
                            val isTicked = category.id in ticked
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(role = Role.Checkbox) {
                                        ticked = if (isTicked) ticked - category.id else ticked + category.id
                                    },
                            ) {
                                Checkbox(checked = isTicked, onCheckedChange = null)
                                Text(category.name, modifier = Modifier.padding(start = 8.dp, top = 12.dp, bottom = 12.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(ticked) }) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = {
            TextButton(onClick = { ticked = emptySet() }) { Text(stringResource(R.string.action_clear)) }
        },
    )
}

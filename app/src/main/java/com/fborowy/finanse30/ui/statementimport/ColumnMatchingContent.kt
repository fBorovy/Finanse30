package com.fborowy.finanse30.ui.statementimport

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fborowy.finanse30.R
import com.fborowy.finanse30.domain.model.DEFAULT_CURRENCY_CODE
import com.fborowy.finanse30.ui.components.displayAmount
import com.fborowy.finanse30.domain.statement.ColumnMapping
import com.fborowy.finanse30.domain.statement.StatementRow
import com.fborowy.finanse30.ui.components.SegmentedSelector
import com.fborowy.finanse30.ui.components.SelectionField
import com.fborowy.finanse30.ui.components.toDisplayText
import kotlin.math.abs

/** A column choice in a dropdown; a null [name] means the field isn't in the file. */
private data class ColumnChoice(val name: String?, val label: String)

private enum class AmountLayout { ONE_COLUMN, SPLIT }

/**
 * Asks which column of an unknown bank's file holds what. The dropdowns start with guesses, and
 * the first rows read with the current choice are shown underneath, so a wrong column shows up.
 */
@Composable
fun ColumnMatchingContent(
    matching: ColumnMatchingState,
    bankName: String,
    currencies: List<String>,
    onBankNameChange: (String) -> Unit,
    onHeaderRowChange: (Int) -> Unit,
    onMappingChange: (ColumnMapping) -> Unit,
    onConfirm: () -> Unit,
) {
    val mapping = matching.mapping
    val table = matching.table
    val none = ColumnChoice(null, stringResource(R.string.match_column_none))
    // Each column is shown with a value from the first row, so similar names can be told apart.
    val columns = table.header.mapIndexed { index, name ->
        val sample = table.rows.firstOrNull()?.getOrNull(index).orEmpty().trim()
        ColumnChoice(name, if (sample.isEmpty()) name else stringResource(R.string.match_column_sample, name, sample))
    }
    fun choice(name: String?) = columns.firstOrNull { it.name == name && name != null } ?: none
    val layout = if (mapping.amount == null && (mapping.amountIn != null || mapping.amountOut != null)) {
        AmountLayout.SPLIT
    } else {
        AmountLayout.ONE_COLUMN
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.match_intro))

        OutlinedTextField(
            value = bankName,
            onValueChange = onBankNameChange,
            singleLine = true,
            label = { Text(stringResource(R.string.match_bank_name)) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            modifier = Modifier.fillMaxWidth(),
        )

        if (matching.headerIndex > 0 || matching.headerChoices.size > 1) {
            val rowLabels = matching.headerChoices.associateWith { index ->
                val cells = matching.account.rows[index].filter { it.isNotBlank() }.joinToString(" · ")
                stringResource(R.string.match_header_row_option, index + 1, cells)
            }
            SelectionField(
                label = stringResource(R.string.match_header_row),
                options = matching.headerChoices,
                selected = matching.headerIndex,
                optionLabel = { rowLabels.getValue(it) },
                onSelect = onHeaderRowChange,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        ColumnField(R.string.field_date, listOf(none) + columns, choice(mapping.date)) {
            onMappingChange(mapping.copy(date = it))
        }

        SegmentedSelector(
            options = listOf(
                AmountLayout.ONE_COLUMN to R.string.match_amount_one,
                AmountLayout.SPLIT to R.string.match_amount_split,
            ),
            selected = layout,
            onSelect = { chosen ->
                onMappingChange(
                    if (chosen == AmountLayout.ONE_COLUMN) {
                        mapping.copy(amount = mapping.amount ?: mapping.amountIn, amountIn = null, amountOut = null)
                    } else {
                        mapping.copy(amount = null, amountIn = mapping.amountIn ?: mapping.amount, amountOut = mapping.amountOut)
                    },
                )
            },
        )
        if (layout == AmountLayout.ONE_COLUMN) {
            ColumnField(R.string.field_amount, listOf(none) + columns, choice(mapping.amount)) {
                onMappingChange(mapping.copy(amount = it))
            }
        } else {
            ColumnField(R.string.match_amount_in, listOf(none) + columns, choice(mapping.amountIn)) {
                onMappingChange(mapping.copy(amount = null, amountIn = it))
            }
            ColumnField(R.string.match_amount_out, listOf(none) + columns, choice(mapping.amountOut)) {
                onMappingChange(mapping.copy(amount = null, amountOut = it))
            }
        }

        ColumnField(R.string.match_currency_column, listOf(none) + columns, choice(mapping.currency)) {
            onMappingChange(mapping.copy(currency = it))
        }
        if (mapping.currency == null) {
            SelectionField(
                label = stringResource(R.string.match_fixed_currency),
                options = currencies,
                selected = mapping.fixedCurrency,
                optionLabel = { it },
                onSelect = { onMappingChange(mapping.copy(fixedCurrency = it)) },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        ColumnField(R.string.match_payee, listOf(none) + columns, choice(mapping.payee)) {
            onMappingChange(mapping.copy(payee = it))
        }
        ColumnField(R.string.match_description, listOf(none) + columns, choice(mapping.description)) {
            onMappingChange(mapping.copy(description = it))
        }

        HorizontalDivider()
        val check = matching.check
        if (check == null) {
            Text(stringResource(R.string.match_incomplete), color = MaterialTheme.colorScheme.error)
        } else {
            Text(
                stringResource(R.string.match_check, check.readCount, check.unreadableCount),
                style = MaterialTheme.typography.titleSmall,
                color = if (check.readCount == 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            check.firstRows.forEach { CheckedRow(it) }
        }

        Button(
            onClick = onConfirm,
            enabled = !matching.isSaving && bankName.isNotBlank() && (check?.readCount ?: 0) > 0,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.match_confirm))
        }
    }
}

@Composable
private fun ColumnField(label: Int, options: List<ColumnChoice>, selected: ColumnChoice, onSelect: (String?) -> Unit) {
    SelectionField(
        label = stringResource(label),
        options = options,
        selected = selected,
        optionLabel = { it.label },
        onSelect = { onSelect(it.name) },
        modifier = Modifier.fillMaxWidth(),
    )
}

/** A row as the chosen columns read it: date, payee and signed amount. */
@Composable
private fun CheckedRow(row: StatementRow) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Text(row.date.toDisplayText(), style = MaterialTheme.typography.bodySmall)
        Text(
            text = row.payee.ifBlank { row.description },
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = stringResource(
                if (row.amountMinor < 0) R.string.amount_expense else R.string.amount_income,
                displayAmount(abs(row.amountMinor)),
                if (row.currencyCode == DEFAULT_CURRENCY_CODE) stringResource(R.string.currency_pln_symbol) else row.currencyCode,
            ),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

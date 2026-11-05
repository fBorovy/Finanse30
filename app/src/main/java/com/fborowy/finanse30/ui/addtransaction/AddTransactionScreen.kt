package com.fborowy.finanse30.ui.addtransaction

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fborowy.finanse30.R
import com.fborowy.finanse30.domain.usecase.AddTransactionResult
import com.fborowy.finanse30.ui.components.BackTopBar
import com.fborowy.finanse30.ui.components.SelectionField
import com.fborowy.finanse30.ui.components.TransactionTypeSelector

@Composable
fun AddTransactionScreen(
    onBack: () -> Unit,
    onSaved: () -> Unit,
    viewModel: AddTransactionViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(state.isSaved) {
        if (state.isSaved) onSaved()
    }

    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.add_transaction_title), onBack) },
    ) { padding ->
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            TransactionTypeSelector(selected = state.type, onSelect = viewModel::onTypeChange)

            OutlinedTextField(
                value = viewModel.amount,
                onValueChange = viewModel::onAmountChange,
                singleLine = true,
                label = { Text(stringResource(R.string.field_amount)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                isError = state.error == AddTransactionResult.INVALID_AMOUNT,
                modifier = Modifier.fillMaxWidth(),
            )

            SelectionField(
                label = stringResource(R.string.field_source),
                options = state.sources,
                selected = state.selectedSource,
                optionLabel = { it.name },
                onSelect = viewModel::onSourceChange,
                modifier = Modifier.fillMaxWidth(),
            )

            SelectionField(
                label = stringResource(R.string.field_category),
                options = state.categories,
                selected = state.selectedCategory,
                optionLabel = { it.name },
                onSelect = viewModel::onCategoryChange,
                modifier = Modifier.fillMaxWidth(),
            )

            errorMessage(state.error)?.let { message ->
                Text(
                    text = stringResource(message),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            Button(onClick = viewModel::save, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.action_save))
            }
        }
    }
}

private fun errorMessage(error: AddTransactionResult?): Int? = when (error) {
    AddTransactionResult.INVALID_AMOUNT -> R.string.error_invalid_amount
    AddTransactionResult.MISSING_SOURCE -> R.string.error_missing_source
    AddTransactionResult.MISSING_CATEGORY -> R.string.error_missing_category
    AddTransactionResult.ADDED, null -> null
}

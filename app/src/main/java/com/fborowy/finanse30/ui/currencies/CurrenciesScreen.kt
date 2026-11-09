package com.fborowy.finanse30.ui.currencies

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fborowy.finanse30.R
import com.fborowy.finanse30.domain.model.AVAILABLE_CURRENCY_CODES
import com.fborowy.finanse30.domain.repository.CurrencyRepository
import com.fborowy.finanse30.ui.components.BackTopBar
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Currency
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private val POLISH = Locale.forLanguageTag("pl-PL")

data class CurrencyOption(val code: String, val name: String)

data class CurrenciesUiState(
    val currencies: List<CurrencyOption> = emptyList(),
    val available: List<CurrencyOption> = emptyList(),
)

@HiltViewModel
class CurrenciesViewModel @Inject constructor(
    private val repository: CurrencyRepository,
) : ViewModel() {

    private val allOptions = AVAILABLE_CURRENCY_CODES.map { code ->
        CurrencyOption(code, Currency.getInstance(code).getDisplayName(POLISH))
    }

    var searchQuery by mutableStateOf("")
        private set

    val uiState: StateFlow<CurrenciesUiState> = combine(
        repository.observeCurrencyCodes(),
        snapshotFlow { searchQuery },
    ) { codes, query ->
        val search = query.trim()
        CurrenciesUiState(
            currencies = codes.mapNotNull { code -> allOptions.firstOrNull { it.code == code } },
            available = allOptions.filter { option ->
                option.code !in codes &&
                    (option.code.contains(search, ignoreCase = true) ||
                        option.name.contains(search, ignoreCase = true))
            },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CurrenciesUiState())

    fun onSearchChange(value: String) {
        searchQuery = value
    }

    fun add(code: String) {
        searchQuery = ""
        viewModelScope.launch { repository.addCurrency(code) }
    }
}

@Composable
fun CurrenciesScreen(
    onBack: () -> Unit,
    viewModel: CurrenciesViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var isPickerOpen by rememberSaveable { mutableStateOf(false) }

    if (isPickerOpen) {
        CurrencyPickerDialog(
            options = state.available,
            searchQuery = viewModel.searchQuery,
            onSearchChange = viewModel::onSearchChange,
            onPick = {
                viewModel.add(it)
                isPickerOpen = false
            },
            onDismiss = {
                viewModel.onSearchChange("")
                isPickerOpen = false
            },
        )
    }

    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.currencies_title), onBack) },
        floatingActionButton = {
            FloatingActionButton(onClick = { isPickerOpen = true }) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = stringResource(R.string.currencies_add),
                )
            }
        },
    ) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = padding) {
            items(state.currencies, key = { it.code }) { currency ->
                ListItem(
                    headlineContent = { Text(currency.code) },
                    supportingContent = { Text(currency.name) },
                )
            }
        }
    }
}

@Composable
private fun CurrencyPickerDialog(
    options: List<CurrencyOption>,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.currencies_add)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChange,
                    singleLine = true,
                    label = { Text(stringResource(R.string.currencies_search)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                    items(options, key = { it.code }) { option ->
                        ListItem(
                            headlineContent = { Text(option.code) },
                            supportingContent = { Text(option.name) },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPick(option.code) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

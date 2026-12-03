package com.fborowy.finanse30.ui.currencies

import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fborowy.finanse30.R
import com.fborowy.finanse30.domain.model.AVAILABLE_CURRENCY_CODES
import com.fborowy.finanse30.domain.model.DEFAULT_CURRENCY_CODE
import com.fborowy.finanse30.domain.repository.CurrencyRepository
import com.fborowy.finanse30.domain.usecase.RemoveCurrencyResult
import com.fborowy.finanse30.domain.usecase.RemoveCurrencyUseCase
import com.fborowy.finanse30.ui.components.readableWidth
import com.fborowy.finanse30.ui.components.BackTopBar
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Currency
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class CurrencyOption(val code: String, val name: String)

data class CurrenciesUiState(
    val currencies: List<CurrencyOption> = emptyList(),
    val available: List<CurrencyOption> = emptyList(),
    /** The one other currencies are converted into. */
    val preferredCode: String = DEFAULT_CURRENCY_CODE,
    /** A currency that couldn't be removed because entries use it. */
    val inUseCode: String? = null,
)

@HiltViewModel
class CurrenciesViewModel @Inject constructor(
    private val repository: CurrencyRepository,
    private val removeCurrency: RemoveCurrencyUseCase,
) : ViewModel() {

    private val inUseCode = MutableStateFlow<String?>(null)

    private val allOptions = AVAILABLE_CURRENCY_CODES.map { code ->
        CurrencyOption(code, Currency.getInstance(code).getDisplayName(Locale.getDefault()))
    }

    var searchQuery by mutableStateOf("")
        private set

    val uiState: StateFlow<CurrenciesUiState> = combine(
        repository.observeCurrencyCodes(),
        snapshotFlow { searchQuery },
        inUseCode,
        repository.observePreferredCurrencyCode(),
    ) { codes, query, inUseCode, preferred ->
        val search = query.trim()
        CurrenciesUiState(
            currencies = codes.mapNotNull { code -> allOptions.firstOrNull { it.code == code } },
            available = allOptions.filter { option ->
                option.code !in codes &&
                    (option.code.contains(search, ignoreCase = true) ||
                        option.name.contains(search, ignoreCase = true))
            },
            inUseCode = inUseCode,
            preferredCode = preferred,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CurrenciesUiState())

    /** Removing is easy to undo by adding the currency again, so it isn't confirmed. */
    fun remove(code: String) {
        viewModelScope.launch {
            if (removeCurrency(code) == RemoveCurrencyResult.IN_USE) inUseCode.value = code
        }
    }

    fun dismissInUse() {
        inUseCode.value = null
    }

    fun onSearchChange(value: String) {
        searchQuery = value
    }

    fun add(code: String) {
        searchQuery = ""
        viewModelScope.launch { repository.addCurrency(code) }
    }

    /** Only currencies on the list are shown, so [code] is on it. */
    fun makePreferred(code: String) {
        viewModelScope.launch { repository.setPreferredCurrencyCode(code) }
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
        val layoutDirection = LocalLayoutDirection.current
        // The scaffold's padding, plus room under the last row so it can scroll above the add button.
        val contentPadding = PaddingValues(
            start = padding.calculateStartPadding(layoutDirection),
            top = padding.calculateTopPadding(),
            end = padding.calculateEndPadding(layoutDirection),
            bottom = padding.calculateBottomPadding() + 88.dp,
        )
        LazyColumn(modifier = Modifier.fillMaxSize().readableWidth(), contentPadding = contentPadding) {
            item {
                Text(
                    stringResource(R.string.currencies_preferred_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            items(state.currencies, key = { it.code }) { currency ->
                val isPreferred = currency.code == state.preferredCode
                ListItem(
                    headlineContent = { Text(currency.code) },
                    supportingContent = {
                        Text(if (isPreferred) "${currency.name} · ${stringResource(R.string.currencies_preferred)}" else currency.name)
                    },
                    // The whole row picks the currency, so the radio button only shows which one it is.
                    leadingContent = { RadioButton(selected = isPreferred, onClick = null) },
                    modifier = Modifier.selectable(
                        selected = isPreferred,
                        role = Role.RadioButton,
                        onClick = { viewModel.makePreferred(currency.code) },
                    ),
                    // Neither złoty nor the preferred currency can be removed.
                    trailingContent = if (currency.code == DEFAULT_CURRENCY_CODE || isPreferred) {
                        null
                    } else {
                        {
                            IconButton(onClick = { viewModel.remove(currency.code) }) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = stringResource(R.string.currencies_remove, currency.code),
                                )
                            }
                        }
                    },
                )
            }
        }
    }

    state.inUseCode?.let { code ->
        AlertDialog(
            onDismissRequest = viewModel::dismissInUse,
            text = { Text(stringResource(R.string.currencies_in_use, code)) },
            confirmButton = {
                TextButton(onClick = viewModel::dismissInUse) { Text(stringResource(R.string.action_ok)) }
            },
        )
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

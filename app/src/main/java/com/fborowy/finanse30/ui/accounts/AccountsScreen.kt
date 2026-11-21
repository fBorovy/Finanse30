package com.fborowy.finanse30.ui.accounts

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fborowy.finanse30.R
import com.fborowy.finanse30.domain.money.CurrencyAmount
import com.fborowy.finanse30.domain.repository.SourceRepository
import com.fborowy.finanse30.domain.usecase.AddNameResult
import com.fborowy.finanse30.domain.usecase.AddSourceUseCase
import com.fborowy.finanse30.domain.usecase.ObserveSourceBalancesUseCase
import com.fborowy.finanse30.ui.components.NameListContent
import com.fborowy.finanse30.ui.components.NamedItem
import com.fborowy.finanse30.ui.components.amountsText
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AccountsUiState(
    val items: List<NamedItem> = emptyList(),
    /** Today's balance of each source by id; a source without a balance entry has none. */
    val balances: Map<Long, List<CurrencyAmount>> = emptyMap(),
    val error: AddNameResult? = null,
)

@HiltViewModel
class AccountsViewModel @Inject constructor(
    repository: SourceRepository,
    observeBalances: ObserveSourceBalancesUseCase,
    private val addSource: AddSourceUseCase,
) : ViewModel() {

    private val error = MutableStateFlow<AddNameResult?>(null)

    var newName by mutableStateOf("")
        private set

    val uiState: StateFlow<AccountsUiState> = combine(
        repository.observeSources(),
        observeBalances(),
        error,
    ) { sources, balances, error ->
        val today = LocalDate.now()
        AccountsUiState(
            items = sources.map { NamedItem(it.id, it.name) },
            balances = sources.associate { it.id to balances.balances(it.id, today) },
            error = error,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AccountsUiState())

    fun onNewNameChange(value: String) {
        newName = value
        error.value = null
    }

    fun add() {
        viewModelScope.launch {
            val result = addSource(newName)
            if (result == AddNameResult.ADDED) newName = ""
            error.value = result.takeUnless { it == AddNameResult.ADDED }
        }
    }
}

/** Every source with its balance today. Tapping one opens its balance history. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountsScreen(
    onOpenAccount: (Long) -> Unit,
    viewModel: AccountsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.accounts_title)) }) },
    ) { padding ->
        NameListContent(
            items = state.items,
            newName = viewModel.newName,
            newNameLabel = stringResource(R.string.sources_new),
            error = state.error,
            hint = stringResource(R.string.accounts_hint),
            onNewNameChange = viewModel::onNewNameChange,
            onAdd = viewModel::add,
            onItemClick = { onOpenAccount(it.id) },
            trailing = { item ->
                val balances = state.balances[item.id].orEmpty()
                if (balances.isEmpty()) {
                    Text(
                        stringResource(R.string.balance_missing),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(amountsText(balances), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.End)
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .padding(16.dp),
        )
    }
}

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
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fborowy.finanse30.R
import com.fborowy.finanse30.domain.money.Conversion
import com.fborowy.finanse30.domain.money.CurrencyAmount
import com.fborowy.finanse30.domain.money.Rates
import com.fborowy.finanse30.domain.repository.CurrencyRepository
import com.fborowy.finanse30.domain.repository.ExchangeRateRepository
import com.fborowy.finanse30.domain.repository.AccountRepository
import com.fborowy.finanse30.domain.usecase.AddNameResult
import com.fborowy.finanse30.domain.usecase.AddAccountUseCase
import com.fborowy.finanse30.domain.usecase.ObserveAccountBalancesUseCase
import com.fborowy.finanse30.ui.components.NameListContent
import com.fborowy.finanse30.ui.components.NamedItem
import com.fborowy.finanse30.ui.components.ConvertedAmounts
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
    /** Today's balance of each account by id; an account without a balance entry has none. */
    val balances: Map<Long, List<CurrencyAmount>> = emptyMap(),
    /** Each balance with another currency in it, added up in the preferred currency; missing when it can't be. */
    val convertedBalances: Map<Long, CurrencyAmount> = emptyMap(),
    val error: AddNameResult? = null,
)

@HiltViewModel
class AccountsViewModel @Inject constructor(
    repository: AccountRepository,
    observeBalances: ObserveAccountBalancesUseCase,
    currencyRepository: CurrencyRepository,
    exchangeRateRepository: ExchangeRateRepository,
    private val addAccount: AddAccountUseCase,
) : ViewModel() {

    private val error = MutableStateFlow<AddNameResult?>(null)

    var newName by mutableStateOf("")
        private set

    val uiState: StateFlow<AccountsUiState> = combine(
        repository.observeAccounts(),
        observeBalances(),
        error,
        combine(exchangeRateRepository.observeRates(), currencyRepository.observePreferredCurrencyCode()) { rates, code ->
            Conversion(Rates(rates), code)
        },
    ) { accounts, balances, error, conversion ->
        val today = LocalDate.now()
        val accountBalances = accounts.associate { it.id to balances.balances(it.id, today) }
        AccountsUiState(
            items = accounts.map { NamedItem(it.id, it.name) },
            balances = accountBalances,
            convertedBalances = accountBalances.mapNotNull { (id, amounts) -> conversion.totalAtLatest(amounts)?.let { id to it } }.toMap(),
            error = error,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AccountsUiState())

    fun onNewNameChange(value: String) {
        newName = value
        error.value = null
    }

    fun add() {
        viewModelScope.launch {
            val result = addAccount(newName)
            if (result == AddNameResult.ADDED) newName = ""
            error.value = result.takeUnless { it == AddNameResult.ADDED }
        }
    }
}

/** Every account with its balance today. Tapping one opens its balance history. */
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
            newNameLabel = stringResource(R.string.accounts_new),
            error = state.error,
            hint = stringResource(R.string.accounts_hint),
            onNewNameChange = viewModel::onNewNameChange,
            onAdd = viewModel::add,
            onItemClick = { onOpenAccount(it.id) },
            trailing = { item ->
                ConvertedAmounts(
                    amounts = state.balances[item.id].orEmpty(),
                    converted = state.convertedBalances[item.id],
                    style = MaterialTheme.typography.titleMedium,
                )
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .padding(16.dp),
        )
    }
}

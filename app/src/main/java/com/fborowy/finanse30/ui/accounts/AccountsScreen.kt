package com.fborowy.finanse30.ui.accounts

import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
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
import com.fborowy.finanse30.domain.money.Conversion
import com.fborowy.finanse30.domain.model.DEFAULT_CURRENCY_CODE
import com.fborowy.finanse30.domain.money.CurrencyAmount
import com.fborowy.finanse30.domain.money.Rates
import com.fborowy.finanse30.domain.repository.CurrencyRepository
import com.fborowy.finanse30.domain.repository.ExchangeRateRepository
import com.fborowy.finanse30.domain.repository.AccountRepository
import com.fborowy.finanse30.domain.usecase.AddNameResult
import com.fborowy.finanse30.domain.usecase.AddAccountUseCase
import com.fborowy.finanse30.domain.usecase.ObserveAccountBalancesUseCase
import com.fborowy.finanse30.ui.components.LocalIsWide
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

    // In a wide window the title bar heads the form's pane, so the accounts take the full height.
    val isWide = LocalIsWide.current
    val topBar: @Composable () -> Unit = { TopAppBar(title = { Text(stringResource(R.string.accounts_title)) }) }
    Scaffold(
        topBar = { if (!isWide) topBar() },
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
                balanceOf(state, item.id).total?.let {
                    Text(amountsText(listOf(it)), style = MaterialTheme.typography.titleMedium)
                }
            },
            // Under the total, so that many currencies don't squeeze the name.
            below = { item ->
                val details = balanceOf(state, item.id).details
                if (details.isNotEmpty()) {
                    Text(
                        amountsText(details),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.End,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            // The title bar keeps its own margins, so in the pane it reaches out over this padding,
            // and the status bar it would add is consumed.
            sidePaneTop = {
                Box(modifier = Modifier.offset(x = (-16).dp)) { topBar() }
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp, top = if (isWide) 0.dp else 16.dp),
        )
    }
}

/**
 * An account's balance as the list shows it: [total] on the right of its name, and [details], its
 * currencies, in a line under it. Null [total] means the currencies can't be added up yet.
 */
private data class AccountBalance(val total: CurrencyAmount?, val details: List<CurrencyAmount>)

/**
 * The total is the balance converted into the preferred currency, or the balance itself in a single
 * currency. Currencies at zero are left out of the details, which show only when they say more than
 * the total.
 */
private fun balanceOf(state: AccountsUiState, accountId: Long): AccountBalance {
    val amounts = state.balances[accountId].orEmpty()
    val nonZero = amounts.filter { it.amountMinor != 0L }
    val total = state.convertedBalances[accountId]
        ?: amounts.singleOrNull()
        ?: nonZero.singleOrNull()
        // Every currency at zero: the total is zero whatever the rates.
        ?: CurrencyAmount(amounts.firstOrNull()?.currencyCode ?: DEFAULT_CURRENCY_CODE, 0).takeIf { nonZero.isEmpty() }
    return AccountBalance(total, nonZero.takeUnless { it.isEmpty() || it == listOfNotNull(total) }.orEmpty())
}

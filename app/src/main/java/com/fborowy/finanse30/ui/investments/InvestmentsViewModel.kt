package com.fborowy.finanse30.ui.investments

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fborowy.finanse30.domain.model.Account
import com.fborowy.finanse30.domain.money.ConvertedInvestmentSummary
import com.fborowy.finanse30.domain.money.InvestmentSummary
import com.fborowy.finanse30.domain.money.Rates
import com.fborowy.finanse30.domain.money.convertInvestments
import com.fborowy.finanse30.domain.money.summarizeInvestments
import com.fborowy.finanse30.domain.repository.AccountRepository
import com.fborowy.finanse30.domain.repository.CurrencyRepository
import com.fborowy.finanse30.domain.repository.ExchangeRateRepository
import com.fborowy.finanse30.domain.repository.TransferRepository
import com.fborowy.finanse30.domain.usecase.ObserveAccountBalancesUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class InvestmentsUiState(
    val isLoading: Boolean = true,
    val summary: InvestmentSummary = InvestmentSummary(emptyList(), emptyList()),
    /** [summary] in the preferred currency, for the accounts and totals whose rates are known. */
    val converted: ConvertedInvestmentSummary = ConvertedInvestmentSummary(emptyMap(), totals = null),
    val preferredCurrencyCode: String = "",
    /** Every account, for choosing which are investment accounts. */
    val accounts: List<Account> = emptyList(),
    val isChoosingAccounts: Boolean = false,
)

@HiltViewModel
class InvestmentsViewModel @Inject constructor(
    private val accountRepository: AccountRepository,
    transferRepository: TransferRepository,
    observeBalances: ObserveAccountBalancesUseCase,
    currencyRepository: CurrencyRepository,
    exchangeRateRepository: ExchangeRateRepository,
) : ViewModel() {

    private val isChoosingAccounts = MutableStateFlow(false)

    private val conversion = combine(
        exchangeRateRepository.observeRates(),
        currencyRepository.observePreferredCurrencyCode(),
    ) { rates, code -> Rates(rates) to code }

    val uiState: StateFlow<InvestmentsUiState> = combine(
        accountRepository.observeAccounts(),
        transferRepository.observeAllTransfers(),
        observeBalances(),
        isChoosingAccounts,
        conversion,
    ) { accounts, transfers, balances, isChoosing, (rates, preferred) ->
        val today = LocalDate.now()
        InvestmentsUiState(
            isLoading = false,
            summary = summarizeInvestments(accounts, transfers, balances, today),
            converted = convertInvestments(accounts, transfers, balances, today, rates, preferred),
            preferredCurrencyCode = preferred,
            accounts = accounts,
            isChoosingAccounts = isChoosing,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InvestmentsUiState())

    fun startChoosingAccounts() {
        isChoosingAccounts.value = true
    }

    fun stopChoosingAccounts() {
        isChoosingAccounts.value = false
    }

    fun setInvestment(accountId: Long, isInvestment: Boolean) {
        viewModelScope.launch { accountRepository.setInvestment(accountId, isInvestment) }
    }
}

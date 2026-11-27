package com.fborowy.finanse30.ui.investments

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fborowy.finanse30.domain.model.Account
import com.fborowy.finanse30.domain.money.InvestmentSummary
import com.fborowy.finanse30.domain.money.summarizeInvestments
import com.fborowy.finanse30.domain.repository.AccountRepository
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
    /** Every account, for choosing which are investment accounts. */
    val accounts: List<Account> = emptyList(),
    val isChoosingAccounts: Boolean = false,
)

@HiltViewModel
class InvestmentsViewModel @Inject constructor(
    private val accountRepository: AccountRepository,
    transferRepository: TransferRepository,
    observeBalances: ObserveAccountBalancesUseCase,
) : ViewModel() {

    private val isChoosingAccounts = MutableStateFlow(false)

    val uiState: StateFlow<InvestmentsUiState> = combine(
        accountRepository.observeAccounts(),
        transferRepository.observeAllTransfers(),
        observeBalances(),
        isChoosingAccounts,
    ) { accounts, transfers, balances, isChoosing ->
        InvestmentsUiState(
            isLoading = false,
            summary = summarizeInvestments(accounts, transfers, balances, LocalDate.now()),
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

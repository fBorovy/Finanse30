package com.fborowy.finanse30.ui.investments

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fborowy.finanse30.domain.model.Source
import com.fborowy.finanse30.domain.money.InvestmentSummary
import com.fborowy.finanse30.domain.money.SourceBalances
import com.fborowy.finanse30.domain.money.summarizeInvestments
import com.fborowy.finanse30.domain.repository.SourceRepository
import com.fborowy.finanse30.domain.repository.TransferRepository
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
    /** Every source, for choosing which are investment accounts. */
    val sources: List<Source> = emptyList(),
    val isChoosingAccounts: Boolean = false,
)

@HiltViewModel
class InvestmentsViewModel @Inject constructor(
    private val sourceRepository: SourceRepository,
    transferRepository: TransferRepository,
) : ViewModel() {

    private val isChoosingAccounts = MutableStateFlow(false)

    val uiState: StateFlow<InvestmentsUiState> = combine(
        sourceRepository.observeSources(),
        transferRepository.observeAllTransfers(),
        isChoosingAccounts,
    ) { sources, transfers, isChoosing ->
        InvestmentsUiState(
            isLoading = false,
            // Balance entries are shown here once the Konta tab can add them.
            summary = summarizeInvestments(
                sources,
                transfers,
                SourceBalances(emptyList(), emptyList()),
                LocalDate.now(),
            ),
            sources = sources,
            isChoosingAccounts = isChoosing,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InvestmentsUiState())

    fun startChoosingAccounts() {
        isChoosingAccounts.value = true
    }

    fun stopChoosingAccounts() {
        isChoosingAccounts.value = false
    }

    fun setInvestment(sourceId: Long, isInvestment: Boolean) {
        viewModelScope.launch { sourceRepository.setInvestment(sourceId, isInvestment) }
    }
}

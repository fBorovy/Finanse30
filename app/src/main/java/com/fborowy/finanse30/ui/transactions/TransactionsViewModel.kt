package com.fborowy.finanse30.ui.transactions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.repository.TransactionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class TransactionsUiState(
    val isLoading: Boolean = true,
    val transactions: List<Transaction> = emptyList(),
)

@HiltViewModel
class TransactionsViewModel @Inject constructor(
    repository: TransactionRepository,
) : ViewModel() {

    val uiState: StateFlow<TransactionsUiState> = repository.observeTransactions()
        .map { TransactionsUiState(isLoading = false, transactions = it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TransactionsUiState())
}

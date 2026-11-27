package com.fborowy.finanse30.domain.usecase

import com.fborowy.finanse30.domain.money.AccountBalances
import com.fborowy.finanse30.domain.money.movementsOf
import com.fborowy.finanse30.domain.repository.BalanceRepository
import com.fborowy.finanse30.domain.repository.TransactionRepository
import com.fborowy.finanse30.domain.repository.TransferRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** Every account's balances, updated whenever an entry, transaction or transfer changes. */
class ObserveAccountBalancesUseCase @Inject constructor(
    private val balanceRepository: BalanceRepository,
    private val transactionRepository: TransactionRepository,
    private val transferRepository: TransferRepository,
) {
    operator fun invoke(): Flow<AccountBalances> = combine(
        balanceRepository.observeBalanceEntries(),
        transactionRepository.observeAllTransactions(),
        transferRepository.observeAllTransfers(),
    ) { entries, transactions, transfers ->
        AccountBalances(entries, movementsOf(transactions, transfers))
    }
}

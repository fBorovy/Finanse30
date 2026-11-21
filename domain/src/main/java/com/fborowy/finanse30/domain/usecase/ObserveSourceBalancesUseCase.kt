package com.fborowy.finanse30.domain.usecase

import com.fborowy.finanse30.domain.money.SourceBalances
import com.fborowy.finanse30.domain.money.movementsOf
import com.fborowy.finanse30.domain.repository.BalanceRepository
import com.fborowy.finanse30.domain.repository.TransactionRepository
import com.fborowy.finanse30.domain.repository.TransferRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** Every source's balances, updated whenever an entry, transaction or transfer changes. */
class ObserveSourceBalancesUseCase @Inject constructor(
    private val balanceRepository: BalanceRepository,
    private val transactionRepository: TransactionRepository,
    private val transferRepository: TransferRepository,
) {
    operator fun invoke(): Flow<SourceBalances> = combine(
        balanceRepository.observeBalanceEntries(),
        transactionRepository.observeAllTransactions(),
        transferRepository.observeAllTransfers(),
    ) { entries, transactions, transfers ->
        SourceBalances(entries, movementsOf(transactions, transfers))
    }
}

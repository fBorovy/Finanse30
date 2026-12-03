package com.fborowy.finanse30.ui.charts

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Asks the Charts tab, from another screen, to show one account's balance. The tab keeps its own
 * state between visits, so it takes the request whether it's open already or not.
 */
@Singleton
class ChartRequests @Inject constructor() {
    private val balanceAccountId = MutableStateFlow<Long?>(null)

    /** The account whose balance the Charts tab should show next, until it takes the request. */
    val pendingBalanceAccountId: StateFlow<Long?> = balanceAccountId.asStateFlow()

    fun showBalanceOf(accountId: Long) {
        balanceAccountId.value = accountId
    }

    fun taken() {
        balanceAccountId.value = null
    }
}

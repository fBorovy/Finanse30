package com.fborowy.finanse30.domain.list

import com.fborowy.finanse30.domain.model.Transaction

/** The transactions from the account with [accountId], which are also the ones the totals count. All of them when it's null. */
fun List<Transaction>.fromAccount(accountId: Long?): List<Transaction> =
    if (accountId == null) this else filter { it.accountId == accountId }

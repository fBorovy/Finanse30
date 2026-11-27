package com.fborowy.finanse30.domain.list

import com.fborowy.finanse30.domain.model.Transaction

/** The transactions in [currencyCode], which are also the ones the totals count. All of them when it's null. */
fun List<Transaction>.inCurrency(currencyCode: String?): List<Transaction> =
    if (currencyCode == null) this else filter { it.currencyCode == currencyCode }

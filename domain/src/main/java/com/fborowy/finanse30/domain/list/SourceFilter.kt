package com.fborowy.finanse30.domain.list

import com.fborowy.finanse30.domain.model.Transaction

/** The transactions from the source with [sourceId], which are also the ones the totals count. All of them when it's null. */
fun List<Transaction>.fromSource(sourceId: Long?): List<Transaction> =
    if (sourceId == null) this else filter { it.sourceId == sourceId }

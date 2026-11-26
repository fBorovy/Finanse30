package com.fborowy.finanse30.domain.list

import com.fborowy.finanse30.domain.model.Transaction

/**
 * The transactions in one of the categories in [categoryIds], which are also the ones the totals
 * count. All of them when none is picked.
 */
fun List<Transaction>.inCategories(categoryIds: Set<Long>): List<Transaction> =
    if (categoryIds.isEmpty()) this else filter { it.categoryId in categoryIds }

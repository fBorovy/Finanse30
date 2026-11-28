package com.fborowy.finanse30.domain.model

import java.math.BigDecimal
import java.time.LocalDate

/**
 * How many złoty one unit of [currencyCode] was worth in the NBP (Polish central bank) table
 * published on [date].
 */
data class ExchangeRate(val currencyCode: String, val date: LocalDate, val plnPerUnit: BigDecimal)

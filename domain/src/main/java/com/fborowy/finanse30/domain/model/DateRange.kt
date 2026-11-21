package com.fborowy.finanse30.domain.model

import java.time.LocalDate
import java.time.YearMonth

/** The days from [from] to [to], both included. */
data class DateRange(val from: LocalDate, val to: LocalDate) {
    init {
        require(!from.isAfter(to)) { "Range starts after it ends: $from to $to" }
    }

    operator fun contains(date: LocalDate): Boolean = !date.isBefore(from) && !date.isAfter(to)

    companion object {
        fun month(month: YearMonth): DateRange = DateRange(month.atDay(1), month.atEndOfMonth())
    }
}

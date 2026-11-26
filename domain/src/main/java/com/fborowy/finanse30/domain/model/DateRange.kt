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
        /** Every date the app can hold, for when the whole history is wanted. */
        val EVERY_DAY = DateRange(LocalDate.of(1, 1, 1), LocalDate.of(9999, 12, 31))

        fun month(month: YearMonth): DateRange = DateRange(month.atDay(1), month.atEndOfMonth())

        fun year(year: Int): DateRange = DateRange(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31))
    }
}

package com.fborowy.finanse30.domain.model

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class DateRangeTest {

    @Test
    fun `a month covers its first to its last day`() {
        assertEquals(
            DateRange(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30)),
            DateRange.month(YearMonth.of(2026, 11)),
        )
    }

    @Test
    fun `a range contains both of its end days and nothing outside`() {
        val november = DateRange.month(YearMonth.of(2026, 11))

        assertEquals(true, LocalDate.of(2026, 11, 1) in november)
        assertEquals(true, LocalDate.of(2026, 11, 30) in november)
        assertEquals(false, LocalDate.of(2026, 10, 31) in november)
        assertEquals(false, LocalDate.of(2026, 12, 1) in november)
    }

    @Test
    fun `a year covers 1 January to 31 December`() {
        assertEquals(DateRange(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)), DateRange.year(2026))
    }

    @Test
    fun `february in a leap year ends on the 29th`() {
        assertEquals(LocalDate.of(2028, 2, 29), DateRange.month(YearMonth.of(2028, 2)).to)
    }

    @Test
    fun `december ends on the 31st of the same year`() {
        assertEquals(LocalDate.of(2026, 12, 31), DateRange.month(YearMonth.of(2026, 12)).to)
    }

    @Test
    fun `a single day is a valid range`() {
        val day = LocalDate.of(2026, 11, 14)
        assertEquals(day, DateRange(day, day).from)
    }

    @Test
    fun `a range cannot end before it starts`() {
        assertThrows(IllegalArgumentException::class.java) {
            DateRange(LocalDate.of(2026, 11, 2), LocalDate.of(2026, 11, 1))
        }
    }
}

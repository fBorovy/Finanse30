package com.fborowy.finanse30.domain.chart

import com.fborowy.finanse30.domain.model.DateRange
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpendingChartsTest {

    private fun day(month: Int, day: Int) = LocalDate.of(2026, month, day)

    private fun totals(income: Long, expense: Long) = StepTotals(DateRange(day(11, 1), day(11, 30)), income, expense)

    // Savings

    @Test
    fun `what was saved is income less expenses, below zero when more went out`() {
        assertEquals(300, totals(1000, 700).savedMinor)
        assertEquals(-200, totals(500, 700).savedMinor)
    }

    @Test
    fun `the savings rate is the share of all income not spent, rounded half up`() {
        // 4 000 zł came in and 3 270 zł went out over two months: 730 zł is 18,25%.
        assertEquals(18, savingsRate(listOf(totals(250000, 200000), totals(150000, 127000))))
        // 1 zł of 8 zł is 12,5%, which rounds up.
        assertEquals(13, savingsRate(listOf(totals(800, 700))))
    }

    @Test
    fun `the savings rate is negative when more was spent than came in`() {
        assertEquals(-50, savingsRate(listOf(totals(1000, 1500))))
    }

    @Test
    fun `there is no savings rate without income`() {
        assertNull(savingsRate(listOf(totals(0, 1500))))
        assertNull(savingsRate(emptyList()))
    }
}

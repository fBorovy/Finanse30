package com.fborowy.finanse30.domain.chart

import com.fborowy.finanse30.domain.model.DateRange
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.money.Refunds
import java.time.LocalDate
import java.time.YearMonth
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
        // PLN 4,000 came in and PLN 3,270 went out over two months: PLN 730 is 18.25%.
        assertEquals(18, savingsRate(listOf(totals(250000, 200000), totals(150000, 127000))))
        // PLN 1 of PLN 8 is 12.5%, which rounds up.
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

    // Spending pace

    @Test
    fun `this month adds up day by day to today, leaving out incomes and other currencies`() {
        val pace = spendingPace(
            listOf(
                expense(1, 1000, day(11, 2)),
                expense(2, 500, day(11, 2)),
                expense(3, 300, day(11, 4)),
                income(4, 9999, day(11, 3)),
                expense(5, 777, day(11, 3), currency = "EUR"),
                expense(6, 888, day(10, 30)),
            ),
            Refunds.NONE,
            "PLN",
            today = day(11, 4),
            comparedFrom = null,
        )

        assertEquals(SpendingPace(listOf(0, 1500, 1500, 1800), emptyList(), monthsCompared = 0), pace)
    }

    @Test
    fun `a usual month is the average of the earlier months, each added up day by day`() {
        val pace = spendingPace(
            listOf(expense(1, 1000, day(9, 1)), expense(2, 2001, day(10, 2)), expense(3, 400, day(11, 1))),
            Refunds.NONE,
            "PLN",
            today = day(11, 2),
            comparedFrom = YearMonth.of(2026, 9),
        )

        // September has 1,000 from the 1st; October 0 on the 1st and 2,001 from the 2nd. The average
        // on the 2nd is 1,500.5 grosz, rounded half up.
        assertEquals(listOf(400L, 400L), pace.thisMonthMinor)
        assertEquals(2, pace.monthsCompared)
        assertEquals(30, pace.usualMinor.size)
        assertEquals(listOf(500L, 1501L, 1501L), pace.usualMinor.take(3))
    }

    @Test
    fun `an earlier month shorter than this one keeps its last total on the days it lacks`() {
        // November has 30 days; December 31, so its last day takes November's total on the 30th.
        val pace = spendingPace(
            listOf(expense(1, 1000, day(11, 30))),
            Refunds.NONE,
            "PLN",
            today = day(12, 1),
            comparedFrom = YearMonth.of(2026, 11),
        )

        assertEquals(31, pace.usualMinor.size)
        // The 29th, 30th and 31st.
        assertEquals(listOf(0L, 1000L, 1000L), pace.usualMinor.subList(28, 31))
    }

    @Test
    fun `nothing is compared when comparing would start this month`() {
        val pace = spendingPace(emptyList(), Refunds.NONE, "PLN", today = day(11, 2), comparedFrom = YearMonth.of(2026, 11))

        assertEquals(SpendingPace(listOf(0, 0), emptyList(), monthsCompared = 0), pace)
    }

    // Compared with the previous period

    @Test
    fun `a period starting on the 1st is compared with as many months before, to the same day`() {
        // Six months to 1 December, as "6 mo." shows on that day.
        assertEquals(
            DateRange(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 6, 1)),
            previousRange(DateRange(day(7, 1), day(12, 1))),
        )
        // One month to its last day, into a shorter month.
        assertEquals(DateRange(day(2, 1), day(2, 28)), previousRange(DateRange(day(3, 1), day(3, 31))))
    }

    @Test
    fun `any other period is compared with as many days just before it`() {
        assertEquals(DateRange(day(11, 1), day(11, 10)), previousRange(DateRange(day(11, 11), day(11, 20))))
    }

    @Test
    fun `categories are compared with the period before, largest change first, unchanged ones left out`() {
        val changes = categoryChanges(
            listOf(
                expense(1, 1000, day(11, 5), category = 1),
                expense(2, 4000, day(10, 5), category = 1),
                expense(3, 500, day(11, 6), category = 2),
                expense(4, 700, day(10, 6), category = 3),
                expense(5, 300, day(11, 7), category = 3),
                expense(6, 400, day(11, 7), category = 3),
                expense(7, 900, day(9, 30), category = 2),
                income(8, 5000, day(11, 1)),
            ),
            TransactionType.EXPENSE,
            Refunds.NONE,
            "PLN",
            DateRange(day(11, 1), day(11, 30)),
        )

        assertEquals(
            listOf(
                CategoryChange(1, "Category 1", nowMinor = 1000, beforeMinor = 4000),
                CategoryChange(2, "Category 2", nowMinor = 500, beforeMinor = 0),
            ),
            changes,
        )
        assertEquals(-3000, changes[0].changeMinor)
    }

    // Biggest expenses

    @Test
    fun `the biggest expenses in the range come first, equal ones newest first, up to the count`() {
        val big = expense(1, 9000, day(11, 3))
        val olderTie = expense(2, 5000, day(11, 1))
        val newerTie = expense(3, 5000, day(11, 9))
        val small = expense(4, 100, day(11, 2))
        val outside = expense(5, 99999, day(10, 31))
        val incomeRow = income(6, 99999, day(11, 4))
        val foreign = expense(7, 99999, day(11, 4), currency = "EUR")

        val result = largestExpenses(
            listOf(big, olderTie, newerTie, small, outside, incomeRow, foreign),
            Refunds.NONE,
            "PLN",
            DateRange(day(11, 1), day(11, 30)),
            count = 3,
        )

        assertEquals(listOf(LargeExpense(big, 9000), LargeExpense(newerTie, 5000), LargeExpense(olderTie, 5000)), result)
    }

    // Groups

    @Test
    fun `a group counts its transactions in the range, expenses less incomes, most spent first`() {
        val result = groupTotals(
            listOf(
                // A trip from 30 October to 2 November, with PLN 100 back on the way: only its
                // November part counts.
                expense(1, 30000, day(10, 30), group = 1),
                expense(2, 20000, day(11, 2), group = 1),
                transaction(3, TransactionType.INCOME, 10000, day(11, 2), group = 1),
                // Renovation in November.
                expense(4, 50000, day(11, 10), group = 2),
                // A group only before the range.
                expense(5, 99999, day(10, 1), group = 3),
                // Not in a group.
                expense(6, 99999, day(11, 5)),
            ),
            Refunds.NONE,
            "PLN",
            DateRange(day(11, 1), day(11, 30)),
        )

        assertEquals(
            listOf(GroupTotal(2, "Group 2", 50000, transactionCount = 1), GroupTotal(1, "Group 1", 10000, transactionCount = 2)),
            result,
        )
    }

    private fun expense(id: Long, amount: Long, date: LocalDate, currency: String = "PLN", category: Long = 1, group: Long? = null) =
        transaction(id, TransactionType.EXPENSE, amount, date, currency, category, group)

    private fun income(id: Long, amount: Long, date: LocalDate) = transaction(id, TransactionType.INCOME, amount, date)

    private fun transaction(
        id: Long,
        type: TransactionType,
        amount: Long,
        date: LocalDate,
        currency: String = "PLN",
        category: Long = 1,
        group: Long? = null,
    ) = Transaction(
        id = id,
        title = "Transaction $id",
        type = type,
        amountMinor = amount,
        currencyCode = currency,
        date = date,
        accountId = 1,
        accountName = "Account",
        categoryId = category,
        categoryName = "Category $category",
        groupId = group,
        groupName = group?.let { "Group $it" },
    )
}

package com.fborowy.finanse30.domain.chart

import com.fborowy.finanse30.domain.model.BalanceEntry
import com.fborowy.finanse30.domain.model.DateRange
import com.fborowy.finanse30.domain.model.RefundLink
import com.fborowy.finanse30.domain.model.Source
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.model.Transfer
import com.fborowy.finanse30.domain.money.Refunds
import com.fborowy.finanse30.domain.money.SourceBalances
import com.fborowy.finanse30.domain.money.movementsOf
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class ChartsTest {

    private fun day(month: Int, day: Int) = LocalDate.of(2026, month, day)

    private fun range(from: LocalDate, to: LocalDate) = DateRange(from, to)

    // stepsOf

    @Test
    fun `days are one step each`() {
        assertEquals(
            listOf(range(day(11, 1), day(11, 1)), range(day(11, 2), day(11, 2)), range(day(11, 3), day(11, 3))),
            stepsOf(range(day(11, 1), day(11, 3)), ChartStep.DAY),
        )
    }

    @Test
    fun `weeks run Monday to Sunday and are cut to the range`() {
        // 2026-11-04 is a Wednesday; 2026-11-08 a Sunday.
        assertEquals(
            listOf(range(day(11, 4), day(11, 8)), range(day(11, 9), day(11, 15)), range(day(11, 16), day(11, 18))),
            stepsOf(range(day(11, 4), day(11, 18)), ChartStep.WEEK),
        )
    }

    @Test
    fun `months end on their last day, except the unfinished one`() {
        assertEquals(
            listOf(range(day(9, 15), day(9, 30)), range(day(10, 1), day(10, 31)), range(day(11, 1), day(11, 26))),
            stepsOf(range(day(9, 15), day(11, 26)), ChartStep.MONTH),
        )
    }

    // incomeAndExpenses

    @Test
    fun `totals per step leave out other currencies`() {
        val steps = stepsOf(range(day(10, 1), day(11, 30)), ChartStep.MONTH)
        val result = incomeAndExpenses(
            listOf(
                transaction(1, TransactionType.EXPENSE, 1000, day(10, 5)),
                transaction(2, TransactionType.EXPENSE, 500, day(10, 20)),
                transaction(3, TransactionType.INCOME, 9000, day(11, 1)),
                transaction(4, TransactionType.EXPENSE, 700, day(11, 2), currency = "EUR"),
            ),
            Refunds.NONE,
            "PLN",
            steps,
        )

        assertEquals(listOf(StepTotals(steps[0], 0, 1500), StepTotals(steps[1], 9000, 0)), result)
    }

    @Test
    fun `refunds lower the expense's step and leave only the rest of the income`() {
        // 200 zł spent in October, 250 zł back in November: October counts 0, November +50.
        val steps = stepsOf(range(day(10, 1), day(11, 30)), ChartStep.MONTH)
        val result = incomeAndExpenses(
            listOf(
                transaction(1, TransactionType.EXPENSE, 20000, day(10, 5)),
                transaction(2, TransactionType.INCOME, 25000, day(11, 3)),
            ),
            Refunds(listOf(RefundLink(incomeId = 2, expenseId = 1, amountMinor = 20000))),
            "PLN",
            steps,
        )

        assertEquals(listOf(StepTotals(steps[0], 0, 0), StepTotals(steps[1], 5000, 0)), result)
    }

    // spendingByCategory

    @Test
    fun `categories are largest first, without incomes, other currencies or other days`() {
        val result = spendingByCategory(
            listOf(
                transaction(1, TransactionType.EXPENSE, 1000, day(11, 5), category = 1),
                transaction(2, TransactionType.EXPENSE, 3000, day(11, 6), category = 2),
                transaction(3, TransactionType.EXPENSE, 500, day(11, 7), category = 1),
                transaction(4, TransactionType.INCOME, 9000, day(11, 7), category = 3),
                transaction(5, TransactionType.EXPENSE, 9000, day(11, 7), category = 1, currency = "EUR"),
                transaction(6, TransactionType.EXPENSE, 9000, day(10, 31), category = 1),
            ),
            Refunds.NONE,
            "PLN",
            range(day(11, 1), day(11, 30)),
        )

        assertEquals(listOf(CategorySpending(2, "Kategoria 2", 3000), CategorySpending(1, "Kategoria 1", 1500)), result)
    }

    @Test
    fun `a category fully paid back is left out`() {
        val result = spendingByCategory(
            listOf(
                transaction(1, TransactionType.EXPENSE, 1000, day(11, 5), category = 1),
                transaction(2, TransactionType.INCOME, 1000, day(11, 6), category = 3),
            ),
            Refunds(listOf(RefundLink(incomeId = 2, expenseId = 1, amountMinor = 1000))),
            "PLN",
            range(day(11, 1), day(11, 30)),
        )

        assertEquals(emptyList<CategorySpending>(), result)
    }

    @Test
    fun `categories past the limit are added up as other`() {
        val transactions = (1L..5L).map { transaction(it, TransactionType.EXPENSE, it * 100, day(11, 5), category = it) }

        val result = spendingByCategory(transactions, Refunds.NONE, "PLN", range(day(11, 1), day(11, 30)), maxCategories = 3)

        assertEquals(
            listOf(
                CategorySpending(5, "Kategoria 5", 500),
                CategorySpending(4, "Kategoria 4", 400),
                CategorySpending(3, "Kategoria 3", 300),
                CategorySpending(null, null, 300),
            ),
            result,
        )
    }

    @Test
    fun `one category past the limit keeps its name`() {
        val transactions = (1L..4L).map { transaction(it, TransactionType.EXPENSE, it * 100, day(11, 5), category = it) }

        val result = spendingByCategory(transactions, Refunds.NONE, "PLN", range(day(11, 1), day(11, 30)), maxCategories = 3)

        assertEquals(4, result.size)
        assertEquals(CategorySpending(1, "Kategoria 1", 100), result.last())
    }

    // balanceSeries

    private val bank = Source(1, "ING", isInvestment = false)
    private val cash = Source(2, "Gotówka", isInvestment = false)
    private val xtb = Source(3, "XTB", isInvestment = true)
    private val ike = Source(4, "IKE", isInvestment = true)

    @Test
    fun `balance at each step's end adds up the sources, counting those without an entry from zero`() {
        val steps = stepsOf(range(day(11, 1), day(11, 3)), ChartStep.DAY)
        val balances = SourceBalances(
            entries = listOf(entry(bank.id, 10000, day(10, 31)), entry(cash.id, 2000, day(11, 3))),
            movements = movementsOf(
                listOf(
                    transaction(1, TransactionType.EXPENSE, 1000, day(11, 2), source = bank.id),
                    transaction(2, TransactionType.EXPENSE, 500, day(11, 2), source = cash.id),
                    transaction(3, TransactionType.EXPENSE, 500, day(11, 2), source = xtb.id),
                ),
                emptyList(),
            ),
        )

        val result = balanceSeries(balances, listOf(bank.id, cash.id, xtb.id, ike.id), "PLN", steps)

        // XTB has no entry, so its 5 zł expense counts from 0.
        assertEquals(BalanceSeries(listOf(12500, 10500, 10500)), result)
    }

    @Test
    fun `no line without any balance in the currency`() {
        val balances = SourceBalances(listOf(entry(bank.id, 10000, day(10, 31))), emptyList())

        val result = balanceSeries(balances, listOf(bank.id), "EUR", stepsOf(range(day(11, 1), day(11, 3)), ChartStep.DAY))

        assertEquals(BalanceSeries(emptyList()), result)
    }

    // investmentSeries

    @Test
    fun `value and net money put in, only for accounts with a value`() {
        val steps = stepsOf(range(day(11, 1), day(11, 3)), ChartStep.DAY)
        val transfers = listOf(
            transfer(1, bank, xtb, 10000, day(11, 1)),
            transfer(2, bank, xtb, 5000, day(11, 3)),
            transfer(3, bank, ike, 7000, day(11, 2)),
        )
        val balances = SourceBalances(listOf(entry(xtb.id, 11000, day(11, 2))), movementsOf(emptyList(), transfers))

        val result = investmentSeries(listOf(bank, xtb, ike), transfers, balances, "PLN", steps)

        assertEquals(InvestmentSeries(listOf(11000, 11000, 16000), listOf(10000, 10000, 15000), accountsWithoutValue = 1), result)
    }

    @Test
    fun `a move between two investment accounts with a value doesn't change the net money`() {
        val steps = stepsOf(range(day(11, 1), day(11, 2)), ChartStep.DAY)
        val transfers = listOf(transfer(1, bank, xtb, 10000, day(11, 1)), transfer(2, xtb, ike, 4000, day(11, 2)))
        val balances = SourceBalances(
            listOf(entry(xtb.id, 0, day(10, 31)), entry(ike.id, 0, day(10, 31))),
            movementsOf(emptyList(), transfers),
        )

        val result = investmentSeries(listOf(bank, xtb, ike), transfers, balances, "PLN", steps)

        assertEquals(listOf(10000L, 10000L), result.contributionsMinor)
        assertEquals(listOf(10000L, 10000L), result.valuesMinor)
    }

    @Test
    fun `one account can be picked, and an ordinary account has no investment line`() {
        val steps = stepsOf(range(day(11, 1), day(11, 1)), ChartStep.DAY)
        val transfers = listOf(transfer(1, bank, xtb, 10000, day(11, 1)), transfer(2, bank, ike, 4000, day(11, 1)))
        val balances = SourceBalances(
            listOf(entry(bank.id, 0, day(11, 1)), entry(xtb.id, 0, day(10, 31)), entry(ike.id, 0, day(10, 31))),
            movementsOf(emptyList(), transfers),
        )

        assertEquals(
            InvestmentSeries(listOf(4000), listOf(4000), 0),
            investmentSeries(listOf(bank, xtb, ike), transfers, balances, "PLN", steps, sourceId = ike.id),
        )
        assertEquals(
            InvestmentSeries(emptyList(), emptyList(), 0),
            investmentSeries(listOf(bank, xtb, ike), transfers, balances, "PLN", steps, sourceId = bank.id),
        )
    }

    private fun transaction(
        id: Long,
        type: TransactionType,
        amount: Long,
        date: LocalDate,
        currency: String = "PLN",
        category: Long = 1,
        source: Long = 1,
    ) = Transaction(
        id = id,
        title = "Transakcja $id",
        type = type,
        amountMinor = amount,
        currencyCode = currency,
        date = date,
        sourceId = source,
        sourceName = "Konto $source",
        categoryId = category,
        categoryName = "Kategoria $category",
        groupId = null,
        groupName = null,
    )

    private fun entry(sourceId: Long, amount: Long, date: LocalDate) =
        BalanceEntry(id = sourceId * 100 + date.dayOfMonth, sourceId = sourceId, date = date, amountMinor = amount, currencyCode = "PLN")

    private fun transfer(id: Long, from: Source, to: Source, amount: Long, date: LocalDate) = Transfer(
        id = id,
        title = null,
        date = date,
        fromSourceId = from.id,
        fromSourceName = from.name,
        sentAmountMinor = amount,
        sentCurrencyCode = "PLN",
        toSourceId = to.id,
        toSourceName = to.name,
        receivedAmountMinor = amount,
        receivedCurrencyCode = "PLN",
    )
}

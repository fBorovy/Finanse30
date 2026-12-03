package com.fborowy.finanse30.domain.chart

import com.fborowy.finanse30.domain.model.BalanceEntry
import com.fborowy.finanse30.domain.model.DateRange
import com.fborowy.finanse30.domain.model.RefundLink
import com.fborowy.finanse30.domain.model.Account
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.model.Transfer
import com.fborowy.finanse30.domain.model.ExchangeRate
import com.fborowy.finanse30.domain.money.Rates
import com.fborowy.finanse30.domain.money.Refunds
import com.fborowy.finanse30.domain.money.AccountBalances
import com.fborowy.finanse30.domain.money.movementsOf
import java.math.BigDecimal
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
        // PLN 200 spent in October, PLN 250 back in November: October counts 0, November +50.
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

    // totalsByCategory

    @Test
    fun `categories are largest first, without incomes, other currencies or other days`() {
        val result = totalsByCategory(
            listOf(
                transaction(1, TransactionType.EXPENSE, 1000, day(11, 5), category = 1),
                transaction(2, TransactionType.EXPENSE, 3000, day(11, 6), category = 2),
                transaction(3, TransactionType.EXPENSE, 500, day(11, 7), category = 1),
                transaction(4, TransactionType.INCOME, 9000, day(11, 7), category = 3),
                transaction(5, TransactionType.EXPENSE, 9000, day(11, 7), category = 1, currency = "EUR"),
                transaction(6, TransactionType.EXPENSE, 9000, day(10, 31), category = 1),
            ),
            TransactionType.EXPENSE,
            Refunds.NONE,
            "PLN",
            range(day(11, 1), day(11, 30)),
        )

        assertEquals(listOf(CategoryTotal(2, "Kategoria 2", 3000), CategoryTotal(1, "Kategoria 1", 1500)), result)
    }

    @Test
    fun `a category fully paid back is left out`() {
        val result = totalsByCategory(
            listOf(
                transaction(1, TransactionType.EXPENSE, 1000, day(11, 5), category = 1),
                transaction(2, TransactionType.INCOME, 1000, day(11, 6), category = 3),
            ),
            TransactionType.EXPENSE,
            Refunds(listOf(RefundLink(incomeId = 2, expenseId = 1, amountMinor = 1000))),
            "PLN",
            range(day(11, 1), day(11, 30)),
        )

        assertEquals(emptyList<CategoryTotal>(), result)
    }

    @Test
    fun `incomes per category count only what didn't pay back an expense`() {
        val result = totalsByCategory(
            listOf(
                transaction(1, TransactionType.EXPENSE, 1000, day(11, 5), category = 1),
                transaction(2, TransactionType.INCOME, 5000, day(11, 6), category = 3),
                transaction(3, TransactionType.INCOME, 2000, day(11, 7), category = 4),
                transaction(4, TransactionType.INCOME, 1500, day(11, 8), category = 4),
            ),
            TransactionType.INCOME,
            Refunds(listOf(RefundLink(incomeId = 2, expenseId = 1, amountMinor = 1000))),
            "PLN",
            range(day(11, 1), day(11, 30)),
        )

        // PLN 50 came in under category 3, but PLN 10 of it paid back the expense.
        assertEquals(listOf(CategoryTotal(3, "Kategoria 3", 4000), CategoryTotal(4, "Kategoria 4", 3500)), result)
    }

    @Test
    fun `every category is listed, however many there are`() {
        val transactions = (1L..12L).map { transaction(it, TransactionType.EXPENSE, it * 100, day(11, 5), category = it) }

        val result = totalsByCategory(transactions, TransactionType.EXPENSE, Refunds.NONE, "PLN", range(day(11, 1), day(11, 30)))

        assertEquals((12L downTo 1L).toList(), result.map { it.categoryId })
    }

    @Test
    fun `categories with the same amount go by name`() {
        val transactions = listOf(
            transaction(1, TransactionType.EXPENSE, 100, day(11, 5), category = 2),
            transaction(2, TransactionType.EXPENSE, 100, day(11, 5), category = 1),
        )

        val result = totalsByCategory(transactions, TransactionType.EXPENSE, Refunds.NONE, "PLN", range(day(11, 1), day(11, 30)))

        assertEquals(listOf("Kategoria 1", "Kategoria 2"), result.map { it.name })
    }

    // balanceSeries

    private val bank = Account(1, "ING", isInvestment = false)
    private val cash = Account(2, "Gotówka", isInvestment = false)
    private val xtb = Account(3, "XTB", isInvestment = true)
    private val ike = Account(4, "IKE", isInvestment = true)

    @Test
    fun `balance at each step's end adds up the accounts, counting those without an entry from zero`() {
        val steps = stepsOf(range(day(11, 1), day(11, 3)), ChartStep.DAY)
        val balances = AccountBalances(
            entries = listOf(entry(bank.id, 10000, day(10, 31)), entry(cash.id, 2000, day(11, 3))),
            movements = movementsOf(
                listOf(
                    transaction(1, TransactionType.EXPENSE, 1000, day(11, 2), account = bank.id),
                    transaction(2, TransactionType.EXPENSE, 500, day(11, 2), account = cash.id),
                    transaction(3, TransactionType.EXPENSE, 500, day(11, 2), account = xtb.id),
                ),
                emptyList(),
            ),
        )

        val result = balanceSeries(balances, listOf(bank.id, cash.id, xtb.id, ike.id), "PLN", steps)

        // XTB has no entry, so its PLN 5 expense counts from 0.
        assertEquals(BalanceSeries(listOf(12500, 10500, 10500)), result)
    }

    @Test
    fun `no line without any balance in the currency`() {
        val balances = AccountBalances(listOf(entry(bank.id, 10000, day(10, 31))), emptyList())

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
        val balances = AccountBalances(listOf(entry(xtb.id, 11000, day(11, 2))), movementsOf(emptyList(), transfers))

        val result = investmentSeries(listOf(bank, xtb, ike), transfers, balances, "PLN", steps)

        assertEquals(InvestmentSeries(listOf(11000, 11000, 16000), listOf(10000, 10000, 15000), accountsWithoutValue = 1), result)
    }

    @Test
    fun `a move between two investment accounts with a value doesn't change the net money`() {
        val steps = stepsOf(range(day(11, 1), day(11, 2)), ChartStep.DAY)
        val transfers = listOf(transfer(1, bank, xtb, 10000, day(11, 1)), transfer(2, xtb, ike, 4000, day(11, 2)))
        val balances = AccountBalances(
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
        val balances = AccountBalances(
            listOf(entry(bank.id, 0, day(11, 1)), entry(xtb.id, 0, day(10, 31)), entry(ike.id, 0, day(10, 31))),
            movementsOf(emptyList(), transfers),
        )

        assertEquals(
            InvestmentSeries(listOf(4000), listOf(4000), 0),
            investmentSeries(listOf(bank, xtb, ike), transfers, balances, "PLN", steps, accountId = ike.id),
        )
        assertEquals(
            InvestmentSeries(emptyList(), emptyList(), 0),
            investmentSeries(listOf(bank, xtb, ike), transfers, balances, "PLN", steps, accountId = bank.id),
        )
    }

    // Converted: the euro is PLN 4.00 up to 2 November's table and PLN 5.00 from it.

    private val rates = Rates(
        listOf(
            ExchangeRate("EUR", day(10, 31), BigDecimal("4.00")),
            ExchangeRate("EUR", day(11, 2), BigDecimal("5.00")),
        ),
    )

    @Test
    fun `with rates, totals per step count every currency at its day's rate, and leave out those without one`() {
        val steps = stepsOf(range(day(11, 1), day(11, 3)), ChartStep.DAY)
        val result = incomeAndExpenses(
            listOf(
                transaction(1, TransactionType.EXPENSE, 1000, day(11, 1)),
                transaction(2, TransactionType.EXPENSE, 100, day(11, 1), currency = "EUR"),
                transaction(3, TransactionType.EXPENSE, 100, day(11, 3), currency = "EUR"),
                transaction(4, TransactionType.EXPENSE, 100, day(11, 3), currency = "GBP"),
            ),
            Refunds.NONE,
            "PLN",
            steps,
            rates,
        )

        assertEquals(
            listOf(StepTotals(steps[0], 0, 1400), StepTotals(steps[1], 0, 0), StepTotals(steps[2], 0, 500)),
            result,
        )
    }

    @Test
    fun `with rates, categories add up every currency`() {
        val result = totalsByCategory(
            listOf(
                transaction(1, TransactionType.EXPENSE, 300, day(11, 3), category = 1),
                transaction(2, TransactionType.EXPENSE, 100, day(11, 3), currency = "EUR", category = 2),
                transaction(3, TransactionType.EXPENSE, 100, day(11, 3), currency = "EUR", category = 1),
            ),
            TransactionType.EXPENSE,
            Refunds.NONE,
            "PLN",
            range(day(11, 1), day(11, 30)),
            rates,
        )

        assertEquals(listOf(CategoryTotal(1, "Kategoria 1", 800), CategoryTotal(2, "Kategoria 2", 500)), result)
    }

    @Test
    fun `with rates, a balance in another currency counts at the rate of each step's end`() {
        val steps = stepsOf(range(day(11, 1), day(11, 2)), ChartStep.DAY)
        val balances = AccountBalances(
            listOf(entry(bank.id, 10000, day(10, 31)), entry(bank.id, 100, day(10, 31), currency = "EUR")),
            emptyList(),
        )

        // 1 EUR is PLN 4 at the end of 1 November and PLN 5 at the end of the 2nd.
        assertEquals(BalanceSeries(listOf(10400, 10500)), balanceSeries(balances, listOf(bank.id), "PLN", steps, rates))
        assertEquals(BalanceSeries(listOf(10000, 10000)), balanceSeries(balances, listOf(bank.id), "PLN", steps))
    }

    @Test
    fun `with rates, euro put in shows as a gain when the euro rises`() {
        val steps = stepsOf(range(day(11, 1), day(11, 2)), ChartStep.DAY)
        val transfers = listOf(transfer(1, bank, xtb, 40000, day(11, 1), received = 10000, receivedCurrency = "EUR"))
        val balances = AccountBalances(listOf(entry(xtb.id, 10000, day(11, 1), currency = "EUR")), movementsOf(emptyList(), transfers))

        val result = investmentSeries(listOf(bank, xtb), transfers, balances, "PLN", steps, rates = rates)

        // 100 EUR went in as PLN 400 and is worth PLN 500 once the euro is PLN 5.
        assertEquals(InvestmentSeries(listOf(40000, 50000), listOf(40000, 40000), accountsWithoutValue = 0), result)
    }

    private fun transaction(
        id: Long,
        type: TransactionType,
        amount: Long,
        date: LocalDate,
        currency: String = "PLN",
        category: Long = 1,
        account: Long = 1,
    ) = Transaction(
        id = id,
        title = "Transakcja $id",
        type = type,
        amountMinor = amount,
        currencyCode = currency,
        date = date,
        accountId = account,
        accountName = "Konto $account",
        categoryId = category,
        categoryName = "Kategoria $category",
        groupId = null,
        groupName = null,
    )

    private fun entry(accountId: Long, amount: Long, date: LocalDate, currency: String = "PLN") =
        BalanceEntry(id = accountId * 100 + date.dayOfMonth, accountId = accountId, date = date, amountMinor = amount, currencyCode = currency)

    private fun transfer(
        id: Long,
        from: Account,
        to: Account,
        amount: Long,
        date: LocalDate,
        received: Long = amount,
        receivedCurrency: String = "PLN",
    ) = Transfer(
        id = id,
        title = null,
        date = date,
        fromAccountId = from.id,
        fromAccountName = from.name,
        sentAmountMinor = amount,
        sentCurrencyCode = "PLN",
        toAccountId = to.id,
        toAccountName = to.name,
        receivedAmountMinor = received,
        receivedCurrencyCode = receivedCurrency,
    )
}

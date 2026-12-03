package com.fborowy.finanse30.domain.usecase

import com.fborowy.finanse30.domain.model.Category
import com.fborowy.finanse30.domain.model.DateRange
import com.fborowy.finanse30.domain.model.ExchangeRate
import com.fborowy.finanse30.domain.money.RateRequest
import com.fborowy.finanse30.domain.model.RefundConversion
import com.fborowy.finanse30.domain.model.RefundLink
import com.fborowy.finanse30.domain.model.Account
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionInput
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.money.CoverDraft
import com.fborowy.finanse30.domain.money.CoverProblem
import com.fborowy.finanse30.domain.money.CoverProblems
import com.fborowy.finanse30.domain.money.checkCovers
import com.fborowy.finanse30.domain.money.Rates
import com.fborowy.finanse30.domain.money.RefundDraft
import com.fborowy.finanse30.domain.money.RefundProblem
import com.fborowy.finanse30.domain.money.RefundProblems
import com.fborowy.finanse30.domain.money.checkRefunds
import com.fborowy.finanse30.domain.repository.ExchangeRateRepository
import com.fborowy.finanse30.domain.repository.RefundRepository
import com.fborowy.finanse30.domain.repository.TransactionRepository
import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class SaveTransactionRefundsTest {

    private class FakeTransactions : TransactionRepository {
        val stored = mutableMapOf<Long, Transaction>()
        var nextId = 100L
        override fun observeTransactions(range: DateRange): Flow<List<Transaction>> = emptyFlow()
        override fun observeAllTransactions(): Flow<List<Transaction>> = emptyFlow()
        override suspend fun getTransaction(id: Long): Transaction? = stored[id]
        override suspend fun addTransaction(input: TransactionInput): Long = nextId++
        override suspend fun updateTransaction(id: Long, input: TransactionInput) {
            stored[id] = stored.getValue(id).copy(amountMinor = input.amountMinor, currencyCode = input.currencyCode)
        }
        override suspend fun deleteTransaction(id: Long) = Unit
    }

    private class FakeRefunds : RefundRepository {
        val links = mutableListOf<RefundLink>()
        override fun observeLinks(range: DateRange): Flow<List<RefundLink>> = emptyFlow()
        override suspend fun getAllLinks(): List<RefundLink> = links.toList()
        override suspend fun getLinksOfIncome(incomeId: Long): List<RefundLink> = links.filter { it.incomeId == incomeId }
        override suspend fun setLinksOfIncome(incomeId: Long, links: List<RefundLink>) {
            this.links.removeAll { it.incomeId == incomeId }
            this.links.addAll(links)
        }
        override suspend fun getLinksOfExpense(expenseId: Long): List<RefundLink> = links.filter { it.expenseId == expenseId }
        override suspend fun setLinksOfExpense(expenseId: Long, links: List<RefundLink>) {
            this.links.removeAll { it.expenseId == expenseId }
            this.links.addAll(links)
        }
    }

    private class FakeRates(private val rates: List<ExchangeRate>) : ExchangeRateRepository {
        override fun observeRates(): Flow<List<ExchangeRate>> = flowOf(rates)
        override suspend fun getFetchedRanges(): Map<String, DateRange> = emptyMap()
        override suspend fun fetchRates(request: RateRequest): Boolean = false
    }

    private val account = Account(id = 1, name = "Gotówka", isInvestment = false)
    private val salary = Category(id = 2, name = "Wynagrodzenie", type = TransactionType.INCOME)
    private val shopping = Category(id = 3, name = "Presents", type = TransactionType.EXPENSE)
    private val date = LocalDate.of(2026, 12, 2)

    private val present = expense(id = 1, amountMinor = 20000)
    private val subscription = expense(id = 2, amountMinor = 6000)
    private val concertInEuro = expense(id = 3, amountMinor = 5000).copy(currencyCode = "EUR")
    private val transactions = FakeTransactions().apply {
        stored[present.id] = present
        stored[subscription.id] = subscription
        stored[concertInEuro.id] = concertInEuro
    }
    private val refunds = FakeRefunds()
    // Rates for the income's date come from the table of the day before.
    private val euroRate = ExchangeRate("EUR", date.minusDays(1), BigDecimal("4.00"))
    private val save = SaveTransactionUseCase(transactions, refunds, FakeRates(listOf(euroRate)))

    private suspend fun saveIncome(id: Long?, amount: String, vararg paybacks: RefundInput, currency: String = "PLN") =
        save(id, "From Mum", amount, currency, account, salary, date, null, paybacks.toList())

    @Test
    fun `a new income is saved with its paybacks`() = runBlocking {
        val result = saveIncome(null, "250", RefundInput(present.id, "200"))

        assertEquals(emptySet<TransactionProblem>(), result)
        assertEquals(listOf(RefundLink(100, present.id, 20000)), refunds.links)
    }

    @Test
    fun `one income can pay back parts of several expenses`() = runBlocking {
        saveIncome(null, "50", RefundInput(subscription.id, "20"), RefundInput(present.id, "30"))

        assertEquals(
            listOf(RefundLink(100, subscription.id, 2000), RefundLink(100, present.id, 3000)),
            refunds.links,
        )
    }

    @Test
    fun `paybacks that don't add up are reported and nothing is saved`() = runBlocking {
        refunds.links += RefundLink(incomeId = 50, expenseId = subscription.id, amountMinor = 5000)

        // Only PLN 10 of the subscription is left after another friend's share.
        assertEquals(setOf(TransactionProblem.INVALID_REFUNDS), saveIncome(null, "50", RefundInput(subscription.id, "20")))
        // More than the income.
        assertEquals(setOf(TransactionProblem.INVALID_REFUNDS), saveIncome(null, "50", RefundInput(present.id, "60")))
        assertEquals(listOf(RefundLink(50, subscription.id, 5000)), refunds.links)
    }

    @Test
    fun `editing an income replaces its paybacks and doesn't count its own old ones`() = runBlocking {
        refunds.links += RefundLink(incomeId = 7, expenseId = subscription.id, amountMinor = 6000)
        transactions.stored[7] = income(id = 7, amountMinor = 6000)

        val result = saveIncome(7, "60", RefundInput(subscription.id, "60"))

        assertEquals(emptySet<TransactionProblem>(), result)
        assertEquals(listOf(RefundLink(7, subscription.id, 6000)), refunds.links)
    }

    @Test
    fun `a paid back expense can't drop below what was paid back or change currency or type`() = runBlocking {
        refunds.links += RefundLink(incomeId = 7, expenseId = present.id, amountMinor = 15000)

        assertEquals(
            setOf(TransactionProblem.AMOUNT_BELOW_PAID_BACK),
            save(present.id, "Present", "100", "PLN", account, shopping, date, null),
        )
        assertEquals(
            setOf(TransactionProblem.PAID_BACK_EXPENSE_CHANGED),
            save(present.id, "Present", "200", "EUR", account, shopping, date, null),
        )
        assertEquals(
            setOf(TransactionProblem.PAID_BACK_EXPENSE_CHANGED),
            save(present.id, "Present", "200", "PLN", account, salary, date, null),
        )
        assertEquals(emptySet<TransactionProblem>(), save(present.id, "Present", "150", "PLN", account, shopping, date, null))
        assertEquals(listOf(RefundLink(7, present.id, 15000)), refunds.links)
    }

    @Test
    fun `an income saved as an expense loses its paybacks`() = runBlocking {
        refunds.links += RefundLink(incomeId = 7, expenseId = present.id, amountMinor = 15000)
        transactions.stored[7] = income(id = 7, amountMinor = 15000)

        save(7, "Refund", "150", "PLN", account, shopping, date, null)

        assertEquals(emptyList<RefundLink>(), refunds.links)
    }

    @Test
    fun `an income pays back an expense in another currency in its own currency`() = runBlocking {
        // PLN 100 at PLN 4 a euro covers 25 € of the 50 € concert.
        val result = saveIncome(null, "100", RefundInput(concertInEuro.id, "100"))

        assertEquals(emptySet<TransactionProblem>(), result)
        assertEquals(listOf(RefundLink(100, concertInEuro.id, 10000)), refunds.links)
    }

    @Test
    fun `a payback in another currency can't come to more than is left of the expense`() = runBlocking {
        refunds.links += RefundLink(
            incomeId = 50,
            expenseId = concertInEuro.id,
            amountMinor = 10000,
            conversion = RefundConversion("PLN", date, "EUR"),
        )

        // 25 € is left, and PLN 120 comes to 30 €.
        assertEquals(setOf(TransactionProblem.INVALID_REFUNDS), saveIncome(null, "120", RefundInput(concertInEuro.id, "120")))
        assertEquals(emptySet<TransactionProblem>(), saveIncome(null, "100", RefundInput(concertInEuro.id, "100")))
    }

    @Test
    fun `a payback waiting for its rate still keeps the expense's currency`() = runBlocking {
        refunds.links += RefundLink(
            incomeId = 50,
            expenseId = present.id,
            amountMinor = 1000,
            conversion = RefundConversion("USD", date, "PLN"),
        )

        assertEquals(
            setOf(TransactionProblem.PAID_BACK_EXPENSE_CHANGED),
            save(present.id, "Present", "200", "EUR", account, shopping, date, null),
        )
    }

    @Test
    fun `checking reports each expense's problem and whether the sum exceeds the income`() {
        val euroTrip = expense(id = 3, amountMinor = 10000).copy(currencyCode = "EUR")
        val problems = checkRefunds(
            incomeAmountMinor = 5000,
            incomeCurrencyCode = "PLN",
            incomeDate = date,
            drafts = listOf(
                RefundDraft(subscription, 7000),
                RefundDraft(present, null),
                RefundDraft(euroTrip, 1000),
            ),
            otherLinks = emptyList(),
            rates = Rates(emptyList()),
        )

        assertEquals(
            mapOf(
                subscription.id to RefundProblem.MORE_THAN_LEFT,
                present.id to RefundProblem.INVALID_AMOUNT,
                euroTrip.id to RefundProblem.NO_RATE,
            ),
            problems.byExpenseId,
        )
        assertEquals(true, problems.moreThanIncome)
        assertEquals(
            RefundProblems.NONE,
            checkRefunds(5000, "PLN", date, listOf(RefundDraft(subscription, 5000)), emptyList(), Rates(emptyList())),
        )
    }

    @Test
    fun `checking converts a payback into the expense's currency at the rate before the income's day`() {
        val euroTrip = expense(id = 3, amountMinor = 10000).copy(currencyCode = "EUR")
        val rates = Rates(listOf(euroRate, ExchangeRate("EUR", date, BigDecimal("5.00"))))

        // At the day before's PLN 4, PLN 400 is all 100 € of the trip, and PLN 404 is more.
        assertEquals(
            RefundProblems.NONE,
            checkRefunds(50000, "PLN", date, listOf(RefundDraft(euroTrip, 40000)), emptyList(), rates),
        )
        assertEquals(
            mapOf(euroTrip.id to RefundProblem.MORE_THAN_LEFT),
            checkRefunds(50000, "PLN", date, listOf(RefundDraft(euroTrip, 40400)), emptyList(), rates).byExpenseId,
        )
    }

    private suspend fun saveExpense(id: Long?, amount: String, vararg covers: CoverInput, currency: String = "PLN") =
        save(id, "Concert", amount, currency, account, shopping, date, null, covers = covers.toList())

    @Test
    fun `a new expense is saved with the incomes covering it`() = runBlocking {
        transactions.stored[7] = income(id = 7, amountMinor = 5000)
        transactions.stored[8] = income(id = 8, amountMinor = 3000)

        val result = saveExpense(null, "120", CoverInput(7, "50"), CoverInput(8, "30"))

        assertEquals(emptySet<TransactionProblem>(), result)
        assertEquals(listOf(RefundLink(7, 100, 5000), RefundLink(8, 100, 3000)), refunds.links)
    }

    @Test
    fun `editing an expense replaces what covers it and keeps what its incomes cover elsewhere`() = runBlocking {
        transactions.stored[7] = income(id = 7, amountMinor = 6000)
        refunds.links += RefundLink(incomeId = 7, expenseId = present.id, amountMinor = 2000)
        refunds.links += RefundLink(incomeId = 7, expenseId = subscription.id, amountMinor = 1000)

        // Its own PLN 20 doesn't count against the income, the subscription's PLN 10 does.
        assertEquals(emptySet<TransactionProblem>(), save(present.id, "Present", "200", "PLN", account, shopping, date, null, covers = listOf(CoverInput(7, "50"))))
        assertEquals(listOf(RefundLink(7, subscription.id, 1000), RefundLink(7, present.id, 5000)), refunds.links)
    }

    @Test
    fun `covers that don't add up are reported and nothing is saved`() = runBlocking {
        transactions.stored[7] = income(id = 7, amountMinor = 5000)
        refunds.links += RefundLink(incomeId = 7, expenseId = subscription.id, amountMinor = 4000)

        // Only PLN 10 of the income is left after the subscription.
        assertEquals(setOf(TransactionProblem.INVALID_COVERS), saveExpense(null, "100", CoverInput(7, "20")))
        // More than the expense.
        transactions.stored[8] = income(id = 8, amountMinor = 9000)
        assertEquals(setOf(TransactionProblem.INVALID_COVERS), saveExpense(null, "50", CoverInput(8, "60")))
        // Lowering a covered expense below its covers.
        refunds.links += RefundLink(incomeId = 8, expenseId = present.id, amountMinor = 9000)
        assertEquals(
            setOf(TransactionProblem.INVALID_COVERS),
            save(present.id, "Present", "80", "PLN", account, shopping, date, null, covers = listOf(CoverInput(8, "90"))),
        )
        assertEquals(2, refunds.links.size)
    }

    @Test
    fun `a covered expense becomes an income only once nothing covers it`() = runBlocking {
        transactions.stored[7] = income(id = 7, amountMinor = 5000)
        refunds.links += RefundLink(incomeId = 7, expenseId = present.id, amountMinor = 5000)

        assertEquals(
            setOf(TransactionProblem.PAID_BACK_EXPENSE_CHANGED),
            save(present.id, "Present", "200", "PLN", account, salary, date, null, covers = listOf(CoverInput(7, "50"))),
        )
        assertEquals(emptySet<TransactionProblem>(), save(present.id, "Present", "200", "PLN", account, salary, date, null, covers = emptyList()))
        assertEquals(emptyList<RefundLink>(), refunds.links)
    }

    @Test
    fun `an income in another currency covers what it comes to on its own date`() = runBlocking {
        // 25 € at the PLN 4 of the day before the income is PLN 100 of the PLN 200 present.
        transactions.stored[7] = income(id = 7, amountMinor = 2500).copy(currencyCode = "EUR", date = date)

        assertEquals(emptySet<TransactionProblem>(), save(present.id, "Present", "200", "PLN", account, shopping, date, null, covers = listOf(CoverInput(7, "25"))))
        assertEquals(listOf(RefundLink(7, present.id, 2500)), refunds.links)
        // 25 € can't cover more than PLN 90.
        assertEquals(
            setOf(TransactionProblem.INVALID_COVERS),
            save(present.id, "Present", "90", "PLN", account, shopping, date, null, covers = listOf(CoverInput(7, "25"))),
        )
    }

    @Test
    fun `checking covers reports each income's problem and whether they exceed the expense`() {
        val salaryIncome = income(id = 7, amountMinor = 5000)
        val euroIncome = income(id = 8, amountMinor = 1000).copy(currencyCode = "EUR")
        val other = income(id = 9, amountMinor = 3000)

        val problems = checkCovers(
            expenseAmountMinor = 4000,
            expenseCurrencyCode = "PLN",
            drafts = listOf(CoverDraft(salaryIncome, 6000), CoverDraft(other, null), CoverDraft(euroIncome, 1000)),
            otherLinks = emptyList(),
            rates = Rates(emptyList()),
        )

        assertEquals(
            mapOf(7L to CoverProblem.MORE_THAN_LEFT, 9L to CoverProblem.INVALID_AMOUNT, 8L to CoverProblem.NO_RATE),
            problems.byIncomeId,
        )
        val tooMuch = checkCovers(4000, "PLN", listOf(CoverDraft(salaryIncome, 3000), CoverDraft(other, 2000)), emptyList(), Rates(emptyList()))
        assertEquals(CoverProblems(emptyMap(), moreThanExpense = true), tooMuch)
        assertEquals(
            CoverProblems.NONE,
            checkCovers(4000, "PLN", listOf(CoverDraft(salaryIncome, 4000)), emptyList(), Rates(emptyList())),
        )
    }

    private fun expense(id: Long, amountMinor: Long) = transaction(id, amountMinor, TransactionType.EXPENSE)

    private fun income(id: Long, amountMinor: Long) = transaction(id, amountMinor, TransactionType.INCOME)

    private fun transaction(id: Long, amountMinor: Long, type: TransactionType) = Transaction(
        id = id,
        title = "T$id",
        type = type,
        amountMinor = amountMinor,
        currencyCode = "PLN",
        date = LocalDate.of(2026, 11, 20),
        accountId = 1,
        accountName = "Gotówka",
        categoryId = if (type == TransactionType.EXPENSE) 3 else 2,
        categoryName = "",
        groupId = null,
        groupName = null,
    )
}

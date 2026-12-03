package com.fborowy.finanse30.domain.money

import com.fborowy.finanse30.domain.model.ExchangeRate
import com.fborowy.finanse30.domain.model.LinkToSaved
import com.fborowy.finanse30.domain.model.RefundLink
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionType
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class NewLinksTest {

    private val date = LocalDate.of(2026, 11, 20)
    private val concert = transaction(id = 1, TransactionType.EXPENSE, amountMinor = 20000)
    private val fromAnia = transaction(id = 2, TransactionType.INCOME, amountMinor = 5000)
    private val saved = listOf(concert, fromAnia).associateBy { it.id }
    private val noRates = Rates(emptyList())

    @Test
    fun `links that fit leave nothing to report`() {
        val problems = checkNewLinks(
            listOf(
                newIncome("a", 8000, LinkToSaved(concert.id, 8000)),
                newExpense("b", 6000, LinkToSaved(fromAnia.id, 5000)),
                newExpense("c", 1000),
            ),
            saved,
            savedLinks = emptyList(),
            noRates,
        )

        assertEquals(emptyMap<String, NewLinksProblems>(), problems)
    }

    @Test
    fun `two new transactions can't both use up the same saved one`() {
        // PLN 50 of the income: PLN 30 covers one new expense, so PLN 20 is left for the other.
        val problems = checkNewLinks(
            listOf(
                newExpense("a", 6000, LinkToSaved(fromAnia.id, 3000)),
                newExpense("b", 6000, LinkToSaved(fromAnia.id, 3000)),
            ),
            saved,
            savedLinks = emptyList(),
            noRates,
        )

        assertEquals(setOf("a", "b"), problems.keys)
        assertEquals(mapOf(fromAnia.id to CoverProblem.MORE_THAN_LEFT), problems.getValue("a").covers.byIncomeId)
    }

    @Test
    fun `saved links count against what's left of an expense`() {
        val savedLinks = listOf(RefundLink(incomeId = 9, expenseId = concert.id, amountMinor = 15000))

        val problems = checkNewLinks(listOf(newIncome("a", 8000, LinkToSaved(concert.id, 8000))), saved, savedLinks, noRates)

        assertEquals(mapOf(concert.id to RefundProblem.MORE_THAN_LEFT), problems.getValue("a").refunds.byExpenseId)
    }

    @Test
    fun `a new transaction can't link more than its own amount`() {
        val problems = checkNewLinks(listOf(newExpense("a", 3000, LinkToSaved(fromAnia.id, 4000))), saved, emptyList(), noRates)

        assertEquals(true, problems.getValue("a").covers.moreThanExpense)
    }

    @Test
    fun `a link to a missing transaction or one of the wrong type is reported`() {
        val problems = checkNewLinks(
            listOf(newIncome("a", 8000, LinkToSaved(fromAnia.id, 100)), newIncome("b", 8000, LinkToSaved(99, 100))),
            saved,
            emptyList(),
            noRates,
        )

        assertEquals(true, problems.getValue("a").hasMissing)
        assertEquals(true, problems.getValue("b").hasMissing)
    }

    @Test
    fun `a new income in another currency pays back an expense at its own date's rate`() {
        val rates = Rates(listOf(ExchangeRate("EUR", date.minusDays(1), BigDecimal("4.00"))))
        val inEuro = NewLinkedTransaction("a", isIncome = true, 5000, "EUR", date, listOf(LinkToSaved(concert.id, 5000)))
        val more = inEuro.copy(key = "b", links = listOf(LinkToSaved(concert.id, 1000)))

        // 50 € is all PLN 200 of the concert, so another 10 € is too much.
        assertEquals(emptyMap<String, NewLinksProblems>(), checkNewLinks(listOf(inEuro), saved, emptyList(), rates))
        assertEquals(setOf("a", "b"), checkNewLinks(listOf(inEuro, more), saved, emptyList(), rates).keys)
    }

    private fun newIncome(key: String, amountMinor: Long, vararg links: LinkToSaved) =
        NewLinkedTransaction(key, isIncome = true, amountMinor, "PLN", date, links.toList())

    private fun newExpense(key: String, amountMinor: Long, vararg links: LinkToSaved) =
        NewLinkedTransaction(key, isIncome = false, amountMinor, "PLN", date, links.toList())

    private fun transaction(id: Long, type: TransactionType, amountMinor: Long) = Transaction(
        id = id,
        title = "T$id",
        type = type,
        amountMinor = amountMinor,
        currencyCode = "PLN",
        date = date,
        accountId = 1,
        accountName = "Gotówka",
        categoryId = 1,
        categoryName = "",
        groupId = null,
        groupName = null,
    )
}

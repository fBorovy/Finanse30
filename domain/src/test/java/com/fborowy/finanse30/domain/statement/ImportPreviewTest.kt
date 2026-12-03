package com.fborowy.finanse30.domain.statement

import com.fborowy.finanse30.domain.model.BalanceEntryInput
import com.fborowy.finanse30.domain.model.Category
import com.fborowy.finanse30.domain.model.ExistingEntryKeys
import com.fborowy.finanse30.domain.model.ImportedTransaction
import com.fborowy.finanse30.domain.model.LinkToSaved
import com.fborowy.finanse30.domain.model.ImportedTransfer
import com.fborowy.finanse30.domain.model.PayeeRule
import com.fborowy.finanse30.domain.model.PayeeRuleTarget
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionInput
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.model.Transfer
import com.fborowy.finanse30.domain.model.TransferInput
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ImportPreviewTest {

    private val bank = 1L
    private val revolut = 2L
    private val cash = 3L
    private val grocery = Category(10, "Zakupy spożywcze", TransactionType.EXPENSE)
    private val fun_ = Category(11, "Rozrywka", TransactionType.EXPENSE)
    private val salary = Category(12, "Wynagrodzenie", TransactionType.INCOME)
    private val categories = listOf(grocery, fun_, salary)
    private val nov10 = LocalDate.of(2026, 11, 10)

    @Test
    fun `rows imported before are left out and counted`() {
        val rows = listOf(row("a", -100), row("b", -200))

        val preview = preview(rows, importedKeys = setOf("a"))

        assertEquals(listOf("b"), preview.rows.map { it.row.importKey })
        assertEquals(1, preview.alreadyImportedCount)
    }

    @Test
    fun `rows of a file listed oldest first keep its order`() {
        val rows = listOf(
            row("a", -100, date = nov10),
            row("b", -200, date = nov10),
            row("c", -300, date = nov10.plusDays(1)),
        )

        assertEquals(listOf("a", "b", "c"), preview(rows).rows.map { it.row.importKey })
    }

    @Test
    fun `a file listed newest first is read backwards, so a day's rows keep the order they happened in`() {
        // As exported newest first: c happened last, and on nov 10 b happened after a.
        val rows = listOf(
            row("c", -300, date = nov10.plusDays(1)),
            row("b", -200, date = nov10),
            row("a", -100, date = nov10),
        )

        assertEquals(listOf("a", "b", "c"), preview(rows).rows.map { it.row.importKey })
    }

    @Test
    fun `rows out of date order are sorted oldest first`() {
        val rows = listOf(
            row("b", -200, date = nov10.plusDays(1)),
            row("a", -100, date = nov10),
            row("c", -300, date = nov10.plusDays(2)),
        )

        assertEquals(listOf("a", "b", "c"), preview(rows).rows.map { it.row.importKey })
    }

    @Test
    fun `rows imported before don't change which way the file is read`() {
        // Newest first, with the newest row already imported.
        val rows = listOf(
            row("c", -300, date = nov10.plusDays(1)),
            row("b", -200, date = nov10),
            row("a", -100, date = nov10),
        )

        assertEquals(listOf("a", "b"), preview(rows, importedKeys = setOf("c")).rows.map { it.row.importKey })
    }

    @Test
    fun `a rule fills in the category, matching part of the payee and preferring the longest keyword`() {
        val rules = listOf(
            PayeeRule(1, "BIEDRONKA", PayeeRuleTarget.Category(grocery.id), null),
            PayeeRule(2, "JMP S.A. BIEDRONKA KINO", PayeeRuleTarget.Category(fun_.id), null),
        )
        val rows = listOf(
            row("a", -100, payee = "JMP S.A. Biedronka 730 Radom"),
            row("b", -100, payee = "JMP S.A. BIEDRONKA KINO 1"),
            row("c", -100, payee = "Lidl"),
        )

        val preview = preview(rows, rules = rules)

        assertEquals(
            listOf(ImportDecision.Expense(grocery.id), ImportDecision.Expense(fun_.id), ImportDecision.Expense(null)),
            preview.rows.map { it.decision },
        )
        assertEquals(listOf("BIEDRONKA", "JMP S.A. BIEDRONKA KINO", null), preview.rows.map { it.rule })
    }

    @Test
    fun `an account number of another account makes a row a transfer to it, before any rule`() {
        val revolutNumber = "22222222222222222222222222"
        val bankNumber = "11111111111111111111111111"
        val rules = listOf(PayeeRule(1, "PIOTR", PayeeRuleTarget.Category(grocery.id), null))
        val rows = listOf(
            row("a", -50000, payee = "Piotr Zawada", counterpartyAccountNumber = revolutNumber),
            row("b", 20000, payee = "Piotr Zawada", counterpartyAccountNumber = revolutNumber),
            row("c", -100, payee = "Piotr", counterpartyAccountNumber = revolutNumber, suggestion = RowSuggestion.SKIP),
            // The statement's own account on a row isn't a transfer to another account.
            row("d", -300, payee = "Lokata", counterpartyAccountNumber = bankNumber),
            row("e", -400, payee = "Jan Kowalski", counterpartyAccountNumber = "33333333333333333333333333"),
        )

        val preview = preview(rows, rules = rules, accountsByNumber = mapOf(revolutNumber to revolut, bankNumber to bank))

        assertEquals(
            listOf(
                ImportDecision.Transfer(revolut), ImportDecision.Transfer(revolut), ImportDecision.Skip,
                ImportDecision.Expense(null), ImportDecision.Expense(null),
            ),
            preview.rows.map { it.decision },
        )
    }

    @Test
    fun `a payee with the owner's name is suggested as a transfer and keeps its title`() {
        val rows = listOf(
            row("a", 50000, payee = "Piotr Zawada"),
            row("b", -20000, payee = "To PIOTR ZAWADA"),
            row("c", -3000, payee = "Piotr Nowak"),
            row("d", 1500, payee = "Jan Kowalski"),
        )

        val preview = preview(rows, ownerNames = listOf("Zawada Piotr"))

        assertEquals(
            listOf(
                ImportDecision.Transfer(null), ImportDecision.Transfer(null),
                ImportDecision.Expense(null), ImportDecision.Income(null),
            ),
            preview.rows.map { it.decision },
        )
        assertEquals(listOf(null, null, null, null), preview.rows.map { it.title })
    }

    @Test
    fun `a rule decides a row from the owner's name, and other suggestions stay`() {
        val rules = listOf(
            PayeeRule(1, "PIOTR ZAWADA ACME", PayeeRuleTarget.Category(salary.id), null),
            PayeeRule(2, "TO PIOTR", PayeeRuleTarget.OwnAccount(revolut), null),
        )
        val rows = listOf(
            row("a", 500000, payee = "Piotr Zawada ACME"),
            row("b", -20000, payee = "To Piotr Zawada"),
            row("c", -100, payee = "Piotr Zawada", suggestion = RowSuggestion.SKIP),
        )

        val preview = preview(rows, rules = rules, ownerNames = listOf("Piotr Zawada"))

        assertEquals(
            listOf(ImportDecision.Income(salary.id), ImportDecision.Transfer(revolut), ImportDecision.Skip),
            preview.rows.map { it.decision },
        )
    }

    @Test
    fun `a rule's title becomes the title of the rows it fills in`() {
        val rules = listOf(
            PayeeRule(1, "JMP S.A. BIEDRONKA", PayeeRuleTarget.Category(grocery.id), "Biedronka"),
            PayeeRule(2, "ŻABKA", PayeeRuleTarget.Category(grocery.id), null),
        )
        val rows = listOf(
            row("a", -100, payee = "JMP S.A. BIEDRONKA 730 RADOM"),
            row("b", -100, payee = "Żabka Z1234"),
        )

        val preview = preview(rows, rules = rules)
        val batch = (buildImportBatch(bank, preview.rows, setOf("PLN")) as BatchResult.Ready).batch

        assertEquals(listOf("Biedronka", null), preview.rows.map { it.title })
        assertEquals(listOf("Biedronka", "Żabka Z1234"), batch.transactions.map { it.input.title })
    }

    @Test
    fun `an expense category from a rule isn't used for money coming in`() {
        val rules = listOf(PayeeRule(1, "BIEDRONKA", PayeeRuleTarget.Category(grocery.id), null))

        val preview = preview(listOf(row("a", 500, payee = "Biedronka zwrot")), rules = rules)

        assertEquals(ImportDecision.Income(null), preview.rows.single().decision)
    }

    @Test
    fun `transfers come from own-account rules or the statement, and skipped rows stay skipped`() {
        val rules = listOf(PayeeRule(1, "REVOLUT", PayeeRuleTarget.OwnAccount(revolut), null))
        val rows = listOf(
            row("a", -50000, payee = "Revolut**9475*"),
            row("b", -20000, payee = "Bankomat", suggestion = RowSuggestion.TRANSFER),
            row("c", -10000, payee = "Odsetki", suggestion = RowSuggestion.SKIP),
            row("d", -10000, payee = "Wymieniono na EUR", suggestion = RowSuggestion.EXCHANGE),
        )

        val decisions = preview(rows, rules = rules).rows.map { it.decision }

        assertEquals(
            listOf(ImportDecision.Transfer(revolut), ImportDecision.Transfer(null), ImportDecision.Skip, ImportDecision.Skip),
            decisions,
        )
    }

    @Test
    fun `a row matches an entry typed by hand in the same account with the same amount within three days`() {
        val typed = transaction(id = 7, amountMinor = 4520, date = nov10.minusDays(3))
        val tooEarly = transaction(id = 8, amountMinor = 4520, date = nov10.minusDays(4))
        val otherAccount = transaction(id = 9, amountMinor = 4520, date = nov10, accountId = cash)
        val alreadyKeyed = transaction(id = 10, amountMinor = 4520, date = nov10, importKey = "old")

        val preview = preview(
            listOf(row("a", -4520)),
            transactions = listOf(tooEarly, otherAccount, alreadyKeyed, typed),
        )

        assertEquals(ExistingMatch.OfTransaction(typed), preview.rows.single().match)
        assertEquals(true, preview.rows.single().useMatch)
    }

    @Test
    fun `an income doesn't match an expense of the same amount`() {
        val preview = preview(listOf(row("a", 4520)), transactions = listOf(transaction(id = 7, amountMinor = 4520)))

        assertNull(preview.rows.single().match)
    }

    @Test
    fun `one typed entry matches only the closest of two identical rows`() {
        val typed = transaction(id = 7, amountMinor = 200, date = nov10.plusDays(1))
        val rows = listOf(row("a", -200, date = nov10.minusDays(1)), row("b", -200, date = nov10))

        val matches = preview(rows, transactions = listOf(typed)).rows.map { it.match }

        assertEquals(listOf(null, ExistingMatch.OfTransaction(typed)), matches)
    }

    @Test
    fun `a transfer matches from the side the statement belongs to`() {
        val topUp = transfer(id = 4, from = bank, to = revolut, amountMinor = 50000)

        val fromBank = preview(listOf(row("ing", -50000)), transfers = listOf(topUp), accountId = bank)
        val toRevolut = preview(listOf(row("rev", 50000)), transfers = listOf(topUp), accountId = revolut)
        val bankKeyed = preview(
            listOf(row("ing2", -50000)),
            transfers = listOf(topUp.copy(fromImportKey = "ing")),
            accountId = bank,
        )

        assertEquals(ExistingMatch.OfTransfer(topUp, isFromSide = true), fromBank.rows.single().match)
        assertEquals(ExistingMatch.OfTransfer(topUp, isFromSide = false), toRevolut.rows.single().match)
        assertNull(bankKeyed.rows.single().match)
    }

    @Test
    fun `saving turns decisions into transactions and transfers with their keys`() {
        val rows = listOf(
            PreviewRow(row("e", -4520, payee = "Żabka"), ImportDecision.Expense(grocery.id)),
            PreviewRow(row("i", 600000, payee = "Pracodawca"), ImportDecision.Income(salary.id)),
            PreviewRow(row("out", -50000, payee = "Revolut**"), ImportDecision.Transfer(revolut)),
            PreviewRow(row("in", 30000, payee = "Revolut**"), ImportDecision.Transfer(revolut)),
            PreviewRow(row("s", -100), ImportDecision.Skip),
        )

        val batch = (buildImportBatch(bank, rows, setOf("PLN")) as BatchResult.Ready).batch

        assertEquals(
            listOf(
                ImportedTransaction(TransactionInput("Żabka", 4520, "PLN", nov10, bank, grocery.id, null), "e"),
                ImportedTransaction(TransactionInput("Pracodawca", 600000, "PLN", nov10, bank, salary.id, null), "i"),
            ),
            batch.transactions,
        )
        assertEquals(
            listOf(
                ImportedTransfer(TransferInput(null, nov10, bank, 50000, "PLN", revolut, 50000, "PLN"), "out", null),
                ImportedTransfer(TransferInput(null, nov10, revolut, 30000, "PLN", bank, 30000, "PLN"), null, "in"),
            ),
            batch.transfers,
        )
    }

    @Test
    fun `a row saved as a transaction keeps its links to saved ones, on the side its type gives`() {
        val links = listOf(LinkToSaved(transactionId = 7, amountMinor = 1000))
        val rows = listOf(
            PreviewRow(row("e", -4520, payee = "Żabka"), ImportDecision.Expense(grocery.id), links = links),
            PreviewRow(row("i", 600000, payee = "Pracodawca"), ImportDecision.Income(salary.id), links = links),
            // A transfer has no links, whatever the row held.
            PreviewRow(row("out", -50000, payee = "Revolut**"), ImportDecision.Transfer(revolut), links = links),
        )

        val batch = (buildImportBatch(bank, rows, setOf("PLN")) as BatchResult.Ready).batch

        assertEquals(listOf(links, emptyList()), batch.transactions.map { it.linkedIncomes })
        assertEquals(listOf(emptyList(), links), batch.transactions.map { it.linkedExpenses })
    }

    @Test
    fun `matched rows give their key to the entry unless the user imports them anyway`() {
        val typed = transaction(id = 7, amountMinor = 4520)
        val topUp = transfer(id = 4, from = bank, to = revolut, amountMinor = 50000)
        val rows = listOf(
            PreviewRow(row("a", -4520), ImportDecision.Expense(grocery.id), match = ExistingMatch.OfTransaction(typed)),
            PreviewRow(row("b", -50000), ImportDecision.Transfer(revolut), match = ExistingMatch.OfTransfer(topUp, true)),
            PreviewRow(
                row("c", -4520),
                ImportDecision.Expense(grocery.id),
                match = ExistingMatch.OfTransaction(typed),
                useMatch = false,
            ),
        )

        val batch = (buildImportBatch(bank, rows, setOf("PLN")) as BatchResult.Ready).batch

        assertEquals(ExistingEntryKeys(mapOf(7L to "a"), mapOf(4L to ("b" to null))), batch.existingEntryKeys)
        assertEquals(listOf("c"), batch.transactions.map { it.importKey })
        assertEquals(emptyList<ImportedTransfer>(), batch.transfers)
    }

    @Test
    fun `rows that can't be saved yet are reported and nothing is saved`() {
        val rows = listOf(
            PreviewRow(row("cat", -100), ImportDecision.Expense(null)),
            PreviewRow(row("src", -100), ImportDecision.Transfer(null)),
            PreviewRow(row("self", -100), ImportDecision.Transfer(bank)),
            PreviewRow(row("eur", -100, currency = "EUR"), ImportDecision.Expense(grocery.id)),
            PreviewRow(row("eur-skip", -100, currency = "EUR"), ImportDecision.Skip),
            PreviewRow(row("ok", -100), ImportDecision.Expense(grocery.id)),
        )

        val problems = (buildImportBatch(bank, rows, setOf("PLN")) as BatchResult.Problems).problems

        assertEquals(
            listOf(
                ImportProblem.MissingCategory(rows[0].row),
                ImportProblem.MissingOtherAccount(rows[1].row),
                ImportProblem.SameAccount(rows[2].row),
                ImportProblem.CurrencyNotOnList(rows[3].row),
            ),
            problems,
        )
    }

    @Test
    fun `statement balances become the account's balance entries, except in a currency not on the list`() {
        val balances = listOf(
            StatementBalance(nov10, 123456, "PLN"),
            StatementBalance(nov10, 2340, "EUR"),
        )

        val batch = (buildImportBatch(bank, emptyList(), setOf("PLN"), balances = balances) as BatchResult.Ready).batch

        assertEquals(listOf(BalanceEntryInput(bank, nov10, 123456, "PLN")), batch.balances)
    }

    @Test
    fun `a transaction without a payee is titled by its description`() {
        val rows = listOf(PreviewRow(row("a", -100, payee = "", description = "Opłata za kartę"), ImportDecision.Expense(grocery.id)))

        val batch = (buildImportBatch(bank, rows, setOf("PLN")) as BatchResult.Ready).batch

        assertEquals("Opłata za kartę", batch.transactions.single().input.title)
    }

    @Test
    fun `a typed title replaces the bank's, and a cleared one leaves a transfer untitled`() {
        val rows = listOf(
            PreviewRow(row("typed", -100, payee = "JMP S.A. BIEDRONKA 730"), ImportDecision.Expense(grocery.id), title = " Biedronka "),
            PreviewRow(row("untouched", -100, payee = "Żabka"), ImportDecision.Expense(grocery.id)),
            PreviewRow(row("to-xtb", -50000, payee = "XTB"), ImportDecision.Transfer(revolut), title = "Wpłata na XTB"),
            PreviewRow(row("to-revolut", -100, payee = "Revolut**"), ImportDecision.Transfer(revolut), title = ""),
        )

        val batch = (buildImportBatch(bank, rows, setOf("PLN")) as BatchResult.Ready).batch

        assertEquals(listOf("Biedronka", "Żabka"), batch.transactions.map { it.input.title })
        assertEquals(listOf("Wpłata na XTB", null), batch.transfers.map { it.input.title })
    }

    @Test
    fun `a transaction whose title was cleared is a problem`() {
        val rows = listOf(PreviewRow(row("blank", -100, payee = "Żabka"), ImportDecision.Expense(grocery.id), title = "  "))

        val problems = (buildImportBatch(bank, rows, setOf("PLN")) as BatchResult.Problems).problems

        assertEquals(listOf(ImportProblem.MissingTitle(rows[0].row)), problems)
    }

    @Test
    fun `both sides of an exchange become one row suggested as an exchange`() {
        val out = exchangeRow("out", -10000, "PLN", key = "t1")
        val into = exchangeRow("in", 2340, "EUR", key = "t1")
        val rows = listOf(row("a", -500), out, into)

        val preview = preview(rows, transactions = listOf(transaction(id = 7, amountMinor = 10000)))

        assertEquals(listOf("a", "out"), preview.rows.map { it.row.importKey })
        val exchange = preview.rows[1]
        assertEquals(ImportDecision.Exchange, exchange.decision)
        assertEquals(into, exchange.exchangeReceived)
        // An expense typed by hand with the same amount isn't the exchange.
        assertNull(exchange.match)
        assertEquals(0, preview.alreadyImportedCount)
    }

    @Test
    fun `exchange sides pair only by their key and with another currency, and an unpaired side is skipped`() {
        val rows = listOf(
            exchangeRow("out1", -10000, "PLN", key = "t1"),
            exchangeRow("out2", -5000, "PLN", key = "t2"),
            exchangeRow("in2", 1170, "EUR", key = "t2"),
            exchangeRow("samecurrency", 5000, "PLN", key = "t1"),
            exchangeRow("in3", 900, "EUR", key = "t3"),
        )

        val preview = preview(rows).rows.associateBy { it.row.importKey }

        assertEquals(setOf("out1", "out2", "samecurrency", "in3"), preview.keys)
        assertEquals(ImportDecision.Skip, preview.getValue("out1").decision)
        assertNull(preview.getValue("out1").exchangeReceived)
        assertEquals("in2", preview.getValue("out2").exchangeReceived?.importKey)
        assertEquals(ImportDecision.Skip, preview.getValue("samecurrency").decision)
        assertEquals(ImportDecision.Skip, preview.getValue("in3").decision)
    }

    @Test
    fun `an exchange matches an exchange typed by hand with both amounts, and saving gives it both keys`() {
        val out = exchangeRow("out", -10000, "PLN", key = "t1")
        val into = exchangeRow("in", 2340, "EUR", key = "t1")
        val typed = exchange(id = 7, date = nov10.minusDays(2))
        val otherAmount = exchange(id = 8).copy(receivedAmountMinor = 2300)
        val keyed = exchange(id = 9).copy(fromImportKey = "old")
        // A transfer to another account with the same amount sent isn't the exchange.
        val toOtherAccount = transfer(id = 10, from = revolut, to = cash, amountMinor = 10000)

        val preview = preview(listOf(out, into), transfers = listOf(otherAmount, keyed, toOtherAccount, typed), accountId = revolut)

        val row = preview.rows.single()
        assertEquals(ExistingMatch.OfExchange(typed), row.match)
        val batch = (buildImportBatch(revolut, preview.rows, setOf("PLN", "EUR")) as BatchResult.Ready).batch
        assertEquals(ExistingEntryKeys(transferKeys = mapOf(7L to ("out" to "in"))), batch.existingEntryKeys)
        assertEquals(emptyList<ImportedTransfer>(), batch.transfers)
    }

    @Test
    fun `an exchange typed by hand matches no more than one exchange, the closest`() {
        val rows = listOf(
            exchangeRow("far", -10000, "PLN", key = "t1").copy(date = nov10.plusDays(2)),
            exchangeRow("farIn", 2340, "EUR", key = "t1").copy(date = nov10.plusDays(2)),
            exchangeRow("near", -10000, "PLN", key = "t2"),
            exchangeRow("nearIn", 2340, "EUR", key = "t2"),
        )

        val preview = preview(rows, transfers = listOf(exchange(id = 7)), accountId = revolut).rows.associateBy { it.row.importKey }

        assertNull(preview.getValue("far").match)
        assertEquals(7L, (preview.getValue("near").match as ExistingMatch.OfExchange).transfer.id)
    }

    @Test
    fun `an exchange is saved as a transfer to the same account keyed by both sides`() {
        val into = exchangeRow("in", 2340, "EUR", key = "t1")
        val rows = listOf(PreviewRow(exchangeRow("out", -10000, "PLN", key = "t1"), ImportDecision.Exchange, exchangeReceived = into))

        val batch = (buildImportBatch(revolut, rows, setOf("PLN", "EUR")) as BatchResult.Ready).batch

        assertEquals(
            listOf(
                ImportedTransfer(
                    TransferInput(null, nov10, revolut, 10000, "PLN", revolut, 2340, "EUR"),
                    fromImportKey = "out",
                    toImportKey = "in",
                ),
            ),
            batch.transfers,
        )
    }

    @Test
    fun `an exchange into a currency not on the list is a problem, and any other decision leaves that side out`() {
        val out = exchangeRow("out", -10000, "PLN", key = "t1")
        val into = exchangeRow("in", 2340, "EUR", key = "t1")
        val exchange = PreviewRow(out, ImportDecision.Exchange, exchangeReceived = into)

        val problems = (buildImportBatch(revolut, listOf(exchange), setOf("PLN")) as BatchResult.Problems).problems
        assertEquals(listOf(ImportProblem.CurrencyNotOnList(out, "EUR")), problems)

        val expense = exchange.copy(decision = ImportDecision.Expense(fun_.id))
        val batch = (buildImportBatch(revolut, listOf(expense), setOf("PLN")) as BatchResult.Ready).batch
        assertEquals(listOf(10000L), batch.transactions.map { it.input.amountMinor })
        assertEquals(emptyList<ImportedTransfer>(), batch.transfers)
    }

    @Test
    fun `a rule decides an unpaired side of an exchange only with an account or a category for its direction`() {
        val rules = listOf(
            PayeeRule(1, "WYMIENIONO NA", PayeeRuleTarget.Category(fun_.id), "Wymiana walut"),
            PayeeRule(2, "WYMIENIONO Z", PayeeRuleTarget.Category(grocery.id), null),
            PayeeRule(3, "DO SKARBONKI", PayeeRuleTarget.OwnAccount(cash), null),
        )
        val rows = listOf(
            exchangeRow("toJpy", -100000, "PLN", key = "t1").copy(payee = "Wymieniono na JPY"),
            // An expense category doesn't fit money coming in.
            exchangeRow("fromJpy", 88000, "PLN", key = "t2").copy(payee = "Wymieniono z JPY"),
            exchangeRow("vault", -5000, "PLN", key = "t3").copy(payee = "Do skarbonki"),
            exchangeRow("noRule", -3000, "PLN", key = "t4").copy(payee = "Wymiana"),
        )

        val preview = preview(rows, rules = rules).rows.associateBy { it.row.importKey }

        assertEquals(ImportDecision.Expense(fun_.id), preview.getValue("toJpy").decision)
        assertEquals("WYMIENIONO NA", preview.getValue("toJpy").rule)
        assertEquals("Wymiana walut", preview.getValue("toJpy").title)
        assertEquals(ImportDecision.Skip, preview.getValue("fromJpy").decision)
        assertNull(preview.getValue("fromJpy").rule)
        assertEquals(ImportDecision.Transfer(cash), preview.getValue("vault").decision)
        assertEquals(ImportDecision.Skip, preview.getValue("noRule").decision)
    }

    @Test
    fun `a row in a currency not on the list is skipped and marked with it`() {
        val preview = preview(listOf(row("jpy", -150000, currency = "JPY"), row("pln", -500)))

        assertEquals(PreviewRow(row("jpy", -150000, currency = "JPY"), ImportDecision.Skip, missingCurrency = "JPY"), preview.rows[0])
        assertEquals(ImportDecision.Expense(null), preview.rows[1].decision)
        assertNull(preview.rows[1].missingCurrency)
    }

    @Test
    fun `an exchange with a currency not on the list stays two rows, and its side on the list is money spent or got back`() {
        val rules = listOf(PayeeRule(1, "WYMIANA", PayeeRuleTarget.Category(fun_.id), null))
        val rows = listOf(
            exchangeRow("plnOut", -100000, "PLN", key = "t1"),
            exchangeRow("jpyIn", 1_000_000, "JPY", key = "t1"),
            exchangeRow("jpyOut", -900_000, "JPY", key = "t2"),
            exchangeRow("plnIn", 88000, "PLN", key = "t2"),
        )

        val preview = preview(rows, rules = rules).rows.associateBy { it.row.importKey }

        assertEquals(setOf("plnOut", "jpyIn", "jpyOut", "plnIn"), preview.keys)
        assertEquals(ImportDecision.Expense(fun_.id), preview.getValue("plnOut").decision)
        assertEquals(ImportDecision.Income(null), preview.getValue("plnIn").decision)
        assertEquals(ImportDecision.Skip, preview.getValue("jpyIn").decision)
        assertEquals(ImportDecision.Skip, preview.getValue("jpyOut").decision)
        assertEquals(setOf("JPY"), preview.values.map { it.missingCurrency }.toSet())
        assertNull(preview.getValue("plnOut").exchangeReceived)
    }

    @Test
    fun `the side on the list of a split exchange keeps the other side, so its currency can be named`() {
        val rows = listOf(
            exchangeRow("plnOut", -100000, "PLN", key = "t1"),
            exchangeRow("usdIn", 25000, "USD", key = "t1"),
            exchangeRow("usdOut", -10000, "USD", key = "t2"),
            exchangeRow("plnIn", 39000, "PLN", key = "t2"),
            row("pln", -500),
        )

        val preview = preview(rows).rows.associateBy { it.row.importKey }

        assertEquals(exchangeRow("usdIn", 25000, "USD", key = "t1"), preview.getValue("plnOut").exchangeOtherSide)
        assertEquals(exchangeRow("usdOut", -10000, "USD", key = "t2"), preview.getValue("plnIn").exchangeOtherSide)
        assertNull(preview.getValue("pln").exchangeOtherSide)
    }

    @Test
    fun `adding the currency suggests again the rows that missed it, unless the user decided on them`() {
        val rows = listOf(
            exchangeRow("plnOut", -100000, "PLN", key = "t1"),
            exchangeRow("jpyIn", 1_000_000, "JPY", key = "t1"),
            row("jpyShop", -5000, currency = "JPY"),
            row("jpyDecided", -7000, currency = "JPY"),
            row("usd", -1000, currency = "USD"),
        )
        val before = preview(rows).rows.map {
            // The user chose an expense with a category for one row skipped for JPY.
            if (it.row.importKey == "jpyDecided") it.copy(decision = ImportDecision.Expense(grocery.id), isDecided = true) else it
        }
        val fresh = preview(rows, currencyCodes = setOf("PLN", "EUR", "JPY")).rows

        val merged = resuggestWithCurrency(before, fresh, "JPY")

        assertEquals(listOf("plnOut", "jpyShop", "jpyDecided", "usd"), merged.map { it.row.importKey })
        assertEquals(ImportDecision.Exchange, merged[0].decision)
        assertEquals("jpyIn", merged[0].exchangeReceived?.importKey)
        assertEquals(ImportDecision.Expense(null), merged[1].decision)
        assertEquals(ImportDecision.Expense(grocery.id), merged[2].decision)
        assertEquals(ImportDecision.Skip, merged[3].decision)
        assertEquals("USD", merged[3].missingCurrency)
    }

    @Test
    fun `a side of an exchange the user changed still joins the other side when the currency is added`() {
        val rows = listOf(exchangeRow("plnOut", -100000, "PLN", key = "t1"), exchangeRow("jpyIn", 1_000_000, "JPY", key = "t1"))
        val before = preview(rows).rows.map {
            // Changed to a transfer, which keeps the mark of the currency it was split for.
            if (it.row.importKey == "plnOut") it.copy(decision = ImportDecision.Transfer(null), isDecided = true) else it
        }
        assertEquals("JPY", before.first { it.row.importKey == "plnOut" }.missingCurrency)
        val fresh = preview(rows, currencyCodes = setOf("PLN", "JPY")).rows

        val merged = resuggestWithCurrency(before, fresh, "JPY")

        assertEquals(listOf("plnOut"), merged.map { it.row.importKey })
        assertEquals(ImportDecision.Exchange, merged.single().decision)
        assertEquals("jpyIn", merged.single().exchangeReceived?.importKey)
    }

    @Test
    fun `suggested keywords keep the first words without numbers`() {
        assertEquals("JMP S.A. BIEDRONKA", suggestKeyword("JMP S.A. BIEDRONKA 730 RADOM"))
        assertEquals("ŻABKA", suggestKeyword("Żabka Z1234 K.1"))
        assertEquals("REVOLUT", suggestKeyword("Revolut**9475*"))
        assertEquals("", suggestKeyword(""))
    }

    private fun preview(
        rows: List<StatementRow>,
        importedKeys: Set<String> = emptySet(),
        rules: List<PayeeRule> = emptyList(),
        transactions: List<Transaction> = emptyList(),
        transfers: List<Transfer> = emptyList(),
        accountId: Long = bank,
        ownerNames: List<String> = emptyList(),
        accountsByNumber: Map<String, Long> = emptyMap(),
        currencyCodes: Set<String> = setOf("PLN", "EUR"),
    ) = buildImportPreview(
        accountId, rows, importedKeys, rules, categories, transactions, transfers, currencyCodes, ownerNames, accountsByNumber,
    )

    private fun row(
        key: String,
        amountMinor: Long,
        payee: String = "Sklep",
        description: String = "",
        date: LocalDate = nov10,
        currency: String = "PLN",
        suggestion: RowSuggestion = if (amountMinor < 0) RowSuggestion.EXPENSE else RowSuggestion.INCOME,
        counterpartyAccountNumber: String? = null,
    ) = StatementRow(date, amountMinor, currency, payee, description, suggestion, key, counterpartyAccountNumber)

    /** One side of an exchange; [key] is its exchange key, the same on both sides. */
    private fun exchangeRow(importKey: String, amountMinor: Long, currency: String, key: String) =
        row(importKey, amountMinor, payee = "Wymiana", currency = currency, suggestion = RowSuggestion.EXCHANGE)
            .copy(exchangeKey = key)

    private fun transaction(
        id: Long,
        amountMinor: Long,
        date: LocalDate = nov10,
        accountId: Long = bank,
        importKey: String? = null,
    ) = Transaction(
        id = id,
        title = "T$id",
        type = TransactionType.EXPENSE,
        amountMinor = amountMinor,
        currencyCode = "PLN",
        date = date,
        accountId = accountId,
        accountName = "Bank",
        categoryId = grocery.id,
        categoryName = grocery.name,
        groupId = null,
        groupName = null,
        importKey = importKey,
    )

    private fun transfer(id: Long, from: Long, to: Long, amountMinor: Long) = Transfer(
        id = id,
        title = null,
        date = nov10,
        fromAccountId = from,
        fromAccountName = "Bank",
        sentAmountMinor = amountMinor,
        sentCurrencyCode = "PLN",
        toAccountId = to,
        toAccountName = "Revolut",
        receivedAmountMinor = amountMinor,
        receivedCurrencyCode = "PLN",
    )

    /** 100 PLN exchanged into 23,40 EUR on Revolut, typed by hand. */
    private fun exchange(id: Long, date: LocalDate = nov10) = transfer(id, from = revolut, to = revolut, amountMinor = 10000)
        .copy(date = date, fromAccountName = "Revolut", receivedAmountMinor = 2340, receivedCurrencyCode = "EUR")
}

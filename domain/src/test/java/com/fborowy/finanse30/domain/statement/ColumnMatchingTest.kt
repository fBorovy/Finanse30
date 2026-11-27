package com.fborowy.finanse30.domain.statement

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Made-up exports of banks without a built-in profile. */
class ColumnMatchingTest {

    /** Laid out like mBank: lines about the account, then a header whose cells start with "#". */
    private val withAccountLines = """
        #Klient;JAN PRZYKŁADOWY;
        #Za okres:;01.10.2026;31.10.2026;
        ;
        #Data operacji;#Opis operacji;#Rachunek;#Kategoria;#Kwota;#Saldo po operacji;
        2026-10-30;"ŻABKA Z1234  WARSZAWA";"eKonto 1111";"Żywność";-45,20 PLN;954,80 PLN;
        2026-10-28;"PRZELEW WŁASNY";"eKonto 1111";"Wpływy";1 000,00 PLN;1 000,00 PLN;
    """.trimIndent()

    /** Money in and money out in separate columns, as several banks export it. */
    private val splitAmounts = """
        Data operacji;Kontrahent;Tytuł;Uznania;Obciążenia;Waluta
        13.11.2026;Pracodawca SA;Wynagrodzenie;6 000,00;;PLN
        12.11.2026;Biedronka;Zakupy;;45,20;PLN
        11.11.2026;Kino;Bilety;;-30,00;PLN
        10.11.2026;Nikt;Pusty wiersz;;;PLN
    """.trimIndent()

    @Test
    fun `the header is found below lines about the account`() {
        val result = readStatement(withAccountLines.toByteArray()) as StatementReadResult.UnknownTable

        // The empty ";" line is dropped, so the header is the third row.
        assertEquals(2, result.headerIndex)
        assertEquals("#Data operacji", result.table.header.first())
        assertEquals(2, result.table.rows.size)
    }

    @Test
    fun `a header on the first row is found there`() {
        val result = readStatement(splitAmounts.toByteArray()) as StatementReadResult.UnknownTable

        assertEquals(0, result.headerIndex)
    }

    @Test
    fun `columns are guessed from their names, ignoring a leading hash, and the currency from the amounts`() {
        val table = (readStatement(withAccountLines.toByteArray()) as StatementReadResult.UnknownTable).table

        assertEquals(
            ColumnMapping(date = "#Data operacji", amount = "#Kwota", fixedCurrency = "PLN", description = "#Opis operacji"),
            guessMapping(table),
        )
    }

    @Test
    fun `separate money in and money out columns are guessed`() {
        val table = (readStatement(splitAmounts.toByteArray()) as StatementReadResult.UnknownTable).table

        assertEquals(
            ColumnMapping(
                date = "Data operacji",
                amountIn = "Uznania",
                amountOut = "Obciążenia",
                currency = "Waluta",
                payee = "Kontrahent",
                description = "Tytuł",
            ),
            guessMapping(table),
        )
    }

    @Test
    fun `an exact column name wins over one that only contains it`() {
        val table = Table(listOf("Kwota zlecenia", "Data", "Kwota"), listOf(listOf("-1,00", "2026-11-13", "-1,00")))

        assertEquals("Kwota", guessMapping(table).amount)
    }

    @Test
    fun `date and amount columns with unfamiliar names are found by their values`() {
        val table = Table(
            header = listOf("Komu", "Dzień", "Ile"),
            rows = listOf(listOf("Piekarnia", "13.11.2026", "-5,00"), listOf("Sklep", "12.11.2026", "-7,50")),
        )

        val mapping = guessMapping(table)

        assertEquals("Dzień", mapping.date)
        assertEquals("Ile", mapping.amount)
    }

    @Test
    fun `split amounts are read whatever the sign of money out, and empty rows are unreadable`() {
        val table = (readStatement(splitAmounts.toByteArray()) as StatementReadResult.UnknownTable).table

        val check = checkMapping(table, guessMapping(table))!!

        assertEquals(listOf(600000L, -4520L, -3000L), check.firstRows.map { it.amountMinor })
        assertEquals(3, check.readCount)
        assertEquals(1, check.unreadableCount)
        assertEquals(LocalDate.of(2026, 11, 13), check.firstRows.first().date)
        assertEquals("Pracodawca SA", check.firstRows.first().payee)
    }

    @Test
    fun `a currency written next to the amount is read from it`() {
        val table = (readStatement(withAccountLines.toByteArray()) as StatementReadResult.UnknownTable).table

        val check = checkMapping(table, guessMapping(table).copy(fixedCurrency = "EUR"))!!

        assertTrue(check.firstRows.all { it.currencyCode == "PLN" })
        assertEquals(listOf(-4520L, 100000L), check.firstRows.map { it.amountMinor })
        assertEquals("ŻABKA Z1234 WARSZAWA", check.firstRows.first().description)
    }

    @Test
    fun `a fixed currency is used when the file has none`() {
        val noCurrency = splitAmounts.lines().joinToString("\n") { it.substringBeforeLast(";") }
        val table = (readStatement(noCurrency.toByteArray()) as StatementReadResult.UnknownTable).table
        val mapping = guessMapping(table)

        assertNull(checkMapping(table, mapping))
        assertTrue(checkMapping(table, mapping.copy(fixedCurrency = "EUR"))!!.firstRows.all { it.currencyCode == "EUR" })
    }

    @Test
    fun `a saved profile reads files with the same header and no others`() {
        val account = readStatement(splitAmounts.toByteArray()) as StatementReadResult.UnknownTable
        val profile = guessMapping(account.table).toProfile("custom-1", "Bank Przykładowy", account.table.header)!!

        val read = readStatement(splitAmounts.toByteArray(), BUILT_IN_PROFILES + profile) as StatementReadResult.Read
        val otherHeader = splitAmounts.replaceFirst("Waluta", "Waluta;Saldo")

        assertEquals("Bank Przykładowy", read.bankName)
        assertEquals(3, read.rows.size)
        assertTrue(read.rows.all { it.importKey.startsWith("custom-1:") })
        assertTrue(readStatement(otherHeader.toByteArray(), BUILT_IN_PROFILES + profile) is StatementReadResult.UnknownTable)
    }

    @Test
    fun `an incomplete mapping makes no profile`() {
        assertNull(ColumnMapping(date = "Data").toProfile("custom-1", "Bank", listOf("Data")))
        assertNull(ColumnMapping(date = "Data", amount = "Kwota").toProfile("custom-1", "Bank", listOf("Data", "Kwota")))
    }

    @Test
    fun `a custom profile id depends only on the header`() {
        val header = listOf("Data operacji", "Kontrahent", "Kwota")
        val id = customProfileId(header)

        assertTrue(id.startsWith(CUSTOM_PROFILE_PREFIX))
        assertEquals(id, customProfileId(header.toList()))
        assertNotEquals(id, customProfileId(listOf("Data operacji", "Kontrahent", "Kwota PLN")))
        // Cells are kept apart, so moving text between them changes the id.
        assertNotEquals(customProfileId(listOf("A", "BC")), customProfileId(listOf("AB", "C")))
    }
}

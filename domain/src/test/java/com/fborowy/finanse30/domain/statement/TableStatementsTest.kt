package com.fborowy.finanse30.domain.statement

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Made-up exports laid out like Revolut's CSV and BNP Paribas's XLSX. */
class TableStatementsTest {

    private val revolutPolish = """
        Rodzaj,Produkt,Data rozpoczęcia,Data zrealizowania,Opis,Kwota,Opłata,Waluta,State,Saldo
        Zasilenie,Bieżące,2025-09-08 15:08:13,2025-09-08 15:08:13,Top-up by *1234,500.00,0.00,PLN,ZAKOŃCZONO,500.00
        Płatność kartą,Bieżące,2025-10-12 07:42:41,2025-10-13 03:41:34,Café Łódź,-22.77,0.00,PLN,ZAKOŃCZONO,477.23
        Płatność kartą,Bieżące,2025-10-12 09:00:00,2025-10-13 03:41:34,"Sklep ""Pod Lipą"", Gdańsk",-10.00,0.50,PLN,ZAKOŃCZONO,466.73
        Wymiana,Bieżące,2025-10-14 20:50:02,2025-10-14 20:50:02,Wymieniono na EUR,-100.00,0.00,PLN,ZAKOŃCZONO,366.73
        Wymiana,Bieżące,2025-10-14 20:50:02,2025-10-14 20:50:02,Wymieniono z PLN,23.40,0.00,EUR,ZAKOŃCZONO,23.40
        Płatność kartą,Bieżące,2025-10-15 11:00:00,,Kino,-30.00,0.00,PLN,COFNIĘTO,366.73
        Bankomat,Bieżące,2025-10-16 12:00:00,2025-10-16 12:00:00,Cash at ATM,-50.00,0.00,PLN,ZAKOŃCZONO,316.73
    """.trimIndent()

    private val revolutEnglish = revolutPolish
        .replace(
            "Rodzaj,Produkt,Data rozpoczęcia,Data zrealizowania,Opis,Kwota,Opłata,Waluta,State,Saldo",
            "Type,Product,Started Date,Completed Date,Description,Amount,Fee,Currency,State,Balance",
        )
        .replace("Zasilenie,Bieżące", "TOPUP,Current").replace("Płatność kartą,Bieżące", "CARD_PAYMENT,Current")
        .replace("Wymiana,Bieżące", "EXCHANGE,Current").replace("Bankomat,Bieżące", "ATM,Current")
        .replace("ZAKOŃCZONO", "COMPLETED").replace("COFNIĘTO", "REVERTED")

    @Test
    fun `a Revolut export is read with fees, currencies and types`() {
        val result = readStatement(revolutPolish.toByteArray()) as StatementReadResult.Read

        assertEquals("Revolut", result.bankName)
        assertEquals(1, result.skippedCount)
        assertEquals(listOf(50000L, -2277L, -1050L, -10000L, 2340L, -5000L), result.rows.map { it.amountMinor })
        assertEquals(listOf("PLN", "PLN", "PLN", "PLN", "EUR", "PLN"), result.rows.map { it.currencyCode })
        assertEquals(LocalDate.of(2025, 10, 12), result.rows[1].date)
        assertEquals("Café Łódź", result.rows[1].payee)
        assertEquals("Sklep \"Pod Lipą\", Gdańsk", result.rows[2].payee)
        assertEquals(
            listOf(
                RowSuggestion.TRANSFER, RowSuggestion.EXPENSE, RowSuggestion.EXPENSE,
                RowSuggestion.EXCHANGE, RowSuggestion.EXCHANGE, RowSuggestion.TRANSFER,
            ),
            result.rows.map { it.suggestion },
        )
    }

    @Test
    fun `both sides of a Revolut exchange share an exchange key that other rows lack`() {
        val rows = (readStatement(revolutPolish.toByteArray()) as StatementReadResult.Read).rows

        val exchangeKey = "revolut:2025-10-14 20:50:02"
        assertEquals(listOf(null, null, null, exchangeKey, exchangeKey, null), rows.map { it.exchangeKey })
    }

    @Test
    fun `Revolut exports in Polish and English give the same keys`() {
        val polish = readStatement(revolutPolish.toByteArray()) as StatementReadResult.Read
        val english = readStatement(revolutEnglish.toByteArray()) as StatementReadResult.Read

        assertEquals(polish.rows.map { it.importKey }, english.rows.map { it.importKey })
        assertEquals(polish.rows.map { it.suggestion }, english.rows.map { it.suggestion })
        assertEquals(polish.rows.map { it.exchangeKey }, english.rows.map { it.exchangeKey })
    }

    @Test
    fun `Revolut gives the balance after the last completed operation in each currency`() {
        val expected = listOf(
            // Two payments completed in the same second: the later one in the file is the last.
            // The reverted payment after them doesn't count, and the ATM withdrawal is the last.
            StatementBalance(LocalDate.of(2025, 10, 16), 31673L, "PLN"),
            StatementBalance(LocalDate.of(2025, 10, 14), 2340L, "EUR"),
        )

        assertEquals(expected, (readStatement(revolutPolish.toByteArray()) as StatementReadResult.Read).balances)
        assertEquals(expected, (readStatement(revolutEnglish.toByteArray()) as StatementReadResult.Read).balances)
    }

    @Test
    fun `the last completed operation is found by its completion time, not by the file's order`() {
        val lines = revolutPolish.lines()
        // The ATM withdrawal, completed last, moved to the top of the rows.
        val reordered = (listOf(lines[0], lines.last()) + lines.drop(1).dropLast(1)).joinToString("\n")

        assertEquals(
            StatementBalance(LocalDate.of(2025, 10, 16), 31673L, "PLN"),
            (readStatement(reordered.toByteArray()) as StatementReadResult.Read).balances.first(),
        )
    }

    @Test
    fun `a CSV in Windows-1250 with semicolons is read`() {
        val csv = "Data transakcji;Kwota;Waluta;Odbiorca;Nadawca;Opis;Status;Data zaksięgowania;Data odrzucenia;Typ transakcji\r\n" +
            "13.11.2026;-1 234,56;PLN;Żabka;;Zakupy;Zrealizowana;14.11.2026;;Transakcja kartą\r\n"

        val result = readStatement(csv.toByteArray(Charset.forName("windows-1250"))) as StatementReadResult.Read

        assertEquals(-123456L, result.rows.single().amountMinor)
        assertEquals("Żabka", result.rows.single().payee)
    }

    @Test
    fun `a BNP Paribas export is read and pending or rejected operations are skipped`() {
        val header = listOf(
            "Data transakcji", "Data zaksięgowania", "Data odrzucenia", "Kwota", "Waluta", "Nadawca", "Odbiorca",
            "Opis", "Produkt", "Typ transakcji", "Kwota zlecenia", "Waluta zlecenia", "Status", "Saldo po transakcji",
        )
        val rows = listOf(
            // Pending: no booking date yet.
            listOf(46339, "", "", -28.36, "PLN", "", "LIDL WARSZAWA", "Blokada środków", "Konto", "Blokada środków", -28.36, "PLN", "W trakcie realizacji", ""),
            listOf(46338, 46339, "", -30.82, "PLN", "", "ŻABKA KRAKÓW", "Karta 5168 Żabka", "Konto", "Transakcja kartą", -30.82, "PLN", "Zrealizowana", 969.18),
            listOf(46337, 46337, "", 1000, "PLN", "Jan Przykładowy", "", "Zwrot pożyczki", "Konto", "Przelew przychodzący", 1000, "PLN", "Zrealizowana", 1000),
            listOf(46336, 46336, "", -200, "PLN", "", "", "Wypłata z bankomatu", "Konto", "Operacja gotówkowa", -200, "PLN", "Zrealizowana", 0),
            // Rejected.
            listOf(46335, "", 46336, -15, "PLN", "", "Sklep", "Odrzucona", "Konto", "Transakcja kartą", -15, "PLN", "Odrzucona", ""),
        )

        val result = readStatement(xlsx(header, rows)) as StatementReadResult.Read

        assertEquals("BNP Paribas", result.bankName)
        assertEquals(2, result.skippedCount)
        assertEquals(listOf(-3082L, 100000L, -20000L), result.rows.map { it.amountMinor })
        assertEquals(LocalDate.of(2026, 11, 12), result.rows[0].date)
        assertEquals(listOf("ŻABKA KRAKÓW", "Jan Przykładowy", "Wypłata z bankomatu"), result.rows.map { it.payee })
        assertEquals("Karta 5168 Żabka", result.rows[0].description)
        assertEquals(
            listOf(RowSuggestion.EXPENSE, RowSuggestion.INCOME, RowSuggestion.TRANSFER),
            result.rows.map { it.suggestion },
        )
        // Newest first: the balance after the top booked row, on the latest booking day. The
        // pending payment above it isn't in it.
        assertEquals(listOf(StatementBalance(LocalDate.of(2026, 11, 13), 96918L, "PLN")), result.balances)
    }

    @Test
    fun `a party's account number and address are left out of the payee but kept in the key`() {
        val header = listOf(
            "Data transakcji", "Data zaksięgowania", "Data odrzucenia", "Kwota", "Waluta", "Nadawca", "Odbiorca",
            "Opis", "Produkt", "Typ transakcji", "Kwota zlecenia", "Waluta zlecenia", "Status", "Saldo po transakcji",
        )
        val owner = "11222233334444555566667777\nKOWALSKA ANNA\nUL. DŁUGA 12/3\n00-001 WARSZAWA\nPL"
        val company = "99888877776666555544443333\nFIRMA SP. Z O.O.\nALEJA ZIELONA 18\n02-653 WARSZAWA PL"
        val rows = listOf(
            listOf(46338, 46338, "", -930, "PLN", owner, "12 1234 5678 9012 3456 7890 1234\nJan Przykładowy", "Pokój", "Konto", "Przelew wychodzący", -930, "PLN", "Zrealizowana", 70),
            listOf(46337, 46337, "", 5000, "PLN", company, owner, "Wynagrodzenie", "Konto", "Przelew przychodzący", 5000, "PLN", "Zrealizowana", 1000),
            // Only the account number is known, so the description names the payment.
            listOf(46336, 46336, "", 20, "PLN", "55666677778888999900001111", owner, "Zwrot za bilety", "Konto", "Przelew przychodzący", 20, "PLN", "Zrealizowana", -4000),
        )

        val result = readStatement(xlsx(header, rows)) as StatementReadResult.Read

        assertEquals(listOf("Jan Przykładowy", "FIRMA SP. Z O.O.", "Zwrot za bilety"), result.rows.map { it.payee })
        // Keys are made from the cells as written, as they were before names were read this way.
        assertTrue(result.rows[0].importKey.contains(":12 1234 5678 9012 3456 7890 1234 Jan Przykładowy:"))
        assertTrue(result.rows[1].importKey.contains(":99888877776666555544443333 FIRMA SP. Z O.O. ALEJA ZIELONA 18 02-653 WARSZAWA PL:"))
        // The numbers are read apart from the names: the other party's on each row, and the owner's for the statement.
        assertEquals(
            listOf("12123456789012345678901234", "99888877776666555544443333", "55666677778888999900001111"),
            result.rows.map { it.counterpartyAccountNumber },
        )
        assertEquals("11222233334444555566667777", result.accountNumber)
    }

    @Test
    fun `a BNP card payment is titled by the shop, without the owner who holds the card, whose name is returned`() {
        val header = listOf(
            "Data transakcji", "Data zaksięgowania", "Data odrzucenia", "Kwota", "Waluta", "Nadawca", "Odbiorca",
            "Opis", "Produkt", "Typ transakcji", "Kwota zlecenia", "Waluta zlecenia", "Status", "Saldo po transakcji",
        )
        val owner = "11222233334444555566667777\nKOWALSKA ANNA MARIA\nUL. DŁUGA 12/3\n00-001 WARSZAWA"
        val card = "424242------1234 ANNA MARIA KOWALSKA RADOM ZABKA Z1234 K.1 POL 6,99 PLN 2026-11-12"
        val rows = listOf(
            listOf(46338, 46339, "", -6.99, "PLN", "11222233334444555566667777", "", card, "Karta", "Transakcja kartą", -6.99, "PLN", "Zrealizowana", 93.01),
            // Her own transfer from another bank names her, and that name stays.
            listOf(46337, 46337, "", 100, "PLN", "99888877776666555544443333\nAnna Kowalska", owner, "Przelew", "Konto", "Przelew przychodzący", 100, "PLN", "Zrealizowana", 100),
        )

        val result = readStatement(xlsx(header, rows)) as StatementReadResult.Read

        assertEquals(listOf("ZABKA Z1234 K.1", "Anna Kowalska"), result.rows.map { it.payee })
        // Her name as the bank writes it on her side of the transfer, for recognising her elsewhere.
        assertEquals(setOf("KOWALSKA ANNA MARIA"), result.ownerNames)
        assertEquals("ANNA MARIA KOWALSKA RADOM ZABKA Z1234 K.1 POL", result.rows[0].description)
        assertTrue(result.rows[0].importKey.contains(":$card:$card"))
    }

    @Test
    fun `a file without a balance column is read without a balance`() {
        val csv = "Data transakcji;Kwota;Waluta;Odbiorca;Nadawca;Opis;Status;Data zaksięgowania;Data odrzucenia;Typ transakcji\n" +
            "13.11.2026;-2,00;PLN;Kawiarnia;;Kawa;Zrealizowana;13.11.2026;;Transakcja kartą\n"

        val result = readStatement(csv.toByteArray()) as StatementReadResult.Read

        assertEquals(1, result.rows.size)
        assertEquals(emptyList<StatementBalance>(), result.balances)
    }

    @Test
    fun `identical operations on one day keep separate keys`() {
        val csv = "Data transakcji;Kwota;Waluta;Odbiorca;Nadawca;Opis;Status;Data zaksięgowania;Data odrzucenia;Typ transakcji\n" +
            "13.11.2026;-2,00;PLN;Kawiarnia;;Kawa;Zrealizowana;13.11.2026;;Transakcja kartą\n" +
            "13.11.2026;-2,00;PLN;Kawiarnia;;Kawa;Zrealizowana;13.11.2026;;Transakcja kartą\n"

        val keys = (readStatement(csv.toByteArray()) as StatementReadResult.Read).rows.map { it.importKey }

        assertEquals(2, keys.toSet().size)
        assertTrue(keys[1].endsWith("#2"))
    }

    @Test
    fun `a table from an unknown bank is returned with its header for matching`() {
        val result = readStatement("Dzień;Ile;Komu\n2026-11-13;-5,00;Piekarnia\n".toByteArray())

        assertEquals(listOf("Dzień", "Ile", "Komu"), (result as StatementReadResult.UnknownTable).table.header)
        assertEquals(listOf(listOf("2026-11-13", "-5,00", "Piekarnia")), result.table.rows)
    }

    @Test
    fun `a file that isn't a statement is unreadable`() {
        assertEquals(StatementReadResult.Unreadable, readStatement(byteArrayOf()))
        assertEquals(StatementReadResult.Unreadable, readStatement("PK\u0003\u0004 broken".toByteArray()))
        assertEquals(StatementReadResult.Unreadable, readStatement("just one line of text".toByteArray()))
    }

    /** Builds an XLSX the way BNP's is laid out: text as shared strings, numbers as plain cells. */
    private fun xlsx(header: List<String>, rows: List<List<Any>>): ByteArray {
        val strings = mutableListOf<String>()
        fun cell(column: Int, row: Int, value: Any): String {
            val ref = "${'A' + column}$row"
            return when (value) {
                is Number -> "<c r=\"$ref\" s=\"4\"><v>$value</v></c>"
                "" -> "<c r=\"$ref\" s=\"5\"/>"
                else -> {
                    strings.add(value.toString())
                    "<c r=\"$ref\" t=\"s\"><v>${strings.size - 1}</v></c>"
                }
            }
        }
        val sheetRows = (listOf(header) + rows).mapIndexed { index, values ->
            "<row r=\"${index + 1}\">" + values.mapIndexed { column, value -> cell(column, index + 1, value) }.joinToString("") + "</row>"
        }
        val sheet = """<?xml version="1.0" encoding="UTF-8"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>${sheetRows.joinToString("")}</sheetData></worksheet>"""
        // The first string is split into two runs, as Excel does for mixed formatting.
        val sharedStrings = """<?xml version="1.0" encoding="UTF-8"?><sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
            strings.mapIndexed { i, s ->
                if (i == 0) "<si><r><t>${s.take(4).xml()}</t></r><r><t xml:space=\"preserve\">${s.drop(4).xml()}</t></r></si>"
                else "<si><t>${s.xml()}</t></si>"
            }.joinToString("") + "</sst>"

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            mapOf("xl/worksheets/sheet1.xml" to sheet, "xl/sharedStrings.xml" to sharedStrings).forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun String.xml() = replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}

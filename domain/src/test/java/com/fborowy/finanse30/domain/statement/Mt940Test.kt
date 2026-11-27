package com.fborowy.finanse30.domain.statement

import java.nio.charset.Charset
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Uses a made-up statement laid out like ING's MT940 export, which is written in code page 852. */
class Mt940Test {

    private val statement = """
        :20:MT940
        :25:/PL61105000000000000000000001
        :28C:00008
        :60F:C260907PLN623,75
        :61:2608170817D24,06S04164005735619
        :86:041
        :86:041~00IK07
        ~20Płatność zbliżeniowa BLIK
        ~21Nr transakcji 1234567890~22
        ~23~24
        ~25
        ~3010500000~3100000000000000
        ~32ŻABKA Z1234 K.1 ~33WARSZAWA
        ~34041
        :61:2609170917D82,10S07397305809972
        :86:073
        :86:073~00VE02
        ~20Płatność kartą 14.09.2026
        ~21Nr karty 4246xx0000~22
        ~23~24
        ~25
        ~3010500000~31000000/00000
        ~32Księgarnia Świat Książki ~33Kraków
        ~34073
        :61:2609190919C341,00S03464021068336
        :86:034
        :86:034~00WDO1
        ~20Zwrot za bilety
        ~21PL00000000000000000000000000~22
        ~23~24
        ~25
        ~3010500000~3100000000000000
        ~32Jan Przykładowy
        ~38PL22203000000000000000000002
        ~34034
        :61:2609200920D200,00S03464021068400
        :86:070
        :86:070~00WB01
        ~20Wypłata gotówki z bankomatu
        ~21~22
        ~32BANKOMAT ING ~33WARSZAWA
        ~34070
        :62F:C260920PLN658,59
        :64:C260920PLN658,59
    """.trimIndent().replace("\n", "\r\n")

    private fun readCp852() = readStatement(encodeCp852(statement)) as StatementReadResult.Read

    @Test
    fun `an ING statement is read with its payees, titles and signed amounts`() {
        val result = readCp852()

        assertEquals("ING", result.bankName)
        assertEquals(0, result.skippedCount)
        assertEquals(listOf(-2406L, -8210L, 34100L, -20000L), result.rows.map { it.amountMinor })
        assertTrue(result.rows.all { it.currencyCode == "PLN" })
        assertEquals("ŻABKA Z1234 K.1 WARSZAWA", result.rows[0].payee)
        assertEquals("Płatność zbliżeniowa BLIK Nr transakcji 1234567890", result.rows[0].description)
        assertEquals("Księgarnia Świat Książki Kraków", result.rows[1].payee)
        assertEquals("Jan Przykładowy", result.rows[2].payee)
    }

    @Test
    fun `the statement's account number and the other party's are read`() {
        val result = readCp852()

        assertEquals("61105000000000000000000001", result.accountNumber)
        assertEquals(listOf(null, null, "22203000000000000000000002", null), result.rows.map { it.counterpartyAccountNumber })
    }

    @Test
    fun `the rows add up to the change in the statement balance`() {
        assertEquals(65859L - 62375L, readCp852().rows.sumOf { it.amountMinor })
    }

    @Test
    fun `the closing balance is read with its date and sign`() {
        assertEquals(
            listOf(StatementBalance(LocalDate.of(2026, 9, 20), 65859L, "PLN")),
            readCp852().balances,
        )

        val overdrawn = statement.replace(":62F:C260920PLN658,59", ":62F:D260920PLN12,30")
        assertEquals(
            listOf(StatementBalance(LocalDate.of(2026, 9, 20), -1230L, "PLN")),
            (readStatement(encodeCp852(overdrawn)) as StatementReadResult.Read).balances,
        )
    }

    @Test
    fun `an intermediate balance that only ends a page is not used`() {
        val paged = statement.replace(":62F:C260920PLN658,59", ":62M:C260920PLN658,59")

        assertEquals(emptyList<StatementBalance>(), (readStatement(encodeCp852(paged)) as StatementReadResult.Read).balances)
    }

    @Test
    fun `a card payment is dated by the day it was made, not the day it was booked`() {
        val rows = readCp852().rows

        assertEquals(LocalDate.of(2026, 8, 17), rows[0].date)
        assertEquals(LocalDate.of(2026, 9, 14), rows[1].date)
    }

    @Test
    fun `money out is an expense, money in an income and a cash withdrawal a transfer`() {
        assertEquals(
            listOf(RowSuggestion.EXPENSE, RowSuggestion.EXPENSE, RowSuggestion.INCOME, RowSuggestion.TRANSFER),
            readCp852().rows.map { it.suggestion },
        )
    }

    @Test
    fun `import keys are unique and the same when the file is read again`() {
        val keys = readCp852().rows.map { it.importKey }

        assertEquals(keys.size, keys.toSet().size)
        assertEquals(keys, readCp852().rows.map { it.importKey })
    }

    @Test
    fun `the same statement in UTF-8 or Windows-1250 reads the same`() {
        val expected = readCp852().rows

        listOf(Charsets.UTF_8, Charset.forName("windows-1250")).forEach { charset ->
            val rows = (readStatement(statement.toByteArray(charset)) as StatementReadResult.Read).rows
            assertEquals(charset.name(), expected, rows)
        }
    }

    private fun encodeCp852(text: String): ByteArray {
        val polish = mapOf(
            'Ą' to 0xA4, 'ą' to 0xA5, 'Ć' to 0x8F, 'ć' to 0x86, 'Ę' to 0xA8, 'ę' to 0xA9,
            'Ł' to 0x9D, 'ł' to 0x88, 'Ń' to 0xE3, 'ń' to 0xE4, 'Ó' to 0xE0, 'ó' to 0xA2,
            'Ś' to 0x97, 'ś' to 0x98, 'Ź' to 0x8D, 'ź' to 0xAB, 'Ż' to 0xBD, 'ż' to 0xBE,
        )
        return ByteArray(text.length) { i -> (polish[text[i]] ?: text[i].code).toByte() }
    }
}

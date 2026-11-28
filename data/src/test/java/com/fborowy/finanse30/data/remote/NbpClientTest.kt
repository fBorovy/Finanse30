package com.fborowy.finanse30.data.remote

import com.fborowy.finanse30.domain.model.ExchangeRate
import java.math.BigDecimal
import java.time.LocalDate
import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** Answers as NBP gave them on 2026-11-28. */
class NbpClientTest {

    @Test
    fun `each table of an answer becomes a rate of its currency and day`() {
        val answer = """
            {"table":"A","currency":"euro","code":"EUR","rates":[
            {"no":"226/A/NBP/2026","effectiveDate":"2026-11-20","mid":4.4559},
            {"no":"227/A/NBP/2026","effectiveDate":"2026-11-23","mid":4.4556}]}
        """.trimIndent()

        assertEquals(
            listOf(
                ExchangeRate("EUR", LocalDate.of(2026, 11, 20), BigDecimal("4.4559")),
                ExchangeRate("EUR", LocalDate.of(2026, 11, 23), BigDecimal("4.4556")),
            ),
            parseNbpRates(answer),
        )
    }

    @Test
    fun `small rates of table B keep all their digits`() {
        val answer = """
            {"table":"B","currency":"afgani (Afganistan)","code":"AFN","rates":[
            {"no":"046/B/NBP/2026","effectiveDate":"2026-11-18","mid":0.060699}]}
        """.trimIndent()

        val rate = parseNbpRates(answer).single()

        assertEquals(0, BigDecimal("0.060699").compareTo(rate.plnPerUnit))
    }

    @Test
    fun `an answer that isn't NBP's rates can't be read`() {
        assertThrows(JSONException::class.java) { parseNbpRates("404 NotFound - Not Found - Brak danych") }
    }
}

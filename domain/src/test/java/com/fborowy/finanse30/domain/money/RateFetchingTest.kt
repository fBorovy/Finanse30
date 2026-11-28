package com.fborowy.finanse30.domain.money

import com.fborowy.finanse30.domain.model.DateRange
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RateFetchingTest {

    private val today = LocalDate.of(2026, 11, 28)
    private val yesterday = today.minusDays(1)

    @Test
    fun `zloty alone needs no rates`() {
        assertEquals(emptyList<RateRequest>(), rateRequests(mapOf("PLN" to date(2025, 1, 1)), "PLN", emptyMap(), today))
    }

    @Test
    fun `a currency's tables are fetched from three weeks before its first entry up to yesterday`() {
        val requests = rateRequests(mapOf("PLN" to date(2024, 1, 1), "EUR" to date(2026, 10, 1)), "PLN", emptyMap(), today)

        assertEquals(listOf(RateRequest("EUR", DateRange(date(2026, 9, 10), yesterday))), requests)
    }

    @Test
    fun `a long history is fetched in pieces of at most 367 days, oldest first`() {
        val requests = rateRequests(mapOf("EUR" to date(2024, 1, 15)), "PLN", emptyMap(), today)

        assertEquals(3, requests.size)
        assertEquals(date(2023, 12, 25), requests.first().range.from)
        assertEquals(yesterday, requests.last().range.to)
        assertTrue(requests.all { it.range.dayCount() <= NBP_MAX_DAYS })
        requests.zipWithNext { a, b -> assertEquals(a.range.to.plusDays(1), b.range.from) }
    }

    @Test
    fun `days already fetched aren't asked for again`() {
        val fetched = mapOf("EUR" to DateRange(date(2026, 9, 10), date(2026, 11, 20)))

        assertEquals(
            listOf(RateRequest("EUR", DateRange(date(2026, 11, 21), yesterday))),
            rateRequests(mapOf("EUR" to date(2026, 10, 1)), "PLN", fetched, today),
        )
        val upToYesterday = mapOf("EUR" to DateRange(date(2026, 9, 10), yesterday))
        assertEquals(emptyList<RateRequest>(), rateRequests(mapOf("EUR" to date(2026, 10, 1)), "PLN", upToYesterday, today))
    }

    @Test
    fun `an older entry adds earlier pieces, fetched back in time from what is there`() {
        val fetched = mapOf("EUR" to DateRange(date(2026, 9, 10), yesterday))

        val requests = rateRequests(mapOf("EUR" to date(2024, 3, 1)), "PLN", fetched, today)

        assertEquals(date(2026, 9, 9), requests.first().range.to)
        assertEquals(date(2024, 2, 9), requests.last().range.from)
        requests.zipWithNext { newer, older -> assertEquals(newer.range.from.minusDays(1), older.range.to) }
    }

    @Test
    fun `a preferred currency other than zloty is needed from the first entry in any currency`() {
        val firstEntries = mapOf("PLN" to date(2026, 10, 1), "EUR" to date(2026, 11, 1))

        val requests = rateRequests(firstEntries, "USD", emptyMap(), today)

        assertEquals(
            listOf(
                RateRequest("EUR", DateRange(date(2026, 10, 11), yesterday)),
                RateRequest("USD", DateRange(date(2026, 9, 10), yesterday)),
            ),
            requests,
        )
    }

    @Test
    fun `tables start no earlier than NBP's first and end yesterday even for a future entry`() {
        val old = rateRequests(mapOf("EUR" to date(2001, 6, 1)), "PLN", emptyMap(), today)
        assertEquals(NBP_FIRST_DATE, old.first().range.from)

        val future = rateRequests(mapOf("EUR" to date(2027, 1, 10)), "PLN", emptyMap(), today)
        assertEquals(listOf(RateRequest("EUR", DateRange(date(2026, 11, 7), yesterday))), future)
    }

    private fun date(year: Int, month: Int, day: Int) = LocalDate.of(year, month, day)

    private fun DateRange.dayCount(): Long = ChronoUnit.DAYS.between(from, to) + 1
}

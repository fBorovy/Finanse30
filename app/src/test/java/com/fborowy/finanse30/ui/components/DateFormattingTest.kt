package com.fborowy.finanse30.ui.components

import java.time.LocalDate
import java.util.Locale
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class DateFormattingTest {

    private val originalTimeZone = TimeZone.getDefault()

    @After
    fun restoreTimeZone() {
        TimeZone.setDefault(originalTimeZone)
    }

    @Test
    fun `picker conversion keeps the same day in every time zone`() {
        val date = LocalDate.of(2026, 3, 29)
        listOf("Europe/Warsaw", "America/Los_Angeles", "Pacific/Auckland", "UTC").forEach { zone ->
            TimeZone.setDefault(TimeZone.getTimeZone(zone))
            assertEquals(zone, date, datePickerMillisToLocalDate(date.toDatePickerMillis()))
        }
    }

    @Test
    fun `picker millis are midnight UTC`() {
        assertEquals(0L, LocalDate.of(1970, 1, 1).toDatePickerMillis())
        assertEquals(86_400_000L, LocalDate.of(1970, 1, 2).toDatePickerMillis())
    }

    @Test
    fun `dates are displayed in Polish style on a Polish phone`() {
        assertEquals("5.11.2026", LocalDate.of(2026, 11, 5).toDisplayText(POLISH))
        assertEquals("31.01.2026", LocalDate.of(2026, 1, 31).toDisplayText(POLISH))
        assertEquals("05.11", LocalDate.of(2026, 11, 5).toShortDayText(POLISH))
    }

    @Test
    fun `dates follow the phone's own style on any other phone`() {
        assertEquals("Nov 5, 2026", LocalDate.of(2026, 11, 5).toDisplayText(Locale.US))
        assertEquals("5 Nov 2026", LocalDate.of(2026, 11, 5).toDisplayText(Locale.UK))
        assertEquals("Nov 5", LocalDate.of(2026, 11, 5).toShortDayText(Locale.US))
    }

    private companion object {
        val POLISH: Locale = Locale.forLanguageTag("pl-PL")
    }
}

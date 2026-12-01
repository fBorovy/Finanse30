package com.fborowy.finanse30.ui.components

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

private val POLISH_DATE = DateTimeFormatter.ofPattern("d.MM.yyyy")
private val POLISH_DAY = DateTimeFormatter.ofPattern("dd.MM")

/**
 * "5.12.2026" on a phone in Polish. On any other, the phone's own medium date, such as
 * "Dec 5, 2026" in the US or "5 Dec 2026" in the UK, which neither side can misread.
 */
fun LocalDate.toDisplayText(locale: Locale = Locale.getDefault()): String =
    if (locale.language == "pl") {
        format(POLISH_DATE)
    } else {
        format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
    }

/** A day without its year, for chart labels: "05.12" in Polish, "Dec 5" otherwise. */
fun LocalDate.toShortDayText(locale: Locale = Locale.getDefault()): String =
    if (locale.language == "pl") format(POLISH_DAY) else format(DateTimeFormatter.ofPattern("MMM d", locale))

/**
 * Material's date picker represents a day as midnight UTC. These conversions must use UTC rather
 * than the device's time zone, or the chosen date can land on the previous day.
 */
fun LocalDate.toDatePickerMillis(): Long =
    atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

fun datePickerMillisToLocalDate(millis: Long): LocalDate =
    Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()

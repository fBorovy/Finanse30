package com.fborowy.finanse30.ui.components

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val DATE_FORMAT = DateTimeFormatter.ofPattern("d.MM.yyyy")

fun LocalDate.toDisplayText(): String = format(DATE_FORMAT)

/**
 * Material's date picker represents a day as midnight UTC. These conversions must use UTC rather
 * than the device's time zone, or the chosen date can land on the previous day.
 */
fun LocalDate.toDatePickerMillis(): Long =
    atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

fun datePickerMillisToLocalDate(millis: Long): LocalDate =
    Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()

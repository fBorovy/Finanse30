package com.fborowy.finanse30.domain.money

import com.fborowy.finanse30.domain.model.DateRange
import com.fborowy.finanse30.domain.model.DEFAULT_CURRENCY_CODE
import java.time.LocalDate

/** The first day NBP's web API has tables for. */
val NBP_FIRST_DATE: LocalDate = LocalDate.of(2002, 1, 2)

/** The most days NBP's web API gives in one request; it refuses a range more than 367 days long. */
const val NBP_MAX_DAYS = 367L

/**
 * How far before a currency's first entry its tables are needed. An entry uses the last table before
 * its day, and table B is published weekly, so with holidays that one can be two weeks old or more.
 */
const val RATE_LOOKBACK_DAYS = 21L

/** NBP's rates of [currencyCode] for the days in [range] are to be fetched. */
data class RateRequest(val currencyCode: String, val range: DateRange)

/**
 * The rates still to fetch so that every entry can be converted.
 *
 * [firstEntryDates] gives each currency with entries the date of its first one. A currency other
 * than złoty needs its tables from [RATE_LOOKBACK_DAYS] before that date, and a [preferredCurrencyCode]
 * other than złoty needs them from before the first entry in any currency, as every entry is shown
 * in it. Tables are needed up to yesterday only: today's comes out during the day, and an entry uses
 * the last table before its day. [fetched] gives each currency the days already fetched, in one
 * piece, and those aren't asked for again.
 *
 * Each request covers at most [NBP_MAX_DAYS], none before [NBP_FIRST_DATE]. They come in an order
 * in which each one adjoins what was fetched before it, going back in time for earlier days and
 * forward for later ones, so stopping at a failed request leaves the fetched days in one piece.
 */
fun rateRequests(
    firstEntryDates: Map<String, LocalDate>,
    preferredCurrencyCode: String,
    fetched: Map<String, DateRange>,
    today: LocalDate,
): List<RateRequest> {
    val needed = firstEntryDates.filterKeys { it != DEFAULT_CURRENCY_CODE }.toMutableMap()
    val firstOfAll = firstEntryDates.values.minOrNull()
    if (preferredCurrencyCode != DEFAULT_CURRENCY_CODE && firstOfAll != null) {
        needed[preferredCurrencyCode] = minOf(firstOfAll, needed[preferredCurrencyCode] ?: firstOfAll)
    }

    val yesterday = today.minusDays(1)
    return needed.toSortedMap().flatMap { (code, firstEntry) ->
        // An entry dated in the future uses the newest table, so its range ends yesterday too.
        val from = maxOf(minOf(firstEntry, today).minusDays(RATE_LOOKBACK_DAYS), NBP_FIRST_DATE)
        if (from.isAfter(yesterday)) return@flatMap emptyList()
        val done = fetched[code]
        if (done == null) {
            chunksForward(code, from, yesterday)
        } else {
            val earlier = if (from.isBefore(done.from)) chunksBackward(code, from, done.from.minusDays(1)) else emptyList()
            val later = if (done.to.isBefore(yesterday)) chunksForward(code, done.to.plusDays(1), yesterday) else emptyList()
            earlier + later
        }
    }
}

private fun chunksForward(code: String, from: LocalDate, to: LocalDate): List<RateRequest> =
    generateSequence(from) { it.plusDays(NBP_MAX_DAYS) }
        .takeWhile { !it.isAfter(to) }
        .map { start -> RateRequest(code, DateRange(start, minOf(start.plusDays(NBP_MAX_DAYS - 1), to))) }
        .toList()

private fun chunksBackward(code: String, from: LocalDate, to: LocalDate): List<RateRequest> =
    generateSequence(to) { it.minusDays(NBP_MAX_DAYS) }
        .takeWhile { !it.isBefore(from) }
        .map { end -> RateRequest(code, DateRange(maxOf(end.minusDays(NBP_MAX_DAYS - 1), from), end)) }
        .toList()

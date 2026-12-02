package com.fborowy.finanse30.domain.money

import com.fborowy.finanse30.domain.model.ExchangeRate
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/** NBP publishes every rate in złoty, so any conversion goes through it. */
private const val RATE_CURRENCY_CODE = "PLN"

/**
 * Converts amounts between currencies with NBP's [rates], going through złoty when neither side is
 * złoty. Results are rounded to hundredths, half up unless asked otherwise, and are null when a
 * rate is missing.
 */
class Rates(rates: List<ExchangeRate>) {

    private val byCurrency: Map<String, List<ExchangeRate>> =
        rates.groupBy { it.currencyCode }.mapValues { (_, list) -> list.sortedBy { it.date } }

    /**
     * [amount] of an entry dated [date] in [toCurrencyCode], at the rates of the last table
     * published before that day, as Polish rules count a day's transactions. [rounding] rounds
     * the result to hundredths.
     */
    fun convert(
        amount: CurrencyAmount,
        date: LocalDate,
        toCurrencyCode: String,
        rounding: RoundingMode = RoundingMode.HALF_UP,
    ): Long? = convert(amount, toCurrencyCode, rounding) { code -> rateBefore(code, date) }

    /** [amount] in [toCurrencyCode] at the newest rates, for what an account holds now. */
    fun convertAtLatest(amount: CurrencyAmount, toCurrencyCode: String): Long? =
        convert(amount, toCurrencyCode, RoundingMode.HALF_UP) { code -> byCurrency[code]?.lastOrNull()?.plnPerUnit }

    private fun convert(
        amount: CurrencyAmount,
        toCurrencyCode: String,
        rounding: RoundingMode,
        rateOf: (String) -> BigDecimal?,
    ): Long? {
        if (amount.currencyCode == toCurrencyCode) return amount.amountMinor
        val from = plnPerUnit(amount.currencyCode, rateOf) ?: return null
        val to = plnPerUnit(toCurrencyCode, rateOf) ?: return null
        return BigDecimal.valueOf(amount.amountMinor)
            .multiply(from)
            .divide(to, 0, rounding)
            .longValueExact()
    }

    private fun plnPerUnit(code: String, rateOf: (String) -> BigDecimal?): BigDecimal? =
        if (code == RATE_CURRENCY_CODE) BigDecimal.ONE else rateOf(code)

    private fun rateBefore(code: String, date: LocalDate): BigDecimal? =
        byCurrency[code]?.lastOrNull { it.date.isBefore(date) }?.plnPerUnit
}

/** Shows amounts in [currencyCode], converted at [rates]. */
class Conversion(val rates: Rates, val currencyCode: String) {
    /**
     * [amount] of an entry dated [date] in [currencyCode], or null when it's in that currency already
     * or has no rate yet, so it's shown as it is.
     */
    fun convert(amount: CurrencyAmount, date: LocalDate): CurrencyAmount? =
        if (amount.currencyCode == currencyCode) {
            null
        } else {
            rates.convert(amount, date, currencyCode)?.let { CurrencyAmount(currencyCode, it) }
        }

    /**
     * [amounts], such as an account's balance in each currency, added up in [currencyCode] at the
     * newest rates. Null when they're all in that currency already, or one has no rate yet, so they're
     * shown as they are. Throws [ArithmeticException] if the sum overflows.
     */
    fun totalAtLatest(amounts: List<CurrencyAmount>): CurrencyAmount? {
        if (amounts.all { it.currencyCode == currencyCode }) return null
        val converted = amounts.map { rates.convertAtLatest(it, currencyCode) ?: return null }
        return CurrencyAmount(currencyCode, converted.fold(0L) { sum, amount -> Math.addExact(sum, amount) })
    }
}

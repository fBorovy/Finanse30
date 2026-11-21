package com.fborowy.finanse30.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.fborowy.finanse30.R
import com.fborowy.finanse30.domain.model.DEFAULT_CURRENCY_CODE
import com.fborowy.finanse30.domain.money.CurrencyAmount
import com.fborowy.finanse30.domain.money.formatAmount
import kotlin.math.absoluteValue

/** "zł" for the default currency, the ISO code for any other. */
@Composable
fun currencyLabel(currencyCode: String): String =
    if (currencyCode == DEFAULT_CURRENCY_CODE) stringResource(R.string.currency_pln_symbol) else currencyCode

/** A change such as "+312,40 zł" or "−50,00 EUR"; zero has no sign. */
@Composable
fun differenceText(amountMinor: Long, currencyCode: String): String =
    stringResource(
        when {
            amountMinor > 0 -> R.string.amount_income
            amountMinor < 0 -> R.string.amount_expense
            else -> R.string.amount_plain
        },
        formatAmount(amountMinor.absoluteValue),
        currencyLabel(currencyCode),
    )

/**
 * The amounts joined into one line, such as "1 200,00 zł · 50,00 EUR", with a minus sign before
 * negative ones. An empty list shows as zero in the default currency.
 */
@Composable
fun amountsText(amounts: List<CurrencyAmount>): String {
    if (amounts.isEmpty()) {
        return stringResource(R.string.amount_plain, formatAmount(0), currencyLabel(DEFAULT_CURRENCY_CODE))
    }
    val texts = amounts.map {
        stringResource(
            if (it.amountMinor < 0) R.string.amount_negative else R.string.amount_plain,
            formatAmount(it.amountMinor.absoluteValue),
            currencyLabel(it.currencyCode),
        )
    }
    return texts.joinToString(stringResource(R.string.amounts_separator))
}

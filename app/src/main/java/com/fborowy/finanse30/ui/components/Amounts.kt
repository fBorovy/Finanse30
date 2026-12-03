package com.fborowy.finanse30.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.res.stringResource
import com.fborowy.finanse30.R
import com.fborowy.finanse30.domain.model.DEFAULT_CURRENCY_CODE
import com.fborowy.finanse30.domain.money.AmountStyle
import com.fborowy.finanse30.domain.money.CurrencyAmount
import com.fborowy.finanse30.domain.money.formatAmount
import java.util.Locale
import kotlin.math.absoluteValue

/** Polish amounts on a phone in Polish, English ones on any other, like the app's text. */
fun amountStyle(locale: Locale = Locale.getDefault()): AmountStyle =
    if (locale.language == "pl") AmountStyle.POLISH else AmountStyle.ENGLISH

/** Non-negative hundredths as the phone's language writes them, without the currency: "1 234,50" or "1,234.50". */
fun displayAmount(amountMinor: Long): String = formatAmount(amountMinor, amountStyle())

/** The default currency's symbol in the phone's language ("PLN" in English), the ISO code for any other. */
@Composable
fun currencyLabel(currencyCode: String): String =
    if (currencyCode == DEFAULT_CURRENCY_CODE) stringResource(R.string.currency_pln_symbol) else currencyCode

/** A change such as "+PLN 312.40" or "−EUR 50.00"; zero has no sign. */
@Composable
fun differenceText(amountMinor: Long, currencyCode: String): String =
    stringResource(
        when {
            amountMinor > 0 -> R.string.amount_income
            amountMinor < 0 -> R.string.amount_expense
            else -> R.string.amount_plain
        },
        displayAmount(amountMinor.absoluteValue),
        currencyLabel(currencyCode),
    )

/**
 * The amounts joined into one line, such as "PLN 1,200.00 · EUR 50.00", with a minus sign before
 * negative ones. An empty list shows as zero in the default currency.
 */
@Composable
fun amountsText(amounts: List<CurrencyAmount>): String {
    if (amounts.isEmpty()) {
        return stringResource(R.string.amount_plain, displayAmount(0), currencyLabel(DEFAULT_CURRENCY_CODE))
    }
    val texts = amounts.map {
        stringResource(
            if (it.amountMinor < 0) R.string.amount_negative else R.string.amount_plain,
            displayAmount(it.amountMinor.absoluteValue),
            currencyLabel(it.currencyCode),
        )
    }
    return texts.joinToString(stringResource(R.string.amounts_separator))
}

/**
 * [amounts] as one [converted] total in [style] when given, with the amounts themselves in a smaller
 * line under it; without it, the amounts as [amountsText] writes them. Aligned to [alignment].
 */
@Composable
fun ConvertedAmounts(
    amounts: List<CurrencyAmount>,
    converted: CurrencyAmount?,
    style: TextStyle,
    modifier: Modifier = Modifier,
    alignment: Alignment.Horizontal = Alignment.End,
) {
    Column(horizontalAlignment = alignment, modifier = modifier) {
        Text(amountsText(listOfNotNull(converted).ifEmpty { amounts }), style = style)
        if (converted != null) {
            Text(
                amountsText(amounts),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

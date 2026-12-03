package com.fborowy.finanse30.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.fborowy.finanse30.R
import com.fborowy.finanse30.domain.model.Transfer

/** Where the money went: "ING → Revolut", or "Revolut: PLN → EUR" for an exchange. */
@Composable
fun transferRoute(transfer: Transfer): String =
    if (transfer.isExchange) {
        stringResource(R.string.exchange_route, transfer.fromAccountName, transfer.sentCurrencyCode, transfer.receivedCurrencyCode)
    } else {
        stringResource(R.string.transfer_route, transfer.fromAccountName, transfer.toAccountName)
    }

/** What kind of entry the transfer is: "Transfer", or "Currency exchange" for an exchange. */
@Composable
fun transferLabel(transfer: Transfer): String =
    stringResource(if (transfer.isExchange) R.string.exchange_label else R.string.transfer_label)

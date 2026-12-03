package com.fborowy.finanse30.ui.investments

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fborowy.finanse30.R
import com.fborowy.finanse30.domain.model.Account
import com.fborowy.finanse30.domain.money.ConvertedInvestment
import com.fborowy.finanse30.domain.money.ConvertedInvestmentTotals
import com.fborowy.finanse30.domain.money.CurrencyAmount
import com.fborowy.finanse30.domain.money.CurrencyGain
import com.fborowy.finanse30.domain.money.InvestmentAccount
import com.fborowy.finanse30.domain.money.InvestmentSummary
import com.fborowy.finanse30.ui.components.readableWidth
import com.fborowy.finanse30.ui.components.displayAmount
import com.fborowy.finanse30.ui.components.ConvertedAmounts
import com.fborowy.finanse30.ui.components.amountsText
import com.fborowy.finanse30.ui.components.differenceText
import com.fborowy.finanse30.ui.components.toDisplayText
import com.fborowy.finanse30.ui.theme.moneyColors
import kotlin.math.absoluteValue

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InvestmentsScreen(
    onOpenAccount: (Long) -> Unit,
    viewModel: InvestmentsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    if (state.isChoosingAccounts) {
        AccountPicker(
            accounts = state.accounts,
            onToggle = viewModel::setInvestment,
            onDismiss = viewModel::stopChoosingAccounts,
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.investments_title)) },
                actions = {
                    if (state.summary.accounts.isNotEmpty()) {
                        TextButton(onClick = viewModel::startChoosingAccounts) {
                            Text(stringResource(R.string.investments_choose_accounts))
                        }
                    }
                },
            )
        },
    ) { padding ->
        val accounts = state.summary.accounts
        if (!state.isLoading && accounts.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(stringResource(R.string.investments_empty), textAlign = TextAlign.Center)
                    Button(onClick = viewModel::startChoosingAccounts) {
                        Text(stringResource(R.string.investments_choose_accounts))
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding).readableWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Converted only where another currency than the preferred one is in it.
                val preferred = state.preferredCurrencyCode
                fun List<CurrencyAmount>.hasOther() = any { it.currencyCode != preferred }
                if (accounts.isNotEmpty()) {
                    val summary = state.summary
                    val converted = state.converted.totals
                        ?.takeIf { summary.totalNet.hasOther() || summary.totalValue.hasOther() }
                    item(key = "total") { TotalCard(summary, converted) }
                }
                items(accounts, key = { it.account.id }) { investment ->
                    val converted = state.converted.accounts[investment.account.id]
                        ?.takeIf { investment.paidIn.hasOther() || investment.withdrawn.hasOther() || investment.value.hasOther() }
                    AccountCard(investment, converted, onClick = { onOpenAccount(investment.account.id) })
                }
            }
        }
    }
}

@Composable
private fun TotalCard(summary: InvestmentSummary, converted: ConvertedInvestmentTotals?) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp).semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (summary.totalValue.isNotEmpty()) {
                Text(stringResource(R.string.investments_total_value), style = MaterialTheme.typography.titleMedium)
                ConvertedAmounts(
                    amounts = summary.totalValue,
                    converted = converted?.value,
                    style = MaterialTheme.typography.headlineSmall,
                    alignment = Alignment.Start,
                )
                GainLine(stringResource(R.string.investments_gain), converted?.gain?.let(::listOf) ?: summary.totalGain)
            }
            AmountLine(stringResource(R.string.investments_total), summary.totalNet, converted?.net)
            Text(
                stringResource(R.string.investments_total_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (summary.accountsWithoutValue > 0) {
                Text(
                    pluralStringResource(
                        R.plurals.investments_without_value,
                        summary.accountsWithoutValue,
                        summary.accountsWithoutValue,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun AccountCard(investment: InvestmentAccount, converted: ConvertedInvestment?, onClick: () -> Unit) {
    // A clickable card already reads out its contents as one item.
    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(investment.account.name, style = MaterialTheme.typography.titleMedium)
            if (investment.value.isEmpty()) {
                TextLine(stringResource(R.string.investments_value), stringResource(R.string.balance_missing))
            } else {
                AmountLine(stringResource(R.string.investments_value), investment.value, converted?.value, isEmphasised = true)
                investment.valueDate?.let {
                    Text(
                        stringResource(R.string.investments_value_date, it.toDisplayText()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                // Converted, one gain counts what the rates did as well.
                GainLine(stringResource(R.string.investments_gain), converted?.gain?.let(::listOf) ?: investment.gain)
            }
            AmountLine(stringResource(R.string.investments_paid_in), investment.paidIn, converted?.paidIn)
            AmountLine(stringResource(R.string.investments_withdrawn), investment.withdrawn, converted?.withdrawn)
            AmountLine(stringResource(R.string.investments_net), investment.net, converted?.net)
        }
    }
}

/**
 * [amounts], or the [converted] total with the amounts themselves in a smaller line under it, when
 * they're in another currency than it.
 */
@Composable
private fun AmountLine(
    label: String,
    amounts: List<CurrencyAmount>,
    converted: CurrencyAmount? = null,
    isEmphasised: Boolean = false,
) {
    if (converted == null || amounts.all { it.currencyCode == converted.currencyCode }) {
        TextLine(label, amountsText(amounts), isEmphasised = isEmphasised)
    } else {
        TextLine(label, amountsText(listOf(converted)), isEmphasised = isEmphasised, original = amountsText(amounts))
    }
}

/** Each currency's gain, such as "+120,00 zł (+15,00%)", green when all gained and red when all lost. */
@Composable
private fun GainLine(label: String, gains: List<CurrencyGain>) {
    val color = when {
        gains.all { it.amountMinor >= 0 } -> MaterialTheme.moneyColors.moneyIn
        gains.all { it.amountMinor < 0 } -> MaterialTheme.moneyColors.moneyOut
        else -> MaterialTheme.colorScheme.onSurface
    }
    val text = gains.map { gainText(it) }.joinToString(stringResource(R.string.amounts_separator))
    TextLine(label, text, isEmphasised = true, color = color)
}

@Composable
private fun gainText(gain: CurrencyGain): String {
    val amount = differenceText(gain.amountMinor, gain.currencyCode)
    val basisPoints = gain.basisPoints ?: return amount
    val percent = stringResource(
        if (basisPoints < 0) R.string.percent_negative else R.string.percent_positive,
        // Basis points are hundredths of a percent, so they format like grosze.
        displayAmount(basisPoints.absoluteValue),
    )
    return stringResource(R.string.gain_with_percent, amount, percent)
}

@Composable
private fun TextLine(
    label: String,
    value: String,
    isEmphasised: Boolean = false,
    color: Color = Color.Unspecified,
    /** The amounts a converted [value] came from, in a smaller line under it. */
    original: String? = null,
) {
    val style = if (isEmphasised) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge
    Column {
        Row {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.alignByBaseline())
            Text(
                text = value,
                style = style,
                color = color,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f).padding(start = 16.dp).alignByBaseline(),
            )
        }
        if (original != null) {
            Text(
                text = original,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun AccountPicker(
    accounts: List<Account>,
    onToggle: (accountId: Long, isInvestment: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.investments_picker_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                accounts.forEach { account ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(
                                value = account.isInvestment,
                                role = Role.Checkbox,
                                onValueChange = { onToggle(account.id, it) },
                            )
                            .padding(vertical = 4.dp),
                    ) {
                        Checkbox(checked = account.isInvestment, onCheckedChange = null)
                        Text(account.name, modifier = Modifier.padding(start = 12.dp))
                    }
                }
                Text(
                    stringResource(R.string.investments_picker_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_ok)) }
        },
    )
}

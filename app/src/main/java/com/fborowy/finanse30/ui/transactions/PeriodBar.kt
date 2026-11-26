package com.fborowy.finanse30.ui.transactions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fborowy.finanse30.R
import com.fborowy.finanse30.domain.model.DateRange
import com.fborowy.finanse30.ui.components.datePickerMillisToLocalDate
import com.fborowy.finanse30.ui.components.toDatePickerMillis
import com.fborowy.finanse30.ui.components.toDisplayText
import java.time.YearMonth

private enum class PeriodDialog { NONE, MONTH, YEAR, RANGE }

/** Shows the period the list covers, with arrows to move by a month or a year and a menu to pick another. */
@Composable
fun PeriodBar(
    period: ListPeriod,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onCurrentMonth: () -> Unit,
    onMonthChosen: (YearMonth) -> Unit,
    onYearChosen: (Int) -> Unit,
    onRangeChosen: (DateRange) -> Unit,
    onAllChosen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isMenuOpen by rememberSaveable { mutableStateOf(false) }
    var dialog by rememberSaveable { mutableStateOf(PeriodDialog.NONE) }
    val isYear = period is ListPeriod.Year
    val hasArrows = period is ListPeriod.Month || isYear

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier.fillMaxWidth(),
    ) {
        if (hasArrows) {
            IconButton(onClick = onPrevious) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = stringResource(if (isYear) R.string.period_previous_year else R.string.period_previous_month),
                )
            }
        }
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
            // The inner box anchors the menu under the label rather than at the left edge.
            Box {
                TextButton(onClick = { isMenuOpen = true }) {
                    Text(text = period.label(), style = MaterialTheme.typography.titleMedium)
                    Icon(imageVector = Icons.Default.ArrowDropDown, contentDescription = null)
                }
                DropdownMenu(expanded = isMenuOpen, onDismissRequest = { isMenuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.period_current_month)) },
                        onClick = {
                            isMenuOpen = false
                            onCurrentMonth()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.period_pick_month)) },
                        onClick = {
                            isMenuOpen = false
                            dialog = PeriodDialog.MONTH
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.period_pick_year)) },
                        onClick = {
                            isMenuOpen = false
                            dialog = PeriodDialog.YEAR
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.period_pick_range)) },
                        onClick = {
                            isMenuOpen = false
                            dialog = PeriodDialog.RANGE
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.period_all)) },
                        onClick = {
                            isMenuOpen = false
                            onAllChosen()
                        },
                    )
                }
            }
        }
        if (hasArrows) {
            IconButton(onClick = onNext) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = stringResource(if (isYear) R.string.period_next_year else R.string.period_next_month),
                )
            }
        }
    }

    // The whole history starts in year 1, so the dialogs open at this month instead.
    val shownRange = if (period is ListPeriod.All) DateRange.month(YearMonth.now()) else period.range
    when (dialog) {
        PeriodDialog.NONE -> Unit
        PeriodDialog.MONTH -> MonthPickerDialog(
            initial = (period as? ListPeriod.Month)?.month ?: YearMonth.from(shownRange.from),
            onDismiss = { dialog = PeriodDialog.NONE },
            onMonthChosen = {
                dialog = PeriodDialog.NONE
                onMonthChosen(it)
            },
        )
        PeriodDialog.YEAR -> YearPickerDialog(
            initial = shownRange.from.year,
            onDismiss = { dialog = PeriodDialog.NONE },
            onYearChosen = {
                dialog = PeriodDialog.NONE
                onYearChosen(it)
            },
        )
        PeriodDialog.RANGE -> RangePickerDialog(
            initial = shownRange,
            onDismiss = { dialog = PeriodDialog.NONE },
            onRangeChosen = {
                dialog = PeriodDialog.NONE
                onRangeChosen(it)
            },
        )
    }
}

@Composable
private fun ListPeriod.label(): String = when (this) {
    is ListPeriod.Month -> stringResource(
        R.string.period_month,
        stringArrayResource(R.array.months)[month.monthValue - 1],
        month.year,
    )
    is ListPeriod.Custom -> stringResource(
        R.string.period_range,
        range.from.toDisplayText(),
        range.to.toDisplayText(),
    )
    is ListPeriod.Year -> year.toString()
    ListPeriod.All -> stringResource(R.string.period_all)
}

@Composable
private fun YearPickerDialog(
    initial: Int,
    onDismiss: () -> Unit,
    onYearChosen: (Int) -> Unit,
) {
    var year by rememberSaveable { mutableIntStateOf(initial) }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { onYearChosen(year) }) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
        title = { YearStepper(year, onChange = { year = it }) },
    )
}

/** The year between arrows that move it back or forward by one. */
@Composable
private fun YearStepper(year: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onChange(year - 1) }) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = stringResource(R.string.period_previous_year),
            )
        }
        Text(
            text = year.toString(),
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.Center,
        )
        IconButton(onClick = { onChange(year + 1) }) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = stringResource(R.string.period_next_year),
            )
        }
    }
}

@Composable
private fun MonthPickerDialog(
    initial: YearMonth,
    onDismiss: () -> Unit,
    onMonthChosen: (YearMonth) -> Unit,
) {
    var year by rememberSaveable { mutableIntStateOf(initial.year) }
    val monthNames = stringArrayResource(R.array.months_short)

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
        title = { YearStepper(year, onChange = { year = it }) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                (1..12).chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        row.forEach { monthValue ->
                            val month = YearMonth.of(year, monthValue)
                            val label = monthNames[monthValue - 1]
                            val buttonModifier = Modifier.weight(1f)
                            if (month == initial) {
                                FilledTonalButton(onClick = { onMonthChosen(month) }, modifier = buttonModifier) {
                                    Text(label, maxLines = 1)
                                }
                            } else {
                                TextButton(onClick = { onMonthChosen(month) }, modifier = buttonModifier) {
                                    Text(label, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RangePickerDialog(
    initial: DateRange,
    onDismiss: () -> Unit,
    onRangeChosen: (DateRange) -> Unit,
) {
    val state = rememberDateRangePickerState(
        initialSelectedStartDateMillis = initial.from.toDatePickerMillis(),
        initialSelectedEndDateMillis = initial.to.toDatePickerMillis(),
    )
    val start = state.selectedStartDateMillis
    val end = state.selectedEndDateMillis

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = start != null && end != null,
                onClick = {
                    if (start != null && end != null) {
                        onRangeChosen(
                            DateRange(datePickerMillisToLocalDate(start), datePickerMillisToLocalDate(end)),
                        )
                    }
                },
            ) {
                Text(stringResource(R.string.action_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    ) {
        DateRangePicker(state = state, modifier = Modifier.weight(1f).padding(top = 8.dp))
    }
}

package com.fborowy.finanse30.ui.components

import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fborowy.finanse30.R
import com.fborowy.finanse30.domain.model.DateRange
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.usecase.AddNameResult
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackTopBar(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        title = { Text(title) },
        actions = actions,
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.action_back),
                )
            }
        },
    )
}

@Composable
fun TransactionTypeSelector(
    selected: TransactionType,
    onSelect: (TransactionType) -> Unit,
    modifier: Modifier = Modifier,
) {
    SegmentedSelector(
        options = listOf(
            TransactionType.EXPENSE to R.string.type_expense,
            TransactionType.INCOME to R.string.type_income,
        ),
        selected = selected,
        onSelect = onSelect,
        modifier = modifier,
    )
}

/**
 * A full-width row of [options], each a value and its label. [isEnabled] can turn options off.
 * Labels stay on one line: they shrink to fit a narrow screen or a large font, or with [scrolls]
 * keep their size, and the row scrolls sideways when it needs more room than it has.
 */
@Composable
fun <T> SegmentedSelector(
    options: List<Pair<T, Int>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    isEnabled: (T) -> Boolean = { true },
    scrolls: Boolean = false,
) {
    if (scrolls) {
        BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
            SegmentedRow(
                options = options,
                selected = selected,
                onSelect = onSelect,
                isEnabled = isEnabled,
                shrinksLabels = false,
                // At least as wide as the room, so the row only scrolls when its labels need more.
                modifier = Modifier.horizontalScroll(rememberScrollState()).widthIn(min = maxWidth),
            )
        }
    } else {
        SegmentedRow(options, selected, onSelect, isEnabled, shrinksLabels = true, modifier = modifier.fillMaxWidth())
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> SegmentedRow(
    options: List<Pair<T, Int>>,
    selected: T,
    onSelect: (T) -> Unit,
    isEnabled: (T) -> Boolean,
    shrinksLabels: Boolean,
    modifier: Modifier,
) {
    SingleChoiceSegmentedButtonRow(modifier = modifier) {
        options.forEachIndexed { index, (value, label) ->
            SegmentedButton(
                selected = value == selected,
                onClick = { onSelect(value) },
                enabled = isEnabled(value),
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                // The fill already marks the chosen option, so the check icon only takes room.
                icon = {},
                label = {
                    val style = LocalTextStyle.current
                    BasicText(
                        text = stringResource(label),
                        style = style.copy(color = LocalContentColor.current),
                        maxLines = 1,
                        softWrap = false,
                        autoSize = if (shrinksLabels) TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = style.fontSize) else null,
                    )
                },
            )
        }
    }
}

/**
 * A dropdown of [options]. When [newOptionLabel] is given, the menu ends with that item, which
 * calls [onNewOption], so a missing entry can be added without leaving the screen. [isError] marks
 * the field in the error colour, and [supportingText] is shown under it, such as what to choose.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> SelectionField(
    label: String,
    options: List<T>,
    selected: T?,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    newOptionLabel: String? = null,
    onNewOption: () -> Unit = {},
    isError: Boolean = false,
    supportingText: String? = null,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier,
    ) {
        OutlinedTextField(
            value = selected?.let(optionLabel).orEmpty(),
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            isError = isError,
            supportingText = supportingText?.let { { Text(it) } },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    },
                )
            }
            if (newOptionLabel != null) {
                DropdownMenuItem(
                    text = { Text(newOptionLabel) },
                    onClick = {
                        onNewOption()
                        expanded = false
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(
    label: String,
    date: LocalDate,
    onDateChange: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isPickerOpen by rememberSaveable { mutableStateOf(false) }

    // A read-only text field has no click callback, so taps are read from its interactions.
    // Waiting for the release means that scrolling across the field doesn't open the picker.
    val interactionSource = remember { MutableInteractionSource() }
    LaunchedEffect(interactionSource) {
        interactionSource.interactions.collect {
            if (it is PressInteraction.Release) isPickerOpen = true
        }
    }

    OutlinedTextField(
        value = date.toDisplayText(),
        onValueChange = {},
        readOnly = true,
        singleLine = true,
        label = { Text(label) },
        interactionSource = interactionSource,
        trailingIcon = {
            // Gives screen reader users a labelled way to open the picker.
            IconButton(onClick = { isPickerOpen = true }) {
                Icon(
                    imageVector = Icons.Default.DateRange,
                    contentDescription = stringResource(R.string.action_choose_date),
                )
            }
        },
        modifier = modifier,
    )

    if (isPickerOpen) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = date.toDatePickerMillis(),
        )
        DatePickerDialog(
            onDismissRequest = { isPickerOpen = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let {
                            onDateChange(datePickerMillisToLocalDate(it))
                        }
                        isPickerOpen = false
                    },
                ) {
                    Text(stringResource(R.string.action_ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { isPickerOpen = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }
}

/**
 * A list of names with a form for adding a new one. Used for accounts, categories and groups.
 * [hint] shows under the name field while there's no error. [trailing] shows on the right of
 * each item, a pencil unless given. [below] adds a line under an item that takes its full width.
 * In a wide window the form sits in a narrow pane beside the list, under [sidePaneTop] if given.
 */
@Composable
fun NameListContent(
    items: List<NamedItem>,
    newName: String,
    newNameLabel: String,
    error: AddNameResult?,
    hint: String? = null,
    onNewNameChange: (String) -> Unit,
    onAdd: () -> Unit,
    onItemClick: (NamedItem) -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable (NamedItem) -> Unit = {
        Icon(imageVector = Icons.Default.Edit, contentDescription = stringResource(R.string.action_edit))
    },
    below: (@Composable (NamedItem) -> Unit)? = null,
    sidePaneTop: (@Composable () -> Unit)? = null,
) {
    val errorText = when (error) {
        AddNameResult.BLANK_NAME -> stringResource(R.string.error_name_blank)
        AddNameResult.ALREADY_EXISTS -> stringResource(R.string.error_name_exists)
        AddNameResult.ADDED, null -> null
    }
    val isWide = LocalIsWide.current
    val listState = rememberLazyListState()
    HideOnScrollLayout(
        listState = listState,
        modifier = modifier,
        sidePaneWidth = FilterPaneWidth,
        sidePaneTop = sidePaneTop,
        header = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 8.dp),
            ) {
                @Composable
                fun nameField(modifier: Modifier) = OutlinedTextField(
                    value = newName,
                    onValueChange = onNewNameChange,
                    singleLine = true,
                    label = { Text(newNameLabel) },
                    isError = errorText != null,
                    supportingText = errorText?.let { { Text(it) } },
                    modifier = modifier,
                )

                @Composable
                fun addButton(modifier: Modifier) = Button(onClick = onAdd, modifier = modifier) {
                    Text(stringResource(R.string.action_add))
                }

                @Composable
                fun hintText() {
                    if (hint != null) {
                        Text(
                            hint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                if (isWide) {
                    // In the narrow side pane the field takes its full width, with the button under it.
                    nameField(Modifier.fillMaxWidth())
                    hintText()
                    addButton(Modifier.align(Alignment.End))
                } else {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        nameField(Modifier.weight(1f))
                        addButton(Modifier.padding(top = 8.dp))
                    }
                    hintText()
                }
            }
        },
    ) {
        LazyColumn(state = listState, modifier = Modifier.weight(1f)) {
            items(items, key = { it.id }) { item ->
                // Laid out like a one-line ListItem, but as one node, so the line below is part of
                // the row that is tapped and read out. A ListItem inside would be a node of its own.
                Column(
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .clickable { onItemClick(item) }
                        .heightIn(min = 56.dp)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(item.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
                            trailing(item)
                        }
                    }
                    below?.invoke(item)
                }
            }
        }
    }
}

/** Asks for the name of a new group. Used on the transaction form and the transaction list. */
@Composable
fun NewGroupDialog(
    name: String,
    error: AddNameResult?,
    onNameChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) = NewNameDialog(
    title = stringResource(R.string.groups_new),
    label = stringResource(R.string.group_name),
    name = name,
    error = error,
    onNameChange = onNameChange,
    onConfirm = onConfirm,
    onDismiss = onDismiss,
)

/** Asks for the name of something to add without leaving the current screen, such as a group or an account. */
@Composable
fun NewNameDialog(
    title: String,
    label: String,
    name: String,
    error: AddNameResult?,
    onNameChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val errorText = when (error) {
        AddNameResult.BLANK_NAME -> stringResource(R.string.error_name_blank)
        AddNameResult.ALREADY_EXISTS -> stringResource(R.string.error_name_exists)
        AddNameResult.ADDED, null -> null
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = onNameChange,
                singleLine = true,
                label = { Text(label) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                isError = errorText != null,
                supportingText = errorText?.let { { Text(it) } },
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(R.string.action_add)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

/** Asks for a range of days, starting at [initial]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RangePickerDialog(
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

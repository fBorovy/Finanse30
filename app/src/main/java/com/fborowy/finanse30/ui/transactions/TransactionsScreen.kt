package com.fborowy.finanse30.ui.transactions

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fborowy.finanse30.R
import com.fborowy.finanse30.domain.list.EntryKind
import com.fborowy.finanse30.domain.list.TransactionListItem
import com.fborowy.finanse30.domain.list.shows
import com.fborowy.finanse30.domain.model.DEFAULT_CURRENCY_CODE
import com.fborowy.finanse30.domain.model.Account
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionGroup
import com.fborowy.finanse30.domain.model.TransactionSort
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.model.Transfer
import com.fborowy.finanse30.domain.money.CurrencyAmount
import com.fborowy.finanse30.domain.money.Conversion
import com.fborowy.finanse30.domain.money.ConvertedTotal
import com.fborowy.finanse30.domain.money.ConvertedTotals
import com.fborowy.finanse30.domain.money.Refunds
import com.fborowy.finanse30.domain.money.TransactionTotals
import com.fborowy.finanse30.ui.components.displayAmount
import com.fborowy.finanse30.domain.money.summarizeIn
import com.fborowy.finanse30.ui.components.CategoryFilterChip
import com.fborowy.finanse30.ui.components.CurrencyFilterChip
import com.fborowy.finanse30.ui.components.FilterPaneWidth
import com.fborowy.finanse30.ui.components.HideOnScrollLayout
import com.fborowy.finanse30.ui.components.LocalIsWide
import com.fborowy.finanse30.ui.components.NewGroupDialog
import com.fborowy.finanse30.ui.components.AccountFilterChip
import com.fborowy.finanse30.ui.components.currencyLabel
import com.fborowy.finanse30.ui.components.differenceText
import com.fborowy.finanse30.ui.components.toDisplayText
import com.fborowy.finanse30.ui.components.transferLabel
import com.fborowy.finanse30.ui.components.transferRoute
import com.fborowy.finanse30.ui.lock.rememberPhoneLockPrompt
import com.fborowy.finanse30.ui.theme.moneyColors
import java.time.LocalDate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

const val TOTALS_TAG = "totals"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionsScreen(
    onAddTransaction: () -> Unit,
    onOpenTransaction: (Long) -> Unit,
    onOpenTransfer: (Long) -> Unit,
    onOpenAccount: (Long) -> Unit,
    onOpenCategories: () -> Unit,
    onOpenCurrencies: () -> Unit,
    onOpenGroups: () -> Unit,
    onOpenOwners: () -> Unit,
    onOpenImport: () -> Unit,
    onOpenProfiles: () -> Unit,
    onOpenRules: () -> Unit,
    onOpenBackup: () -> Unit,
    viewModel: TransactionsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var isMenuOpen by rememberSaveable { mutableStateOf(false) }
    val selection = state.selection
    val isAppLockEnabled by viewModel.isAppLockEnabled.collectAsStateWithLifecycle()
    val phoneLock = rememberPhoneLockPrompt()
    val context = LocalContext.current
    val needsScreenLock = stringResource(R.string.lock_needs_screen_lock)

    fun openFromMenu(open: () -> Unit) {
        isMenuOpen = false
        open()
    }

    // Turning the lock on asks for the phone's lock first, which also shows the phone has one.
    fun toggleAppLock() {
        isMenuOpen = false
        when {
            isAppLockEnabled -> viewModel.setAppLockEnabled(false)
            phoneLock.isAvailable -> phoneLock.show(onSuccess = { viewModel.setAppLockEnabled(true) })
            else -> Toast.makeText(context, needsScreenLock, Toast.LENGTH_LONG).show()
        }
    }

    BackHandler(enabled = selection.isActive, onBack = viewModel::clearSelection)

    if (selection.isCreatingGroup) {
        NewGroupDialog(
            name = viewModel.newGroupName,
            error = selection.newGroupError,
            onNameChange = viewModel::onNewGroupNameChange,
            onConfirm = viewModel::createGroupForSelection,
            onDismiss = viewModel::cancelNewGroup,
        )
    }

    if (selection.isConfirmingDelete) {
        AlertDialog(
            onDismissRequest = viewModel::cancelDelete,
            title = {
                val count = selection.entries.count
                val title = if (selection.hasOnlyTransactions) R.plurals.delete_transactions_title else R.plurals.delete_entries_title
                Text(pluralStringResource(title, count, count))
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (selection.balanceEntryIds.isNotEmpty()) Text(stringResource(R.string.delete_corrections_note))
                    Text(stringResource(R.string.delete_transaction_message))
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::deleteSelection) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::cancelDelete) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    // In a wide window the title bar heads the filters pane, so the list takes the full height.
    val isWide = LocalIsWide.current
    val topBar: @Composable () -> Unit = {
        if (selection.isActive) {
            SelectionTopBar(
                count = selection.entries.count,
                // A transfer or a balance entry can't be in a group.
                canGroup = selection.canGroup,
                groups = state.groups,
                onClose = viewModel::clearSelection,
                onMoveToGroup = viewModel::moveSelectionToGroup,
                onNewGroup = viewModel::startNewGroup,
                onDelete = viewModel::startDelete,
            )
        } else {
            TopAppBar(
                title = { Text(stringResource(R.string.transactions_title)) },
                actions = {
                    SortMenu(selected = state.sort, onSortChosen = viewModel::setSort)
                    Box {
                        IconButton(onClick = { isMenuOpen = true }) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = stringResource(R.string.action_more_options),
                            )
                        }
                        DropdownMenu(expanded = isMenuOpen, onDismissRequest = { isMenuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.categories_title)) },
                                onClick = { openFromMenu(onOpenCategories) },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.currencies_title)) },
                                onClick = { openFromMenu(onOpenCurrencies) },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.groups_title)) },
                                onClick = { openFromMenu(onOpenGroups) },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.import_title)) },
                                onClick = { openFromMenu(onOpenImport) },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.profiles_title)) },
                                onClick = { openFromMenu(onOpenProfiles) },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.rules_title)) },
                                onClick = { openFromMenu(onOpenRules) },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.owners_title)) },
                                onClick = { openFromMenu(onOpenOwners) },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.backup_title)) },
                                onClick = { openFromMenu(onOpenBackup) },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.lock_menu)) },
                                trailingIcon = {
                                    if (isAppLockEnabled) Icon(Icons.Default.Check, contentDescription = null)
                                },
                                onClick = ::toggleAppLock,
                                modifier = Modifier.semantics {
                                    toggleableState = ToggleableState(isAppLockEnabled)
                                },
                            )
                        }
                    }
                },
            )
        }
    }

    Scaffold(
        topBar = { if (!isWide) topBar() },
        floatingActionButton = {
            if (!selection.isActive) {
                FloatingActionButton(onClick = onAddTransaction) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = stringResource(R.string.add_transaction_title),
                    )
                }
            }
        },
    ) { padding ->
        val scope = rememberCoroutineScope()
        val period = state.period
        // Only a month or a year has one before and after it to swipe to, as only they have arrows.
        val isPaged = period.shifted(1) != null
        // The pager's pages count from the period it started on, in its middle page. It starts again
        // when the list moves to another kind of period, or another range.
        val anchor = remember(if (isPaged) period::class else period) { period }
        fun periodAt(page: Int): ListPeriod = anchor.shifted(page - PAGER_MIDDLE) ?: anchor
        val pagerState = remember(anchor) { PagerState(currentPage = PAGER_MIDDLE) { PAGER_PAGES } }
        val listStates = remember(anchor) { mutableMapOf<Int, LazyListState>() }
        fun listStateOf(page: Int) = listStates.getOrPut(page) { LazyListState() }

        // A swipe that settles on a page shows its period, as an arrow does.
        LaunchedEffect(pagerState) {
            snapshotFlow { pagerState.settledPage }.collect { viewModel.showPeriod(periodAt(it)) }
        }
        // A period chosen from the menu moves the pager to it.
        LaunchedEffect(period, pagerState) {
            val page = PAGER_MIDDLE + (anchor.stepsTo(period) ?: 0)
            if (page != pagerState.currentPage && !pagerState.isScrollInProgress) pagerState.scrollToPage(page)
        }

        HideOnScrollLayout(
            listState = listStateOf(pagerState.currentPage),
            alwaysShowDivider = true,
            // Consumed so the title bar in the pane doesn't add the status bar a second time.
            modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
            sidePaneWidth = FilterPaneWidth,
            sidePaneTop = topBar,
            header = {
                PeriodBar(
                    period = state.period,
                    // The arrows turn the pager's page, so they slide as a swipe does.
                    onPrevious = { scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) } },
                    onNext = { scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) } },
                    onCurrentMonth = viewModel::showCurrentMonth,
                    onMonthChosen = viewModel::showMonth,
                    onYearChosen = viewModel::showYear,
                    onRangeChosen = viewModel::showRange,
                    onAllChosen = viewModel::showAll,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                // The totals come first, as what the filters below them add up to.
                val showsExpenses = state.kinds.shows(EntryKind.EXPENSE)
                val showsIncomes = state.kinds.shows(EntryKind.INCOME)
                if (showsExpenses || showsIncomes) {
                    Totals(
                        totals = state.totals,
                        converted = state.convertedTotals,
                        showsExpenses = showsExpenses,
                        showsIncomes = showsIncomes,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                // With only one currency there's nothing to pick.
                @Composable
                fun currencyChip(modifier: Modifier = Modifier) {
                    if (state.currencyCodes.size > 1) {
                        CurrencyFilterChip(
                            codes = state.currencyCodes,
                            selected = state.currencyCode,
                            onChoose = viewModel::chooseCurrency,
                            allLabel = stringResource(R.string.filter_all_currencies),
                            modifier = modifier,
                        )
                    }
                }

                @Composable
                fun accountChip(modifier: Modifier = Modifier) =
                    AccountFilterChip(accounts = state.accounts, selectedId = state.accountId, onChoose = viewModel::chooseAccount, modifier = modifier)

                @Composable
                fun categoryChip(modifier: Modifier = Modifier) = CategoryFilterChip(
                    expenseCategories = state.expenseCategories,
                    incomeCategories = state.incomeCategories,
                    selectedIds = state.categoryIds,
                    onChoose = viewModel::chooseCategories,
                    modifier = modifier,
                )

                if (isWide) {
                    // One filter to a row across the pane, then every kind, wrapping instead of scrolling.
                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                        currencyChip(Modifier.fillMaxWidth())
                        accountChip(Modifier.fillMaxWidth())
                        categoryChip(Modifier.fillMaxWidth())
                        KindFilter(selected = state.kinds, onToggle = viewModel::toggleKind, wraps = true)
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        KindFilter(selected = state.kinds, onToggle = viewModel::toggleKind)
                    }
                    Row(
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        currencyChip()
                        accountChip()
                        categoryChip()
                    }
                }
            },
        ) {
            // A month or a year sits in a pager, so the one before or after it follows the finger.
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = isPaged,
                key = { it },
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                val pageState by viewModel.pageState(periodAt(page)).collectAsStateWithLifecycle()
                EntryList(
                    state = pageState,
                    selection = selection,
                    listState = listStateOf(page),
                    viewModel = viewModel,
                    onOpenTransaction = onOpenTransaction,
                    onOpenTransfer = onOpenTransfer,
                    onOpenAccount = onOpenAccount,
                )
            }
        }
    }
}

/** The entries of one period on the list, or a note when it has none. */
@Composable
private fun EntryList(
    state: TransactionsUiState,
    selection: Selection,
    listState: LazyListState,
    viewModel: TransactionsViewModel,
    onOpenTransaction: (Long) -> Unit,
    onOpenTransfer: (Long) -> Unit,
    onOpenAccount: (Long) -> Unit,
) {
    // New filters or a new sort make a new list, which starts at its top. The list keeps the row
    // it had at the top in place, so without this, rows a cleared filter brings back above that row
    // stay hidden above the screen. The rows drawn here already come from the options given with
    // them, so the scroll can't be undone by rows still on their way. The options a page first
    // loads with are where it starts, not a change: a loading page carries the default sort, so
    // counting them would scroll every new page, even while the pager is still measuring it.
    val currentState by rememberUpdatedState(state)
    LaunchedEffect(listState) {
        snapshotFlow { currentState }
            .filter { !it.isLoading }
            .map { listOf(it.sort, it.kinds, it.accountId, it.categoryIds, it.currencyCode) }
            .distinctUntilChanged()
            .drop(1)
            .collect { listState.scrollToItem(0) }
    }

    // The list also keeps its top row in place when rows arrive above it, so a new entry at the
    // top, as with newest first, would land above the screen. A list showing its very top stays
    // there. The request is made before the new rows are laid out, so they're placed from the top.
    val rows = state.items
    val shownRows = remember { arrayOfNulls<Any>(1) }
    SideEffect {
        if (shownRows[0] !== rows) {
            val isAtTop = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
            if (shownRows[0] != null && isAtTop) listState.requestScrollToItem(0)
            shownRows[0] = rows
        }
    }

    if (!state.isLoading && state.items.isEmpty()) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxSize().padding(24.dp),
        ) {
            Text(
                stringResource(
                    if (state.isUnfiltered) {
                        R.string.transactions_empty
                    } else {
                        R.string.transactions_empty_filtered
                    },
                ),
                textAlign = TextAlign.Center,
            )
        }
    } else {
        // Room under the last row so it can scroll above the add button.
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 88.dp),
        ) {
            state.items.forEach { row ->
                when (row) {
                    is TransactionListItem.Transfer -> item(key = row.key()) {
                        val id = row.transfer.id
                        TransferRow(
                            transfer = row.transfer,
                            conversion = state.conversion,
                            isSelecting = selection.isActive,
                            isSelected = id in selection.transferIds,
                            onOpen = { onOpenTransfer(id) },
                            onToggle = { viewModel.toggleTransferSelection(id) },
                        )
                    }
                    is TransactionListItem.Correction -> item(key = row.key()) {
                        val entry = row.correction.entry
                        CorrectionRow(
                            row = row,
                            conversion = state.conversion,
                            isSelecting = selection.isActive,
                            isSelected = entry.id in selection.balanceEntryIds,
                            onOpen = { onOpenAccount(entry.accountId) },
                            onToggle = { viewModel.toggleBalanceEntrySelection(entry.id) },
                        )
                    }
                    is TransactionListItem.Single -> item(key = row.key()) {
                        SelectableTransactionRow(
                            transaction = row.transaction,
                            linkedMinor = row.transaction.amountMinor - state.refunds.countedAmount(row.transaction),
                            conversion = state.conversion,
                            selection = selection,
                            onOpen = onOpenTransaction,
                            onToggle = viewModel::toggleSelection,
                            isInGroup = false,
                        )
                    }
                    is TransactionListItem.Group -> {
                        val isExpanded = row.group.id in state.expandedGroupIds
                        val memberIds = row.transactions.map { it.id }
                        val transferIds = row.transfers.map { it.id }
                        item(key = row.key()) {
                            GroupRow(
                                group = row,
                                conversion = state.conversion,
                                refunds = state.refunds,
                                isExpanded = isExpanded,
                                isSelecting = selection.isActive,
                                isSelected = selection.transactionIds.containsAll(memberIds) &&
                                    selection.transferIds.containsAll(transferIds),
                                onClick = {
                                    if (selection.isActive) {
                                        viewModel.toggleGroupSelection(memberIds, transferIds)
                                    } else {
                                        viewModel.toggleGroup(row.group.id)
                                    }
                                },
                                onLongClick = { viewModel.toggleGroupSelection(memberIds, transferIds) },
                            )
                        }
                        if (isExpanded) {
                            items(row.entries, key = { it.key() }) { entry ->
                                when (entry) {
                                    is TransactionListItem.Transfer -> TransferRow(
                                        transfer = entry.transfer,
                                        conversion = state.conversion,
                                        isSelecting = selection.isActive,
                                        isSelected = entry.transfer.id in selection.transferIds,
                                        onOpen = { onOpenTransfer(entry.transfer.id) },
                                        onToggle = { viewModel.toggleTransferSelection(entry.transfer.id) },
                                        isInGroup = true,
                                    )
                                    is TransactionListItem.Single -> SelectableTransactionRow(
                                        transaction = entry.transaction,
                                        linkedMinor = entry.transaction.amountMinor - state.refunds.countedAmount(entry.transaction),
                                        conversion = state.conversion,
                                        selection = selection,
                                        onOpen = onOpenTransaction,
                                        onToggle = viewModel::toggleSelection,
                                        isInGroup = true,
                                    )
                                    // A group holds only transactions and transfers.
                                    else -> Unit
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Enough pages to swipe through any month or year from the middle one. */
private const val PAGER_PAGES = 10_000
private const val PAGER_MIDDLE = PAGER_PAGES / 2

@Composable
private fun SortMenu(selected: TransactionSort, onSortChosen: (TransactionSort) -> Unit) {
    var isOpen by rememberSaveable { mutableStateOf(false) }

    Box {
        IconButton(onClick = { isOpen = true }) {
            Icon(
                painter = painterResource(R.drawable.ic_sort),
                contentDescription = stringResource(R.string.action_sort),
            )
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            TransactionSort.entries.forEach { sort ->
                DropdownMenuItem(
                    text = { Text(stringResource(sort.labelRes())) },
                    trailingIcon = {
                        if (sort == selected) Icon(Icons.Default.Check, contentDescription = null)
                    },
                    onClick = {
                        isOpen = false
                        onSortChosen(sort)
                    },
                )
            }
        }
    }
}

@StringRes
private fun TransactionSort.labelRes(): Int = when (this) {
    TransactionSort.NEWEST -> R.string.sort_newest
    TransactionSort.OLDEST -> R.string.sort_oldest
    TransactionSort.HIGHEST -> R.string.sort_highest
    TransactionSort.LOWEST -> R.string.sort_lowest
}

/** Chips narrowing the list to kinds of entries. With none picked, the list shows every kind. */
@Composable
private fun KindFilter(selected: Set<EntryKind>, onToggle: (EntryKind) -> Unit, wraps: Boolean = false) {
    // Chips take the width of their labels. In a row they scroll if a narrow phone can't fit them;
    // with [wraps], as in the filters pane, they go on to the next line instead.
    val chips: @Composable () -> Unit = {
        listOf(
            EntryKind.EXPENSE to R.string.totals_expenses,
            EntryKind.INCOME to R.string.totals_incomes,
            EntryKind.TRANSFER to R.string.filter_transfers,
            EntryKind.EXCHANGE to R.string.filter_exchanges,
            EntryKind.CORRECTION to R.string.filter_corrections,
        ).forEach { (kind, label) ->
            FilterChip(
                selected = kind in selected,
                onClick = { onToggle(kind) },
                label = { Text(stringResource(label), maxLines = 1) },
            )
        }
    }
    if (wraps) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) { chips() }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) { chips() }
    }
}

/**
 * Read as one block by screen readers, and found by tests through [TOTALS_TAG]. Tapping it shows or
 * hides the details under both totals, which start hidden each time the screen opens.
 */
@Composable
private fun Totals(
    totals: TransactionTotals,
    converted: ConvertedTotals?,
    showsExpenses: Boolean,
    showsIncomes: Boolean,
    modifier: Modifier = Modifier,
) {
    var showsDetails by rememberSaveable { mutableStateOf(false) }
    // The same details TotalLine shows: other currencies, or entries without a rate.
    fun hasDetails(amounts: List<CurrencyAmount>, total: ConvertedTotal) =
        total.missingRateCount > 0 || amounts.any { it.currencyCode != total.amount.currencyCode }
    val canShowDetails = converted != null &&
        ((showsExpenses && hasDetails(totals.expenses, converted.expenses)) || (showsIncomes && hasDetails(totals.incomes, converted.incomes)))
    Column(
        modifier = modifier
            .fillMaxWidth()
            // Only tappable with details to show, so a screen reader doesn't offer a button that does nothing.
            .then(
                if (canShowDetails) {
                    Modifier.clickable(
                        onClickLabel = stringResource(if (showsDetails) R.string.totals_hide_details else R.string.totals_show_details),
                        onClick = { showsDetails = !showsDetails },
                    )
                } else {
                    Modifier
                },
            )
            .testTag(TOTALS_TAG)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (showsExpenses) {
            TotalLine(
                label = stringResource(R.string.totals_expenses),
                amounts = totals.expenses,
                converted = converted?.expenses,
                type = TransactionType.EXPENSE,
                color = MaterialTheme.colorScheme.onSurface,
                showsDetails = showsDetails,
            )
        }
        if (showsIncomes) {
            TotalLine(
                label = stringResource(R.string.totals_incomes),
                amounts = totals.incomes,
                converted = converted?.incomes,
                type = TransactionType.INCOME,
                color = MaterialTheme.moneyColors.moneyIn,
                showsDetails = showsDetails,
            )
        }
    }
}

/**
 * One total: [converted] into the preferred currency when given, with details in a smaller line
 * under it when [showsDetails]: the sums per currency if any other currency is in it, and how many
 * entries had no rate. A small arrow by the label shows there are details. Without [converted] the
 * sums per currency are the total.
 */
@Composable
private fun TotalLine(
    label: String,
    amounts: List<CurrencyAmount>,
    converted: ConvertedTotal?,
    type: TransactionType,
    color: Color,
    showsDetails: Boolean,
) {
    val perCurrency = amounts
        .map { signedAmount(type, it.amountMinor, it.currencyCode) }
        .joinToString(stringResource(R.string.amounts_separator))
    val text = when {
        // Nothing counted has no sign, as before conversion.
        converted != null && converted.amount.amountMinor == 0L ->
            stringResource(R.string.amount_plain, displayAmount(0), currencyLabel(converted.amount.currencyCode))
        converted != null -> signedAmount(type, converted.amount.amountMinor, converted.amount.currencyCode)
        amounts.isEmpty() -> stringResource(R.string.amount_plain, displayAmount(0), currencyLabel(DEFAULT_CURRENCY_CODE))
        else -> perCurrency
    }
    val notes = if (converted == null) {
        emptyList()
    } else {
        listOfNotNull(
            perCurrency.takeIf { amounts.any { it.currencyCode != converted.amount.currencyCode } },
            converted.missingRateCount.takeIf { it > 0 }?.let {
                pluralStringResource(R.plurals.totals_missing_rate, it, it)
            },
        )
    }
    Column {
        Row {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.alignByBaseline())
            if (notes.isNotEmpty()) {
                // Only a hint that tapping shows more; the block itself says so to screen readers.
                Icon(
                    if (showsDetails) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp).align(Alignment.CenterVertically),
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.titleMedium,
                color = color,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f).padding(start = 16.dp).alignByBaseline(),
            )
        }
        if (showsDetails && notes.isNotEmpty()) {
            Text(
                text = notes.joinToString(stringResource(R.string.amounts_separator)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun GroupRow(
    group: TransactionListItem.Group,
    conversion: Conversion?,
    refunds: Refunds,
    isExpanded: Boolean,
    isSelecting: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val count = group.entries.size
    // Transfers aren't transactions, so a group with one counts entries instead.
    val countText = pluralStringResource(
        if (group.transfers.isEmpty()) R.plurals.transaction_count else R.plurals.entry_count,
        count,
        count,
    )
    // Converted only when another currency is in the group and every member has a rate; otherwise the
    // sums per currency are shown as they are.
    val converted = conversion
        ?.takeIf { group.transactions.any { it.currencyCode != conversion.currencyCode } }
        ?.let { summarizeIn(group.transactions, refunds, it.rates, it.currencyCode) }
        ?.takeIf { it.expenses.missingRateCount == 0 && it.incomes.missingRateCount == 0 }
    val dates = if (group.from == group.to) {
        group.from.toDisplayText()
    } else {
        stringResource(R.string.period_range, group.from.toDisplayText(), group.to.toDisplayText())
    }

    ListItem(
        modifier = Modifier.combinedClickable(
            onClickLabel = when {
                isSelecting -> stringResource(R.string.action_select)
                isExpanded -> stringResource(R.string.group_collapse)
                else -> stringResource(R.string.group_expand)
            },
            onLongClickLabel = stringResource(R.string.action_select),
            onClick = onClick,
            onLongClick = onLongClick,
        ),
        colors = selectedColors(isSelected),
        leadingContent = {
            if (isSelecting) {
                Checkbox(checked = isSelected, onCheckedChange = null)
            } else {
                Icon(
                    imageVector = if (isExpanded) {
                        Icons.Default.KeyboardArrowDown
                    } else {
                        Icons.AutoMirrored.Filled.KeyboardArrowRight
                    },
                    contentDescription = null,
                )
            }
        },
        headlineContent = { Text(group.group.name, fontWeight = FontWeight.SemiBold) },
        supportingContent = {
            Text(
                stringResource(
                    R.string.group_details,
                    countText,
                    dates,
                ),
            )
        },
        trailingContent = {
            // One line per amount keeps this column narrow, leaving room for the group's name.
            Column(horizontalAlignment = Alignment.End) {
                listOf(
                    Triple(TransactionType.EXPENSE, group.totals.expenses, converted?.expenses),
                    Triple(TransactionType.INCOME, group.totals.incomes, converted?.incomes),
                ).forEach { (type, amounts, total) ->
                    if (total != null && amounts.isNotEmpty()) {
                        Text(
                            text = signedAmount(type, total.amount.amountMinor, total.amount.currencyCode),
                            style = MaterialTheme.typography.titleMedium,
                            color = amountColor(type),
                        )
                        Text(
                            text = amounts.map { signedAmount(type, it.amountMinor, it.currencyCode) }
                                .joinToString(stringResource(R.string.amounts_separator)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        amounts.forEach {
                            Text(
                                text = signedAmount(type, it.amountMinor, it.currencyCode),
                                style = MaterialTheme.typography.titleMedium,
                                color = amountColor(type),
                            )
                        }
                    }
                }
            }
        },
    )
}

/**
 * A transaction in the list. One shown inside an expanded group is indented on a tinted background.
 * While transactions are being selected, a tap selects instead of opening; a long press always selects.
 */
@Composable
private fun SelectableTransactionRow(
    transaction: Transaction,
    /** What was paid back of an expense, or what an income paid back. */
    linkedMinor: Long,
    conversion: Conversion?,
    selection: Selection,
    onOpen: (Long) -> Unit,
    onToggle: (Collection<Long>) -> Unit,
    isInGroup: Boolean,
) {
    val isSelected = transaction.id in selection.transactionIds
    ListItem(
        modifier = Modifier
            .then(
                if (isInGroup) Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow) else Modifier,
            )
            .combinedClickable(
                onLongClickLabel = stringResource(R.string.action_select),
                onClick = {
                    if (selection.isActive) onToggle(listOf(transaction.id)) else onOpen(transaction.id)
                },
                onLongClick = { onToggle(listOf(transaction.id)) },
            )
            .padding(start = if (isInGroup) 24.dp else 0.dp),
        colors = when {
            isSelected -> selectedColors(true)
            isInGroup -> ListItemDefaults.colors(containerColor = Color.Transparent)
            else -> ListItemDefaults.colors()
        },
        leadingContent = if (selection.isActive) {
            { Checkbox(checked = isSelected, onCheckedChange = null) }
        } else {
            null
        },
        headlineContent = { Text(transaction.title) },
        supportingContent = {
            Text(
                stringResource(
                    R.string.transaction_details,
                    transaction.categoryName,
                    transaction.accountName,
                    transaction.date.toDisplayText(),
                ),
            )
        },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End) {
                // What counts: an expense less what was paid back, an income less what it paid back.
                RowAmount(
                    amount = CurrencyAmount(transaction.currencyCode, transaction.amountMinor - linkedMinor),
                    date = transaction.date,
                    conversion = conversion,
                    color = amountColor(transaction.type),
                ) { signedAmount(transaction.type, it.amountMinor, it.currencyCode) }
                // Paybacks are in the transaction's own currency.
                // The full amount, then the linked part, each with the way its money went.
                if (linkedMinor > 0) {
                    val isExpense = transaction.type == TransactionType.EXPENSE
                    LinkedAmountLine(
                        amountMinor = transaction.amountMinor,
                        currencyCode = transaction.currencyCode,
                        isIn = !isExpense,
                        description = stringResource(if (isExpense) R.string.linked_spent else R.string.linked_received),
                    )
                    LinkedAmountLine(
                        amountMinor = linkedMinor,
                        currencyCode = transaction.currencyCode,
                        isIn = isExpense,
                        description = stringResource(if (isExpense) R.string.linked_paid_back else R.string.linked_covered),
                    )
                }
            }
        },
    )
}

/**
 * Taps open the entry, or select it while entries are being selected; a long press always selects.
 * With the checkbox [selectionBox] gives, a row shows it's selectable the same way as a transaction.
 */
@Composable
private fun Modifier.selectableEntry(isSelecting: Boolean, onOpen: () -> Unit, onToggle: () -> Unit): Modifier =
    combinedClickable(
        onLongClickLabel = stringResource(R.string.action_select),
        onClick = { if (isSelecting) onToggle() else onOpen() },
        onLongClick = onToggle,
    )

private fun selectionBox(isSelecting: Boolean, isSelected: Boolean): (@Composable () -> Unit)? =
    if (isSelecting) {
        { Checkbox(checked = isSelected, onCheckedChange = null) }
    } else {
        null
    }

/** A transfer between two accounts. It can be selected for deleting, but not grouped. */
@Composable
private fun TransferRow(
    transfer: Transfer,
    conversion: Conversion?,
    isSelecting: Boolean,
    isSelected: Boolean,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    isInGroup: Boolean = false,
) {
    val route = transferRoute(transfer)
    val label = transferLabel(transfer)
    val date = transfer.date.toDisplayText()
    val color = MaterialTheme.colorScheme.onSurfaceVariant

    ListItem(
        modifier = Modifier
            .then(
                if (isInGroup) Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow) else Modifier,
            )
            .selectableEntry(isSelecting, onOpen, onToggle)
            .padding(start = if (isInGroup) 24.dp else 0.dp),
        colors = when {
            isSelected -> selectedColors(true)
            isInGroup -> ListItemDefaults.colors(containerColor = Color.Transparent)
            else -> ListItemDefaults.colors()
        },
        leadingContent = selectionBox(isSelecting, isSelected),
        headlineContent = { Text(transfer.title ?: route) },
        supportingContent = {
            Text(
                if (transfer.title == null) {
                    stringResource(R.string.transfer_details, label, date)
                } else {
                    stringResource(R.string.transaction_details, label, route, date)
                },
            )
        },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End) {
                RowAmount(
                    amount = CurrencyAmount(transfer.sentCurrencyCode, transfer.sentAmountMinor),
                    date = transfer.date,
                    // Between two currencies, the amount received already says what the money was worth.
                    conversion = conversion.takeIf { transfer.receivedCurrencyCode == transfer.sentCurrencyCode },
                    color = color,
                ) { stringResource(R.string.amount_plain, displayAmount(it.amountMinor), currencyLabel(it.currencyCode)) }
                if (transfer.receivedCurrencyCode != transfer.sentCurrencyCode) {
                    Text(
                        text = stringResource(
                            R.string.amount_received,
                            displayAmount(transfer.receivedAmountMinor),
                            currencyLabel(transfer.receivedCurrencyCode),
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        color = color,
                    )
                }
            }
        },
    )
}

/**
 * A balance entry, shown as what it added to the calculated balance. Greyed like a transfer,
 * because it isn't in the totals. It can be selected for deleting, but not grouped.
 */
@Composable
private fun CorrectionRow(
    row: TransactionListItem.Correction,
    conversion: Conversion?,
    isSelecting: Boolean,
    isSelected: Boolean,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
) {
    val correction = row.correction
    val entry = correction.entry
    ListItem(
        modifier = Modifier.selectableEntry(isSelecting, onOpen, onToggle),
        colors = selectedColors(isSelected),
        leadingContent = selectionBox(isSelecting, isSelected),
        headlineContent = {
            Text(
                stringResource(
                    if (correction.isFirst) R.string.correction_opening_title else R.string.correction_title,
                ),
            )
        },
        supportingContent = {
            Text(stringResource(R.string.correction_details, row.accountName, entry.date.toDisplayText()))
        },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End) {
                RowAmount(
                    amount = CurrencyAmount(entry.currencyCode, correction.differenceMinor),
                    date = entry.date,
                    conversion = conversion,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                ) { differenceText(it.amountMinor, it.currencyCode) }
            }
        },
    )
}

@Composable
private fun selectedColors(isSelected: Boolean) = if (isSelected) {
    ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
} else {
    ListItemDefaults.colors()
}

/** Replaces the normal top bar while entries are selected. Only transactions can go into a group. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionTopBar(
    count: Int,
    canGroup: Boolean,
    groups: List<TransactionGroup>,
    onClose: () -> Unit,
    onMoveToGroup: (TransactionGroup?) -> Unit,
    onNewGroup: () -> Unit,
    onDelete: () -> Unit,
) {
    var isMenuOpen by rememberSaveable { mutableStateOf(false) }

    fun choose(action: () -> Unit) {
        isMenuOpen = false
        action()
    }

    TopAppBar(
        navigationIcon = {
            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_cancel_selection))
            }
        },
        title = { Text(stringResource(R.string.selection_count, count)) },
        actions = {
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete))
            }
            if (canGroup) Box {
                TextButton(onClick = { isMenuOpen = true }) {
                    Text(stringResource(R.string.action_to_group))
                }
                DropdownMenu(expanded = isMenuOpen, onDismissRequest = { isMenuOpen = false }) {
                    groups.forEach { group ->
                        DropdownMenuItem(
                            text = { Text(group.name) },
                            onClick = { choose { onMoveToGroup(group) } },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.group_new)) },
                        onClick = { choose(onNewGroup) },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.group_remove)) },
                        onClick = { choose { onMoveToGroup(null) } },
                    )
                }
            }
        },
    )
}

/**
 * A row's [amount] as its main number, converted by [conversion] when that changes it, with the
 * amount as it is in a smaller line under it then. [format] writes an amount as the row shows it.
 * Meant for a column aligned to the end.
 */
@Composable
private fun RowAmount(
    amount: CurrencyAmount,
    date: LocalDate,
    conversion: Conversion?,
    color: Color,
    format: @Composable (CurrencyAmount) -> String,
) {
    val converted = conversion?.convert(amount, date)
    Text(text = format(converted ?: amount), style = MaterialTheme.typography.titleMedium, color = color)
    if (converted != null) {
        Text(text = format(amount), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** An amount with an arrow, green for money coming in and red for money going out. [description] is what TalkBack reads for the arrow. */
@Composable
private fun LinkedAmountLine(amountMinor: Long, currencyCode: String, isIn: Boolean, description: String) {
    val color = if (isIn) MaterialTheme.moneyColors.moneyIn else MaterialTheme.moneyColors.moneyOut
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(R.string.amount_plain, displayAmount(amountMinor), currencyLabel(currencyCode)),
            style = MaterialTheme.typography.bodySmall,
            color = color,
        )
        Icon(
            painter = painterResource(if (isIn) R.drawable.ic_arrow_up else R.drawable.ic_arrow_down),
            contentDescription = description,
            tint = color,
            modifier = Modifier.padding(start = 2.dp).size(14.dp),
        )
    }
}

@Composable
private fun amountColor(type: TransactionType): Color =
    if (type == TransactionType.INCOME) MaterialTheme.moneyColors.moneyIn else MaterialTheme.colorScheme.onSurface

@Composable
private fun signedAmount(type: TransactionType, amountMinor: Long, currencyCode: String): String =
    stringResource(
        when {
            amountMinor == 0L -> R.string.amount_plain
            type == TransactionType.INCOME -> R.string.amount_income
            else -> R.string.amount_expense
        },
        displayAmount(amountMinor),
        currencyLabel(currencyCode),
    )

/** The list key of a row, the same for a transaction or transfer inside a group as outside one. */
private fun TransactionListItem.key(): String = when (this) {
    is TransactionListItem.Single -> "t${transaction.id}"
    is TransactionListItem.Transfer -> "x${transfer.id}"
    is TransactionListItem.Correction -> "b${correction.entry.id}"
    is TransactionListItem.Group -> "g${group.id}"
}

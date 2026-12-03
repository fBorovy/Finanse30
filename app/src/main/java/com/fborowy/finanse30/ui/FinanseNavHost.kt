package com.fborowy.finanse30.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.fborowy.finanse30.R
import com.fborowy.finanse30.ui.components.LocalIsWide
import com.fborowy.finanse30.ui.components.WideLayoutMinWidth
import com.fborowy.finanse30.ui.accounts.AccountScreen
import com.fborowy.finanse30.ui.accounts.AccountsScreen
import com.fborowy.finanse30.ui.accounts.ACCOUNT_ID_ARG
import com.fborowy.finanse30.ui.backup.BackupScreen
import com.fborowy.finanse30.ui.categories.CategoriesScreen
import com.fborowy.finanse30.ui.charts.ChartsScreen
import com.fborowy.finanse30.ui.currencies.CurrenciesScreen
import com.fborowy.finanse30.ui.groups.GroupsScreen
import com.fborowy.finanse30.ui.owners.OwnersScreen
import com.fborowy.finanse30.ui.investments.InvestmentsScreen
import com.fborowy.finanse30.ui.profiles.ProfilesScreen
import com.fborowy.finanse30.ui.rules.RulesScreen
import com.fborowy.finanse30.ui.statementimport.ImportScreen
import com.fborowy.finanse30.ui.transactionform.TRANSACTION_ID_ARG
import com.fborowy.finanse30.ui.transactionform.TRANSFER_ID_ARG
import com.fborowy.finanse30.ui.transactionform.TransactionFormScreen
import com.fborowy.finanse30.ui.transactions.TransactionsScreen

/** True when the rules screen was opened from an import, whose preview the changes don't reach. */
private const val FROM_IMPORT_ARG = "fromImport"

private object Routes {
    const val TRANSACTIONS = "transactions"
    const val ACCOUNTS = "accounts"
    const val INVESTMENTS = "investments"
    const val CHARTS = "charts"
    const val ACCOUNT = "account/{$ACCOUNT_ID_ARG}"
    const val ADD_TRANSACTION = "add-transaction"
    const val EDIT_TRANSACTION = "edit-transaction/{$TRANSACTION_ID_ARG}"
    const val EDIT_TRANSFER = "edit-transfer/{$TRANSFER_ID_ARG}"
    const val CATEGORIES = "categories"
    const val CURRENCIES = "currencies"
    const val GROUPS = "groups"
    const val OWNERS = "owners"
    const val BACKUP = "backup"
    const val IMPORT = "import"
    const val PROFILES = "import-profiles"
    const val RULES = "payee-rules?$FROM_IMPORT_ARG={$FROM_IMPORT_ARG}"

    fun rules(fromImport: Boolean) = "payee-rules?$FROM_IMPORT_ARG=$fromImport"
    fun account(accountId: Long) = "account/$accountId"
    fun editTransaction(id: Long) = "edit-transaction/$id"
    fun editTransfer(id: Long) = "edit-transfer/$id"
}

/** A screen reached from the bottom bar. [icon] is used when [iconRes] is null. */
private enum class Tab(
    val route: String,
    @StringRes val label: Int,
    val icon: ImageVector? = null,
    @DrawableRes val iconRes: Int? = null,
) {
    TRANSACTIONS(Routes.TRANSACTIONS, R.string.transactions_title, icon = Icons.AutoMirrored.Filled.List),
    ACCOUNTS(Routes.ACCOUNTS, R.string.accounts_title, iconRes = R.drawable.ic_accounts),
    INVESTMENTS(Routes.INVESTMENTS, R.string.investments_title, iconRes = R.drawable.ic_investments),
    CHARTS(Routes.CHARTS, R.string.charts_title, iconRes = R.drawable.ic_charts),
}

@Composable
fun FinanseNavHost() {
    val navController = rememberNavController()
    val currentRoute = navController.currentBackStackEntryAsState().value?.destination?.route
    val currentTab = Tab.entries.firstOrNull { it.route == currentRoute }

    // navigateUp rather than popBackStack: a double tap must not pop the start screen and leave
    // the app showing nothing.
    val goBack: () -> Unit = { navController.navigateUp() }

    // launchSingleTop stops a double tap from opening the same screen twice.
    fun open(route: String) = navController.navigate(route) { launchSingleTop = true }

    // Each tab keeps its own state, such as the list's scroll position, while the other is shown.
    fun openTab(tab: Tab) = navController.navigate(tab.route) {
        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }

    // A wide window has the tabs on a rail at its side, which leaves the height to the content;
    // a narrow one has them in a bar along the bottom. Screens read LocalIsWide for their own layout.
    BoxWithConstraints {
        val isWide = maxWidth >= WideLayoutMinWidth
        val showsRail = isWide && currentTab != null
        CompositionLocalProvider(LocalIsWide provides isWide) {
            Row {
                if (showsRail) {
                    NavigationRail {
                        Spacer(Modifier.weight(1f))
                        Tab.entries.forEach { tab ->
                            NavigationRailItem(
                                selected = tab == currentTab,
                                onClick = { if (tab != currentTab) openTab(tab) },
                                icon = { TabIcon(tab) },
                                label = { Text(stringResource(tab.label)) },
                            )
                        }
                        Spacer(Modifier.weight(1f))
                    }
                }
                TabScaffold(
                    currentTab = currentTab.takeUnless { isWide },
                    onOpenTab = ::openTab,
                    // The rail takes the inset at its side, so the screens mustn't add it again.
                    modifier = if (showsRail) Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start)) else Modifier,
                ) { padding ->
                    // Consuming the bar's padding stops the screens' own Scaffolds from adding the navigation
                    // bar's inset a second time.
                    NavHost(
                        navController = navController,
                        startDestination = Routes.TRANSACTIONS,
                        modifier = Modifier.padding(padding).consumeWindowInsets(padding),
                    ) {
                        composable(Routes.TRANSACTIONS) {
                            TransactionsScreen(
                                onAddTransaction = { open(Routes.ADD_TRANSACTION) },
                                onOpenTransaction = { open(Routes.editTransaction(it)) },
                                onOpenTransfer = { open(Routes.editTransfer(it)) },
                                onOpenAccount = { open(Routes.account(it)) },
                                onOpenCategories = { open(Routes.CATEGORIES) },
                                onOpenCurrencies = { open(Routes.CURRENCIES) },
                                onOpenGroups = { open(Routes.GROUPS) },
                                onOpenOwners = { open(Routes.OWNERS) },
                                onOpenImport = { open(Routes.IMPORT) },
                                onOpenProfiles = { open(Routes.PROFILES) },
                                onOpenRules = { open(Routes.rules(fromImport = false)) },
                                onOpenBackup = { open(Routes.BACKUP) },
                            )
                        }
                        composable(Routes.ACCOUNTS) {
                            AccountsScreen(onOpenAccount = { open(Routes.account(it)) })
                        }
                        composable(Routes.INVESTMENTS) {
                            InvestmentsScreen(onOpenAccount = { open(Routes.account(it)) })
                        }
                        composable(Routes.CHARTS) {
                            ChartsScreen(onOpenTransaction = { open(Routes.editTransaction(it)) })
                        }
                        composable(
                            route = Routes.ACCOUNT,
                            arguments = listOf(navArgument(ACCOUNT_ID_ARG) { type = NavType.LongType }),
                        ) {
                            AccountScreen(onBack = goBack, onOpenCharts = { openTab(Tab.CHARTS) })
                        }
                        composable(Routes.ADD_TRANSACTION) {
                            TransactionFormScreen(onBack = goBack, onFinished = goBack)
                        }
                        composable(
                            route = Routes.EDIT_TRANSACTION,
                            arguments = listOf(navArgument(TRANSACTION_ID_ARG) { type = NavType.LongType }),
                        ) {
                            TransactionFormScreen(onBack = goBack, onFinished = goBack)
                        }
                        composable(
                            route = Routes.EDIT_TRANSFER,
                            arguments = listOf(navArgument(TRANSFER_ID_ARG) { type = NavType.LongType }),
                        ) {
                            TransactionFormScreen(onBack = goBack, onFinished = goBack)
                        }
                        composable(Routes.CATEGORIES) {
                            CategoriesScreen(onBack = goBack)
                        }
                        composable(Routes.CURRENCIES) {
                            CurrenciesScreen(onBack = goBack)
                        }
                        composable(Routes.GROUPS) {
                            GroupsScreen(onBack = goBack)
                        }
                        composable(Routes.OWNERS) {
                            OwnersScreen(onBack = goBack)
                        }
                        composable(Routes.BACKUP) {
                            BackupScreen(onBack = goBack)
                        }
                        composable(Routes.IMPORT) {
                            ImportScreen(
                                onBack = goBack,
                                onFinished = goBack,
                                onOpenRules = { open(Routes.rules(fromImport = true)) },
                            )
                        }
                        composable(Routes.PROFILES) {
                            ProfilesScreen(onBack = goBack)
                        }
                        composable(
                            route = Routes.RULES,
                            arguments = listOf(
                                navArgument(FROM_IMPORT_ARG) {
                                    type = NavType.BoolType
                                    defaultValue = false
                                },
                            ),
                        ) { entry ->
                            RulesScreen(
                                onBack = goBack,
                                isFromImport = entry.arguments?.getBoolean(FROM_IMPORT_ARG) == true,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The screens, with the tabs in a bar along the bottom while [currentTab] is shown in it. */
@Composable
private fun TabScaffold(
    currentTab: Tab?,
    onOpenTab: (Tab) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        modifier = modifier,
        // The screens handle the system bars themselves; this one only adds the bottom bar.
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (currentTab != null) {
                NavigationBar {
                    Tab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = tab == currentTab,
                            onClick = { if (tab != currentTab) onOpenTab(tab) },
                            icon = { TabIcon(tab) },
                            label = { Text(stringResource(tab.label)) },
                        )
                    }
                }
            }
        },
        content = content,
    )
}

@Composable
private fun TabIcon(tab: Tab) {
    if (tab.iconRes != null) {
        Icon(painterResource(tab.iconRes), contentDescription = null)
    } else {
        Icon(checkNotNull(tab.icon), contentDescription = null)
    }
}

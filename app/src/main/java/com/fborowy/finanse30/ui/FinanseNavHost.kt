package com.fborowy.finanse30.ui

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.fborowy.finanse30.ui.categories.CategoriesScreen
import com.fborowy.finanse30.ui.currencies.CurrenciesScreen
import com.fborowy.finanse30.ui.groups.GroupsScreen
import com.fborowy.finanse30.ui.profiles.ProfilesScreen
import com.fborowy.finanse30.ui.statementimport.ImportScreen
import com.fborowy.finanse30.ui.sources.SourcesScreen
import com.fborowy.finanse30.ui.transactionform.TRANSACTION_ID_ARG
import com.fborowy.finanse30.ui.transactionform.TRANSFER_ID_ARG
import com.fborowy.finanse30.ui.transactionform.TransactionFormScreen
import com.fborowy.finanse30.ui.transactions.TransactionsScreen

private object Routes {
    const val TRANSACTIONS = "transactions"
    const val ADD_TRANSACTION = "add-transaction"
    const val EDIT_TRANSACTION = "edit-transaction/{$TRANSACTION_ID_ARG}"
    const val EDIT_TRANSFER = "edit-transfer/{$TRANSFER_ID_ARG}"
    const val SOURCES = "sources"
    const val CATEGORIES = "categories"
    const val CURRENCIES = "currencies"
    const val GROUPS = "groups"
    const val IMPORT = "import"
    const val PROFILES = "import-profiles"

    fun editTransaction(id: Long) = "edit-transaction/$id"
    fun editTransfer(id: Long) = "edit-transfer/$id"
}

@Composable
fun FinanseNavHost() {
    val navController = rememberNavController()

    // navigateUp rather than popBackStack: a double tap must not pop the start screen and leave
    // the app showing nothing.
    val goBack: () -> Unit = { navController.navigateUp() }

    // launchSingleTop stops a double tap from opening the same screen twice.
    fun open(route: String) = navController.navigate(route) { launchSingleTop = true }

    NavHost(navController = navController, startDestination = Routes.TRANSACTIONS) {
        composable(Routes.TRANSACTIONS) {
            TransactionsScreen(
                onAddTransaction = { open(Routes.ADD_TRANSACTION) },
                onOpenTransaction = { open(Routes.editTransaction(it)) },
                onOpenTransfer = { open(Routes.editTransfer(it)) },
                onOpenSources = { open(Routes.SOURCES) },
                onOpenCategories = { open(Routes.CATEGORIES) },
                onOpenCurrencies = { open(Routes.CURRENCIES) },
                onOpenGroups = { open(Routes.GROUPS) },
                onOpenImport = { open(Routes.IMPORT) },
                onOpenProfiles = { open(Routes.PROFILES) },
            )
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
        composable(Routes.SOURCES) {
            SourcesScreen(onBack = goBack)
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
        composable(Routes.IMPORT) {
            ImportScreen(onBack = goBack, onFinished = goBack)
        }
        composable(Routes.PROFILES) {
            ProfilesScreen(onBack = goBack)
        }
    }
}

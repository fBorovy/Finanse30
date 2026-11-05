package com.fborowy.finanse30.ui

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.fborowy.finanse30.ui.addtransaction.AddTransactionScreen
import com.fborowy.finanse30.ui.categories.CategoriesScreen
import com.fborowy.finanse30.ui.sources.SourcesScreen
import com.fborowy.finanse30.ui.transactions.TransactionsScreen

private object Routes {
    const val TRANSACTIONS = "transactions"
    const val ADD_TRANSACTION = "add-transaction"
    const val SOURCES = "sources"
    const val CATEGORIES = "categories"
}

@Composable
fun FinanseNavHost() {
    val navController = rememberNavController()
    val goBack: () -> Unit = { navController.popBackStack() }

    NavHost(navController = navController, startDestination = Routes.TRANSACTIONS) {
        composable(Routes.TRANSACTIONS) {
            TransactionsScreen(
                onAddTransaction = { navController.navigate(Routes.ADD_TRANSACTION) },
                onOpenSources = { navController.navigate(Routes.SOURCES) },
                onOpenCategories = { navController.navigate(Routes.CATEGORIES) },
            )
        }
        composable(Routes.ADD_TRANSACTION) {
            AddTransactionScreen(onBack = goBack, onSaved = goBack)
        }
        composable(Routes.SOURCES) {
            SourcesScreen(onBack = goBack)
        }
        composable(Routes.CATEGORIES) {
            CategoriesScreen(onBack = goBack)
        }
    }
}

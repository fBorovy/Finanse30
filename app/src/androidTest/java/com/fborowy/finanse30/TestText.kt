package com.fborowy.finanse30

import androidx.annotation.StringRes
import androidx.test.platform.app.InstrumentationRegistry
import com.fborowy.finanse30.domain.money.parseSignedAmount
import com.fborowy.finanse30.ui.components.displayAmount
import com.fborowy.finanse30.data.R as DataR

/*
 * Text the app shows that depends on the phone's language, as the app shows it on the phone the
 * tests run on, so the same tests pass in Polish and in English.
 */

private fun appString(@StringRes id: Int): String =
    InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

/**
 * The names the app starts with, created in the phone's language on first launch. The form starts on
 * the first account by name, so accounts the tests add are named to come after [CASH] in both
 * languages, after "Cash" and "Gotówka": the tests share one database.
 */
val CASH: String get() = appString(DataR.string.seed_account_cash)
val GROCERY: String get() = appString(DataR.string.seed_category_grocery)
val ENTERTAINMENT: String get() = appString(DataR.string.seed_category_entertainment)
val SALARY: String get() = appString(DataR.string.seed_category_salary)

/** How the app labels złoty: "zł" in Polish, "PLN" in English. */
val PLN: String get() = appString(R.string.currency_pln_symbol)

/** [polish], an amount written such as "1 234,50", as the app writes it on this phone. */
fun amount(polish: String): String = displayAmount(checkNotNull(parseSignedAmount(polish)) { "Not an amount: $polish" })

# Finanse 3.0

[![CI](https://github.com/fBorovy/Finanse30/actions/workflows/ci.yml/badge.svg)](https://github.com/fBorovy/Finanse30/actions/workflows/ci.yml)

A personal finance tracker for Android. It keeps track of expenses, incomes and transfers across all
your accounts (cash, bank accounts, investment accounts) and in any currency, and shows where the
money goes. Everything stays on the phone: there is no sign-in and no server.

The app is in Polish on a phone set to Polish and in English on any other, with amounts and dates
written the way each language writes them.

<p>
  <img src="docs/screenshots/transactions.png" width="240" alt="Transakcje: the month's entries with totals">
  <img src="docs/screenshots/charts.png" width="240" alt="Wykresy: incomes and expenses by month">
  <img src="docs/screenshots/dark-mode.png" width="240" alt="The Transakcje tab in dark mode">
</p>

*Screenshots show made-up sample data.*

## Features

**Transactions**
- Expenses and incomes with a title, amount, currency, date, account and category. Expense and income
  categories are separate lists, and you can add your own.
- Transfers between your own accounts, including currency exchanges within one account.
- Groups, such as a trip, shown as one row that expands to its entries.
- Linking an income to the expenses it pays back (a refund, splitting a bill, reselling something). The
  expense then counts only what it really cost, and the income only what is left over.
- A month, year, custom range or the whole history, swiped like pages. Filters for kind, account,
  category and currency; sorting by date or amount, with the last choice remembered.

**Accounts and investments**
- Any number of accounts, each with a balance worked out from its entries. Balance corrections line it
  up with what the bank says.
- Investment accounts show their value, what was paid in and the gain.

**Currencies**
- Amounts are stored in their own currency and never changed.
- For display they are converted into your main currency (PLN unless you pick another) at exchange
  rates from [NBP](https://nbp.pl/), the Polish central bank, which the app keeps on the phone.

**Bank statement import**
- MT940 (e.g. ING), CSV (e.g. Revolut) and XLSX (e.g. BNP Paribas) files, plus a column-matching step
  for any other bank's table, remembered for next time.
- Rows can be fixed before saving. Payees are cleaned of card numbers and account numbers, rules
  remember categories and titles, transfers between your own accounts are recognised by account
  number, and rows already in the app are skipped.

**Charts**
- Incomes and expenses over time, spending and incomes by category, balance and investments, by day,
  week or month.

**Privacy**
- All data is stored locally in a Room database.
- The only network use is fetching exchange rates from NBP, which sends dates and currency codes and
  nothing about you.
- An optional app lock asks for your fingerprint, face or phone PIN when the app opens, and again
  after more than a minute away. While it is on, the recent-apps switcher shows a blank card.

## Screenshots

| Transactions | Linked amounts, groups, transfers | Editing an entry |
| --- | --- | --- |
| <img src="docs/screenshots/transactions.png" width="240"> | <img src="docs/screenshots/transactions-linked.png" width="240"> | <img src="docs/screenshots/transaction-form.png" width="240"> |
| **Accounts** | **Investments** | **Spending by category** |
| <img src="docs/screenshots/accounts.png" width="240"> | <img src="docs/screenshots/investments.png" width="240"> | <img src="docs/screenshots/charts-categories.png" width="240"> |
| **Charts** | **Dark mode** | **App lock** |
| <img src="docs/screenshots/charts.png" width="240"> | <img src="docs/screenshots/dark-mode.png" width="240"> | <img src="docs/screenshots/app-lock.png" width="240"> |

## Tech stack

- Kotlin, Jetpack Compose and Material 3
- Hilt for dependency injection
- Room for storage, with a migration and a migration test for every schema change
- Kotlin coroutines and Flow
- [Vico](https://github.com/patrykandpatrick/vico) for charts
- AndroidX Biometric for the app lock

Requires Android 13 (API 33) or newer.

## Architecture

Clean architecture across three Gradle modules, with dependencies pointing inward:

```
:app    -> :domain, :data
:data   -> :domain
:domain -> nothing from this project
```

| Module | Type | Contains |
| --- | --- | --- |
| `:domain` | Pure Kotlin | Models, repository interfaces, use cases, statement readers, money and chart logic |
| `:data` | Android library | Room entities and DAOs, mappers, repository implementations, the NBP client, Hilt bindings |
| `:app` | Android app | Compose screens, ViewModels, navigation, theme |

Each screen has a ViewModel exposing a `StateFlow` of its UI state. Money is stored as `Long` minor
units (grosz, cents), never as floating point.

## Building and testing

Open the project in Android Studio, or use Gradle:

```sh
./gradlew assembleDebug          # build the debug APK
./gradlew test                   # unit tests
./gradlew connectedAndroidTest   # instrumented tests (needs a device or emulator)
```

The instrumented tests uninstall the app, so run them on an emulator, not on a phone with real data.

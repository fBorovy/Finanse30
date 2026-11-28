# Finanse30

Personal finance tracker for Android. Solo project. Data is stored locally on the device with Room; there is no sign-in and no server. The only network use is fetching exchange rates from NBP, the Polish central bank, which sends dates and currency codes and nothing about the user.

Stack: Kotlin, Jetpack Compose, Material 3, Hilt, Room, coroutines and Flow.

## Product

- The app tracks expenses and incomes. Each has a required title, which is its main label in the list.
- Each expense or income comes from an account, such as cash or a bank account. Users can add their own accounts, including several bank accounts. The app starts with one account: Gotówka (cash). The UI calls every account "Konto" (plural "Konta", the tab's name), cash included; never "źródło". Code calls them `Account` too, but the database keeps its older names: the `sources` table and `sourceId`-style columns, mapped with `@ColumnInfo`.
- Each expense or income has a category. Users can add their own categories.
- Expenses and incomes have separate category lists. Initial categories, shown in Polish in the app:
  - Expenses: Grocery (Zakupy spożywcze), Entertainment (Rozrywka)
  - Incomes: Salary (Wynagrodzenie)
- Each expense or income has a currency, which must be on the user's list. Users add currencies to that list from a built-in list of world currencies. The app starts with PLN.
- Amounts are stored in their own currency and never changed. For display they're converted into the user's preferred currency (Waluta główna, PLN unless chosen on Waluty) at NBP rates kept on the device: an entry at the last table published before its date, a balance at the newest table. The converted amount comes first and the original under it in smaller text. An amount without a rate yet is shown as it is, and a total says how many it left out. Filtering a list or chart to one currency shows that currency as it is.
- The app's language is Polish.

## Commands

Use `gradlew.bat` in PowerShell and `./gradlew` in Bash.

- Build: `gradlew.bat assembleDebug`
- Unit tests: `gradlew.bat test`
- One module's unit tests: `gradlew.bat :domain:test`
- Instrumented tests (needs a device or emulator): `gradlew.bat connectedAndroidTest`

## Architecture

Clean architecture across three Gradle modules. Dependencies point inward, towards `:domain`.

```
:app    -> :domain, :data
:data   -> :domain
:domain -> nothing from this project
```

| Module | Type | Contains | Base package |
| --- | --- | --- | --- |
| `:domain` | Pure Kotlin JVM | Models, repository interfaces, use cases | `com.fborowy.finanse30.domain` |
| `:data` | Android library | Room entities and DAOs, mappers, repository implementations, Hilt bindings | `com.fborowy.finanse30.data` |
| `:app` | Android app | Screens, ViewModels, navigation, theme, Hilt entry points | `com.fborowy.finanse30` |

`:app` depends on `:data` only so Hilt can find its bindings. UI code must never use `:data` types directly.

## Rules

- Follow SOLID where it makes the code simpler; don't add abstractions that have no current use.

Layers:
- `:domain` must not use Android, Room or Hilt. `javax.inject` annotations and coroutines are allowed.
- Repository interfaces live in `:domain`. Implementations live in `:data` and are `internal`, along with entities, DAOs and mappers.
- Room entities never leave `:data`. Map them to domain models at the repository boundary.
- Any change to the database structure needs a version bump, a migration and a test in `MigrationTest`, and the new file in `data/schemas` gets committed. Never use destructive migrations, because this is the user's financial data.

Presentation:
- Each screen has a ViewModel exposing `StateFlow<UiState>`. Composables never touch repositories.
- Text field values are the exception: hold them as Compose state in the ViewModel, because updating them through a `StateFlow` pipeline can make typing glitch.
- ViewModels call use cases. Add a use case when there is real logic or reuse; don't write pass-through wrappers around a repository. A ViewModel may call a repository interface directly for simple reads and writes.

Money:
- Store amounts as `Long` minor units (grosz, cents). Never use `Float` or `Double` for money.

Conventions:
- Dependency versions go in `gradle/libs.versions.toml`.
- User-facing text goes in `strings.xml`.
- New logic in `:domain` gets unit tests.

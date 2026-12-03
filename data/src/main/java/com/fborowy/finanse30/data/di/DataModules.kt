package com.fborowy.finanse30.data.di

import android.content.Context
import androidx.room.Room
import com.fborowy.finanse30.data.local.AccountNumberDao
import com.fborowy.finanse30.data.local.BalanceEntryDao
import com.fborowy.finanse30.data.local.CategoryDao
import com.fborowy.finanse30.data.local.CurrencyDao
import com.fborowy.finanse30.data.local.ExchangeRateDao
import com.fborowy.finanse30.data.local.FinanseDatabase
import com.fborowy.finanse30.data.local.GroupDao
import com.fborowy.finanse30.data.local.ImportProfileDao
import com.fborowy.finanse30.data.local.OwnerNameDao
import com.fborowy.finanse30.data.local.MIGRATION_1_2
import com.fborowy.finanse30.data.local.MIGRATION_2_3
import com.fborowy.finanse30.data.local.MIGRATION_3_4
import com.fborowy.finanse30.data.local.MIGRATION_4_5
import com.fborowy.finanse30.data.local.MIGRATION_5_6
import com.fborowy.finanse30.data.local.MIGRATION_6_7
import com.fborowy.finanse30.data.local.MIGRATION_7_8
import com.fborowy.finanse30.data.local.MIGRATION_8_9
import com.fborowy.finanse30.data.local.MIGRATION_9_10
import com.fborowy.finanse30.data.local.MIGRATION_10_11
import com.fborowy.finanse30.data.local.MIGRATION_11_12
import com.fborowy.finanse30.data.local.MIGRATION_12_13
import com.fborowy.finanse30.data.local.MIGRATION_13_14
import com.fborowy.finanse30.data.local.MIGRATION_14_15
import com.fborowy.finanse30.data.local.MIGRATION_15_16
import com.fborowy.finanse30.data.local.MIGRATION_16_17
import com.fborowy.finanse30.data.local.MIGRATION_17_18
import com.fborowy.finanse30.data.local.PayeeRuleDao
import com.fborowy.finanse30.data.local.RefundLinkDao
import com.fborowy.finanse30.data.local.SeedCallback
import com.fborowy.finanse30.data.local.SettingsDao
import com.fborowy.finanse30.data.local.AccountDao
import com.fborowy.finanse30.data.local.TransactionDao
import com.fborowy.finanse30.data.local.TransferDao
import com.fborowy.finanse30.data.repository.AccountNumberRepositoryImpl
import com.fborowy.finanse30.data.repository.BackupRepositoryImpl
import com.fborowy.finanse30.data.repository.ExchangeRateRepositoryImpl
import com.fborowy.finanse30.data.repository.BalanceRepositoryImpl
import com.fborowy.finanse30.data.repository.CategoryRepositoryImpl
import com.fborowy.finanse30.data.repository.CurrencyRepositoryImpl
import com.fborowy.finanse30.data.repository.EntryRepositoryImpl
import com.fborowy.finanse30.data.repository.GroupRepositoryImpl
import com.fborowy.finanse30.data.repository.ImportRepositoryImpl
import com.fborowy.finanse30.data.repository.OwnerNameRepositoryImpl
import com.fborowy.finanse30.data.repository.RefundRepositoryImpl
import com.fborowy.finanse30.data.repository.SettingsRepositoryImpl
import com.fborowy.finanse30.data.repository.AccountRepositoryImpl
import com.fborowy.finanse30.data.repository.TransactionRepositoryImpl
import com.fborowy.finanse30.data.repository.TransferRepositoryImpl
import com.fborowy.finanse30.domain.repository.AccountNumberRepository
import com.fborowy.finanse30.domain.repository.BackupRepository
import com.fborowy.finanse30.domain.repository.ExchangeRateRepository
import com.fborowy.finanse30.domain.repository.BalanceRepository
import com.fborowy.finanse30.domain.repository.CategoryRepository
import com.fborowy.finanse30.domain.repository.CurrencyRepository
import com.fborowy.finanse30.domain.repository.EntryRepository
import com.fborowy.finanse30.domain.repository.GroupRepository
import com.fborowy.finanse30.domain.repository.ImportRepository
import com.fborowy.finanse30.domain.repository.OwnerNameRepository
import com.fborowy.finanse30.domain.repository.RefundRepository
import com.fborowy.finanse30.domain.repository.SettingsRepository
import com.fborowy.finanse30.domain.repository.AccountRepository
import com.fborowy.finanse30.domain.repository.TransactionRepository
import com.fborowy.finanse30.domain.repository.TransferRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): FinanseDatabase =
        Room.databaseBuilder(context, FinanseDatabase::class.java, "finanse.db")
            .addCallback(SeedCallback(context))
            .addMigrations(
                MIGRATION_1_2,
                MIGRATION_2_3,
                MIGRATION_3_4,
                MIGRATION_4_5,
                MIGRATION_5_6,
                MIGRATION_6_7,
                MIGRATION_7_8,
                MIGRATION_8_9,
                MIGRATION_9_10,
                MIGRATION_10_11,
                MIGRATION_11_12,
                MIGRATION_12_13,
                MIGRATION_13_14,
                MIGRATION_14_15,
                MIGRATION_15_16,
                MIGRATION_16_17,
                MIGRATION_17_18,
            )
            .build()

    @Provides
    fun provideAccountDao(database: FinanseDatabase): AccountDao = database.accountDao()

    @Provides
    fun provideSettingsDao(database: FinanseDatabase): SettingsDao = database.settingsDao()

    @Provides
    fun provideCategoryDao(database: FinanseDatabase): CategoryDao = database.categoryDao()

    @Provides
    fun provideCurrencyDao(database: FinanseDatabase): CurrencyDao = database.currencyDao()

    @Provides
    fun provideTransactionDao(database: FinanseDatabase): TransactionDao = database.transactionDao()

    @Provides
    fun provideGroupDao(database: FinanseDatabase): GroupDao = database.groupDao()

    @Provides
    fun provideTransferDao(database: FinanseDatabase): TransferDao = database.transferDao()

    @Provides
    fun providePayeeRuleDao(database: FinanseDatabase): PayeeRuleDao = database.payeeRuleDao()

    @Provides
    fun provideImportProfileDao(database: FinanseDatabase): ImportProfileDao = database.importProfileDao()

    @Provides
    fun provideBalanceEntryDao(database: FinanseDatabase): BalanceEntryDao = database.balanceEntryDao()

    @Provides
    fun provideRefundLinkDao(database: FinanseDatabase): RefundLinkDao = database.refundLinkDao()

    @Provides
    fun provideOwnerNameDao(database: FinanseDatabase): OwnerNameDao = database.ownerNameDao()

    @Provides
    fun provideAccountNumberDao(database: FinanseDatabase): AccountNumberDao = database.accountNumberDao()

    @Provides
    fun provideExchangeRateDao(database: FinanseDatabase): ExchangeRateDao = database.exchangeRateDao()
}

@Module
@InstallIn(SingletonComponent::class)
internal abstract class RepositoryModule {

    @Binds
    abstract fun bindAccountRepository(impl: AccountRepositoryImpl): AccountRepository

    @Binds
    abstract fun bindCategoryRepository(impl: CategoryRepositoryImpl): CategoryRepository

    @Binds
    abstract fun bindCurrencyRepository(impl: CurrencyRepositoryImpl): CurrencyRepository

    @Binds
    abstract fun bindTransactionRepository(impl: TransactionRepositoryImpl): TransactionRepository

    @Binds
    abstract fun bindGroupRepository(impl: GroupRepositoryImpl): GroupRepository

    @Binds
    abstract fun bindTransferRepository(impl: TransferRepositoryImpl): TransferRepository

    @Binds
    abstract fun bindImportRepository(impl: ImportRepositoryImpl): ImportRepository

    @Binds
    abstract fun bindBalanceRepository(impl: BalanceRepositoryImpl): BalanceRepository

    @Binds
    abstract fun bindRefundRepository(impl: RefundRepositoryImpl): RefundRepository

    @Binds
    abstract fun bindEntryRepository(impl: EntryRepositoryImpl): EntryRepository

    @Binds
    abstract fun bindOwnerNameRepository(impl: OwnerNameRepositoryImpl): OwnerNameRepository

    @Binds
    abstract fun bindAccountNumberRepository(impl: AccountNumberRepositoryImpl): AccountNumberRepository

    @Binds
    abstract fun bindExchangeRateRepository(impl: ExchangeRateRepositoryImpl): ExchangeRateRepository

    @Binds
    abstract fun bindSettingsRepository(impl: SettingsRepositoryImpl): SettingsRepository

    @Binds
    abstract fun bindBackupRepository(impl: BackupRepositoryImpl): BackupRepository
}

package com.masroofi.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        UserEntity::class, AccountEntity::class, CardEntity::class, CategoryEntity::class, TransactionEntity::class,
        IncomeEntity::class, BudgetEntity::class, SavingsGoalEntity::class, GoalContributionEntity::class, BillEntity::class,
        AppNotificationEntity::class, BankTemplateEntity::class, TransactionReferenceEntity::class, BalanceHistoryEntity::class,
        ReconciliationEntity::class, TransferLinkEntity::class, AppSettingEntity::class, CapturedNotificationEntity::class,
        MerchantRuleEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun users(): UserDao
    abstract fun accounts(): AccountDao
    abstract fun categories(): CategoryDao
    abstract fun transactions(): TransactionDao
    abstract fun captures(): CaptureDao
    abstract fun planning(): PlanningDao
    abstract fun misc(): MiscDao

    companion object {
        const val NAME = "masroofi.db"
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, NAME)
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .build()
    }
}

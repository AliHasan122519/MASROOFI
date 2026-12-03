package com.masroofi.app.data.db

import androidx.room.*
import androidx.sqlite.db.SupportSQLiteQuery
import com.masroofi.app.domain.model.*
import kotlinx.coroutines.flow.Flow

data class CategoryTotal(val categoryId: Long?, val total: Long, val count: Int)
data class MerchantTotal(val merchant: String?, val total: Long, val count: Int)
data class UncategorizedRow(val id: Long, val merchant: String?)
data class TxLite(val occurredAt: Long, val amount: Long, val treatment: Treatment, val direction: TxDirection, val categoryId: Long?, val accountId: Long, val merchant: String?)

@Dao
interface UserDao {
    @Insert suspend fun insert(u: UserEntity): Long
    @Update suspend fun update(u: UserEntity)
    @Query("SELECT * FROM users ORDER BY id LIMIT 1") fun observeUser(): Flow<UserEntity?>
    @Query("SELECT * FROM users ORDER BY id LIMIT 1") suspend fun getUser(): UserEntity?
    @Query("DELETE FROM users") suspend fun deleteAll()
}

@Dao
interface AccountDao {
    @Insert suspend fun insert(a: AccountEntity): Long
    @Update suspend fun update(a: AccountEntity)
    @Query("SELECT * FROM accounts WHERE id=:id") suspend fun get(id: Long): AccountEntity?
    @Query("SELECT * FROM accounts WHERE id=:id") fun observe(id: Long): Flow<AccountEntity?>
    @Query("SELECT * FROM accounts WHERE archived=0 ORDER BY createdAt") fun observeActive(): Flow<List<AccountEntity>>
    @Query("SELECT * FROM accounts WHERE archived=0 ORDER BY createdAt") suspend fun active(): List<AccountEntity>
    @Query("SELECT * FROM accounts ORDER BY createdAt") suspend fun all(): List<AccountEntity>
    @Query("SELECT COALESCE(SUM(currentBalance),0) FROM accounts WHERE archived=0 AND includeInTotal=1") fun observeTotal(): Flow<Long>
    @Query("SELECT COALESCE(SUM(currentBalance),0) FROM accounts WHERE archived=0 AND isSavings=1") fun observeSavingsTotal(): Flow<Long>
    @Query("UPDATE accounts SET currentBalance=currentBalance+:delta, totalDeposits=totalDeposits+:dep, totalDebits=totalDebits+:deb, lastTxId=:txId, lastTxAt=:at, lastUpdatedAt=:now WHERE id=:id")
    suspend fun applyDelta(id: Long, delta: Long, dep: Long, deb: Long, txId: Long?, at: Long?, now: Long)
    @Query("DELETE FROM accounts WHERE id=:id") suspend fun delete(id: Long)

    @Insert suspend fun insertCard(c: CardEntity): Long
    @Query("SELECT * FROM cards WHERE accountId=:accountId") suspend fun cardsOf(accountId: Long): List<CardEntity>
    @Query("SELECT * FROM cards WHERE accountId=:accountId") fun observeCards(accountId: Long): Flow<List<CardEntity>>
    @Query("SELECT * FROM cards") suspend fun allCards(): List<CardEntity>
    @Query("DELETE FROM cards WHERE id=:id") suspend fun deleteCard(id: Long)
}

@Dao
interface CategoryDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(c: CategoryEntity): Long
    @Update suspend fun update(c: CategoryEntity)
    @Query("SELECT * FROM transaction_categories WHERE deleted=0 ORDER BY sortOrder, id") fun observeAll(): Flow<List<CategoryEntity>>
    @Query("SELECT * FROM transaction_categories ORDER BY sortOrder, id") suspend fun all(): List<CategoryEntity>
    @Query("SELECT * FROM transaction_categories WHERE id=:id") suspend fun get(id: Long): CategoryEntity?
    @Query("SELECT COUNT(*) FROM transaction_categories") suspend fun count(): Int
    @Query("SELECT COUNT(*) FROM transactions WHERE categoryId=:id") suspend fun usageCount(id: Long): Int
    @Query("DELETE FROM transaction_categories WHERE id=:id AND isDefault=0") suspend fun hardDelete(id: Long)

    @Query("SELECT * FROM merchant_rules WHERE merchantKey=:key") suspend fun rule(key: String): MerchantRuleEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertRule(r: MerchantRuleEntity)
    @Query("DELETE FROM merchant_rules WHERE categoryId=:categoryId") suspend fun deleteRulesFor(categoryId: Long)
    @Query("SELECT * FROM merchant_rules") suspend fun allRules(): List<MerchantRuleEntity>
}

private const val COUNTED = "status='POSTED' AND reversedById IS NULL AND kind!='REVERSAL'"
/** expenses nobody could place: never filed, or waiting in the «أخرى» category */
const val UNFILED = "(categoryId IS NULL OR categoryId IN (SELECT id FROM transaction_categories WHERE name='أخرى'))"

@Dao
interface TransactionDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(t: TransactionEntity): Long
    @Update suspend fun update(t: TransactionEntity)
    @Query("SELECT * FROM transactions WHERE id=:id") suspend fun get(id: Long): TransactionEntity?
    @Query("SELECT * FROM transactions WHERE id=:id") fun observe(id: Long): Flow<TransactionEntity?>
    @Query("SELECT * FROM transactions WHERE fingerprint=:fp LIMIT 1") suspend fun byFingerprint(fp: String): TransactionEntity?
    /** same account, direction and amount within a few minutes: the same operation seen through another channel (SMS and bank app) */
    @Query("SELECT * FROM transactions WHERE accountId=:accountId AND direction=:dir AND amount=:amount AND status IN ('POSTED','PENDING') AND reversedById IS NULL AND occurredAt BETWEEN :from AND :to LIMIT 1")
    suspend fun similarNearby(accountId: Long, dir: TxDirection, amount: Long, from: Long, to: Long): TransactionEntity?
    @Query("SELECT * FROM transactions ORDER BY occurredAt DESC, id DESC LIMIT :limit") fun observeRecent(limit: Int): Flow<List<TransactionEntity>>
    @Query("SELECT * FROM transactions WHERE accountId=:accountId ORDER BY occurredAt DESC, id DESC LIMIT :limit") fun observeForAccount(accountId: Long, limit: Int): Flow<List<TransactionEntity>>
    @Query("SELECT * FROM transactions WHERE accountId=:accountId ORDER BY occurredAt, id") suspend fun allForAccount(accountId: Long): List<TransactionEntity>
    @Query("SELECT * FROM transactions ORDER BY occurredAt, id") suspend fun all(): List<TransactionEntity>
    @Query("SELECT * FROM transactions WHERE occurredAt BETWEEN :from AND :to ORDER BY occurredAt DESC, id DESC") suspend fun between(from: Long, to: Long): List<TransactionEntity>
    @Query("SELECT * FROM transactions WHERE accountId=:accountId AND occurredAt BETWEEN :from AND :to ORDER BY occurredAt DESC, id DESC") suspend fun betweenForAccount(accountId: Long, from: Long, to: Long): List<TransactionEntity>

    @RawQuery(observedEntities = [TransactionEntity::class]) fun observeFiltered(q: SupportSQLiteQuery): Flow<List<TransactionEntity>>

    @Query("UPDATE transactions SET categoryId=:categoryId WHERE id=:id") suspend fun setCategory(id: Long, categoryId: Long?)
    @Query("SELECT id, merchant FROM transactions WHERE $COUNTED AND treatment='EXPENSE' AND $UNFILED AND merchant IS NOT NULL")
    suspend fun uncategorizedExpenses(): List<UncategorizedRow>
    @Query("SELECT * FROM transactions WHERE $COUNTED AND treatment='EXPENSE' AND $UNFILED ORDER BY occurredAt DESC, id DESC")
    suspend fun unfiledExpenses(): List<TransactionEntity>
    @Query("SELECT * FROM transactions WHERE $COUNTED AND treatment='EXPENSE' AND $UNFILED ORDER BY occurredAt DESC, id DESC")
    fun observeUncategorized(): Flow<List<TransactionEntity>>
    @Query("SELECT COUNT(*) FROM transactions WHERE $COUNTED AND treatment='EXPENSE' AND $UNFILED")
    fun observeUncategorizedCount(): Flow<Int>
    @Query("UPDATE transactions SET note=:note WHERE id=:id") suspend fun setNote(id: Long, note: String?)
    @Query("UPDATE transactions SET reversedById=:revId WHERE id=:id") suspend fun markReversed(id: Long, revId: Long)
    @Query("UPDATE transactions SET treatment=:t, transferLinkId=:link WHERE id=:id") suspend fun setTreatment(id: Long, t: Treatment, link: Long?)

    // ---- reports (only counted rows: posted, not reversed, not REVERSAL rows)
    @Query("SELECT COALESCE(SUM(amount),0) FROM transactions WHERE $COUNTED AND treatment=:t AND occurredAt BETWEEN :from AND :to")
    fun observeSum(t: Treatment, from: Long, to: Long): Flow<Long>
    @Query("SELECT COALESCE(SUM(amount),0) FROM transactions WHERE $COUNTED AND treatment=:t AND occurredAt BETWEEN :from AND :to")
    suspend fun sum(t: Treatment, from: Long, to: Long): Long
    @Query("SELECT COALESCE(SUM(amount),0) FROM transactions WHERE $COUNTED AND treatment=:t AND accountId=:accountId AND occurredAt BETWEEN :from AND :to")
    suspend fun sumForAccount(t: Treatment, accountId: Long, from: Long, to: Long): Long
    @Query("SELECT categoryId AS categoryId, SUM(amount) AS total, COUNT(*) AS count FROM transactions WHERE $COUNTED AND treatment='EXPENSE' AND occurredAt BETWEEN :from AND :to GROUP BY categoryId ORDER BY total DESC")
    fun observeExpenseByCategory(from: Long, to: Long): Flow<List<CategoryTotal>>
    @Query("SELECT categoryId AS categoryId, SUM(amount) AS total, COUNT(*) AS count FROM transactions WHERE $COUNTED AND treatment='EXPENSE' AND occurredAt BETWEEN :from AND :to GROUP BY categoryId ORDER BY total DESC")
    suspend fun expenseByCategory(from: Long, to: Long): List<CategoryTotal>
    @Query("SELECT merchant AS merchant, SUM(amount) AS total, COUNT(*) AS count FROM transactions WHERE $COUNTED AND treatment='EXPENSE' AND merchant IS NOT NULL AND merchant!='' AND occurredAt BETWEEN :from AND :to GROUP BY merchant ORDER BY total DESC LIMIT :limit")
    suspend fun topMerchants(from: Long, to: Long, limit: Int): List<MerchantTotal>
    /** Spending per party (the shop / person / "سحب نقدي"), refunds taken off; the party is the merchant, or the title when the bank names none. */
    @Query("SELECT COALESCE(NULLIF(merchant,''), title) AS merchant, SUM(CASE treatment WHEN 'EXPENSE' THEN amount WHEN 'REFUND' THEN -amount ELSE 0 END) AS total, COUNT(*) AS count FROM transactions WHERE $COUNTED AND treatment IN ('EXPENSE','REFUND') AND occurredAt BETWEEN :from AND :to GROUP BY COALESCE(NULLIF(merchant,''), title) HAVING total > 0 ORDER BY total DESC")
    fun observePartyTotals(from: Long, to: Long): Flow<List<MerchantTotal>>
    @Query("SELECT occurredAt, amount, treatment, direction, categoryId, accountId, merchant FROM transactions WHERE $COUNTED AND occurredAt BETWEEN :from AND :to ORDER BY occurredAt")
    fun observeLite(from: Long, to: Long): Flow<List<TxLite>>
    @Query("SELECT occurredAt, amount, treatment, direction, categoryId, accountId, merchant FROM transactions WHERE $COUNTED AND occurredAt BETWEEN :from AND :to ORDER BY occurredAt")
    suspend fun lite(from: Long, to: Long): List<TxLite>
    @Query("""SELECT COALESCE(SUM(CASE WHEN treatment='EXPENSE' THEN amount WHEN treatment='REFUND' THEN -amount ELSE 0 END),0)
              FROM transactions WHERE $COUNTED AND occurredAt BETWEEN :from AND :to AND (:categoryId IS NULL OR categoryId=:categoryId)""")
    suspend fun netSpend(categoryId: Long?, from: Long, to: Long): Long

    @Query("SELECT * FROM transactions WHERE status='PENDING' AND accountId=:accountId AND direction=:dir AND amount=:amount AND occurredAt>=:since")
    suspend fun pendingMatches(accountId: Long, dir: TxDirection, amount: Long, since: Long): List<TransactionEntity>
    @Query("SELECT * FROM transactions WHERE status='POSTED' AND reversedById IS NULL AND transferLinkId IS NULL AND accountId!=:accountId AND direction=:dir AND amount=:amount AND occurredAt BETWEEN :from AND :to AND kind IN ('INCOMING_TRANSFER','OUTGOING_TRANSFER','CASH_DEPOSIT','OWN_TRANSFER_IN','OWN_TRANSFER_OUT')")
    suspend fun transferCandidates(accountId: Long, dir: TxDirection, amount: Long, from: Long, to: Long): List<TransactionEntity>

    @Query("SELECT COUNT(*) FROM transactions") suspend fun count(): Int

    // references
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertRef(r: TransactionReferenceEntity): Long
    @Query("SELECT * FROM transaction_references WHERE bankCode=:bank AND refNo=:ref AND direction=:dir LIMIT 1")
    suspend fun findRef(bank: String, ref: String, dir: TxDirection): TransactionReferenceEntity?
    @Query("SELECT * FROM transaction_references WHERE bankCode=:bank AND refNo=:ref")
    suspend fun refsByNumber(bank: String, ref: String): List<TransactionReferenceEntity>

    // income metadata
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertIncome(i: IncomeEntity): Long
    @Query("SELECT * FROM income WHERE transactionId=:txId") suspend fun incomeOf(txId: Long): IncomeEntity?
    @Query("SELECT * FROM income") suspend fun allIncome(): List<IncomeEntity>

    // balance history
    @Insert suspend fun insertHistory(h: BalanceHistoryEntity): Long
    @Query("SELECT * FROM balance_history WHERE accountId=:accountId ORDER BY at DESC, id DESC LIMIT :limit") fun observeHistory(accountId: Long, limit: Int): Flow<List<BalanceHistoryEntity>>
    @Query("SELECT * FROM balance_history WHERE accountId=:accountId ORDER BY id") suspend fun historyOf(accountId: Long): List<BalanceHistoryEntity>

    // transfer links
    @Insert suspend fun insertLink(l: TransferLinkEntity): Long
    @Update suspend fun updateLink(l: TransferLinkEntity)
    @Query("SELECT * FROM transfer_links WHERE id=:id") suspend fun link(id: Long): TransferLinkEntity?
    @Query("SELECT * FROM transfer_links ORDER BY createdAt DESC") fun observeLinks(): Flow<List<TransferLinkEntity>>
    @Query("DELETE FROM transfer_links WHERE id=:id") suspend fun deleteLink(id: Long)
}

@Dao
interface CaptureDao {
    @Insert suspend fun insert(c: CapturedNotificationEntity): Long
    @Update suspend fun update(c: CapturedNotificationEntity)
    @Query("SELECT * FROM captured_notifications WHERE id=:id") suspend fun get(id: Long): CapturedNotificationEntity?
    @Query("SELECT * FROM captured_notifications WHERE id=:id") fun observe(id: Long): Flow<CapturedNotificationEntity?>
    @Query("SELECT * FROM captured_notifications WHERE status IN (:statuses) ORDER BY receivedAt DESC") suspend fun byStatus(statuses: List<CaptureStatus>): List<CapturedNotificationEntity>
    @Query("SELECT * FROM captured_notifications WHERE status IN (:statuses) ORDER BY receivedAt DESC") fun observeByStatus(statuses: List<CaptureStatus>): Flow<List<CapturedNotificationEntity>>
    @Query("SELECT COUNT(*) FROM captured_notifications WHERE status='NEEDS_REVIEW'") fun observeReviewCount(): Flow<Int>
    @Query("SELECT * FROM captured_notifications WHERE status='RECEIVED' ORDER BY receivedAt") suspend fun unprocessed(): List<CapturedNotificationEntity>
    @Query("SELECT * FROM captured_notifications ORDER BY receivedAt DESC LIMIT :limit") fun observeRecent(limit: Int): Flow<List<CapturedNotificationEntity>>
    @Query("SELECT * FROM captured_notifications WHERE sourceKey=:key AND bodyHash=:hash AND id!=:excludeId AND receivedAt>=:since LIMIT 1") suspend fun sameSource(key: String, hash: String, excludeId: Long, since: Long): CapturedNotificationEntity?
    @Query("SELECT * FROM captured_notifications WHERE bodyHash=:hash AND id!=:excludeId AND receivedAt>=:since LIMIT 1") suspend fun sameBodyRecently(hash: String, excludeId: Long, since: Long): CapturedNotificationEntity?
    @Query("SELECT COUNT(*) FROM captured_notifications WHERE sourceKey=:key") suspend fun countSource(key: String): Int
    @Query("DELETE FROM captured_notifications") suspend fun deleteAll()
}

@Dao
interface PlanningDao {
    // budgets
    @Insert suspend fun insertBudget(b: BudgetEntity): Long
    @Update suspend fun updateBudget(b: BudgetEntity)
    @Query("DELETE FROM budgets WHERE id=:id") suspend fun deleteBudget(id: Long)
    @Query("SELECT * FROM budgets WHERE active=1 ORDER BY id") fun observeBudgets(): Flow<List<BudgetEntity>>
    @Query("SELECT * FROM budgets WHERE active=1") suspend fun activeBudgets(): List<BudgetEntity>
    // goals
    @Insert suspend fun insertGoal(g: SavingsGoalEntity): Long
    @Update suspend fun updateGoal(g: SavingsGoalEntity)
    @Query("DELETE FROM savings_goals WHERE id=:id") suspend fun deleteGoal(id: Long)
    @Query("SELECT * FROM savings_goals WHERE archived=0 ORDER BY createdAt DESC") fun observeGoals(): Flow<List<SavingsGoalEntity>>
    @Query("SELECT * FROM savings_goals WHERE id=:id") suspend fun goal(id: Long): SavingsGoalEntity?
    @Insert suspend fun insertContribution(c: GoalContributionEntity): Long
    @Query("SELECT COALESCE(SUM(amount),0) FROM goal_contributions WHERE goalId=:goalId") suspend fun savedFor(goalId: Long): Long
    @Query("SELECT goalId, COALESCE(SUM(amount),0) AS total FROM goal_contributions GROUP BY goalId") fun observeSavedTotals(): Flow<List<GoalTotal>>
    @Query("SELECT * FROM goal_contributions WHERE goalId=:goalId ORDER BY at DESC") fun observeContributions(goalId: Long): Flow<List<GoalContributionEntity>>
    // bills
    @Insert suspend fun insertBill(b: BillEntity): Long
    @Update suspend fun updateBill(b: BillEntity)
    @Query("DELETE FROM bills WHERE id=:id") suspend fun deleteBill(id: Long)
    @Query("SELECT * FROM bills WHERE active=1 ORDER BY dueDate") fun observeBills(): Flow<List<BillEntity>>
    @Query("SELECT * FROM bills WHERE active=1 ORDER BY dueDate") suspend fun activeBills(): List<BillEntity>
    @Query("SELECT * FROM bills WHERE id=:id") suspend fun bill(id: Long): BillEntity?
}
data class GoalTotal(val goalId: Long, val total: Long)

@Dao
interface MiscDao {
    // in-app notifications
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertNotification(n: AppNotificationEntity): Long
    @Query("SELECT * FROM notifications ORDER BY createdAt DESC LIMIT :limit") fun observeNotifications(limit: Int): Flow<List<AppNotificationEntity>>
    @Query("SELECT COUNT(*) FROM notifications WHERE read=0") fun observeUnread(): Flow<Int>
    @Query("UPDATE notifications SET read=1") suspend fun markAllRead()
    @Query("UPDATE notifications SET read=1 WHERE id=:id") suspend fun markRead(id: Long)
    @Query("DELETE FROM notifications") suspend fun clearNotifications()
    // templates
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertTemplate(t: BankTemplateEntity): Long
    @Query("SELECT * FROM bank_templates ORDER BY bankName") fun observeTemplates(): Flow<List<BankTemplateEntity>>
    @Query("SELECT * FROM bank_templates WHERE enabled=1") suspend fun enabledTemplates(): List<BankTemplateEntity>
    @Query("SELECT * FROM bank_templates WHERE bankCode=:code") suspend fun template(code: String): BankTemplateEntity?
    @Query("DELETE FROM bank_templates WHERE bankCode=:code AND builtIn=0") suspend fun deleteCustomTemplate(code: String)
    // settings
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSetting(s: AppSettingEntity)
    @Query("SELECT value FROM app_settings WHERE `key`=:key") suspend fun setting(key: String): String?
    @Query("SELECT * FROM app_settings") fun observeSettings(): Flow<List<AppSettingEntity>>
    @Query("SELECT * FROM app_settings") suspend fun allSettings(): List<AppSettingEntity>
    // reconciliation
    @Insert suspend fun insertReconciliation(r: ReconciliationEntity): Long
    @Update suspend fun updateReconciliation(r: ReconciliationEntity)
    @Query("SELECT * FROM reconciliation_records WHERE id=:id") suspend fun reconciliation(id: Long): ReconciliationEntity?
    @Query("SELECT * FROM reconciliation_records ORDER BY createdAt DESC") fun observeReconciliations(): Flow<List<ReconciliationEntity>>
}

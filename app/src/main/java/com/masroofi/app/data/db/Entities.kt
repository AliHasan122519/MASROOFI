package com.masroofi.app.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.masroofi.app.domain.model.*

// All money columns are Long halalas (1 SAR = 100). No floating point anywhere in the schema.

@Entity(tableName = "users")
data class UserEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val displayName: String,
    val email: String? = null,
    val remoteId: String? = null,
    val createdAt: Long
)

@Entity(
    tableName = "accounts",
    foreignKeys = [ForeignKey(UserEntity::class, ["id"], ["userId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("userId"), Index("bankCode", "last4")]
)
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: Long,
    val bankCode: String,
    val bankName: String,
    val name: String,
    val type: AccountType,
    /** Only the last four digits are ever stored; full card/account numbers are never kept. */
    val last4: String?,
    val currency: String = "SAR",
    val openingBalance: Long,
    val currentBalance: Long,
    val totalDeposits: Long = 0,
    val totalDebits: Long = 0,
    val lastTxId: Long? = null,
    val lastTxAt: Long? = null,
    val lastUpdatedAt: Long,
    val createdAt: Long,
    val colorArgb: Long = 0xFF0B3D2E,
    val includeInTotal: Boolean = true,
    val isSavings: Boolean = false,
    val creditLimit: Long? = null,
    val archived: Boolean = false
)

@Entity(
    tableName = "cards",
    foreignKeys = [ForeignKey(AccountEntity::class, ["id"], ["accountId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("accountId"), Index("last4")]
)
data class CardEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long,
    val last4: String,
    val network: String = "MADA",
    val label: String = "",
    val createdAt: Long
)

@Entity(tableName = "transaction_categories", indices = [Index(value = ["name"], unique = true)])
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val colorArgb: Long,
    val iconKey: String = "category",
    val isDefault: Boolean = false,
    val sortOrder: Int = 0,
    val deleted: Boolean = false
)

@Entity(
    tableName = "transactions",
    foreignKeys = [ForeignKey(AccountEntity::class, ["id"], ["accountId"], onDelete = ForeignKey.RESTRICT)],
    indices = [
        Index(value = ["fingerprint"], unique = true),
        Index("accountId", "occurredAt"),
        Index("categoryId"),
        Index("status"),
        Index("referenceNo"),
        Index("occurredAt"),
        Index("transferLinkId")
    ]
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long,
    val kind: TxKind,
    val direction: TxDirection,
    /** Always positive; the sign comes from [direction]. */
    val amount: Long,
    val currency: String = "SAR",
    val status: TxStatus,
    val treatment: Treatment,
    val source: TxSource,
    val occurredAt: Long,
    val title: String,
    val merchant: String? = null,
    val categoryId: Long? = null,
    val note: String? = null,
    val referenceNo: String? = null,
    val fingerprint: String,
    val balanceBefore: Long = 0,
    val balanceAfter: Long = 0,
    /** Balance the bank itself printed in the notification (if any), kept for audit. */
    val reportedBalance: Long? = null,
    val cardLast4: String? = null,
    val transferLinkId: Long? = null,
    val reversalOfId: Long? = null,
    val reversedById: Long? = null,
    val capturedId: Long? = null,
    val createdAt: Long
) {
    val effect: Long get() = if (status == TxStatus.POSTED) direction.sign * amount else 0L
}

@Entity(
    tableName = "income",
    foreignKeys = [ForeignKey(TransactionEntity::class, ["id"], ["transactionId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["transactionId"], unique = true)]
)
data class IncomeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val transactionId: Long,
    val incomeKind: IncomeKind,
    val isRecurring: Boolean = false
)

@Entity(tableName = "budgets", indices = [Index("categoryId", "period")])
data class BudgetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** null = overall budget for the period. */
    val categoryId: Long?,
    val period: BudgetPeriod,
    val limitAmount: Long,
    val active: Boolean = true,
    val lastAlertLevel: Int = 0,
    val lastAlertKey: String? = null,
    val createdAt: Long
)

@Entity(tableName = "savings_goals")
data class SavingsGoalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val targetAmount: Long,
    val iconKey: String = "flag",
    val startDate: Long,
    val endDate: Long?,
    val completedAt: Long? = null,
    val archived: Boolean = false,
    val createdAt: Long
)

/** Money earmarked for a goal. It does not move balances between accounts: it is an allocation record. */
@Entity(
    tableName = "goal_contributions",
    foreignKeys = [ForeignKey(SavingsGoalEntity::class, ["id"], ["goalId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("goalId")]
)
data class GoalContributionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val goalId: Long,
    val amount: Long,
    val note: String? = null,
    val at: Long
)

@Entity(tableName = "bills", indices = [Index("dueDate")])
data class BillEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val kind: BillKind,
    val amount: Long,
    val dueDate: Long,
    val recurrence: Recurrence = Recurrence.NONE,
    val reminderDays: Int = 3,
    val accountId: Long? = null,
    val categoryId: Long? = null,
    val active: Boolean = true,
    val lastPaidAt: Long? = null,
    val lastPaidTxId: Long? = null,
    val lastReminderKey: String? = null,
    val notes: String? = null
)

/** In-app alerts (the "الإشعارات" screen). Not to be confused with captured bank notifications. */
@Entity(tableName = "notifications", indices = [Index(value = ["dedupeKey"], unique = true), Index("createdAt")])
data class AppNotificationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: NotificationType,
    val title: String,
    val body: String,
    val createdAt: Long,
    val read: Boolean = false,
    val relatedTxId: Long? = null,
    val relatedCapturedId: Long? = null,
    val dedupeKey: String? = null
)

@Entity(tableName = "bank_templates", indices = [Index(value = ["bankCode"], unique = true)])
data class BankTemplateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bankCode: String,
    val bankName: String,
    val version: Int,
    val json: String,
    val builtIn: Boolean,
    val enabled: Boolean = true,
    val updatedAt: Long
)

@Entity(
    tableName = "transaction_references",
    foreignKeys = [ForeignKey(TransactionEntity::class, ["id"], ["transactionId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["bankCode", "refNo", "direction"], unique = true), Index("transactionId")]
)
data class TransactionReferenceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bankCode: String,
    val refNo: String,
    val direction: TxDirection,
    val transactionId: Long,
    val accountId: Long
)

@Entity(
    tableName = "balance_history",
    foreignKeys = [ForeignKey(AccountEntity::class, ["id"], ["accountId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("accountId", "at"), Index("transactionId")]
)
data class BalanceHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long,
    val transactionId: Long? = null,
    val reconciliationId: Long? = null,
    val delta: Long,
    val balanceBefore: Long,
    val balanceAfter: Long,
    val reason: String,
    val at: Long
)

@Entity(
    tableName = "reconciliation_records",
    foreignKeys = [ForeignKey(AccountEntity::class, ["id"], ["accountId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("accountId")]
)
data class ReconciliationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long,
    val appBalance: Long,
    val bankBalance: Long,
    /** bankBalance - appBalance. */
    val difference: Long,
    val diagnosisJson: String,
    val resolution: ReconcileResolution = ReconcileResolution.OPEN,
    val adjustmentTxId: Long? = null,
    val note: String? = null,
    val createdAt: Long,
    val resolvedAt: Long? = null
)

@Entity(tableName = "transfer_links", indices = [Index("outTxId"), Index("inTxId")])
data class TransferLinkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val outTxId: Long?,
    val inTxId: Long?,
    val amount: Long,
    val status: String = "LINKED",
    val source: String = "MANUAL",
    val createdAt: Long
)

@Entity(tableName = "app_settings")
data class AppSettingEntity(@PrimaryKey val key: String, val value: String)

/** Raw bank notification captured by the listener (financial ones only). The text is stored encrypted. */
@Entity(tableName = "captured_notifications", indices = [Index("status"), Index("bodyHash"), Index("sourceKey"), Index("receivedAt")])
data class CapturedNotificationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val packageName: String,
    val sourceKey: String? = null,
    val bankCode: String? = null,
    val receivedAt: Long,
    /** AES-GCM (Android Keystore) encrypted JSON {title, body}. */
    val encryptedPayload: String,
    val bodyHash: String,
    val status: CaptureStatus,
    val reasons: String = "",
    val parsedJson: String? = null,
    val transactionId: Long? = null,
    val accountId: Long? = null,
    val createdAt: Long,
    val processedAt: Long? = null
)

@Entity(tableName = "merchant_rules", indices = [Index(value = ["merchantKey"], unique = true)])
data class MerchantRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val merchantKey: String,
    val categoryId: Long,
    val hits: Int = 1
)

package com.masroofi.app.data.repo

import com.masroofi.app.core.Money
import com.masroofi.app.core.Periods
import com.masroofi.app.data.db.*
import com.masroofi.app.domain.model.*

/** Shows a real Android notification. Implemented in the app layer; no-op in unit tests. */
interface SystemNotifier { fun show(type: NotificationType, title: String, body: String, id: Int) }

/** Creates in-app alerts (always) and system notifications (when enabled), de-duplicated by key. */
class AlertCenter(
    private val db: AppDatabase,
    private val settings: SettingsRepository,
    private val notifier: SystemNotifier? = null,
    private val clock: () -> Long = System::currentTimeMillis
) {
    suspend fun alert(type: NotificationType, title: String, body: String, dedupeKey: String?, txId: Long? = null, capturedId: Long? = null) {
        if (!settings.alertEnabled(type)) return
        val id = db.misc().insertNotification(
            AppNotificationEntity(type = type, title = title, body = body, createdAt = clock(), relatedTxId = txId, relatedCapturedId = capturedId, dedupeKey = dedupeKey)
        )
        if (id > 0 && settings.getBool(SettingKeys.SYSTEM_NOTIFICATIONS, true)) {
            runCatching { notifier?.show(type, title, body, (id % Int.MAX_VALUE).toInt()) }
        }
    }

    /** Called after a transaction was committed to the ledger. */
    suspend fun onPosted(tx: TransactionEntity, account: AccountEntity) {
        val amount = Money.formatSar(tx.amount)
        val label = tx.merchant ?: tx.title
        when {
            tx.treatment == Treatment.TRANSFER -> alert(NotificationType.NEW_TRANSACTION, "تحويل بين حساباتك", "$amount • ${account.name}", "tx-${tx.id}", tx.id)
            tx.direction == TxDirection.CREDIT -> alert(NotificationType.INCOMING, "وصلت حوالة/إيداع", "+$amount في ${account.name}${if (tx.merchant != null) " من $label" else ""}", "tx-${tx.id}", tx.id)
            else -> alert(NotificationType.DEBIT, "خصم من ${account.name}", "-$amount ${if (tx.merchant != null) "لدى $label" else ""}".trim(), "tx-${tx.id}", tx.id)
        }
        lowBalance(account)
        if (tx.direction == TxDirection.DEBIT) checkBudgets(tx)
    }

    suspend fun lowBalance(account: AccountEntity) {
        if (account.type == AccountType.CREDIT_CARD || account.type == AccountType.CASH) return
        val threshold = settings.getLong(SettingKeys.LOW_BALANCE_THRESHOLD, 100_00L)
        val fresh = db.accounts().get(account.id) ?: return
        if (fresh.currentBalance in 0..threshold || fresh.currentBalance < 0) {
            val key = "low-${fresh.id}-${Periods.today(clock())}"
            alert(NotificationType.LOW_BALANCE, "انخفاض الرصيد", "رصيد ${fresh.name} أصبح ${Money.formatSar(fresh.currentBalance)}", key)
        }
    }

    /** 70% / 90% / 100% thresholds, once per level per period. */
    suspend fun checkBudgets(tx: TransactionEntity?) {
        val now = clock()
        for (b in db.planning().activeBudgets()) {
            if (b.categoryId != null && tx != null && tx.categoryId != b.categoryId) continue
            val range = Periods.of(b.period, now)
            val spent = db.transactions().netSpend(b.categoryId, range.from, range.to).coerceAtLeast(0)
            val pct = if (b.limitAmount > 0) (spent * 100 / b.limitAmount).toInt() else 0
            val level = when { pct >= 100 -> 100; pct >= 90 -> 90; pct >= 70 -> 70; else -> 0 }
            val sameKey = b.lastAlertKey == range.key
            val last = if (sameKey) b.lastAlertLevel else 0
            if (level > last) {
                val cat = b.categoryId?.let { db.categories().get(it)?.name } ?: "الميزانية الكلية"
                val type = when (level) { 100 -> NotificationType.BUDGET_100; 90 -> NotificationType.BUDGET_90; else -> NotificationType.BUDGET_70 }
                val title = if (level >= 100) "تجاوزت ميزانية $cat" else "اقتربت من نفاد ميزانية $cat"
                alert(type, title, "استهلكت ${pct}% (${Money.formatSar(spent)} من ${Money.formatSar(b.limitAmount)})", "budget-${b.id}-${range.key}-$level")
                db.planning().updateBudget(b.copy(lastAlertLevel = level, lastAlertKey = range.key))
            } else if (!sameKey) {
                db.planning().updateBudget(b.copy(lastAlertLevel = 0, lastAlertKey = range.key))
            }
        }
    }
}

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
    private val clock: () -> Long = System::currentTimeMillis,
    private val budget: BudgetService? = null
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

    /**
     * Warns when the automatic monthly plan is nearly used up: the category the purchase belongs to (90% / 100%) and the whole
     * month (70% / 90% / 100%). One alert per level per month (de-duplicated by key). Silent while there is no plan yet.
     */
    suspend fun checkBudgets(tx: TransactionEntity?) {
        val plan = budget?.compute(clock()) ?: return
        val month = Periods.month(clock()).key
        fun level(pct: Int, steps: List<Int>) = steps.lastOrNull { pct >= it } ?: 0
        fun type(l: Int) = when (l) { 100 -> NotificationType.BUDGET_100; 90 -> NotificationType.BUDGET_90; else -> NotificationType.BUDGET_70 }

        val line = tx?.categoryId?.let { id -> plan.lines.firstOrNull { it.categoryId == id } }
        if (line != null && line.limit > 0) {
            val l = level(line.pct, listOf(90, 100))
            if (l > 0) alert(
                type(l), if (l >= 100) "تجاوزت حد ${line.name}" else "اقتربت من حد ${line.name}",
                "صرفت ${Money.formatSar(line.spent)} من ${Money.formatSar(line.limit)} (${line.pct}%)", "plan-${line.categoryId}-$month-$l"
            )
        }
        val all = level(plan.pct, listOf(70, 90, 100))
        if (all > 0) alert(
            type(all), if (all >= 100) "تجاوزت ميزانية الشهر" else "اقتربت من نفاد ميزانية الشهر",
            "صرفت ${Money.formatSar(plan.spentTotal)} من ${Money.formatSar(plan.spendable)} (${plan.pct}%)", "plan-all-$month-$all"
        )
    }
}

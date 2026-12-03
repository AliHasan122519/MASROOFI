package com.masroofi.app.data.repo

import com.masroofi.app.core.Periods
import com.masroofi.app.data.db.AppDatabase
import com.masroofi.app.data.db.BudgetEntity
import com.masroofi.app.domain.budget.BudgetPlanner
import com.masroofi.app.domain.model.AccountType
import com.masroofi.app.domain.model.BudgetPeriod
import com.masroofi.app.domain.model.Treatment
import java.time.temporal.ChronoUnit

/**
 * Gathers the real numbers (what the person put on each card, what actually came in, real balances, real spending) and
 * hands them to the pure [BudgetPlanner]. Returns null while there is nothing to plan from — no invented figures.
 */
class BudgetService(
    private val db: AppDatabase,
    private val settings: SettingsRepository,
    private val clock: () -> Long = System::currentTimeMillis
) {
    /**
     * [fromBalance]: the one-page view plans with the money the person actually holds: what is on the cards now plus what was already
     * spent this month (so "limit - spent" still adds up). Without a known balance it falls back to the income-based pool.
     */
    suspend fun compute(now: Long = clock(), fromBalance: Boolean = false): BudgetPlanner.Plan? {
        val accounts = db.accounts().active()
        if (accounts.isEmpty()) return null
        val range = Periods.month(now)
        val lite = db.transactions().lite(range.from, range.to)

        val income = lite.filter { it.treatment == Treatment.INCOME }.sumOf { it.amount }
        val entered = accounts.sumOf { settings.getLong(SettingKeys.monthlyAmount(it.id), 0L).coerceAtLeast(0) }
        // if more money than the entered amount actually arrived this month (bonus, extra transfer) the plan grows with it
        // nothing entered: estimate the usual monthly income from the past months the app has seen (average of months that had income)
        val estimate = if (entered > 0) 0L else estimatedMonthlyIncome(now)
        var pool = maxOf(entered, income, estimate)
        var estimated = entered == 0L && estimate > 0 && estimate >= income

        val net = lite.groupBy { it.categoryId }.mapValues { (_, l) ->
            l.filter { it.treatment == Treatment.EXPENSE }.sumOf { it.amount } - l.filter { it.treatment == Treatment.REFUND }.sumOf { it.amount }
        }
        val spentTotal = lite.filter { it.treatment == Treatment.EXPENSE }.sumOf { it.amount } - lite.filter { it.treatment == Treatment.REFUND }.sumOf { it.amount }

        val cats = db.categories().all().filter { !it.deleted }.map { BudgetPlanner.Cat(it.id, it.name) }
        val overrides = db.planning().activeBudgets().filter { it.period == BudgetPeriod.MONTHLY && it.categoryId != null }.associate { it.categoryId!! to it.limitAmount }

        val history = HashMap<Long, Long>()
        for (back in 1..3) {
            val r = Periods.monthOffset(now, -back)
            db.transactions().expenseByCategory(r.from, r.to).forEach { t -> t.categoryId?.let { history[it] = (history[it] ?: 0L) + t.total } }
        }

        // real money on the cards: only accounts whose balance is actually known; credit cards are debts, not money
        val pending = accounts.filter { settings.getBool(SettingKeys.baselinePending(it.id), false) }.map { it.id }.toSet()
        val money = accounts.filter { it.includeInTotal && it.id !in pending && it.type != AccountType.CREDIT_CARD }
        val balance = if (money.isEmpty()) null else money.sumOf { it.currentBalance }

        if (fromBalance && balance != null && balance > 0) { pool = balance + spentTotal.coerceAtLeast(0); estimated = false }

        val today = Periods.today(now)
        val daysLeft = (ChronoUnit.DAYS.between(today, today.withDayOfMonth(today.lengthOfMonth())) + 1).toInt()

        return BudgetPlanner.plan(
            BudgetPlanner.Input(
                pool = pool, savingPct = settings.getLong(SettingKeys.SAVING_PCT, BudgetPlanner.DEFAULT_SAVING_PCT.toLong()).toInt(),
                categories = cats, overrides = overrides,
                spentByCategory = net.filterKeys { it != null }.mapKeys { it.key!! }, spentTotal = spentTotal.coerceAtLeast(0),
                history = history, balance = balance, daysLeft = daysLeft
            )
        )?.copy(estimated = estimated, balance = balance)
    }

    /** Average income of the last (up to) 3 finished months that had any income; 0 when the app has no such history. */
    suspend fun estimatedMonthlyIncome(now: Long = clock()): Long {
        val months = (1..3).map { back ->
            val r = Periods.monthOffset(now, -back)
            db.transactions().lite(r.from, r.to).filter { it.treatment == Treatment.INCOME }.sumOf { it.amount }
        }.filter { it > 0 }
        return if (months.isEmpty()) 0L else months.sum() / months.size / 100 * 100
    }

    suspend fun monthlyAmount(accountId: Long): Long = settings.getLong(SettingKeys.monthlyAmount(accountId), 0L)
    suspend fun setMonthlyAmount(accountId: Long, amount: Long) =
        if (amount > 0) settings.put(SettingKeys.monthlyAmount(accountId), amount.toString()) else settings.put(SettingKeys.monthlyAmount(accountId), "0")

    /** Fix one category's monthly limit by hand (null = back to automatic). */
    suspend fun setLimit(categoryId: Long, limit: Long?) {
        val existing = db.planning().activeBudgets().firstOrNull { it.categoryId == categoryId && it.period == BudgetPeriod.MONTHLY }
        when {
            limit == null -> existing?.let { db.planning().deleteBudget(it.id) }
            existing != null -> db.planning().updateBudget(existing.copy(limitAmount = limit))
            else -> db.planning().insertBudget(BudgetEntity(categoryId = categoryId, period = BudgetPeriod.MONTHLY, limitAmount = limit, createdAt = clock()))
        }
    }
}

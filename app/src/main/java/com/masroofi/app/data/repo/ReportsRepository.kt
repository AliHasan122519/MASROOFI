package com.masroofi.app.data.repo

import com.masroofi.app.core.Periods
import com.masroofi.app.data.db.*
import com.masroofi.app.domain.model.Treatment
import java.time.Instant
import java.time.LocalDate

data class DayPoint(val date: LocalDate, val income: Long, val expense: Long)

data class PeriodSummary(
    val range: Periods.Range,
    val income: Long,
    val grossExpense: Long,
    val refunds: Long,
    val netExpense: Long,
    val savings: Long,
    /** percentage (can be negative) or null when there is no income */
    val savingsRatePct: Int?,
    val avgDailyExpense: Long,
    val topSpendDay: DayPoint?,
    val byCategory: List<CategoryTotal>,
    val topMerchants: List<MerchantTotal>,
    val daily: List<DayPoint>,
    val txCount: Int
)

data class Comparison(val current: PeriodSummary, val previous: PeriodSummary) {
    fun expenseChangePct(): Int? = if (previous.netExpense > 0) (((current.netExpense - previous.netExpense) * 100) / previous.netExpense).toInt() else null
    fun incomeChangePct(): Int? = if (previous.income > 0) (((current.income - previous.income) * 100) / previous.income).toInt() else null
}

class ReportsRepository(private val db: AppDatabase, private val clock: () -> Long = System::currentTimeMillis) {
    private val txs get() = db.transactions()

    suspend fun summary(range: Periods.Range, accountId: Long? = null): PeriodSummary {
        val lite = txs.lite(range.from, range.to).filter { accountId == null || it.accountId == accountId }
        val income = lite.filter { it.treatment == Treatment.INCOME }.sumOf { it.amount }
        val gross = lite.filter { it.treatment == Treatment.EXPENSE }.sumOf { it.amount }
        val refunds = lite.filter { it.treatment == Treatment.REFUND }.sumOf { it.amount }
        val net = (gross - refunds).coerceAtLeast(0)
        val savings = income - net
        val rate = if (income > 0) ((savings * 100) / income).toInt() else null

        val byDay = lite.groupBy { Instant.ofEpochMilli(it.occurredAt).atZone(Periods.ZONE).toLocalDate() }
        val start = Instant.ofEpochMilli(range.from).atZone(Periods.ZONE).toLocalDate()
        val end = Instant.ofEpochMilli(range.to).atZone(Periods.ZONE).toLocalDate()
        val today = Periods.today(clock())
        val last = if (end.isAfter(today) && !start.isAfter(today)) today else end
        val daily = generateSequence(start) { it.plusDays(1) }.takeWhile { !it.isAfter(last) }.map { d ->
            val l = byDay[d].orEmpty()
            DayPoint(d, l.filter { it.treatment == Treatment.INCOME }.sumOf { it.amount }, l.filter { it.treatment == Treatment.EXPENSE }.sumOf { it.amount } - l.filter { it.treatment == Treatment.REFUND }.sumOf { it.amount })
        }.toList()
        val days = daily.size.coerceAtLeast(1)
        val byCat: List<CategoryTotal> = if (accountId == null) txs.expenseByCategory(range.from, range.to)
        else lite.filter { it.treatment == Treatment.EXPENSE }.groupBy { it.categoryId }.map { (k, v) -> CategoryTotal(k, v.sumOf { it.amount }, v.size) }.sortedByDescending { it.total }
        val merchants: List<MerchantTotal> = if (accountId == null) txs.topMerchants(range.from, range.to, 10)
        else lite.filter { it.treatment == Treatment.EXPENSE && !it.merchant.isNullOrBlank() }.groupBy { it.merchant }.map { (k, v) -> MerchantTotal(k, v.sumOf { it.amount }, v.size) }.sortedByDescending { it.total }.take(10)
        return PeriodSummary(
            range, income, gross, refunds, net, savings, rate, net / days, daily.maxByOrNull { it.expense }?.takeIf { it.expense > 0 },
            byCat, merchants, daily, lite.size
        )
    }

    suspend fun compareMonths(now: Long = clock()): Comparison =
        Comparison(summary(Periods.monthOffset(now, 0)), summary(Periods.monthOffset(now, -1)))
}

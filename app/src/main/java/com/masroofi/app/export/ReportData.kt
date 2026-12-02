package com.masroofi.app.export

import com.masroofi.app.core.Periods
import com.masroofi.app.data.db.AppDatabase
import com.masroofi.app.data.db.TransactionEntity
import com.masroofi.app.data.repo.PeriodSummary
import com.masroofi.app.data.repo.ReportsRepository
import com.masroofi.app.domain.model.TxStatus

/** Everything an exported report needs; built once from the database so PDF and XLSX always show identical numbers. */
data class ReportData(
    val title: String, val periodLabel: String, val accountLabel: String, val generatedAt: Long,
    val summary: PeriodSummary, val categoryNames: Map<Long?, String>, val accountNames: Map<Long, String>, val transactions: List<TransactionEntity>
)

class ReportBuilder(private val db: AppDatabase, private val reports: ReportsRepository, private val clock: () -> Long = System::currentTimeMillis) {
    suspend fun build(range: Periods.Range, periodLabel: String, accountId: Long?): ReportData {
        val accounts = db.accounts().all()
        val cats = db.categories().all().associate { it.id as Long? to it.name }
        val txs = (if (accountId == null) db.transactions().between(range.from, range.to) else db.transactions().betweenForAccount(accountId, range.from, range.to))
            .filter { it.status != TxStatus.REJECTED }
        return ReportData(
            title = "تقرير مصروفي", periodLabel = periodLabel, accountLabel = accountId?.let { id -> accounts.firstOrNull { it.id == id }?.name } ?: "كل الحسابات",
            generatedAt = clock(), summary = reports.summary(range, accountId), categoryNames = cats + (null to "بدون تصنيف"),
            accountNames = accounts.associate { it.id to it.name }, transactions = txs.sortedBy { it.occurredAt }
        )
    }
}

package com.masroofi.app.data.repo

import androidx.room.withTransaction
import com.masroofi.app.core.Money
import com.masroofi.app.data.db.*
import com.masroofi.app.domain.model.*
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class Diagnosis(val code: String, val text: String, val txIds: List<Long> = emptyList(), val capturedIds: List<Long> = emptyList())

/**
 * "مطابقة الرصيد": compares the bank's real balance with the app's computed balance, explains the difference using
 * recorded data only (pending, review queue, duplicates, rejected, fees) and, only after the user agrees, posts an
 * audited adjustment. Nothing is guessed: if no explanation is found it says so.
 */
class ReconciliationService(private val db: AppDatabase, private val ledger: LedgerRepository, private val clock: () -> Long = System::currentTimeMillis) {
    private val json = Json { encodeDefaults = true }

    suspend fun diagnose(accountId: Long, bankBalance: Long): Pair<Long, List<Diagnosis>> {
        val acc = db.accounts().get(accountId) ?: throw LedgerException("الحساب غير موجود")
        val diff = Money.sub(bankBalance, acc.currentBalance)   // >0: bank has MORE than the app
        val absDiff = Math.abs(diff)
        val all = db.transactions().allForAccount(accountId)
        val out = mutableListOf<Diagnosis>()
        if (diff == 0L) return 0L to listOf(Diagnosis("MATCH", "الرصيد مطابق تماماً لرصيد البنك ✓"))

        // 1) pending holds the bank may already have deducted
        val pending = all.filter { it.status == TxStatus.PENDING }
        pending.filter { it.amount == absDiff && ((diff < 0 && it.direction == TxDirection.DEBIT) || (diff > 0 && it.direction == TxDirection.CREDIT)) }.forEach {
            out += Diagnosis("PENDING", "عملية معلقة بنفس مبلغ الفرق (${it.title}) ربما نُفذت فعلياً في البنك", listOf(it.id))
        }
        val pendingDebits = pending.filter { it.direction == TxDirection.DEBIT }
        if (diff < 0 && pendingDebits.size > 1 && pendingDebits.sumOf { it.amount } == absDiff) {
            out += Diagnosis("PENDING_SUM", "مجموع العمليات المعلقة (${pendingDebits.size}) يساوي الفرق", pendingDebits.map { it.id })
        }
        // 2) review queue / unclear captures with the same amount (notifications received but not applied)
        val queue = db.captures().byStatus(listOf(CaptureStatus.NEEDS_REVIEW, CaptureStatus.UNCLEAR))
        val summaries = queue.mapNotNull { c -> c.parsedJson?.let { runCatching { json.decodeFromString<ParsedSummary>(it) }.getOrNull() }?.let { c to it } }
        summaries.filter { (_, s) -> s.amount == absDiff && s.direction != null && ((diff > 0 && s.direction == "CREDIT") || (diff < 0 && s.direction == "DEBIT")) }.forEach { (c, s) ->
            out += Diagnosis("QUEUE", "إشعار لم يُعتمد بعد بنفس المبلغ (${s.merchant ?: TxKind.valueOf(s.kind ?: "FEE").arabic}) — اعتمده من قائمة المراجعة", capturedIds = listOf(c.id))
        }
        // 3) probable duplicates already applied (same amount/merchant/direction within 10 minutes)
        val posted = all.filter { it.status == TxStatus.POSTED && it.reversedById == null && it.kind != TxKind.REVERSAL }
        for (i in posted.indices) for (j in i + 1 until posted.size) {
            val a = posted[i]; val b = posted[j]
            if (a.amount == b.amount && a.amount == absDiff && a.direction == b.direction && a.merchant == b.merchant && Math.abs(a.occurredAt - b.occurredAt) <= 10 * 60_000L) {
                val explains = (diff < 0 && a.direction == TxDirection.CREDIT) || (diff > 0 && a.direction == TxDirection.DEBIT)
                if (explains) out += Diagnosis("DUPLICATE", "عمليتان متطابقتان قريبتان زمنياً (${a.title}) — قد تكون إحداهما مكررة", listOf(a.id, b.id))
            }
        }
        // 4) rejected transactions of the same amount (the bank may actually have processed them)
        all.filter { it.status == TxStatus.REJECTED && it.amount == absDiff && ((diff < 0 && it.direction == TxDirection.DEBIT) || (diff > 0 && it.direction == TxDirection.CREDIT)) }.forEach {
            out += Diagnosis("REJECTED", "عملية مسجلة كمرفوضة بنفس المبلغ (${it.title}) — تحقق إن كانت نُفذت", listOf(it.id))
        }
        // 5) small differences are typically unrecorded fees
        if (diff < 0 && absDiff <= 5_000L) out += Diagnosis("FEE", "فرق صغير؛ غالباً رسوم أو ضريبة لم يصلك إشعارها")
        // 6) fallback
        if (out.isEmpty()) out += Diagnosis(
            "UNKNOWN",
            if (diff > 0) "البنك يعرض ${Money.formatSar(absDiff)} أكثر: غالباً حوالة/إيداع لم يصل إشعاره." else "البنك يعرض ${Money.formatSar(absDiff)} أقل: غالباً عملية خصم لم يصل إشعارها."
        )
        val rid = db.misc().insertReconciliation(
            ReconciliationEntity(accountId = accountId, appBalance = acc.currentBalance, bankBalance = bankBalance, difference = diff,
                diagnosisJson = json.encodeToString(out), createdAt = clock())
        )
        // an in-app alert so the difference is not forgotten
        return rid to out
    }

    fun diagnoses(r: ReconciliationEntity): List<Diagnosis> = runCatching { json.decodeFromString<List<Diagnosis>>(r.diagnosisJson) }.getOrDefault(emptyList())

    /** User agrees to correct the app balance to the bank's: audited adjustment transaction + history + record. */
    suspend fun applyAdjustment(reconciliationId: Long, note: String?): TransactionEntity = db.withTransaction {
        val r = db.misc().reconciliation(reconciliationId) ?: throw LedgerException("سجل المطابقة غير موجود")
        if (r.resolution != ReconcileResolution.OPEN) throw LedgerException("تمت معالجة هذه المطابقة")
        val tx = ledger.postAdjustment(r.accountId, r.bankBalance, reconciliationId, note ?: "تصحيح بناءً على رصيد البنك")
        db.misc().updateReconciliation(r.copy(resolution = ReconcileResolution.ADJUSTED, adjustmentTxId = tx.id, note = note, resolvedAt = clock()))
        tx
    }

    suspend fun dismiss(reconciliationId: Long, explained: Boolean, note: String?) {
        val r = db.misc().reconciliation(reconciliationId) ?: return
        db.misc().updateReconciliation(r.copy(resolution = if (explained) ReconcileResolution.EXPLAINED else ReconcileResolution.DISMISSED, note = note, resolvedAt = clock()))
    }
}

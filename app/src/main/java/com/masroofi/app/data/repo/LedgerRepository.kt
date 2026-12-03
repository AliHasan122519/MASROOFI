package com.masroofi.app.data.repo

import androidx.room.withTransaction
import com.masroofi.app.core.Money
import com.masroofi.app.data.db.*
import com.masroofi.app.domain.ledger.Fingerprint
import com.masroofi.app.domain.model.*
import java.util.UUID

/** Default report treatment of a bank fact. Linking transfers / user reclassification may override it later. */
fun defaultTreatment(kind: TxKind): Treatment = when (kind) {
    TxKind.INCOMING_TRANSFER, TxKind.SALARY, TxKind.CASH_DEPOSIT, TxKind.MANUAL_INCOME, TxKind.CREDIT_OTHER -> Treatment.INCOME
    TxKind.REFUND, TxKind.PURCHASE_CANCEL -> Treatment.REFUND
    TxKind.OWN_TRANSFER_IN, TxKind.OWN_TRANSFER_OUT -> Treatment.TRANSFER
    TxKind.REVERSAL, TxKind.BALANCE_ADJUSTMENT -> Treatment.NEUTRAL
    else -> Treatment.EXPENSE
}

data class NewAccount(
    val bankCode: String, val bankName: String, val name: String, val type: AccountType, val last4: String?,
    val openingBalance: Long, val currency: String = "SAR", val colorArgb: Long = 0xFF0B3D2E,
    val includeInTotal: Boolean = true, val isSavings: Boolean = false, val creditLimit: Long? = null,
    val cardLast4s: List<String> = emptyList(), val createdAt: Long? = null
)

data class NewTx(
    val accountId: Long,
    val kind: TxKind,
    val direction: TxDirection,
    val amount: Long,
    val status: TxStatus = TxStatus.POSTED,
    val treatment: Treatment = defaultTreatment(kind),
    val source: TxSource,
    val occurredAt: Long,
    val title: String,
    val merchant: String? = null,
    val categoryId: Long? = null,
    val note: String? = null,
    val referenceNo: String? = null,
    val bankCode: String? = null,
    val fingerprint: String,
    val reportedBalance: Long? = null,
    val cardLast4: String? = null,
    val capturedId: Long? = null,
    val transferLinkId: Long? = null,
    val reversalOfId: Long? = null,
    val incomeKind: IncomeKind? = null,
    val currency: String = "SAR"
)

sealed class PostResult {
    data class Posted(val tx: TransactionEntity) : PostResult()
    data class Recorded(val tx: TransactionEntity) : PostResult()   // pending / rejected: stored, balance untouched
    data class Duplicate(val existing: TransactionEntity?) : PostResult()
}

data class IntegrityIssue(val accountId: Long, val message: String)

class LedgerException(message: String) : IllegalStateException(message)

/**
 * The only writer of balances. Every balance change is: (a) inside one DB transaction, (b) tied to a transaction row or
 * a reconciliation record, and (c) mirrored by a BalanceHistory row so any balance can be re-derived and audited.
 */
class LedgerRepository(private val db: AppDatabase, private val clock: () -> Long = System::currentTimeMillis) {
    private val accounts get() = db.accounts()
    private val txs get() = db.transactions()

    // ------------------------------------------------------------------ accounts
    suspend fun createAccount(userId: Long, input: NewAccount): Long = db.withTransaction {
        // digits are stored in Western form so "١٢٣٤٥" typed on an Arabic keyboard still matches the bank's "12345"
        val a = input.copy(last4 = input.last4?.let { com.masroofi.app.core.ArabicText.normalizeDigits(it) }, cardLast4s = input.cardLast4s.map { com.masroofi.app.core.ArabicText.normalizeDigits(it) })
        val now = a.createdAt ?: clock()
        val id = accounts.insert(
            AccountEntity(
                userId = userId, bankCode = a.bankCode, bankName = a.bankName, name = a.name, type = a.type,
                last4 = a.last4?.filter { it.isDigit() }?.takeIf { it.length >= 4 }?.takeLast(5), currency = a.currency, openingBalance = a.openingBalance,
                currentBalance = a.openingBalance, lastUpdatedAt = now, createdAt = now, colorArgb = a.colorArgb,
                includeInTotal = a.includeInTotal, isSavings = a.isSavings, creditLimit = a.creditLimit
            )
        )
        txs.insertHistory(BalanceHistoryEntity(accountId = id, delta = a.openingBalance, balanceBefore = 0, balanceAfter = a.openingBalance, reason = "OPENING", at = now))
        a.cardLast4s.filter { it.length in 4..6 && it.all(Char::isDigit) }.map { it.takeLast(5) }.distinct().forEach { accounts.insertCard(CardEntity(accountId = id, last4 = it, createdAt = now)) }
        id
    }

    suspend fun addCard(accountId: Long, rawLast4: String, network: String = "MADA", label: String = "") {
        val last4 = com.masroofi.app.core.ArabicText.normalizeDigits(rawLast4)
        require(last4.length in 4..6 && last4.all { it.isDigit() }) { "اكتب آخر 4 أو 5 أرقام من البطاقة فقط" }
        accounts.insertCard(CardEntity(accountId = accountId, last4 = last4.takeLast(5), network = network, label = label, createdAt = clock()))
    }

    // ------------------------------------------------------------------ posting
    suspend fun post(n: NewTx): PostResult = db.withTransaction { postInTransaction(n) }

    /** Must be called inside [withTransaction]. */
    suspend fun postInTransaction(n: NewTx): PostResult {
        require(n.amount > 0) { "المبلغ يجب أن يكون موجباً" }
        val account = accounts.get(n.accountId) ?: throw LedgerException("الحساب غير موجود")
        if (account.archived) throw LedgerException("الحساب مؤرشف")

        // Reference-based duplicate check (bank + reference + direction).
        if (!n.referenceNo.isNullOrBlank() && n.bankCode != null) {
            txs.findRef(n.bankCode, n.referenceNo.uppercase(), n.direction)?.let { return PostResult.Duplicate(txs.get(it.transactionId)) }
        }
        txs.byFingerprint(n.fingerprint)?.let { return PostResult.Duplicate(it) }

        val now = clock()
        val effect = if (n.status == TxStatus.POSTED) n.direction.sign * n.amount else 0L
        val before = account.currentBalance
        val after = Money.add(before, effect)
        val entity = TransactionEntity(
            accountId = n.accountId, kind = n.kind, direction = n.direction, amount = n.amount, currency = n.currency,
            status = n.status, treatment = n.treatment, source = n.source, occurredAt = n.occurredAt, title = n.title,
            merchant = n.merchant, categoryId = n.categoryId, note = n.note, referenceNo = n.referenceNo?.uppercase(),
            fingerprint = n.fingerprint, balanceBefore = before, balanceAfter = after, reportedBalance = n.reportedBalance,
            cardLast4 = n.cardLast4, transferLinkId = n.transferLinkId, reversalOfId = n.reversalOfId,
            capturedId = n.capturedId, createdAt = now
        )
        val id = txs.insert(entity)
        if (id < 0) return PostResult.Duplicate(txs.byFingerprint(n.fingerprint)) // lost a race on the unique index
        if (!n.referenceNo.isNullOrBlank() && n.bankCode != null) {
            txs.insertRef(TransactionReferenceEntity(bankCode = n.bankCode, refNo = n.referenceNo.uppercase(), direction = n.direction, transactionId = id, accountId = n.accountId))
        }
        if (n.incomeKind != null) txs.insertIncome(IncomeEntity(transactionId = id, incomeKind = n.incomeKind))
        val saved = entity.copy(id = id)
        if (n.status == TxStatus.POSTED) {
            applyEffect(account, saved, effect, before, after, "TX", now)
            return PostResult.Posted(saved)
        }
        return PostResult.Recorded(saved)
    }

    private suspend fun applyEffect(account: AccountEntity, tx: TransactionEntity, effect: Long, before: Long, after: Long, reason: String, now: Long) {
        val dep = if (effect > 0) effect else 0L
        val deb = if (effect < 0) -effect else 0L
        accounts.applyDelta(account.id, effect, dep, deb, tx.id, tx.occurredAt.takeIf { true }, now)
        txs.insertHistory(BalanceHistoryEntity(accountId = account.id, transactionId = tx.id, delta = effect, balanceBefore = before, balanceAfter = after, reason = reason, at = now))
    }

    /** A pending transaction became final: now (and only now) it moves the balance. */
    suspend fun promotePending(txId: Long, reportedBalance: Long? = null): TransactionEntity = db.withTransaction {
        val tx = txs.get(txId) ?: throw LedgerException("العملية غير موجودة")
        if (tx.status != TxStatus.PENDING) throw LedgerException("العملية ليست معلقة")
        val account = accounts.get(tx.accountId)!!
        val now = clock()
        val effect = tx.direction.sign * tx.amount
        val before = account.currentBalance
        val after = Money.add(before, effect)
        val updated = tx.copy(status = TxStatus.POSTED, balanceBefore = before, balanceAfter = after, reportedBalance = reportedBalance ?: tx.reportedBalance)
        txs.update(updated)
        applyEffect(account, updated, effect, before, after, "PROMOTION", now)
        updated
    }

    /** Cancel a pending hold that never became final. */
    suspend fun voidPending(txId: Long): TransactionEntity = db.withTransaction {
        val tx = txs.get(txId) ?: throw LedgerException("العملية غير موجودة")
        if (tx.status != TxStatus.PENDING) throw LedgerException("العملية ليست معلقة")
        val u = tx.copy(status = TxStatus.REJECTED, note = listOfNotNull(tx.note, "أُلغيت العملية المعلقة").joinToString(" • "))
        txs.update(u); u
    }

    // ------------------------------------------------------------------ manual entries
    suspend fun addManual(
        accountId: Long, direction: TxDirection, amount: Long, occurredAt: Long, title: String, merchant: String? = null,
        categoryId: Long? = null, note: String? = null, incomeKind: IncomeKind? = null
    ): PostResult {
        val kind = if (direction == TxDirection.CREDIT) TxKind.MANUAL_INCOME else TxKind.MANUAL_EXPENSE
        val treatment = when {
            direction == TxDirection.DEBIT -> Treatment.EXPENSE
            incomeKind == IncomeKind.REFUND -> Treatment.REFUND
            else -> Treatment.INCOME
        }
        return post(
            NewTx(
                accountId = accountId, kind = kind, direction = direction, amount = amount, treatment = treatment,
                source = TxSource.MANUAL, occurredAt = occurredAt, title = title, merchant = merchant, categoryId = categoryId,
                note = note, fingerprint = "MAN|" + UUID.randomUUID(), incomeKind = incomeKind
            )
        )
    }

    // ------------------------------------------------------------------ reversal (the only way to undo a posted transaction)
    suspend fun reverse(txId: Long, reason: String?, source: TxSource = TxSource.MANUAL): TransactionEntity = db.withTransaction {
        val original = txs.get(txId) ?: throw LedgerException("العملية غير موجودة")
        if (original.kind == TxKind.REVERSAL || original.kind == TxKind.BALANCE_ADJUSTMENT) throw LedgerException("لا يمكن عكس هذه العملية")
        if (original.reversedById != null) throw LedgerException("العملية معكوسة مسبقاً")
        if (original.status != TxStatus.POSTED) throw LedgerException("لا يمكن عكس عملية غير مكتملة")
        // Reverse both legs of a linked transfer so money is never half-undone.
        val link = original.transferLinkId?.let { txs.link(it) }
        val other = link?.let { l -> listOfNotNull(l.outTxId, l.inTxId).firstOrNull { it != original.id } }?.let { txs.get(it) }
        val rev = reverseOne(original, reason, source)
        if (other != null && other.reversedById == null && other.status == TxStatus.POSTED) reverseOne(other, reason, source)
        link?.let { txs.updateLink(it.copy(status = "REVERSED")) }
        rev
    }

    private suspend fun reverseOne(original: TransactionEntity, reason: String?, source: TxSource): TransactionEntity {
        val account = accounts.get(original.accountId)!!
        val now = clock()
        val dir = if (original.direction == TxDirection.CREDIT) TxDirection.DEBIT else TxDirection.CREDIT
        val effect = dir.sign * original.amount
        val before = account.currentBalance
        val after = Money.add(before, effect)
        val rev = TransactionEntity(
            accountId = original.accountId, kind = TxKind.REVERSAL, direction = dir, amount = original.amount, currency = original.currency,
            status = TxStatus.POSTED, treatment = Treatment.NEUTRAL, source = source, occurredAt = now,
            title = "عكس: ${original.title}", merchant = original.merchant, categoryId = original.categoryId,
            note = reason, fingerprint = "REV|${original.id}|" + UUID.randomUUID(), balanceBefore = before, balanceAfter = after,
            reversalOfId = original.id, createdAt = now
        )
        val id = txs.insert(rev)
        val saved = rev.copy(id = id)
        txs.markReversed(original.id, id)
        applyEffect(account, saved, effect, before, after, "REVERSAL", now)
        return saved
    }

    // ------------------------------------------------------------------ own-account transfers
    /** In-app transfer: both legs under one link, neither counted as income or expense, total money unchanged. */
    suspend fun createOwnTransfer(fromAccountId: Long, toAccountId: Long, amount: Long, occurredAt: Long, note: String? = null): Long = db.withTransaction {
        require(fromAccountId != toAccountId) { "اختر حسابين مختلفين" }
        val from = accounts.get(fromAccountId) ?: throw LedgerException("حساب المصدر غير موجود")
        val to = accounts.get(toAccountId) ?: throw LedgerException("حساب الوجهة غير موجود")
        if (from.currency != to.currency) throw LedgerException("لا يمكن التحويل بين عملتين مختلفتين")
        val linkId = txs.insertLink(TransferLinkEntity(outTxId = null, inTxId = null, amount = amount, status = "LINKED", source = "IN_APP", createdAt = clock()))
        val out = (postInTransaction(
            NewTx(from.id, TxKind.OWN_TRANSFER_OUT, TxDirection.DEBIT, amount, treatment = Treatment.TRANSFER, source = TxSource.TRANSFER, occurredAt = occurredAt,
                title = "تحويل إلى ${to.name}", note = note, fingerprint = "OWNT|$linkId|OUT", transferLinkId = linkId)
        ) as PostResult.Posted).tx
        val inn = (postInTransaction(
            NewTx(to.id, TxKind.OWN_TRANSFER_IN, TxDirection.CREDIT, amount, treatment = Treatment.TRANSFER, source = TxSource.TRANSFER, occurredAt = occurredAt,
                title = "تحويل من ${from.name}", note = note, fingerprint = "OWNT|$linkId|IN", transferLinkId = linkId)
        ) as PostResult.Posted).tx
        txs.updateLink(txs.link(linkId)!!.copy(outTxId = out.id, inTxId = inn.id))
        linkId
    }

    /** Pair two already-recorded legs (one debit, one credit, same amount, different accounts) as one internal transfer. */
    suspend fun linkAsTransfer(txA: Long, txB: Long, source: String = "MANUAL"): Long = db.withTransaction {
        val a = txs.get(txA) ?: throw LedgerException("العملية غير موجودة")
        val b = txs.get(txB) ?: throw LedgerException("العملية غير موجودة")
        val out = listOf(a, b).firstOrNull { it.direction == TxDirection.DEBIT } ?: throw LedgerException("يلزم طرف خصم")
        val inn = listOf(a, b).firstOrNull { it.direction == TxDirection.CREDIT } ?: throw LedgerException("يلزم طرف إيداع")
        if (out.accountId == inn.accountId) throw LedgerException("الطرفان في الحساب نفسه")
        if (out.amount != inn.amount) throw LedgerException("المبلغان مختلفان")
        if (out.transferLinkId != null || inn.transferLinkId != null) throw LedgerException("إحدى العمليتين مرتبطة مسبقاً")
        if (out.status != TxStatus.POSTED || inn.status != TxStatus.POSTED) throw LedgerException("يلزم أن تكون العمليتان مكتملتين")
        val linkId = txs.insertLink(TransferLinkEntity(outTxId = out.id, inTxId = inn.id, amount = out.amount, status = "LINKED", source = source, createdAt = clock()))
        txs.setTreatment(out.id, Treatment.TRANSFER, linkId)
        txs.setTreatment(inn.id, Treatment.TRANSFER, linkId)
        linkId
    }

    suspend fun unlinkTransfer(linkId: Long) = db.withTransaction {
        val l = txs.link(linkId) ?: return@withTransaction
        listOfNotNull(l.outTxId, l.inTxId).forEach { id ->
            txs.get(id)?.let { t -> txs.setTreatment(id, defaultTreatmentForUnlink(t), null) }
        }
        txs.deleteLink(linkId)
    }

    private fun defaultTreatmentForUnlink(t: TransactionEntity): Treatment =
        if (t.kind == TxKind.OWN_TRANSFER_IN || t.kind == TxKind.OWN_TRANSFER_OUT) Treatment.TRANSFER else defaultTreatment(t.kind)

    /** Looks for the opposite leg of a just-posted transfer in another account of the user (same amount, close in time). */
    suspend fun findTransferCounterpart(tx: TransactionEntity, windowMillis: Long = 15 * 60_000L): List<TransactionEntity> {
        if (tx.transferLinkId != null || tx.status != TxStatus.POSTED) return emptyList()
        if (tx.kind !in setOf(TxKind.INCOMING_TRANSFER, TxKind.OUTGOING_TRANSFER, TxKind.CASH_DEPOSIT)) return emptyList()
        val opposite = if (tx.direction == TxDirection.CREDIT) TxDirection.DEBIT else TxDirection.CREDIT
        return txs.transferCandidates(tx.accountId, opposite, tx.amount, tx.occurredAt - windowMillis, tx.occurredAt + windowMillis)
    }

    /** User reclassification (never changes amount/direction/account/date). */
    suspend fun reclassify(txId: Long, treatment: Treatment) = db.withTransaction {
        val t = txs.get(txId) ?: throw LedgerException("العملية غير موجودة")
        if (t.transferLinkId != null) throw LedgerException("فك الربط أولاً")
        val ok = when (t.direction) {
            TxDirection.CREDIT -> treatment in setOf(Treatment.INCOME, Treatment.REFUND, Treatment.NEUTRAL)
            TxDirection.DEBIT -> treatment in setOf(Treatment.EXPENSE, Treatment.NEUTRAL)
        }
        if (!ok) throw LedgerException("تصنيف غير متوافق مع اتجاه العملية")
        txs.setTreatment(txId, treatment, null)
    }

    // ------------------------------------------------------------------ reconciliation adjustment
    suspend fun postAdjustment(accountId: Long, bankBalance: Long, reconciliationId: Long, note: String?): TransactionEntity = db.withTransaction {
        val account = accounts.get(accountId) ?: throw LedgerException("الحساب غير موجود")
        val diff = Money.sub(bankBalance, account.currentBalance)
        if (diff == 0L) throw LedgerException("لا يوجد فرق")
        val now = clock()
        val dir = if (diff > 0) TxDirection.CREDIT else TxDirection.DEBIT
        val amount = Math.abs(diff)
        val before = account.currentBalance
        val after = bankBalance
        val entity = TransactionEntity(
            accountId = accountId, kind = TxKind.BALANCE_ADJUSTMENT, direction = dir, amount = amount, status = TxStatus.POSTED,
            treatment = Treatment.NEUTRAL, source = TxSource.RECONCILIATION, occurredAt = now, title = "تسوية رصيد (مطابقة مع البنك)",
            note = note, fingerprint = "ADJ|$reconciliationId|" + UUID.randomUUID(), balanceBefore = before, balanceAfter = after, createdAt = now
        )
        val id = txs.insert(entity)
        val saved = entity.copy(id = id)
        val dep = if (diff > 0) diff else 0L
        val deb = if (diff < 0) -diff else 0L
        accounts.applyDelta(accountId, diff, dep, deb, id, now, now)
        txs.insertHistory(BalanceHistoryEntity(accountId = accountId, transactionId = id, reconciliationId = reconciliationId, delta = diff, balanceBefore = before, balanceAfter = after, reason = "ADJUSTMENT", at = now))
        saved
    }

    /**
     * Sets the account's starting point to [balance] without creating a transaction: the opening balance and the current
     * balance move together, so history stays consistent (opening + posted effects == current) and nothing is double counted.
     */
    suspend fun adoptBaseline(accountId: Long, balance: Long) = db.withTransaction {
        val a = accounts.get(accountId) ?: throw LedgerException("الحساب غير موجود")
        val diff = Money.sub(balance, a.currentBalance)
        if (diff == 0L) return@withTransaction
        val now = clock()
        accounts.update(a.copy(openingBalance = Money.add(a.openingBalance, diff), currentBalance = balance, lastUpdatedAt = now))
        txs.insertHistory(BalanceHistoryEntity(accountId = accountId, delta = diff, balanceBefore = a.currentBalance, balanceAfter = balance, reason = "BASELINE", at = now))
    }

    // ------------------------------------------------------------------ audit
    /** Re-derives every balance from the history/transactions and reports any account that does not add up. */
    suspend fun verifyIntegrity(accountId: Long? = null): List<IntegrityIssue> {
        val list = if (accountId != null) listOfNotNull(accounts.get(accountId)) else accounts.all()
        val out = mutableListOf<IntegrityIssue>()
        for (a in list) {
            val all = txs.allForAccount(a.id)
            val derived = all.filter { it.status == TxStatus.POSTED }.fold(a.openingBalance) { acc, t ->
                // adjustments are stored with balance moves too, so every POSTED row counts uniformly
                Money.add(acc, t.direction.sign * t.amount)
            }
            if (derived != a.currentBalance) out += IntegrityIssue(a.id, "الرصيد ${Money.format(a.currentBalance)} لا يساوي المشتق ${Money.format(derived)}")
            val hist = txs.historyOf(a.id)
            var prev = 0L
            for (h in hist) {
                if (h.balanceBefore != prev) out += IntegrityIssue(a.id, "انقطاع في سجل الرصيد عند السجل ${h.id}")
                if (h.balanceBefore + h.delta != h.balanceAfter) out += IntegrityIssue(a.id, "حساب غير صحيح في سجل الرصيد ${h.id}")
                prev = h.balanceAfter
            }
            if (hist.isNotEmpty() && prev != a.currentBalance) out += IntegrityIssue(a.id, "آخر سجل رصيد لا يطابق الرصيد الحالي")
        }
        return out
    }
}

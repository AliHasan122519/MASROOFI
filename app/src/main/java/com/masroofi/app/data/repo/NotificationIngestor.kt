package com.masroofi.app.data.repo

import com.masroofi.app.domain.parser.NotificationParser
import androidx.room.withTransaction
import com.masroofi.app.core.ArabicText
import com.masroofi.app.data.db.*
import com.masroofi.app.domain.ledger.*
import com.masroofi.app.domain.model.*
import com.masroofi.app.domain.parser.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
private data class StoredPayload(val title: String, val body: String)

@Serializable
data class ParsedSummary(
    val bankCode: String?, val kind: String?, val direction: String?, val status: String, val amount: Long?, val currency: String?,
    val occurredAt: Long?, val merchant: String?, val card: String?, val account: String?, val reference: String?, val balanceAfter: Long?,
    val issues: List<String>, val rule: String?
)

data class IngestResult(val capturedId: Long?, val status: CaptureStatus?, val txId: Long?, val reasons: List<Reason> = emptyList())

/**
 * Notification -> parse -> verify -> (atomically) record + update balance.
 * The raw capture row is persisted FIRST (encrypted), so a crash/reboot can never lose a notification; leftovers in
 * RECEIVED state are re-processed by [processUnprocessed]. OTP / non-financial texts are discarded and never stored.
 */
class NotificationIngestor(
    private val db: AppDatabase,
    private val ledger: LedgerRepository,
    private val templates: TemplateRepository,
    private val cipher: PayloadCipher,
    private val classifier: CategoryClassifier,
    private val alerts: AlertCenter,
    private val settings: SettingsRepository,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val captures get() = db.captures()
    private val txs get() = db.transactions()

    private class Outcome(val result: IngestResult, val posted: TransactionEntity? = null, val needsReview: Boolean = false, val capId: Long? = null)

    /** [quiet]: history import — no alert per old operation (they are not news). */
    suspend fun ingest(raw: RawMessage, quiet: Boolean = false): IngestResult {
        val parsed = templates.parser().parse(raw)
        if (!parsed.isFinancial) return IngestResult(null, null, null)
        val hash = ArabicText.sha256(raw.packageName + "|" + ArabicText.normalizeForMatch(raw.fullText))
        val capId = captures.insert(
            CapturedNotificationEntity(
                packageName = raw.packageName, sourceKey = raw.sourceKey, bankCode = parsed.bankCode, receivedAt = raw.receivedAt,
                encryptedPayload = cipher.encrypt(json.encodeToString(StoredPayload(raw.title, raw.body))), bodyHash = hash,
                status = CaptureStatus.RECEIVED, createdAt = clock()
            )
        )
        return process(capId, raw, parsed, quiet)
    }

    /** True when the message is about exactly this account (by card/account tail), used to import only a linked card's history. */
    suspend fun belongsTo(parsed: ParsedMessage, accountId: Long): Boolean =
        (VerificationEngine.matchAccount(parsed, accountViews()) as? AccountMatch.Unique)?.account?.id == accountId

    /** Crash/reboot recovery: re-run anything that was stored but never finished. */
    suspend fun processUnprocessed(): Int {
        var n = 0
        for (c in captures.unprocessed()) {
            val payload = runCatching { json.decodeFromString<StoredPayload>(cipher.decrypt(c.encryptedPayload)) }.getOrNull()
            if (payload == null) { captures.update(c.copy(status = CaptureStatus.UNCLEAR, reasons = "تعذر فك التشفير", processedAt = clock())); continue }
            val raw = RawMessage(c.packageName, payload.title, payload.body, c.receivedAt, c.sourceKey)
            process(c.id, raw, templates.parser().parse(raw)); n++
        }
        return n
    }

    private suspend fun process(capId: Long, raw: RawMessage, parsed: ParsedMessage, quiet: Boolean = false): IngestResult {
        val autoPost = settings.getBool(SettingKeys.AUTO_POST, true)
        val outcome = db.withTransaction { decideAndApply(capId, raw, parsed, autoPost) }
        // Alerts are fired after commit so a failure there can never roll back money movement.
        if (!quiet) outcome.posted?.let { tx -> db.accounts().get(tx.accountId)?.let { alerts.onPosted(tx, it) } }
        if (outcome.needsReview && !quiet) {
            alerts.alert(NotificationType.NEEDS_REVIEW, "عملية تحتاج مراجعتك",
                "${parsed.kind?.arabic ?: "إشعار مالي"}${parsed.amountHalalas?.let { " بمبلغ " + com.masroofi.app.core.Money.formatSar(it) } ?: ""}",
                "review-$capId", capturedId = capId)
        }
        return outcome.result
    }

    private suspend fun accountViews(): List<AccountView> {
        val cards = db.accounts().allCards().groupBy { it.accountId }
        return db.accounts().active().map { a ->
            AccountView(a.id, a.bankCode, a.last4, cards[a.id].orEmpty().map { it.last4 }, a.type, a.currentBalance, a.currency,
                baselineKnown = !settings.getBool(SettingKeys.baselinePending(a.id), false))
        }
    }

    private fun summary(p: ParsedMessage) = json.encodeToString(
        ParsedSummary(p.bankCode, p.kind?.name, p.direction?.name, p.status.name, p.amountHalalas, p.currency, p.occurredAt, p.merchant,
            p.cardLast4, p.accountLast4, p.reference, p.balanceAfterHalalas, p.issues.map { it.name }, p.matchedRule)
    )

    private suspend fun finish(cap: CapturedNotificationEntity, status: CaptureStatus, reasons: List<Reason>, parsed: ParsedMessage, txId: Long? = null, accountId: Long? = null) {
        captures.update(cap.copy(status = status, reasons = reasons.joinToString(",") { it.name }, parsedJson = summary(parsed), transactionId = txId, accountId = accountId, bankCode = parsed.bankCode, processedAt = clock()))
    }

    private suspend fun decideAndApply(capId: Long, raw: RawMessage, parsed: ParsedMessage, autoPost: Boolean): Outcome {
        val cap = captures.get(capId) ?: return Outcome(IngestResult(capId, null, null))
        if (cap.status != CaptureStatus.RECEIVED) return Outcome(IngestResult(capId, cap.status, cap.transactionId)) // idempotent

        // Same notification re-posted by the OS (same key + same text, minutes apart) is a hard duplicate; an app that reuses its notification id for a real second purchase hours later is not.
        if (raw.sourceKey != null && captures.sameSource(raw.sourceKey, cap.bodyHash, capId, cap.receivedAt - 10 * 60_000L) != null) {
            finish(cap, CaptureStatus.DUPLICATE, listOf(Reason.HARD_DUPLICATE), parsed)
            return Outcome(IngestResult(capId, CaptureStatus.DUPLICATE, null, listOf(Reason.HARD_DUPLICATE)))
        }
        if (parsed.kind == TxKind.REVERSAL) return reversal(cap, parsed)

        val views = accountViews()
        val match = VerificationEngine.matchAccount(parsed, views)
        val matched = (match as? AccountMatch.Unique)?.account

        // ---- duplicate state (needs the matched account for field fingerprints)
        var dup = DupState.NONE
        var existing: TransactionEntity? = null
        var fingerprint: String? = null
        val amount = parsed.amountHalalas
        val dir = parsed.direction
        val bank = parsed.bankCode
        val hasTextTime = parsed.occurredAt != null && parsed.hasTime
        // a date without a time of day is only approximate: keep today's real arrival time, never a fake midnight
        val occurredAt = when {
            parsed.occurredAt == null -> raw.receivedAt
            parsed.hasTime -> parsed.occurredAt
            java.time.Instant.ofEpochMilli(parsed.occurredAt).atZone(NotificationParser.RIYADH).toLocalDate() ==
                java.time.Instant.ofEpochMilli(raw.receivedAt).atZone(NotificationParser.RIYADH).toLocalDate() -> raw.receivedAt
            else -> parsed.occurredAt + 12 * 3_600_000L
        }
        if (amount != null && dir != null) {
            if (!parsed.reference.isNullOrBlank() && bank != null) {
                fingerprint = Fingerprint.byReference(bank, parsed.reference, dir)
                txs.findRef(bank, parsed.reference.uppercase(), dir)?.let { existing = txs.get(it.transactionId); dup = DupState.HARD }
            }
            if (existing == null && matched != null) {
                val fp = Fingerprint.byFields(bank, matched.id, dir, amount, parsed.merchant, occurredAt, if (hasTextTime) Fingerprint.MINUTE else Fingerprint.COARSE_BUCKET)
                if (fingerprint == null) fingerprint = fp
                txs.byFingerprint(fp)?.let { existing = it; dup = if (hasTextTime || !parsed.reference.isNullOrBlank()) DupState.HARD else DupState.SOFT }
                // the same operation can arrive twice through different channels (bank SMS + bank app) with different wording:
                // (when no reference number tells them apart) an identical amount on the same account within 3 minutes is held for the person instead of being added twice
                if (existing == null && parsed.reference.isNullOrBlank()) txs.similarNearby(matched.id, dir, amount, occurredAt - 3 * 60_000L, occurredAt + 3 * 60_000L)?.let { existing = it; dup = DupState.SOFT }
            }
        }

        // pending -> completed promotion (same reference / fingerprint)
        existing?.let { ex ->
            if (ex.status == TxStatus.PENDING && parsed.status == ParsedStatus.COMPLETED && matched != null && ex.accountId == matched.id) {
                val v = VerificationEngine.evaluate(parsed, views, DupState.NONE)
                if (v.status == CaptureStatus.CONFIRMED) {
                    val posted = ledger.promotePending(ex.id, parsed.balanceAfterHalalas)
                    finish(cap, CaptureStatus.CONFIRMED, emptyList(), parsed, posted.id, posted.accountId)
                    return Outcome(IngestResult(capId, CaptureStatus.CONFIRMED, posted.id), posted)
                }
            }
        }

        // pending that matches by fields but was recorded without reference
        if (existing == null && matched != null && parsed.status == ParsedStatus.COMPLETED && amount != null && dir != null) {
            val cands = txs.pendingMatches(matched.id, dir, amount, occurredAt - 7 * 86_400_000L)
                .filter { ArabicText.normalizeMerchant(it.merchant) == ArabicText.normalizeMerchant(parsed.merchant) }
            if (cands.size == 1) {
                val v = VerificationEngine.evaluate(parsed, views, DupState.NONE)
                if (v.status == CaptureStatus.CONFIRMED) {
                    val posted = ledger.promotePending(cands[0].id, parsed.balanceAfterHalalas)
                    finish(cap, CaptureStatus.CONFIRMED, emptyList(), parsed, posted.id, posted.accountId)
                    return Outcome(IngestResult(capId, CaptureStatus.CONFIRMED, posted.id), posted)
                }
            } else if (cands.size > 1) {
                finish(cap, CaptureStatus.NEEDS_REVIEW, listOf(Reason.PENDING_MATCH_AMBIGUOUS), parsed, null, matched.id)
                return Outcome(IngestResult(capId, CaptureStatus.NEEDS_REVIEW, null, listOf(Reason.PENDING_MATCH_AMBIGUOUS)), needsReview = true)
            }
        }

        var v = VerificationEngine.evaluate(parsed, views, dup)
        if (!autoPost && v.status == CaptureStatus.CONFIRMED) v = v.copy(status = CaptureStatus.NEEDS_REVIEW, effect = Effect.NONE)
        // anyone can send an SMS that mimics a bank: without a card/account tail it is never posted on its own
        if (v.status == CaptureStatus.CONFIRMED && (raw.packageName in com.masroofi.app.notification.MasroofiNotificationListener.SMS_PACKAGES || raw.packageName == HistoryImporter.IMPORT_PACKAGE) &&
            parsed.cardLast4 == null && parsed.accountLast4 == null &&
            // a bank-sender SMS with no digits is still taken when it can only mean the person's single card at that bank
            views.count { it.bankCode == v.account?.bankCode } != 1) {
            v = v.copy(status = CaptureStatus.NEEDS_REVIEW, effect = Effect.NONE, reasons = (v.reasons + Reason.SMS_WITHOUT_CARD).distinct())
        }

        return when (v.effect) {
            Effect.APPLY, Effect.PENDING_RECORD, Effect.REJECT_RECORD -> {
                val acc = v.account!!
                val kind = parsed.kind!!
                val direction = parsed.direction!!
                // First bank-reported balance defines the starting point when the user did not enter one.
                if (v.effect == Effect.APPLY && !acc.baselineKnown && parsed.balanceAfterHalalas != null) {
                    ledger.adoptBaseline(acc.id, parsed.balanceAfterHalalas - direction.sign * parsed.amountHalalas!!)
                    settings.putBool(SettingKeys.baselinePending(acc.id), false)
                }
                val categoryId = classifier.classify(parsed.merchant, kind, raw.fullText)
                val title = parsed.merchant ?: kind.arabic
                val status = when (v.effect) { Effect.APPLY -> TxStatus.POSTED; Effect.PENDING_RECORD -> TxStatus.PENDING; else -> TxStatus.REJECTED }
                val res = ledger.postInTransaction(
                    NewTx(
                        accountId = acc.id, kind = kind, direction = direction, amount = parsed.amountHalalas!!, status = status,
                        source = TxSource.NOTIFICATION, occurredAt = occurredAt, title = title, merchant = parsed.merchant,
                        categoryId = categoryId, referenceNo = parsed.reference, bankCode = parsed.bankCode,
                        fingerprint = fingerprint ?: Fingerprint.unique("N", cap.bodyHash), reportedBalance = parsed.balanceAfterHalalas,
                        cardLast4 = parsed.cardLast4 ?: parsed.accountLast4, capturedId = capId,
                        incomeKind = incomeKindFor(kind), currency = parsed.currency ?: "SAR"
                    )
                )
                when (res) {
                    is PostResult.Duplicate -> {
                        finish(cap, CaptureStatus.DUPLICATE, listOf(Reason.HARD_DUPLICATE), parsed, res.existing?.id, acc.id)
                        Outcome(IngestResult(capId, CaptureStatus.DUPLICATE, res.existing?.id, listOf(Reason.HARD_DUPLICATE)))
                    }
                    is PostResult.Posted -> {
                        finish(cap, CaptureStatus.CONFIRMED, emptyList(), parsed, res.tx.id, acc.id)
                        v.alignBalanceTo?.let { ledger.adoptBaseline(acc.id, it) }     // the bank's own balance wins over ours
                        // auto-detect an internal transfer between two of the user's own accounts
                        val cp = ledger.findTransferCounterpart(res.tx)
                        if (cp.size == 1) ledger.linkAsTransfer(res.tx.id, cp[0].id, "AUTO")
                        Outcome(IngestResult(capId, CaptureStatus.CONFIRMED, res.tx.id), txs.get(res.tx.id))
                    }
                    is PostResult.Recorded -> {
                        finish(cap, v.status, v.reasons, parsed, res.tx.id, acc.id)
                        Outcome(IngestResult(capId, v.status, res.tx.id, v.reasons))
                    }
                }
            }
            Effect.NONE -> {
                finish(cap, v.status, v.reasons, parsed, null, v.account?.id)
                Outcome(IngestResult(capId, v.status, null, v.reasons), needsReview = v.status == CaptureStatus.NEEDS_REVIEW)
            }
        }
    }

    private suspend fun reversal(cap: CapturedNotificationEntity, parsed: ParsedMessage): Outcome {
        val bank = parsed.bankCode
        val ref = parsed.reference
        val original = if (bank != null && !ref.isNullOrBlank()) txs.refsByNumber(bank, ref.uppercase())
            .mapNotNull { txs.get(it.transactionId) }
            .firstOrNull { it.kind != TxKind.REVERSAL && (parsed.amountHalalas == null || it.amount == parsed.amountHalalas) } else null
        if (original != null && original.reversedById != null) {
            finish(cap, CaptureStatus.DUPLICATE, listOf(Reason.HARD_DUPLICATE), parsed, original.reversedById, original.accountId)
            return Outcome(IngestResult(cap.id, CaptureStatus.DUPLICATE, original.reversedById, listOf(Reason.HARD_DUPLICATE)))
        }
        if (original != null && original.status == TxStatus.POSTED) {
            val rev = ledger.reverse(original.id, "عملية عكسية من البنك", TxSource.NOTIFICATION)
            finish(cap, CaptureStatus.CONFIRMED, emptyList(), parsed, rev.id, rev.accountId)
            return Outcome(IngestResult(cap.id, CaptureStatus.CONFIRMED, rev.id), rev)
        }
        finish(cap, CaptureStatus.NEEDS_REVIEW, listOf(Reason.REVERSAL_NO_ORIGINAL), parsed)
        return Outcome(IngestResult(cap.id, CaptureStatus.NEEDS_REVIEW, null, listOf(Reason.REVERSAL_NO_ORIGINAL)), needsReview = true)
    }

    private fun incomeKindFor(kind: TxKind): IncomeKind? = when (kind) {
        TxKind.SALARY -> IncomeKind.SALARY
        TxKind.INCOMING_TRANSFER -> IncomeKind.TRANSFER_IN
        TxKind.CASH_DEPOSIT, TxKind.CREDIT_OTHER -> IncomeKind.EXTRA
        TxKind.REFUND, TxKind.PURCHASE_CANCEL -> IncomeKind.REFUND
        else -> null
    }

    // ------------------------------------------------------------------ user decisions on review items
    suspend fun parsedOf(cap: CapturedNotificationEntity): ParsedSummary? = cap.parsedJson?.let { runCatching { json.decodeFromString<ParsedSummary>(it) }.getOrNull() }

    fun decryptedText(cap: CapturedNotificationEntity): String? =
        runCatching { json.decodeFromString<StoredPayload>(cipher.decrypt(cap.encryptedPayload)).let { it.title + "\n" + it.body } }.getOrNull()

    /**
     * User confirms a NEEDS_REVIEW item against a chosen account. Optionally aligns the account with the balance the bank
     * printed (creating an audited reconciliation record) when the mismatch was caused by a previously missed transaction.
     */
    suspend fun confirmReview(capId: Long, accountId: Long, alignToReportedBalance: Boolean = false): IngestResult {
        val posted: TransactionEntity? = db.withTransaction {
            val cap = captures.get(capId) ?: throw LedgerException("غير موجود")
            if (cap.status != CaptureStatus.NEEDS_REVIEW && cap.status != CaptureStatus.UNCLEAR) throw LedgerException("تمت معالجتها")
            val s = parsedOf(cap) ?: throw LedgerException("لا توجد بيانات محللة")
            val amount = s.amount ?: throw LedgerException("لا يوجد مبلغ")
            val kind = s.kind?.let { TxKind.valueOf(it) } ?: throw LedgerException("نوع غير معروف")
            val dir = s.direction?.let { TxDirection.valueOf(it) } ?: kind.direction ?: throw LedgerException("اتجاه غير معروف")
            if (kind == TxKind.REVERSAL) throw LedgerException("العمليات العكسية تُعالج يدوياً بعكس العملية الأصلية")
            val categoryId = classifier.classify(s.merchant, kind, decryptedText(cap))
            val bank = s.bankCode
            if (settings.getBool(SettingKeys.baselinePending(accountId), false) && s.balanceAfter != null && s.status != ParsedStatus.PENDING.name) {
                ledger.adoptBaseline(accountId, s.balanceAfter - dir.sign * amount)
                settings.putBool(SettingKeys.baselinePending(accountId), false)
            }
            val res = ledger.postInTransaction(
                NewTx(
                    accountId = accountId, kind = kind, direction = dir, amount = amount,
                    status = if (s.status == ParsedStatus.PENDING.name) TxStatus.PENDING else TxStatus.POSTED,
                    source = TxSource.NOTIFICATION, occurredAt = s.occurredAt ?: cap.receivedAt, title = s.merchant ?: kind.arabic,
                    merchant = s.merchant, categoryId = categoryId, referenceNo = s.reference, bankCode = bank,
                    fingerprint = Fingerprint.unique("CONFIRM", cap.bodyHash + capId), reportedBalance = s.balanceAfter,
                    cardLast4 = s.card ?: s.account, capturedId = capId, incomeKind = incomeKindFor(kind), currency = "SAR"
                )
            )
            val tx = when (res) { is PostResult.Posted -> res.tx; is PostResult.Recorded -> res.tx; is PostResult.Duplicate -> throw LedgerException("العملية مسجلة مسبقاً (مرجع مكرر)") }
            captures.update(cap.copy(status = CaptureStatus.CONFIRMED, transactionId = tx.id, accountId = accountId, reasons = "", processedAt = clock()))
            if (alignToReportedBalance && s.balanceAfter != null && tx.status == TxStatus.POSTED) {
                val acc = db.accounts().get(accountId)!!
                if (acc.currentBalance != s.balanceAfter) {
                    val rid = db.misc().insertReconciliation(
                        ReconciliationEntity(accountId = accountId, appBalance = acc.currentBalance, bankBalance = s.balanceAfter, difference = s.balanceAfter - acc.currentBalance,
                            diagnosisJson = "[]", resolution = ReconcileResolution.ADJUSTED, note = "محاذاة تلقائية بعد اعتماد إشعار", createdAt = clock(), resolvedAt = clock())
                    )
                    val adj = ledger.postAdjustment(accountId, s.balanceAfter, rid, "محاذاة مع رصيد الإشعار")
                    db.misc().updateReconciliation(db.misc().reconciliation(rid)!!.copy(adjustmentTxId = adj.id))
                }
            }
            tx
        }
        posted?.takeIf { it.status == TxStatus.POSTED }?.let { tx -> db.accounts().get(tx.accountId)?.let { alerts.onPosted(tx, it) } }
        return IngestResult(capId, CaptureStatus.CONFIRMED, posted?.id)
    }

    suspend fun dismiss(capId: Long) {
        captures.get(capId)?.let { captures.update(it.copy(status = CaptureStatus.DISMISSED, processedAt = clock())) }
    }

    suspend fun linkToTransaction(capId: Long, txId: Long) {
        captures.get(capId)?.let { captures.update(it.copy(status = CaptureStatus.CONFIRMED, transactionId = txId, processedAt = clock())) }
    }
}

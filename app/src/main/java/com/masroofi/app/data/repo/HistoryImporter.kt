package com.masroofi.app.data.repo

import android.content.Context
import android.net.Uri
import com.masroofi.app.data.db.AppDatabase
import com.masroofi.app.domain.model.CaptureStatus
import com.masroofi.app.domain.parser.RawMessage

data class SmsRow(val id: Long, val address: String, val body: String, val date: Long)

/** Where old text messages come from; replaced by a fake in tests. */
fun interface SmsSource { fun read(since: Long, limit: Int): List<SmsRow> }

class AndroidSmsSource(private val context: Context) : SmsSource {
    override fun read(since: Long, limit: Int): List<SmsRow> {
        val out = ArrayList<SmsRow>()
        context.contentResolver.query(Uri.parse("content://sms/inbox"), arrayOf("_id", "address", "body", "date"), "date>=?", arrayOf(since.toString()), "date DESC")?.use { c ->
            while (c.moveToNext() && out.size < limit) out.add(SmsRow(c.getLong(0), c.getString(1).orEmpty(), c.getString(2).orEmpty().take(3000), c.getLong(3)))
        }
        return out
    }
}

data class ImportReport(val bankMessages: Int, val recorded: Int, val duplicates: Int, val review: Int, val alreadyImported: Int, val balanceFromMessages: Boolean)

/**
 * Reads a linked card's PAST bank messages (only from known bank senders, only those that name this card's last digits) so the card
 * starts with its recent history instead of empty. It never moves money: operations are recorded, then the balance is set back to the
 * person's real balance (or, if they gave none, to the newest balance printed in the bank's own messages). No alert is raised for old news.
 */
class HistoryImporter(
    private val db: AppDatabase,
    private val ledger: LedgerRepository,
    private val templates: TemplateRepository,
    private val ingestor: NotificationIngestor,
    private val settings: SettingsRepository,
    private val sms: SmsSource
) {
    companion object { const val IMPORT_PACKAGE = "masroofi.sms.import"; const val DAYS = 90; private const val MAX_ROWS = 4000 }

    suspend fun import(accountId: Long, now: Long = System.currentTimeMillis(), days: Int = DAYS): ImportReport {
        val acc = db.accounts().get(accountId) ?: return ImportReport(0, 0, 0, 0, 0, false)
        val parser = templates.parser()
        val knownBefore = !settings.getBool(SettingKeys.baselinePending(accountId), false)
        val balanceBefore = acc.currentBalance

        class Item(val raw: RawMessage, val at: Long, val balance: Long?, val before: Long?)
        val items = ArrayList<Item>()
        var already = 0
        for (r in sms.read(now - days * 86_400_000L, MAX_ROWS)) {
            val raw = RawMessage(IMPORT_PACKAGE, r.address, r.body, r.date, "sms:${r.id}")
            if (parser.detectBySender(raw) == null) continue                    // bank senders only: nothing else is ever read
            val p = parser.parse(raw)
            if (!p.isFinancial || !ingestor.belongsTo(p, accountId)) continue    // only this card's messages
            if (db.captures().countSource("sms:${r.id}") > 0) { already++; continue }
            // the balance the bank implies just BEFORE this operation (only for a finished one that prints a balance)
            val before = if (p.balanceAfterHalalas != null && p.amountHalalas != null && p.direction != null && p.status == com.masroofi.app.domain.parser.ParsedStatus.COMPLETED) p.balanceAfterHalalas - p.direction.sign * p.amountHalalas else null
            items.add(Item(raw, p.occurredAt ?: r.date, p.balanceAfterHalalas, before))
        }
        items.sortBy { it.at }                                                  // oldest first, so the ledger replays in order

        var recorded = 0; var dup = 0; var review = 0
        for (it in items) {
            // each old message is replayed against the balance it was written for, so the bank's printed balance never looks like a mismatch
            it.before?.let { b -> ledger.adoptBaseline(accountId, b) }
            when (ingestor.ingest(it.raw, quiet = true).status) {
                CaptureStatus.CONFIRMED -> recorded++
                CaptureStatus.DUPLICATE -> dup++
                CaptureStatus.NEEDS_REVIEW -> review++
                else -> {}
            }
        }
        // history must never leave a made-up balance behind
        val newestBalance = items.lastOrNull { it.balance != null }?.balance
        val target = if (knownBefore) balanceBefore else newestBalance ?: balanceBefore
        ledger.adoptBaseline(accountId, target)
        settings.putBool(SettingKeys.baselinePending(accountId), !knownBefore && newestBalance == null)
        return ImportReport(items.size, recorded, dup, review, already, !knownBefore && newestBalance != null)
    }
}

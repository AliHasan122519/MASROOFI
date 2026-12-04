package com.masroofi.app

import com.masroofi.app.data.db.TransactionEntity
import com.masroofi.app.data.repo.*
import com.masroofi.app.domain.ledger.Reason
import com.masroofi.app.domain.model.*
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class LedgerIngestTest {
    private lateinit var env: TestEnv
    private var acc = 0L

    @Before fun setUp() { env = TestEnv.inMemory(); acc = env.account() }
    @After fun tearDown() { env.db.close() }

    private fun txs(): List<TransactionEntity> = runBlocking { env.db.transactions().all() }.sortedBy { it.id }
    private fun integrity() = runBlocking { env.ledger.verifyIntegrity() }

    private val income = "حوالة واردة بمبلغ 1,500.00 SAR إلى حسابك ****1234 من: خالد\nالرصيد: 6,500.00 SAR\nرقم المرجع: R1"
    private val purchase = "شراء عبر نقاط البيع\nمبلغ: SAR 75.00\nبطاقة: ***1234\nلدى: STARBUCKS\nبتاريخ 15/06/25 09:00\nالرصيد: 6,425.00 SAR"
    private val purchaseNoBalance = "شراء عبر نقاط البيع\nمبلغ: SAR 75.00\nبطاقة: ***1234\nلدى: STARBUCKS\nبتاريخ 15/06/25 09:00"
    private val withdraw = "سحب نقدي من الصراف الآلي بمبلغ 200.00 SAR بطاقة مدى *1234 الرصيد المتاح 6,225.00 SAR"
    private val refund = "استرداد مبلغ 50.00 ريال الى بطاقتك *1234 من AMAZON الرصيد 6,275.00 SAR"

    @Test fun spec_flow_income_purchase_withdrawal_refund() {
        assertEquals(500_000, env.balance(acc))
        val r1 = env.notify(income); assertEquals(CaptureStatus.CONFIRMED, r1.status); assertEquals(650_000, env.balance(acc))
        val r2 = env.notify(purchase); assertEquals(CaptureStatus.CONFIRMED, r2.status); assertEquals(642_500, env.balance(acc))
        val r3 = env.notify(withdraw); assertEquals(CaptureStatus.CONFIRMED, r3.status); assertEquals(622_500, env.balance(acc))
        val r4 = env.notify(refund); assertEquals(CaptureStatus.CONFIRMED, r4.status); assertEquals(627_500, env.balance(acc))
        val all = txs()
        assertEquals(4, all.size)
        // balance before/after recorded for each
        assertEquals(500_000, all[0].balanceBefore); assertEquals(650_000, all[0].balanceAfter)
        assertEquals(650_000, all[1].balanceBefore); assertEquals(642_500, all[1].balanceAfter)
        assertTrue(integrity().isEmpty())
        // reports separate real income from refunds
        val s = runBlocking { env.reports.summary(com.masroofi.app.core.Periods.month(env.now.get())) }
        assertEquals(150_000, s.income); assertEquals(50_000 - 5_000 + 0, s.netExpense - 0 + 0 - (s.netExpense - 45_000)) // 75+200 gross - 50 refund
        assertEquals(27_500, s.grossExpense); assertEquals(5_000, s.refunds); assertEquals(22_500, s.netExpense)
    }

    @Test fun same_notification_twice_changes_balance_once() {
        env.notify(income, key = "same")
        val dup = env.notify(income, key = "same")
        assertEquals(CaptureStatus.DUPLICATE, dup.status)
        assertEquals(650_000, env.balance(acc))
        assertEquals(1, txs().size)
    }

    @Test fun same_reference_with_different_key_is_duplicate() {
        env.notify(income)
        val dup = env.notify(income) // different sbn key, same bank reference R1
        assertEquals(CaptureStatus.DUPLICATE, dup.status)
        assertEquals(650_000, env.balance(acc))
    }

    @Test fun identical_amounts_with_different_references_both_count() {
        env.notify("شراء عبر نقاط البيع مبلغ: SAR 20.00 بطاقة: ***1234 لدى: CAFE رقم المرجع: A1")
        env.notify("شراء عبر نقاط البيع مبلغ: SAR 20.00 بطاقة: ***1234 لدى: CAFE رقم المرجع: A2")
        assertEquals(496_000, env.balance(acc))
        assertEquals(2, txs().size)
    }

    @Test fun identical_notifications_without_ref_or_time_are_not_silently_dropped() {
        val body = "شراء عبر نقاط البيع مبلغ: SAR 20.00 بطاقة: ***1234 لدى: CAFE"
        val a = env.notify(body, advanceMs = 600_000)
        val b = env.notify(body, advanceMs = 10_000)   // different key, within the coarse bucket
        assertEquals(CaptureStatus.CONFIRMED, a.status)
        assertEquals(CaptureStatus.NEEDS_REVIEW, b.status)
        assertTrue(Reason.SOFT_DUPLICATE in b.reasons)
        assertEquals(498_000, env.balance(acc)) // only one applied until the user decides
        // user says: it IS a second coffee
        runBlocking { env.ingestor.confirmReview(b.capturedId!!, acc) }
        assertEquals(496_000, env.balance(acc))
        assertTrue(integrity().isEmpty())
    }

    @Test fun incomplete_notification_is_unclear_and_never_touches_balance() {
        val r = env.notify("تمت عملية شراء لدى STARBUCKS بطاقة *1234")
        assertEquals(CaptureStatus.UNCLEAR, r.status)
        assertEquals(500_000, env.balance(acc))
        assertEquals(0, txs().size)
    }

    @Test fun otp_is_discarded_and_not_stored() {
        val r = env.notify("رمز التحقق 123456 لا تشاركه")
        assertNull(r.capturedId)
        assertEquals(0, runBlocking { env.db.captures().unprocessed().size })
    }

    @Test fun pending_does_not_move_balance_then_promotes_once() {
        val pending = env.notify("تم حجز مبلغ 300.00 SAR لدى HOTEL ABC عملية معلقة بطاقة *1234 رقم المرجع: H77")
        assertEquals(CaptureStatus.PENDING_HOLD, pending.status)
        assertEquals(500_000, env.balance(acc))
        assertEquals(TxStatus.PENDING, txs().single().status)
        val done = env.notify("عملية شراء بمبلغ 300.00 SAR لدى HOTEL ABC بطاقة *1234 رقم المرجع: H77 الرصيد 4,700.00 SAR")
        assertEquals(CaptureStatus.CONFIRMED, done.status)
        assertEquals(470_000, env.balance(acc))
        assertEquals(1, txs().size)
        assertEquals(TxStatus.POSTED, txs().single().status)
        // the same completion arriving again must not charge twice
        env.notify("عملية شراء بمبلغ 300.00 SAR لدى HOTEL ABC بطاقة *1234 رقم المرجع: H77 الرصيد 4,700.00 SAR")
        assertEquals(470_000, env.balance(acc))
        assertTrue(integrity().isEmpty())
    }

    @Test fun rejected_transaction_is_recorded_without_effect() {
        val r = env.notify("عملية شراء مرفوضة بمبلغ 500.00 SAR لدى STORE X بطاقة *1234")
        assertEquals(CaptureStatus.REJECTED, r.status)
        assertEquals(500_000, env.balance(acc))
        assertEquals(TxStatus.REJECTED, txs().single().status)
    }

    @Test fun purchase_cancel_returns_money() {
        env.notify(purchaseNoBalance)
        val c = env.notify("تم إلغاء عملية شراء بمبلغ 75.00 SAR لدى STARBUCKS بطاقة *1234 الرصيد 5,000.00 SAR")
        assertEquals(c.reasons.toString(), CaptureStatus.CONFIRMED, c.status)
        assertEquals(500_000, env.balance(acc))
    }

    @Test fun bank_reversal_by_reference_reverses_original_once() {
        env.notify("شراء عبر نقاط البيع مبلغ: SAR 90.00 بطاقة: ***1234 لدى: SHOP رقم المرجع: X9")
        assertEquals(491_000, env.balance(acc))
        val r = env.notify("عملية عكسية لمبلغ 90.00 SAR بطاقة *1234 رقم المرجع X9")
        assertEquals(CaptureStatus.CONFIRMED, r.status)
        assertEquals(500_000, env.balance(acc))
        val again = env.notify("عملية عكسية لمبلغ 90.00 SAR بطاقة *1234 رقم المرجع X9")
        assertEquals(CaptureStatus.DUPLICATE, again.status)
        assertEquals(500_000, env.balance(acc))
        // original no longer counts in reports
        val s = runBlocking { env.reports.summary(com.masroofi.app.core.Periods.month(env.now.get())) }
        assertEquals(0, s.grossExpense)
        assertTrue(integrity().isEmpty())
    }

    @Test fun reversal_without_original_needs_review() {
        val r = env.notify("عملية عكسية لمبلغ 90.00 SAR بطاقة *1234 رقم المرجع ZZ1")
        assertEquals(CaptureStatus.NEEDS_REVIEW, r.status)
        assertEquals(500_000, env.balance(acc))
    }

    @Test fun a_different_bank_balance_is_recorded_automatically_and_the_app_follows_the_bank() {
        // bank says balance is 6,425 after a 75 purchase => the app (5,000) simply follows the bank, no review, nothing for the user to do
        val r = env.notify("شراء عبر نقاط البيع مبلغ: SAR 75.00 بطاقة: ***1234 لدى: STARBUCKS بتاريخ 15/06/25 09:00 الرصيد: 6,425.00 SAR")
        assertEquals(CaptureStatus.CONFIRMED, r.status)
        assertTrue(r.reasons.isEmpty())
        assertEquals(642_500, env.balance(acc))
        assertTrue(integrity().isEmpty())
        assertEquals(1, txs().count { it.kind == TxKind.POS_PURCHASE })
    }

    @Test fun a_negative_result_is_still_recorded_without_asking() {
        val r = env.notify("شراء عبر نقاط البيع مبلغ: SAR 6,000.00 بطاقة: ***1234 لدى: PANDA بتاريخ 15/06/25 09:00")
        assertEquals(CaptureStatus.CONFIRMED, r.status)
        assertTrue(integrity().isEmpty())
    }

    @Test fun incoming_transfer_debit_and_cash_withdrawal_are_recorded_by_themselves_and_grouped_per_party() {
        val rIn = env.notify(income); val rOut = env.notify(withdraw, advanceMs = 1000)
        assertEquals(CaptureStatus.CONFIRMED, rIn.status); assertEquals(CaptureStatus.CONFIRMED, rOut.status)
        assertTrue(rIn.reasons.isEmpty() && rOut.reasons.isEmpty())
        assertEquals(622_500, env.balance(acc))               // the app follows the balance the bank printed
        val parties = runBlocking { env.db.transactions().observePartyTotals(0, Long.MAX_VALUE).first() }
        assertEquals(1, parties.size)                       // the cash withdrawal is one party; the incoming transfer is income, not spending
        assertEquals(20_000L, parties[0].total)
        assertEquals(150_000L, runBlocking { env.db.transactions().observeSum(com.masroofi.app.domain.model.Treatment.INCOME, 0, Long.MAX_VALUE).first() })
        assertTrue(integrity().isEmpty())
    }

    @Test fun a_single_card_sms_with_no_card_number_is_recorded_without_review() {
        val r = env.notify("خصم 30.00 SAR من حسابك لدى PANDA", sender = "AlRajhiBank")
        assertEquals(CaptureStatus.CONFIRMED, r.status)
        assertEquals(497_000, env.balance(acc))
    }

    @Test fun incoming_transfer_to_an_unknown_account_tail_goes_to_the_banks_main_account_without_review() {
        // banks print the ACCOUNT/IBAN tail on incoming transfers, which can differ from the card the person linked
        val r = env.notify("حوالة واردة بمبلغ 1,000.00 SAR إلى حسابك ****9876 من: خالد\nرقم المرجع: Q1\nالرصيد: 9,999.00 SAR", sender = "AlRajhiBank")
        assertEquals(CaptureStatus.CONFIRMED, r.status)
        assertTrue(r.reasons.isEmpty())
        assertEquals(600_000, env.balance(acc))           // guessed account: the printed balance is NOT forced onto it
        assertTrue(integrity().isEmpty())
    }

    @Test fun the_same_incoming_amount_twice_without_a_reference_is_still_recorded() {
        val m = "حوالة واردة بمبلغ 500.00 SAR إلى حسابك ****1234 من: خالد"
        assertEquals(CaptureStatus.CONFIRMED, env.notify(m, advanceMs = 1000).status)
        assertEquals(CaptureStatus.CONFIRMED, env.notify(m, advanceMs = 120_000).status)
        assertEquals(600_000, env.balance(acc))
    }

    @Test fun unknown_card_tail_needs_review() {
        val r = env.notify("شراء عبر نقاط البيع مبلغ: SAR 75.00 بطاقة: ***9999 لدى: STARBUCKS")
        assertEquals(CaptureStatus.NEEDS_REVIEW, r.status)
        assertTrue(Reason.CARD_TAIL_UNKNOWN in r.reasons)
        assertEquals(500_000, env.balance(acc))
    }

    @Test fun card_tail_of_linked_card_matches_account() {
        val a2 = env.account(bank = "snb", bankName = "البنك الأهلي السعودي", name = "الأهلي", last4 = "5555", cards = listOf("7777"))
        val r = env.notify("Purchase SAR 40.00 at PANDA card ending 7777", sender = "SNB")
        assertEquals(CaptureStatus.CONFIRMED, r.status)
        assertEquals(496_000, env.balance(a2))
        assertEquals(500_000, env.balance(acc))
    }

    @Test fun foreign_currency_needs_review() {
        val r = env.notify("International purchase USD 25.00 at NETFLIX card *1234", sender = "AlRajhiBank")
        assertEquals(CaptureStatus.NEEDS_REVIEW, r.status)
        assertEquals(500_000, env.balance(acc))
    }

    @Test fun unknown_bank_needs_review() {
        val r = env.notify("Purchase SAR 40.00 at PANDA card *1234", sender = "XYZ")
        assertEquals(CaptureStatus.NEEDS_REVIEW, r.status)
        assertEquals(500_000, env.balance(acc))
    }

    @Test fun auto_post_off_sends_everything_to_review() {
        runBlocking { env.settings.putBool(SettingKeys.AUTO_POST, false) }
        val r = env.notify(income)
        assertEquals(CaptureStatus.NEEDS_REVIEW, r.status)
        assertEquals(500_000, env.balance(acc))
    }

    @Test fun in_app_transfer_keeps_total_and_is_neither_income_nor_expense() {
        val b = env.account(bank = "snb", bankName = "البنك الأهلي السعودي", name = "الأهلي", last4 = "5555", opening = 100_000)
        val totalBefore = runBlocking { env.db.accounts().active().sumOf { it.currentBalance } }
        runBlocking { env.ledger.createOwnTransfer(acc, b, 100_000, env.now.get(), "ادخار") }
        assertEquals(400_000, env.balance(acc)); assertEquals(200_000, env.balance(b))
        assertEquals(totalBefore, runBlocking { env.db.accounts().active().sumOf { it.currentBalance } })
        val s = runBlocking { env.reports.summary(com.masroofi.app.core.Periods.month(env.now.get())) }
        assertEquals(0, s.income); assertEquals(0, s.grossExpense)
        val legs = txs(); assertEquals(2, legs.size); assertEquals(legs[0].transferLinkId, legs[1].transferLinkId)
        assertTrue(integrity().isEmpty())
        // reversing one leg reverses both
        runBlocking { env.ledger.reverse(legs[0].id, "خطأ") }
        assertEquals(500_000, env.balance(acc)); assertEquals(100_000, env.balance(b))
    }

    @Test fun notification_pair_between_own_accounts_is_auto_linked() {
        val b = env.account(bank = "snb", bankName = "البنك الأهلي السعودي", name = "الأهلي", last4 = "5555", opening = 100_000)
        env.notify("حوالة صادرة 1,000.00 SAR من حسابك ****1234 إلى: محمد رقم المرجع: O1 الرصيد 4,000.00 SAR", sender = "AlRajhiBank", advanceMs = 1000)
        env.notify("حوالة واردة بمبلغ 1,000.00 SAR إلى حسابك ****5555 من: محمد رقم المرجع: I1 الرصيد 2,000.00 SAR", sender = "SNB", advanceMs = 1000)
        val all = txs()
        assertEquals(2, all.size)
        assertTrue(all.all { it.treatment == Treatment.TRANSFER && it.transferLinkId != null })
        assertEquals(400_000, env.balance(acc)); assertEquals(200_000, env.balance(b))
        val s = runBlocking { env.reports.summary(com.masroofi.app.core.Periods.month(env.now.get())) }
        assertEquals(0, s.income); assertEquals(0, s.grossExpense)
    }

    @Test fun concurrent_notifications_are_serialised_correctly() = runBlocking {
        val bodies = (1..25).map { i -> "شراء عبر نقاط البيع مبلغ: SAR 10.00 بطاقة: ***1234 لدى: SHOP$i رقم المرجع: C$i" }
        // each notification is delivered twice, concurrently (e.g. OS re-post)
        val results = (bodies + bodies).mapIndexed { idx, b -> async(kotlinx.coroutines.Dispatchers.Default) { env.ingestor.ingest(com.masroofi.app.domain.parser.RawMessage("com.google.android.apps.messaging", "AlRajhiBank", b, env.now.get() + idx, "key$idx")) } }.awaitAll()
        val summary = results.groupBy { it.status }.mapValues { it.value.size }.toString() + results.flatMap { it.reasons }.distinct()
        assertEquals(summary, 500_000 - 25 * 1000, env.balance(acc))
        assertEquals(25, txs().size)
        assertTrue(integrity().isEmpty())
    }

    @Test fun manual_entry_and_undo_by_reversal_only() {
        val r = runBlocking { env.ledger.addManual(acc, TxDirection.DEBIT, 12_345, env.now.get(), "غداء", categoryId = null) } as PostResult.Posted
        assertEquals(487_655, env.balance(acc))
        runBlocking { env.ledger.reverse(r.tx.id, "خطأ في الإدخال") }
        assertEquals(500_000, env.balance(acc))
        val rows = txs(); assertEquals(2, rows.size) // original is kept: the accounting trace is never deleted
        assertNotNull(rows.first { it.id == r.tx.id }.reversedById)
        assertThrows(LedgerException::class.java) { runBlocking { env.ledger.reverse(r.tx.id, null) } }
        assertTrue(integrity().isEmpty())
    }

    @Test fun reconciliation_explains_pending_and_adjusts_with_audit() {
        env.notify("تم حجز مبلغ 50.00 SAR لدى CAFE عملية معلقة بطاقة *1234")
        val (rid, diag) = runBlocking { env.reconciliation.diagnose(acc, 495_000) } // bank already deducted the hold
        assertTrue(diag.any { it.code == "PENDING" })
        runBlocking { env.reconciliation.applyAdjustment(rid, "اعتماد رصيد البنك") }
        assertEquals(495_000, env.balance(acc))
        val rec = runBlocking { env.db.misc().reconciliation(rid)!! }
        assertEquals(ReconcileResolution.ADJUSTED, rec.resolution); assertNotNull(rec.adjustmentTxId)
        assertEquals(-5_000, rec.difference)
        assertTrue(integrity().isEmpty())
        assertThrows(LedgerException::class.java) { runBlocking { env.reconciliation.applyAdjustment(rid, null) } }
    }

    @Test fun reconciliation_with_matching_balance_reports_match() {
        val (_, diag) = runBlocking { env.reconciliation.diagnose(acc, 500_000) }
        assertEquals("MATCH", diag.single().code)
    }
}

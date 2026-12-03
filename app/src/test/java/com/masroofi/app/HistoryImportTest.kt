package com.masroofi.app

import com.masroofi.app.data.repo.*
import com.masroofi.app.domain.model.*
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
class HistoryImportTest {
    private lateinit var env: TestEnv
    private var acc = 0L
    private val inbox = ArrayList<SmsRow>()
    private lateinit var importer: HistoryImporter
    private val day = 86_400_000L

    @Before fun setUp() {
        env = TestEnv.inMemory(); acc = env.account(opening = 500_000)
        importer = HistoryImporter(env.db, env.ledger, env.templates, env.ingestor, env.settings) { since, _ -> inbox.filter { it.date >= since } }
    }
    @After fun tearDown() { env.db.close() }

    private fun sms(id: Long, daysAgo: Int, body: String, sender: String = "AlRajhiBank") = inbox.add(SmsRow(id, sender, body, env.now.get() - daysAgo * day))
    private fun import() = runBlocking { importer.import(acc, env.now.get()) }
    private fun txs() = runBlocking { env.db.transactions().all() }

    private val income = "حوالة واردة بمبلغ 1,500.00 SAR إلى حسابك ****1234 من: خالد\nالرصيد: 6,500.00 SAR\nرقم المرجع: H1"
    private val purchase = "شراء عبر نقاط البيع\nمبلغ: SAR 75.00\nبطاقة: ***1234\nلدى: STARBUCKS\nبتاريخ 15/06/25 09:00\nالرصيد: 6,425.00 SAR"

    @Test fun historyIsRecordedButTheRealBalanceStays() {
        sms(1, 20, income); sms(2, 5, purchase)
        val r = import()
        assertEquals(2, r.recorded)
        assertEquals(2, txs().size)
        assertEquals("the person's balance must not be re-added by history", 500_000L, env.balance(acc))
        assertTrue(runBlocking { env.ledger.verifyIntegrity() }.isEmpty())
    }

    @Test fun unknownBalanceTakesTheNewestBalancePrintedByTheBank() {
        runBlocking { env.settings.putBool(SettingKeys.baselinePending(acc), true) }
        sms(1, 20, income); sms(2, 5, purchase)
        val r = import()
        assertTrue(r.balanceFromMessages)
        assertEquals(642_500L, env.balance(acc))
        assertFalse(runBlocking { env.settings.getBool(SettingKeys.baselinePending(acc), false) })
    }

    @Test fun noBalanceInMessagesLeavesItUnknownNotInvented() {
        runBlocking { env.settings.putBool(SettingKeys.baselinePending(acc), true) }
        sms(1, 3, "شراء عبر نقاط البيع\nمبلغ: SAR 75.00\nبطاقة: ***1234\nلدى: STARBUCKS\nبتاريخ 15/06/25 09:00")
        val r = import()
        assertFalse(r.balanceFromMessages)
        assertEquals(500_000L, env.balance(acc))
        assertTrue(runBlocking { env.settings.getBool(SettingKeys.baselinePending(acc), false) })
    }

    @Test fun onlyThisCardsBankMessagesAreRead() {
        sms(1, 5, purchase)
        sms(2, 5, purchase.replace("***1234", "***9999").replace("STARBUCKS", "OTHERCARD"))        // someone else's card
        sms(3, 5, purchase.replace("STARBUCKS", "FAKE"), sender = "Mom")                              // not a bank sender
        sms(4, 200, purchase.replace("STARBUCKS", "OLD"))                                             // outside the 90-day window
        val r = import()
        assertEquals("report=$r", 1, r.bankMessages); assertEquals("report=$r", 1, r.recorded)
        assertEquals(listOf("STARBUCKS"), txs().map { it.merchant })
    }

    @Test fun runningTwiceNeverDoublesAnything() {
        sms(1, 20, income); sms(2, 5, purchase)
        import()
        val again = import()
        assertEquals(0, again.recorded); assertEquals(2, again.alreadyImported)
        assertEquals(2, txs().size)
        assertEquals(500_000L, env.balance(acc))
    }
}

package com.masroofi.app

import android.app.Notification
import android.app.Application
import android.os.Process
import android.os.UserHandle
import android.service.notification.StatusBarNotification
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.masroofi.app.data.db.AppDatabase
import com.masroofi.app.data.db.UserEntity
import com.masroofi.app.data.repo.NewAccount
import com.masroofi.app.data.repo.NoopCipher
import com.masroofi.app.domain.model.AccountType
import com.masroofi.app.notification.MasroofiNotificationListener
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * End-to-end: real notifications (bank SMS-style texts in the formats Saudi banks really use) are pushed into the REAL
 * [MasroofiNotificationListener] — the same entry point Android calls while the app is closed — and the result is read back
 * from the real Room database. Nothing in between is mocked; only the app container is pointed at an in-memory database.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = MasroofiApp::class)
class RealWorldFlowTest {
    private lateinit var c: AppContainer
    private lateinit var listener: MasroofiNotificationListener
    private var acct = 0L
    private val report = StringBuilder()
    private var seq = 0

    @Before fun setUp() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<MasroofiApp>()
        val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
        c = AppContainer(app, db, NoopCipher)
        MasroofiApp::class.java.getDeclaredField("container").apply { isAccessible = true }.set(app, c)
        c.initialize()
        val uid = db.users().insert(UserEntity(displayName = "اختبار", createdAt = System.currentTimeMillis()))
        acct = c.ledger.createAccount(uid, NewAccount("alrajhi", "مصرف الراجحي", "الراجحي", AccountType.DEBIT_CARD, "1234", 1_000_000, cardLast4s = listOf("1234")))
        listener = Robolectric.setupService(MasroofiNotificationListener::class.java)
        Unit
    }

    @After fun tearDown() { c.db.close() }

    private fun sbn(pkg: String, title: String, body: String): StatusBarNotification {
        val n = Notification().apply { extras.putCharSequence(Notification.EXTRA_TITLE, title); extras.putCharSequence(Notification.EXTRA_TEXT, body) }
        val ctor = StatusBarNotification::class.java.getConstructor(
            String::class.java, String::class.java, Int::class.javaPrimitiveType, String::class.java, Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType, Notification::class.java, UserHandle::class.java, String::class.java, Long::class.javaPrimitiveType
        )
        return ctor.newInstance(pkg, pkg, ++seq, null, 1000, 1, n, Process.myUserHandle(), null, System.currentTimeMillis() + seq * 60_000L)
    }

    private fun post(title: String, body: String, pkg: String = "com.google.android.apps.messaging") {
        listener.onNotificationPosted(sbn(pkg, title, body))
        // the listener works on its own IO thread; wait until the database stops changing
        var last = -1; var stable = 0; var tries = 0
        while (stable < 3 && tries++ < 80) {
            Thread.sleep(50)
            val n = runBlocking { c.db.captures().byStatus(com.masroofi.app.domain.model.CaptureStatus.values().toList()).size + c.db.transactions().all().size }
            if (n == last) stable++ else { stable = 0; last = n }
        }
    }

    private fun catName(id: Long?): String = runBlocking { id?.let { c.db.categories().all().firstOrNull { x -> x.id == it }?.name } } ?: "—"

    private fun txs() = runBlocking { c.db.transactions().all() }
    private fun find(merchantPart: String) = txs().lastOrNull { (it.merchant ?: it.title).contains(merchantPart, true) }

    @Test fun realBankMessagesThroughRealListener() {
        val t = "AlRajhiBank"
        // --- real shapes (from public Saudi-bank parser test suites), card tail 1234 ---
        post(t, "PoS Purchase\nBy:1234;mada\nAmount:SAR 45.50\nAt:Panda Hypermarket\n26/6/19 10:00")
        post(t, "شراء\nعبر:1234;مدى\nبـSAR 28\nلـStarbucks Coffee\n26/6/19 11:00")
        post(t, "شراء\nعبر:1234;مدى\nبـSAR 62\nلـHungerStation\n26/6/19 13:00")
        post(t, "PoS Purchase\nBy:1234;mada\nAmount:SAR 150\nAt:Aramco Station 22\n26/6/19 15:00")
        post(t, "شراء انترنت\nعبر:1234;مدى\nبـSAR 39\nلـNetflix.com\n26/6/19 16:00")
        post(t, "شراء\nعبر:1234;مدى\nبـSAR 17\nلـStarbuks\n26/6/19 17:00")
        post(t, "PoS Purchase\nBy:1234;mada\nAmount:SAR 70\nAt:XQZ TRADING 99\n26/6/19 18:00")
        post(t, "سحب:صراف آلي\nبطاقة:1234;مدى\nمبلغ:SAR 200\nمكان السحب:RIYADH\n26/6/19 19:00")
        post(t, "حوالة محلية واردة\nمبلغ:SAR 8000\nالى:1234\nمن:ACME CORP\n26/6/19 20:00")
        // --- must be ignored ---
        post(t, "رمز التحقق الخاص بك هو 483920. لا تشاركه مع أحد.")
        post("Ahmed", "نتقابل الساعة 8 عند 5 دقائق من البيت")
        post("com.random.game", "You won 500 coins!", pkg = "com.random.game")
        // --- a different card (not registered) ---
        post(t, "PoS Purchase\nBy:9999;mada\nAmount:SAR 33\nAt:Jarir Bookstore\n26/6/19 21:00")
        // --- duplicate of the first message re-delivered ---
        post(t, "PoS Purchase\nBy:1234;mada\nAmount:SAR 45.50\nAt:Panda Hypermarket\n26/6/19 10:00")

        val all = txs()
        report.appendLine("transactions=${all.size}")
        all.forEach { report.appendLine("  ${(it.merchant ?: it.title).padEnd(24)} ${it.amount / 100.0} ${it.treatment} -> ${catName(it.categoryId)}") }
        runBlocking { c.db.captures().byStatus(com.masroofi.app.domain.model.CaptureStatus.values().toList()) }
            .forEach { report.appendLine("  capture#${it.id} status=${it.status}") }
        report.appendLine("balance=${runBlocking { c.db.accounts().get(acct)!!.currentBalance } / 100.0}")
        File("build").mkdirs(); File("build/realworld-report.txt").writeText(report.toString())
        println(report)

        fun cat(m: String) = catName(find(m)?.categoryId)
        assertEquals("البقالة", cat("Panda"))
        assertEquals("المقاهي", cat("Starbucks Coffee"))
        assertEquals("المطاعم", cat("HungerStation"))
        assertEquals("الوقود", cat("Aramco"))
        assertEquals("الاشتراكات", cat("Netflix"))
        assertEquals("المقاهي", cat("Starbuks"))
        assertEquals("أخرى", cat("XQZ"))
        assertEquals("income recognised and added", 8000_00L, all.first { (it.merchant ?: it.title).contains("ACME") }.amount)
        assertEquals("withdrawal filed", "سحب نقدي", cat("سحب"))
        assertEquals("unregistered card 9999 is NOT silently posted", 0, all.count { (it.merchant ?: it.title).contains("Jarir", true) })
        assertTrue("it waits in the review queue", runBlocking { c.db.captures().byStatus(listOf(com.masroofi.app.domain.model.CaptureStatus.NEEDS_REVIEW)).isNotEmpty() })
        assertEquals("balance = 10000 + 8000 - spending", 1_738_850L, runBlocking { c.db.accounts().get(acct)!!.currentBalance })
        assertEquals("exactly one Panda row (duplicate dropped)", 1, all.count { (it.merchant ?: it.title).contains("Panda", true) })
        assertTrue("OTP / chat / game text never stored", all.none { (it.merchant ?: it.title).contains("coins", true) })
    }

    @Test fun forgedSmsCannotMoveTheLedger() {
        val before = runBlocking { c.db.accounts().get(acct)!!.currentBalance }
        // sender is an ordinary phone number: even with the bank's name in the text it is not read at all
        post("+966500000000", "الراجحي: تم ايداع 50,000 ريال في حسابك")
        // a bank-looking sender but no card or account digits: kept for the person to confirm, never posted automatically
        post("AlRajhiBank", "تم ايداع 50,000 ريال في حسابك")
        assertEquals("balance untouched", before, runBlocking { c.db.accounts().get(acct)!!.currentBalance })
        assertTrue("nothing was posted", txs().none { it.amount == 5_000_000L })
        assertTrue("the unsigned one waits for review", runBlocking { c.db.captures().byStatus(listOf(com.masroofi.app.domain.model.CaptureStatus.NEEDS_REVIEW)).isNotEmpty() })
    }
}

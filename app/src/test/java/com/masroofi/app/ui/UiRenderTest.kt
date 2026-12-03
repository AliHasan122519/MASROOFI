package com.masroofi.app.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.*
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.drawToBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.LayoutDirection
import androidx.navigation.compose.rememberNavController
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.masroofi.app.AppContainer
import com.masroofi.app.data.db.AppDatabase
import com.masroofi.app.data.db.*
import com.masroofi.app.data.repo.NewAccount
import com.masroofi.app.data.repo.NoopCipher
import com.masroofi.app.data.repo.SettingKeys
import com.masroofi.app.domain.model.*
import com.masroofi.app.domain.parser.RawMessage
import kotlinx.coroutines.flow.first
import com.masroofi.app.ui.screens.*
import com.masroofi.app.ui.components.*
import com.masroofi.app.ui.theme.MasroofiTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Renders real screens (Material3 + the app theme + Dubai/Tajawal fonts) against a real in-memory Room database seeded
 * through the same ledger code the app uses, and writes PNGs to build/ui-shots for visual inspection.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "ar-w392dp-h800dp-xhdpi")
class UiRenderTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var c: AppContainer
    private lateinit var vm: AppViewModel
    private var rajhi = 0L; private var savings = 0L; private var card = 0L
    private val dir = File("build/ui-shots").apply { mkdirs() }

    @Before fun setUp() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
        c = AppContainer(app, db, NoopCipher)
        c.initialize()
        val uid = db.users().insert(UserEntity(displayName = "علي", email = "ali@example.com", createdAt = System.currentTimeMillis()))
        val now = System.currentTimeMillis()
        rajhi = c.ledger.createAccount(uid, NewAccount("alrajhi", "مصرف الراجحي", "راتب الراجحي", AccountType.DEBIT_CARD, "1234", 1_250_000, colorArgb = 0xFF0A4D8C, cardLast4s = listOf("1234")))
        savings = c.ledger.createAccount(uid, NewAccount("snb", "البنك الأهلي السعودي", "ادخار الأهلي", AccountType.SAVINGS, "5678", 5_000_000, colorArgb = 0xFF0B6E4F, isSavings = true))
        card = c.ledger.createAccount(uid, NewAccount("riyad", "بنك الرياض", "بطاقة الرياض", AccountType.CREDIT_CARD, "9012", -120_000, colorArgb = 0xFF1B3A6B, creditLimit = 1_000_000))
        val cats = db.categories().all()
        fun cat(n: String) = cats.first { it.name.contains(n) }.id
        c.ledger.addManual(rajhi, TxDirection.CREDIT, 1_500_000, now - 3 * 86_400_000L, "راتب الشهر", null, null, null, IncomeKind.SALARY)
        c.ledger.addManual(rajhi, TxDirection.DEBIT, 18_550, now - 2 * 86_400_000L, "بنده", "بنده", cats.firstOrNull { it.name.contains("بقال") }?.id, null)
        c.ledger.addManual(rajhi, TxDirection.DEBIT, 4_200, now - 86_400_000L, "هرفي", "هرفي", cats.firstOrNull { it.name.contains("مطاعم") }?.id, null)
        c.ledger.addManual(rajhi, TxDirection.DEBIT, 9_000, now - 3_600_000L, "محطة وقود", "أرامكو", cats.firstOrNull { it.name.contains("وقود") }?.id, null)
        val r = c.ledger.addManual(rajhi, TxDirection.DEBIT, 5_000, now - 7_200_000L, "خطأ إدخال", null, null, null) as com.masroofi.app.data.repo.PostResult.Posted
        c.ledger.reverse(r.tx.id, "خطأ")
        c.ledger.addManual(rajhi, TxDirection.DEBIT, 3_300, now - 1_800_000L, "ZXQ TRADING", "ZXQ TRADING", null, null)   // unknown merchant -> unfiled list
        c.ledger.createOwnTransfer(rajhi, savings, 200_000, now - 5_000_000L, "ادخار")
        // an unclear/needs-review bank message (unknown card tail) so the review queue is real data
        c.ingestor.ingest(RawMessage("com.google.android.apps.messaging", "AlRajhiBank", "شراء عبر نقاط البيع بمبلغ 75.00 SAR لدى جرير بطاقة مدى 7777 رصيد 9,000.00", now, "kk1"))
        c.alerts.alert(NotificationType.SYSTEM, "مرحباً بك", "تم إعداد حسابك", "welcome")
        c.settings.put(SettingKeys.monthlyAmount(rajhi), "1500000")          // the person told the app this card receives 15,000 each month
        c.budget.setLimit(cat("مطاعم"), 5_000)                                  // and fixed the restaurants limit by hand
        c.settings.put(SettingKeys.ONBOARDING_DONE, "1")
        vm = AppViewModel(app, c)
        Unit
    }

    @After fun tearDown() { c.db.close() }

    private fun shot(name: String) {
        // Room flows deliver on background executors: give them real time, then let the UI settle
        repeat(6) { Thread.sleep(250); rule.waitForIdle(); rule.mainClock.advanceTimeBy(250) }
        val bmp = rule.activity.window.decorView.drawToBitmap()
        FileOutputStream(File(dir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun show(mode: String = "light", content: @androidx.compose.runtime.Composable (androidx.navigation.NavHostController) -> Unit) = rule.setContent {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { MasroofiTheme(mode) { val nav = rememberNavController(); content(nav) } }
    }

    @Test fun home() {
        show { HomeScreen(vm, it) }; rule.mainClock.advanceTimeBy(1000); shot("home")
        rule.onNodeWithText("المتبقي لك هذا الشهر").assertExists()
        rule.onNodeWithTag("hero-remaining").assertExists()
        rule.onNodeWithText("الحد والمتبقي لكل تصنيف").assertExists()
        rule.onNodeWithTag("cat-المطاعم").assertExists(); rule.onNodeWithTag("cat-البقالة").assertExists(); rule.onNodeWithTag("cat-الوقود").assertExists()
        rule.onNodeWithText("حد محدد يدوياً").assertExists()                     // restaurants was fixed by hand
        rule.onNodeWithTag("uncat-card").assertExists()
        rule.onNodeWithTag("theme-toggle").assertExists()
    }
    @Test fun homeDark() { show("dark") { HomeScreen(vm, it) }; rule.mainClock.advanceTimeBy(1000); shot("home_dark"); rule.onNodeWithText("الحد والمتبقي لكل تصنيف").assertExists() }
    @Test fun amountsScreen() {
        show { MonthlyAmountsScreen(vm, it) }; shot("amounts")
        rule.onNodeWithText("الادخار الشهري").assertExists()
        rule.onNodeWithTag("amount-$rajhi").performTextClearance(); rule.onNodeWithTag("amount-$rajhi").performTextInput("2000")
        rule.onNodeWithTag("amounts-save").performScrollTo().performClick()
        repeat(8) { Thread.sleep(150); rule.waitForIdle() }
        assertEquals(200_000L, runBlocking { c.settings.getLong(SettingKeys.monthlyAmount(rajhi), 0) })
    }
    @Test fun amountsScreenDark() { show("dark") { MonthlyAmountsScreen(vm, it) }; shot("amounts_dark") }
    @Test fun inlineCategoryLimit() {
        show { HomeScreen(vm, it) }; rule.mainClock.advanceTimeBy(1000); shot("home_for_edit")
        rule.onNodeWithTag("edit-البقالة").performScrollTo().performClick(); rule.waitForIdle(); shot("home_limit_editor")
        rule.onNodeWithTag("limit-field").performTextClearance(); rule.onNodeWithTag("limit-field").performTextInput("1234")
        rule.onNodeWithTag("limit-save").performScrollTo().performClick()
        repeat(8) { Thread.sleep(150); rule.waitForIdle() }
        val gid = runBlocking { c.db.categories().all().first { it.name == "البقالة" }.id }
        assertEquals(123_400L, runBlocking { c.db.planning().activeBudgets().first { it.categoryId == gid }.limitAmount })
    }
    @Test fun uncategorized() {
        show { UncategorizedScreen(vm, it) }; shot("uncategorized")
        rule.onNodeWithText("عمليات غير مصنّفة").assertExists()
    }
    @Test fun uncategorizedDark() { show("dark") { UncategorizedScreen(vm, it) }; shot("uncategorized_dark") }
    @Test fun transactionsDark() { show("dark") { TransactionsScreen(vm, it) }; rule.mainClock.advanceTimeBy(500); shot("transactions_dark"); rule.onAllNodesWithText("غير مصنّفة")[0].assertExists() }
    @Test fun addAccountDark() { show("dark") { AddAccountScreen(vm, it) }; shot("add_account_dark") }
    @Test fun cardsDark() { show("dark") { CardsScreen(vm, it) }; shot("cards_dark") }
    @Test fun meDark() { show("dark") { MeScreen(vm, it) }; shot("me_dark") }
    @Test fun cards() { show { CardsScreen(vm, it) }; shot("cards"); rule.onNodeWithText("بطاقتي".take(0) + "راتب الراجحي").assertExists() }
    @Test fun transactions() { show { TransactionsScreen(vm, it) }; rule.mainClock.advanceTimeBy(500); shot("transactions") }
    @Test fun reports() { show { ReportsScreen(vm, it) }; rule.mainClock.advanceTimeBy(1500); shot("reports") }
    @Test fun me() { show { MeScreen(vm, it) }; shot("me") }
    @Test fun accountDetailsShowsMonthlyInAndOut() {
        show { AccountDetailsScreen(vm, it, rajhi) }; shot("account_details")
        rule.onNodeWithTag("month-in").assertExists(); rule.onNodeWithTag("month-out").assertExists()
    }
    @Test fun everyRowSaysInOrOutAndItsCategory() {
        val txs = runBlocking { c.db.transactions().all() }
        val cats = runBlocking { c.db.categories().all() }
        val acc = runBlocking { c.db.accounts().get(rajhi)!! }
        val groceries = txs.first { it.direction == TxDirection.DEBIT && cats.firstOrNull { x -> x.id == it.categoryId }?.name == "البقالة" }
        val salary = txs.first { it.direction == TxDirection.CREDIT && it.kind == TxKind.MANUAL_INCOME || it.kind == TxKind.SALARY }
        show { androidx.compose.foundation.layout.Column { TxRow(groceries, acc, cats.first { it.id == groceries.categoryId }, {}); TxRow(salary, acc, null, {}) } }
        shot("rows_in_out")
        rule.onNodeWithText("- خرج").assertExists(); rule.onNodeWithText("+ دخل").assertExists()
        rule.onNodeWithText("البقالة", substring = true).assertExists()
        rule.onNodeWithText(salary.kind.arabic, substring = true).assertExists()
    }
    @Test fun addAccount() { show { AddAccountScreen(vm, it) }; shot("add_account") }
    @Test fun addExpense() { show { AddTransactionScreen(vm, it, false) }; shot("add_expense") }
    @Test fun transfer() { show { TransferScreen(vm, it) }; shot("transfer") }
    @Test fun review() { show { ReviewScreen(vm, it) }; rule.mainClock.advanceTimeBy(500); shot("review") }
    @Test fun categories() { show { CategoriesScreen(vm, it) }; shot("categories") }
    @Test fun notifications() { show { NotificationsScreen(vm, it) }; shot("notifications") }
    @Test fun settings() { show { SettingsScreen(vm, it) }; shot("settings") }
    @Test fun privacy() { show { PrivacySecurityScreen(vm, it) {} }; shot("privacy") }
    @Test fun backup() { show { BackupScreen(vm, it) }; shot("backup") }
    @Test fun about() { show { AboutScreen(it) }; shot("about") }
    @Test fun templates() { show { TemplatesScreen(vm, it) }; shot("templates") }
    @Test fun account() { show { AccountDetailsScreen(vm, it, rajhi) }; rule.mainClock.advanceTimeBy(500); shot("account") }
    @Test fun reconcile() { show { ReconcileScreen(vm, it, rajhi) }; shot("reconcile") }
    @Test fun txDetails() { val id = runBlocking { c.db.transactions().all().first { it.title == "بنده" }.id }; show { TransactionDetailsScreen(vm, it, id) }; rule.mainClock.advanceTimeBy(500); shot("tx_details") }
}

/** Drives the real AppRoot (stage logic + NavHost + bottom bar) with taps. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "ar-w392dp-h800dp-xhdpi")
class AppRootFlowTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var c: AppContainer
    private val dir = File("build/ui-shots").apply { mkdirs() }

    private fun settle() { repeat(5) { Thread.sleep(200); rule.waitForIdle() } }
    private fun shot(name: String) { settle(); FileOutputStream(File(dir, "$name.png")).use { rule.activity.window.decorView.drawToBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) } }

    @Before fun setUp() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        c = AppContainer(app, Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build(), NoopCipher)
        c.initialize(); Unit
    }
    @After fun tearDown() { c.db.close() }

    @Test fun onboardingToMainFlow() {
        val vm = AppViewModel(ApplicationProvider.getApplicationContext(), c)
        rule.setContent { AppRoot(vm, locked = false, onUnlocked = {}, biometric = null, onSecureChanged = {}, requestNotificationPermission = {}) }
        settle()
        // no sign-up wall: straight to "link your card": first choose the bank
        rule.onNodeWithText("اربط بطاقتك").assertExists()
        assertEquals("مستخدمي", runBlocking { c.db.users().getUser()!!.displayName })
        shot("flow_0_choose_bank")
        listOf("alrajhi", "snb", "alinma", "riyad", "urpay").forEach { rule.onNodeWithTag("bank-$it").assertExists() }
        rule.onNodeWithTag("bank-alrajhi").performClick(); settle()
        shot("flow_1_add_card")
        // nothing is saved without a card number
        rule.onNodeWithTag("save").performScrollTo().performClick(); settle()
        assertTrue(runBlocking { c.db.accounts().active() }.isEmpty())
        // a number that is not a card is refused with a clear message
        rule.onNodeWithTag("card-number").performTextInput("1234 5678 9012 3456")
        rule.onNodeWithTag("save").performScrollTo().performClick(); settle()
        rule.onNodeWithText("هذا ليس رقم بطاقة", substring = true).assertExists()
        assertTrue(runBlocking { c.db.accounts().active() }.isEmpty())
        shot("flow_1b_not_a_card")
        // a real-structure number is recognised
        rule.onNodeWithTag("card-number").performTextClearance()
        rule.onNodeWithTag("card-number").performTextInput("٤١١١ ١١١١ ١١١١ ١١١١")
        settle()
        rule.onNodeWithTag("recognised").assertExists()
        shot("flow_1c_recognised")
        rule.onNodeWithTag("balance").performTextInput("1000")
        rule.onNodeWithTag("save").performScrollTo().performClick(); settle()
        rule.onNodeWithTag("linked-title").assertExists()
        shot("flow_1d_linked")
        // the full number was never stored anywhere
        assertTrue(runBlocking { c.db.accounts().active() }.none { a -> listOf(a.name, a.last4 ?: "", a.bankName).any { it.contains("4111111111") } })
        rule.onNodeWithTag("linked-continue").performClick(); settle()
        // home
        rule.onNodeWithText("إجمالي مصروفات هذا الشهر").assertExists()
        rule.onNodeWithTag("set-amount").assertExists()      // no monthly amount yet: the app invites the person to set it
        shot("flow_2_home")
        val acc = runBlocking { c.db.accounts().active() }
        assertEquals(1, acc.size); assertEquals("1111", acc[0].last4); assertEquals(100_000L, acc[0].openingBalance)
        assertEquals("VISA", runBlocking { c.settings.get(SettingKeys.cardNetwork(acc[0].id)) })
        // the card is now recognised from a bank message that prints only 4 digits
        val r = runBlocking { c.ingestor.ingest(RawMessage("com.google.android.apps.messaging", "AlRajhiBank", "شراء عبر نقاط البيع\nمبلغ: SAR 75.00\nبطاقة: ***1111\nلدى: STARBUCKS\nرقم المرجع: F1\nالرصيد: 925.00 SAR", System.currentTimeMillis(), "f1")) }
        assertEquals(CaptureStatus.CONFIRMED, r.status)
        settle()
        rule.onNodeWithTag("cat-المقاهي").assertExists()
        shot("flow_3_home_with_cafe")
        // the person gives the monthly amount -> every category now shows "remaining X of Y"
        rule.onNodeWithTag("set-amount").performClick(); settle()
        rule.onNodeWithTag("amount-${acc[0].id}").performTextInput("8000")
        rule.onNodeWithTag("amounts-save").performScrollTo().performClick(); settle()
        rule.onNodeWithText("المتبقي لك هذا الشهر").assertExists()
        rule.onNodeWithTag("hero-remaining").assertExists()
        shot("flow_3b_home_plan")
        assertEquals(92_500L, runBlocking { c.db.accounts().get(acc[0].id)!!.currentBalance })
        // an unknown merchant lands in the "other" list
        runBlocking { c.ingestor.ingest(RawMessage("com.google.android.apps.messaging", "AlRajhiBank", "شراء عبر نقاط البيع\nمبلغ: SAR 40.00\nبطاقة: ***1111\nلدى: ZXQ TRADING\nرقم المرجع: F2", System.currentTimeMillis(), "f2")) }
        settle()
        rule.onNodeWithTag("uncat-card").assertExists().performClick(); settle()
        shot("flow_4_uncategorized")
        val tx = runBlocking { c.db.transactions().observeUncategorized().first() }.single()
        rule.onNodeWithTag("pick-${tx.id}-المنزل").performClick(); settle()
        assertEquals("المنزل", runBlocking { c.db.categories().get(c.db.transactions().get(tx.id)!!.categoryId!!)!!.name })
        rule.onNodeWithText("كل شيء مصنّف").assertExists()
        shot("flow_5_all_filed")
    }
}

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
import com.masroofi.app.ui.screens.*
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
        c.ledger.createOwnTransfer(rajhi, savings, 200_000, now - 5_000_000L, "ادخار")
        // an unclear/needs-review bank message (unknown card tail) so the review queue is real data
        c.ingestor.ingest(RawMessage("com.google.android.apps.messaging", "AlRajhiBank", "شراء عبر نقاط البيع بمبلغ 75.00 SAR لدى جرير بطاقة مدى 7777 رصيد 9,000.00", now, "kk1"))
        c.alerts.alert(NotificationType.SYSTEM, "مرحباً بك", "تم إعداد حسابك", "welcome")
        db.planning().insertBudget(BudgetEntity(categoryId = null, period = BudgetPeriod.MONTHLY, limitAmount = 600_000, createdAt = now))
        db.planning().insertBudget(BudgetEntity(categoryId = cat("مطاعم"), period = BudgetPeriod.MONTHLY, limitAmount = 5_000, createdAt = now))
        val gid = db.planning().insertGoal(SavingsGoalEntity(name = "رحلة الصيف", targetAmount = 2_000_000, startDate = now, endDate = now + 200 * 86_400_000L, createdAt = now))
        db.planning().insertContribution(GoalContributionEntity(goalId = gid, amount = 500_000, at = now))
        db.planning().insertBill(BillEntity(name = "إيجار الشقة", kind = BillKind.RENT, amount = 350_000, dueDate = now + 2 * 86_400_000L, recurrence = Recurrence.MONTHLY))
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

    private fun show(content: @androidx.compose.runtime.Composable (androidx.navigation.NavHostController) -> Unit) = rule.setContent {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { MasroofiTheme { val nav = rememberNavController(); content(nav) } }
    }

    @Test fun home() { show { HomeScreen(vm, it) }; rule.mainClock.advanceTimeBy(1000); shot("home"); rule.onNodeWithText("إجمالي أموالي").assertExists() }
    @Test fun cards() { show { CardsScreen(vm, it) }; shot("cards"); rule.onNodeWithText("بطاقتي".take(0) + "راتب الراجحي").assertExists() }
    @Test fun transactions() { show { TransactionsScreen(vm, it) }; rule.mainClock.advanceTimeBy(500); shot("transactions") }
    @Test fun reports() { show { ReportsScreen(vm, it) }; rule.mainClock.advanceTimeBy(1500); shot("reports") }
    @Test fun me() { show { MeScreen(vm, it) }; shot("me") }
    @Test fun addAccount() { show { AddAccountScreen(vm, it) }; shot("add_account") }
    @Test fun addExpense() { show { AddTransactionScreen(vm, it, false) }; shot("add_expense") }
    @Test fun transfer() { show { TransferScreen(vm, it) }; shot("transfer") }
    @Test fun review() { show { ReviewScreen(vm, it) }; rule.mainClock.advanceTimeBy(500); shot("review") }
    @Test fun budget() { show { BudgetScreen(vm, it) }; rule.mainClock.advanceTimeBy(500); shot("budget") }
    @Test fun goals() { show { GoalsScreen(vm, it) }; shot("goals") }
    @Test fun savings() { show { SavingsScreen(vm, it) }; shot("savings") }
    @Test fun bills() { show { BillsScreen(vm, it) }; shot("bills") }
    @Test fun categories() { show { CategoriesScreen(vm, it) }; shot("categories") }
    @Test fun assistant() { show { AssistantScreen(vm, it) }; shot("assistant") }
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
        rule.onNodeWithText("كل أموالك في مكان واحد").assertExists()
        shot("flow_1_welcome")
        repeat(2) { rule.onNodeWithText("التالي").performClick(); settle() }
        rule.onNodeWithText("ابدأ الآن").performClick(); settle()
        rule.onNodeWithText("إنشاء حسابك").assertExists()
        // sign-up button is disabled until name + agreement
        rule.onNodeWithText("متابعة").assertIsNotEnabled()
        rule.onNodeWithText("الاسم").performTextInput("سارة")
        rule.onNode(isToggleable()).performClick()
        rule.onNodeWithText("متابعة").assertIsEnabled().performClick(); settle()
        // first account screen (opening balance required)
        rule.onNodeWithText("إضافة بطاقة / حساب").assertExists()
        shot("flow_2_first_account")
        rule.onNodeWithText("حفظ").performScrollTo().performClick(); settle()
        rule.onNodeWithText("اسم يظهر لك (مثال: راتب الراجحي)").assertExists()    // validation kept us here
        rule.onNodeWithText("اسم يظهر لك (مثال: راتب الراجحي)").performTextInput("راتبي")
        rule.onNodeWithText("الرصيد الافتتاحي (رصيدك الآن)").performTextInput("2500.50")
        rule.onNodeWithText("حفظ").performScrollTo().performClick(); settle()
        // main app
        rule.onNodeWithText("إجمالي أموالي").assertExists()
        shot("flow_3_home_after_signup")
        val acc = runBlocking { c.db.accounts().active() }
        assertEquals(1, acc.size); assertEquals(250_050L, acc[0].openingBalance); assertEquals(250_050L, acc[0].currentBalance)
        rule.onNodeWithText("البطاقات").performClick(); settle()
        rule.onNodeWithText("الإجمالي المحسوب").assertExists()
        shot("flow_4_cards")
        rule.onNodeWithText("التقارير").performClick(); settle()
        rule.onNodeWithText("تصدير التقرير").assertExists()
        rule.onNodeWithText("حسابي").performClick(); settle()
        rule.onNodeWithText("الأمان والخصوصية").assertExists()
    }
}

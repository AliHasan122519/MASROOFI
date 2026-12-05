package com.masroofi.app.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.navigation.compose.rememberNavController
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.masroofi.app.AppContainer
import com.masroofi.app.data.db.AppDatabase
import com.masroofi.app.data.db.UserEntity
import com.masroofi.app.data.repo.NewAccount
import com.masroofi.app.data.repo.NoopCipher
import com.masroofi.app.domain.model.AccountType
import com.masroofi.app.ui.screens.OnePageScreen
import com.masroofi.app.ui.theme.MasroofiTheme
import kotlinx.coroutines.flow.first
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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "ar-w392dp-h800dp-xhdpi")
class OnePageUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var app: Application
    private lateinit var c: AppContainer
    private lateinit var vm: AppViewModel

    @Before fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        c = AppContainer(app, Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build(), NoopCipher)
        runBlocking { c.initialize() }
        vm = AppViewModel(app, c)
    }
    @After fun tearDown() { c.db.close() }

    private fun settle() = repeat(12) { Thread.sleep(80); rule.waitForIdle() }
    private fun show() = rule.setContent { CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { MasroofiTheme("light") { OnePageScreen(vm, rememberNavController()) } } }
    private fun card(opening: Long, pending: Boolean = false) = runBlocking {
        val uid = c.db.users().insert(UserEntity(displayName = "t", createdAt = 1))
        val id = c.ledger.createAccount(uid, NewAccount("alrajhi", "مصرف الراجحي", "الراجحي", AccountType.DEBIT_CARD, "1234", opening, createdAt = System.currentTimeMillis()))
        if (pending) c.settings.putBool(com.masroofi.app.data.repo.SettingKeys.baselinePending(id), true)
        id
    }

    @Test fun withoutACardItAsksToLinkOne() { show(); settle(); rule.onNodeWithText("ربط بطاقة").assertExists(); rule.onNodeWithTag("balance").assertDoesNotExist() }

    @Test fun balanceAndTheSpendingPerPartyAreAllOnOnePage() {
        val id = card(5_000)
        runBlocking {
            for ((i, m) in listOf("STARBUCKS" to 2_000L, "PANDA" to 3_000L, "STARBUCKS" to 1_500L).withIndex()) {
                val r = c.ingestor.ingest(com.masroofi.app.domain.parser.RawMessage("com.google.android.apps.messaging", "AlRajhiBank", "شراء عبر نقاط البيع\nمبلغ: SAR ${m.second / 100}.00\nبطاقة: ***1234\nلدى: ${m.first}\nرقم المرجع: P$i", System.currentTimeMillis() - i * 1000, "p$i"))
                assertEquals("${r.status} ${r.reasons}", com.masroofi.app.domain.model.CaptureStatus.CONFIRMED, r.status)
            }
        }
        show(); settle()
        rule.onNodeWithTag("balance").assertExists()
        rule.onNodeWithTag("spent-total").assertExists()
        rule.onNodeWithTag("income-total").assertExists()
        rule.onNodeWithTag("net-total").assertExists()
        rule.onNodeWithText("مكتسب").assertExists(); rule.onNodeWithText("أنفقت").assertExists(); rule.onNodeWithText("الصافي").assertExists()
        val parties = runBlocking { c.db.transactions().observePartyTotals(0, Long.MAX_VALUE).first() }
        assertEquals(2, parties.size)                       // per party, merged: STARBUCKS twice = one row
        parties.forEach { rule.onNodeWithTag("party-${it.merchant}").assertExists() }
        assertEquals(6_500L, parties.sumOf { it.total })
        // no limits, no savings split anywhere
        listOf("row-الادخار", "row-المطاعم").forEach { rule.onNodeWithTag(it).assertDoesNotExist() }
        // the year view works too
        rule.onNodeWithTag("period-year").performClick(); settle()
        parties.forEach { rule.onNodeWithTag("party-${it.merchant}").assertExists() }
        assertTrue(id > 0)
    }

    @Test fun earnedIsOnTheRightNetInTheMiddleSpentOnTheLeft() {
        card(5_000); show(); settle()
        fun x(tag: String) = rule.onNodeWithTag(tag).getBoundsInRoot().left.value
        assertTrue(x("income-total") > x("net-total")); assertTrue(x("net-total") > x("spent-total"))
    }

    @Test fun hideButtonHidesOnlyTheCardBalance() {
        card(5_000); show(); settle()
        rule.onNodeWithTag("balance").assertExists(); rule.onNodeWithTag("spent-total").assertExists()
        rule.onNodeWithTag("hide-balance").performClick(); settle()
        rule.onNodeWithTag("balance").assertDoesNotExist()
        rule.onNodeWithTag("balance-hidden").assertExists()
        rule.onNodeWithTag("spent-total").assertExists()          // the rest of the page is untouched
        rule.onNodeWithTag("hide-balance").performClick(); settle()
        rule.onNodeWithTag("balance").assertExists()
    }

    @Test fun unknownBalanceIsNeverInventedAndCanBeTyped() {
        card(0, pending = true); show(); settle()
        rule.onNodeWithTag("balance-unknown").assertExists()
        rule.onNodeWithTag("edit-balance").performClick(); settle()
        rule.onNodeWithTag("balance-field").performTextInput("50"); rule.onNodeWithTag("balance-save").performClick(); settle()
        rule.onNodeWithTag("balance").assertExists()
        rule.onNodeWithTag("no-parties").assertExists()
    }
}

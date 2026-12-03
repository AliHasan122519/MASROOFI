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
        runBlocking { c.classifier.seedDefaults() }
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

    @Test fun balanceAndTheSplitAreAllOnOnePage() {
        card(5_000); show(); settle()
        rule.onNodeWithTag("balance").assertExists()
        listOf("المطاعم", "المقاضي", "الأغراض", "الفواتير", "المواصلات", "أخرى", "الادخار").forEach { rule.onNodeWithTag("row-$it").assertExists() }
    }

    @Test fun unknownBalanceIsNeverInventedAndCanBeTyped() {
        card(0, pending = true); show(); settle()
        rule.onNodeWithTag("balance-unknown").assertExists()
        rule.onNodeWithTag("edit-balance").performClick(); settle()
        rule.onNodeWithTag("balance-field").performTextInput("50"); rule.onNodeWithTag("balance-save").performClick(); settle()
        rule.onNodeWithTag("balance").assertExists()
        rule.onNodeWithTag("row-الادخار").assertExists()
    }
}

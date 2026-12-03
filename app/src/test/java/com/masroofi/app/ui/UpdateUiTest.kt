package com.masroofi.app.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.masroofi.app.AppContainer
import com.masroofi.app.FakeTransport
import com.masroofi.app.data.db.AppDatabase
import com.masroofi.app.data.repo.NoopCipher
import com.masroofi.app.feedJson
import com.masroofi.app.ui.screens.UpdateCard
import com.masroofi.app.ui.screens.UpdateDialog
import com.masroofi.app.ui.theme.MasroofiTheme
import com.masroofi.app.update.UpdateService
import kotlinx.coroutines.runBlocking
import org.junit.After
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
class UpdateUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var c: AppContainer
    private lateinit var vm: AppViewModel

    @Before fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        c = AppContainer(app, Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build(), NoopCipher)
        c.updates = UpdateService(app, c.settings, FakeTransport(feedJson(99, "9.9.9"), apk = "tampered".toByteArray()), { 6 }, { "1.3.0" })
        vm = AppViewModel(app, c)
    }
    @After fun tearDown() { c.db.close() }

    private fun settle() = repeat(10) { Thread.sleep(80); rule.waitForIdle() }
    private fun show(compact: Boolean) = rule.setContent { CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { MasroofiTheme("light") { UpdateCard(vm, compact, "1.3.0") } } }

    @Test fun homeBannerIsHiddenWhenThereIsNothingToDo() { show(compact = true); settle(); rule.onNodeWithTag("update-card").assertDoesNotExist() }

    @Test fun checkOfferDownloadAndTamperRejection() {
        show(compact = false); settle()
        rule.onNodeWithTag("update-check").performClick(); settle()
        rule.onNodeWithTag("update-title").assertExists()
        rule.onNodeWithText("يتوفر إصدار جديد 9.9.9").assertExists()
        rule.onNodeWithTag("update-now").assertExists()
        // tapping update downloads inside the app; a file that does not match the published fingerprint is refused
        rule.onNodeWithTag("update-now").performClick(); settle()
        rule.onNodeWithTag("update-error").assertExists()
        rule.onNodeWithText("لا يطابق بصمة", substring = true).assertExists()
    }

    @Test fun newVersionPopsUpOverAnyScreenAndLaterHidesIt() {
        rule.setContent { CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { MasroofiTheme("light") { UpdateDialog(vm) } } }
        settle(); rule.onNodeWithTag("update-dialog").assertDoesNotExist()
        runBlocking { c.updates.check(silent = true) }; settle()
        rule.onNodeWithTag("update-dialog").assertExists()
        rule.onNodeWithTag("update-now").assertExists()
        rule.onNodeWithText("لاحقاً").performClick(); settle()
        rule.onNodeWithTag("update-dialog").assertDoesNotExist()
    }
}

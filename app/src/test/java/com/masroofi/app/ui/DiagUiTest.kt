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
import com.masroofi.app.data.repo.NoopCipher
import com.masroofi.app.notification.NotificationDiag
import com.masroofi.app.notification.NotificationDiag.Verdict
import com.masroofi.app.ui.screens.RecentNotificationsScreen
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
class DiagUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var app: Application
    private lateinit var c: AppContainer
    private lateinit var vm: AppViewModel

    @Before fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        NotificationDiag.clear(app)
        c = AppContainer(app, Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build(), NoopCipher)
        vm = AppViewModel(app, c)
    }
    @After fun tearDown() { c.db.close(); NotificationDiag.clear(app) }

    @Test fun storeKeepsOneRowPerAppAndNoText() {
        NotificationDiag.record(app, "com.bank.app", Verdict.UNKNOWN_APP, now = 1000)
        NotificationDiag.record(app, "com.other", Verdict.RECORDED, now = 2000)
        NotificationDiag.record(app, "com.bank.app", Verdict.UNKNOWN_APP, now = 3000)
        val r = NotificationDiag.recent(app)
        assertEquals(listOf("com.bank.app", "com.other"), r.map { it.pkg })
        assertEquals(2, r.first().count); assertEquals(3000L, r.first().time)
        repeat(40) { NotificationDiag.record(app, "p$it", Verdict.SMS_NOT_BANK) }
        assertEquals(25, NotificationDiag.recent(app).size)
    }

    @Test fun unknownBankAppCanBeWatchedWithOneTap() {
        NotificationDiag.record(app, "com.bank.app", Verdict.UNKNOWN_APP)
        rule.setContent { CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { MasroofiTheme("light") { RecentNotificationsScreen(vm, rememberNavController()) } } }
        repeat(5) { Thread.sleep(80); rule.waitForIdle() }
        rule.onNodeWithTag("watch-com.bank.app").performScrollTo().performClick()
        repeat(10) { Thread.sleep(100); rule.waitForIdle() }
        assertTrue("com.bank.app" in runBlocking { c.settings.monitoredPackages() })
    }
}

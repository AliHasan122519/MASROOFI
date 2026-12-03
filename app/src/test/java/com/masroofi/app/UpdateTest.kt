package com.masroofi.app

import kotlinx.coroutines.async
import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.masroofi.app.data.db.AppDatabase
import com.masroofi.app.data.repo.SettingsRepository
import com.masroofi.app.update.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

class FakeTransport(var feed: String? = null, var apk: ByteArray = ByteArray(0), var failWith: Exception? = null, var downloadDelayMs: Long = 0) : UpdateTransport {
    val requested = mutableListOf<String>()
    override suspend fun getBytes(url: String, maxBytes: Long): ByteArray { requested += url; failWith?.let { throw it }; return feed!!.toByteArray() }
    override suspend fun download(url: String, dest: File, maxBytes: Long, onProgress: (Int) -> Unit) { requested += url; failWith?.let { throw it }; onProgress(50); if (downloadDelayMs > 0) kotlinx.coroutines.delay(downloadDelayMs); dest.writeBytes(apk); onProgress(100) }
}

fun feedJson(code: Int, name: String, sha: String = "a".repeat(64), apk: String = "masroofi-$name.apk") =
    """{"versionCode":$code,"versionName":"$name","apkUrl":"$apk","sha256":"$sha","sizeBytes":1000,"notes":["تحسينات","إصلاحات"]}"""

class UpdatePolicyTest {
    @Test fun onlyTheAppsOwnRepositoryOverHttpsIsAllowed() {
        assertTrue(UpdatePolicy.isAllowed(UpdatePolicy.FEED_URL))
        assertTrue(UpdatePolicy.isAllowed("https://raw.githubusercontent.com/AliHasan122519/MASROOFI/main/releases/x.apk", ".apk"))
        listOf(
            "http://raw.githubusercontent.com/AliHasan122519/MASROOFI/main/releases/x.apk",          // not https
            "https://evil.example.com/AliHasan122519/MASROOFI/releases/x.apk",                        // other host
            "https://raw.githubusercontent.com/someone-else/repo/main/x.apk",                         // other repository
            "https://raw.githubusercontent.com/AliHasan122519/MASROOFI/main/x.apk?user=1",            // query = could carry data
            "https://user:pw@raw.githubusercontent.com/AliHasan122519/MASROOFI/main/x.apk",           // credentials
            "https://raw.githubusercontent.com.evil.com/AliHasan122519/MASROOFI/main/x.apk",          // look-alike host
            "https://raw.githubusercontent.com/AliHasan122519/MASROOFI/../../evil/x.apk",             // path trick
            "https://raw.githubusercontent.com:8443/AliHasan122519/MASROOFI/main/x.apk",              // odd port
            "not a url"
        ).forEach { assertFalse(it, UpdatePolicy.isAllowed(it)) }
        assertFalse(UpdatePolicy.isAllowed("https://raw.githubusercontent.com/AliHasan122519/MASROOFI/main/x.zip", ".apk"))
    }
    @Test fun feedValidation() {
        val ok = UpdateInfo(5, "1.4.0", "masroofi-1.4.0.apk", "b".repeat(64))
        assertNull(UpdatePolicy.validate(ok))
        assertNotNull(UpdatePolicy.validate(ok.copy(sha256 = "xyz")))
        assertNotNull(UpdatePolicy.validate(ok.copy(versionCode = 0)))
        assertNotNull(UpdatePolicy.validate(ok.copy(apkUrl = "https://evil.com/x.apk")))
        assertNotNull(UpdatePolicy.validate(ok.copy(apkUrl = "masroofi.exe")))
        assertNotNull(UpdatePolicy.validate(ok.copy(sizeBytes = UpdatePolicy.MAX_APK_BYTES + 1)))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class UpdateServiceTest {
    private lateinit var db: AppDatabase
    private lateinit var settings: SettingsRepository
    private var now = 1_800_000_000_000L
    @Before fun setUp() { val app = ApplicationProvider.getApplicationContext<Application>(); db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build(); settings = SettingsRepository(db) }
    @After fun tearDown() { db.close() }
    private fun svc(t: UpdateTransport, installed: Long = 6) = UpdateService(ApplicationProvider.getApplicationContext(), settings, t, { installed }, { "1.3.0" }, { now })

    @Test fun newerVersionIsOffered() = runBlocking {
        val s = svc(FakeTransport(feedJson(7, "1.4.0"))); s.check()
        val st = s.state.value as UpdateState.Available
        assertEquals("1.4.0", st.info.versionName); assertEquals(listOf("تحسينات", "إصلاحات"), st.info.notes)
    }
    @Test fun sameOrOlderVersionIsUpToDate() = runBlocking {
        val s = svc(FakeTransport(feedJson(6, "1.3.0"))); s.check()
        assertEquals(UpdateState.UpToDate("1.3.0"), s.state.value)
        val s2 = svc(FakeTransport(feedJson(5, "1.2.0"))); s2.check(); assertTrue(s2.state.value is UpdateState.UpToDate)
    }
    @Test fun offlineAndBrokenFeedsGiveClearMessages() = runBlocking {
        var s = svc(FakeTransport(failWith = java.net.UnknownHostException())); s.check(); assertEquals("تعذّر الاتصال بالإنترنت", (s.state.value as UpdateState.Failed).message)
        s = svc(FakeTransport("not json")); s.check(); assertEquals("ملف التحديث غير مفهوم", (s.state.value as UpdateState.Failed).message)
        s = svc(FakeTransport(feedJson(9, "9.9", apk = "https://evil.com/a.apk"))); s.check(); assertEquals("مصدر التحديث غير مسموح", (s.state.value as UpdateState.Failed).message)
        s = svc(FakeTransport(failWith = IllegalStateException("HTTP 404"))); s.check(); assertEquals("لا يوجد ملف تحديث منشور بعد", (s.state.value as UpdateState.Failed).message)
    }
    @Test fun feedIsFetchedFromTheOneFixedUrlAndNothingElse() = runBlocking {
        val t = FakeTransport(feedJson(7, "1.4.0")); svc(t).check()
        assertEquals(listOf(UpdatePolicy.FEED_URL), t.requested)
    }
    @Test fun automaticCheckRunsAtMostEveryTwelveHoursAndIsSilent() = runBlocking {
        val t = FakeTransport(feedJson(7, "1.4.0")); val s = svc(t)
        s.autoCheckIfDue(); assertEquals(1, t.requested.size)
        now += 3_600_000; s.autoCheckIfDue(); assertEquals(1, t.requested.size)         // 1 h later: not due
        now += 12 * 3_600_000L; s.autoCheckIfDue(); assertEquals(2, t.requested.size)    // due again
        val off = svc(FakeTransport(failWith = java.net.UnknownHostException())); now += 13 * 3_600_000L
        off.autoCheckIfDue(); assertTrue("an update found before is still offered while offline, a failed silent check shows no error", off.state.value is UpdateState.Available)
        val fresh = UpdateService(ApplicationProvider.getApplicationContext(), null, FakeTransport(failWith = java.net.UnknownHostException()), { 6 }, { "1.3.0" }, { now })
        fresh.autoCheckIfDue(); assertEquals("nothing known and offline: stays quiet", UpdateState.Idle, fresh.state.value)
    }
    @Test fun aTamperedDownloadIsRejectedAndDeleted() = runBlocking {
        val info = UpdateInfo(7, "1.4.0", "masroofi-1.4.0.apk", "c".repeat(64))
        val t = FakeTransport(apk = "not the real apk".toByteArray()); val s = svc(t); s.update(info)
        val f = s.state.value as UpdateState.Failed
        assertTrue(f.message, f.message.contains("لا يطابق بصمة"))
        assertEquals(listOf(UpdatePolicy.resolveApk(info)), t.requested)
    }
    @Test fun aMatchingHashButNotAnApkIsRejected() = runBlocking {
        val bytes = "garbage".toByteArray()
        val sha = java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val s = svc(FakeTransport(apk = bytes)); s.update(UpdateInfo(7, "1.4.0", "masroofi-1.4.0.apk", sha))
        assertEquals("ملف التحديث تالف", (s.state.value as UpdateState.Failed).message)
    }
    @Test fun installerResultsAreExplained() {
        val s = svc(FakeTransport())
        s.onInstallResult(android.content.pm.PackageInstaller.STATUS_FAILURE_CONFLICT, null)
        assertTrue((s.state.value as UpdateState.Failed).message.contains("لا تحذف التطبيق"))
        s.onInstallResult(android.content.pm.PackageInstaller.STATUS_FAILURE_STORAGE, null)
        assertTrue((s.state.value as UpdateState.Failed).message.contains("مساحة"))
        s.onInstallResult(android.content.pm.PackageInstaller.STATUS_SUCCESS, null); assertEquals(UpdateState.Idle, s.state.value)
    }

    @Test fun anOfferedUpdateSurvivesAppRestartWithoutAskingTheNetwork() = runBlocking {
        svc(FakeTransport(feedJson(7, "1.4.0"))).autoCheckIfDue()
        val t = FakeTransport(); val again = svc(t); again.autoCheckIfDue()          // new process, within the 12 h window
        assertTrue(again.state.value is UpdateState.Available); assertTrue(t.requested.isEmpty())
        val installedNow = svc(t, installed = 7); installedNow.autoCheckIfDue()      // after updating, the stale offer disappears
        assertEquals(UpdateState.Idle, installedNow.state.value)
    }
    @Test fun twoTapsStartOnlyOneDownload() = runBlocking {
        val info = UpdateInfo(7, "1.4.0", "masroofi-1.4.0.apk", "c".repeat(64))
        val t = FakeTransport(apk = "x".toByteArray(), downloadDelayMs = 300); val s = svc(t)
        val a = async { s.update(info) }; val b = async { s.update(info) }
        a.await(); b.await()
        assertEquals(1, t.requested.count { it.endsWith("masroofi-1.4.0.apk") })
    }
}

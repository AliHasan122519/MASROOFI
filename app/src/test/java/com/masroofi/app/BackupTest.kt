package com.masroofi.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.masroofi.app.backup.BackupCrypto
import com.masroofi.app.backup.BackupService
import com.masroofi.app.backup.BadBackupException
import com.masroofi.app.data.db.AppDatabase
import com.masroofi.app.data.db.UserEntity
import com.masroofi.app.data.repo.LedgerRepository
import com.masroofi.app.data.repo.NewAccount
import com.masroofi.app.domain.model.AccountType
import com.masroofi.app.domain.model.IncomeKind
import com.masroofi.app.domain.model.TxDirection
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class BackupTest {
    private val pass = "correct horse".toCharArray()

    @Test fun cryptoRoundTripAndTamperDetection() {
        val plain = ByteArray(5000) { (it * 31).toByte() }
        val blob = BackupCrypto.encrypt(pass, plain, iterations = 20_000)
        assertArrayEquals(plain, BackupCrypto.decrypt(pass, blob))
        // wrong passphrase
        assertThrows(BadBackupException::class.java) { BackupCrypto.decrypt("wrong pass phrase".toCharArray(), blob) }
        // flipped ciphertext bit, flipped header (salt) bit, truncation, bad magic
        assertThrows(BadBackupException::class.java) { BackupCrypto.decrypt(pass, blob.clone().also { it[it.size - 20] = (it[it.size - 20].toInt() xor 1).toByte() }) }
        assertThrows(BadBackupException::class.java) { BackupCrypto.decrypt(pass, blob.clone().also { it[20] = (it[20].toInt() xor 1).toByte() }) }
        assertThrows(BadBackupException::class.java) { BackupCrypto.decrypt(pass, blob.copyOf(blob.size - 3)) }
        assertThrows(BadBackupException::class.java) { BackupCrypto.decrypt(pass, "not a backup file at all, definitely".toByteArray()) }
        // two encryptions of the same data differ (random salt/iv)
        assertFalse(blob.contentEquals(BackupCrypto.encrypt(pass, plain, iterations = 20_000)))
        assertThrows(IllegalArgumentException::class.java) { BackupCrypto.encrypt("short".toCharArray(), plain) }
    }

    /** File-backed database: data survives closing and reopening (process restart), and a full backup→wipe→restore round trip is exact. */
    @Test fun fileDatabasePersistsAndBackupRestoreIsExact() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        ctx.getDatabasePath(AppDatabase.NAME).delete()
        var db = AppDatabase.create(ctx)
        var ledger = LedgerRepository(db)
        val uid = db.users().insert(UserEntity(displayName = "اختبار", createdAt = 1))
        val acc = ledger.createAccount(uid, NewAccount("alrajhi", "الراجحي", "راتب", AccountType.DEBIT_CARD, "1234", 1_000_000))
        ledger.addManual(acc, TxDirection.CREDIT, 250_000, 1_000, "راتب", null, null, null, IncomeKind.SALARY)
        ledger.addManual(acc, TxDirection.DEBIT, 12_345, 2_000, "بقالة", "بنده", null, null)
        val expected = 1_000_000L + 250_000 - 12_345

        // 1) restart persistence
        db.close()
        db = AppDatabase.create(ctx); ledger = LedgerRepository(db)
        assertEquals(expected, db.accounts().get(acc)!!.currentBalance)
        assertEquals(2, db.transactions().count())
        assertTrue(ledger.verifyIntegrity().isEmpty())

        // 2) backup
        val svc = BackupService(ctx, db)
        val out = ByteArrayOutputStream(); svc.export(out, pass)
        val blob = out.toByteArray()
        assertTrue(blob.size > 4096)

        // 3) damage the live data
        db.transactions().all().forEach { _ -> }
        db.accounts().update(db.accounts().get(acc)!!.copy(currentBalance = 1))
        assertEquals(1L, db.accounts().get(acc)!!.currentBalance)

        // wrong passphrase never touches anything
        try { svc.prepareRestore(ByteArrayInputStream(blob), "wrong wrong".toCharArray()); fail() } catch (_: BadBackupException) {}
        assertEquals(1L, db.accounts().get(acc)!!.currentBalance)

        // 4) restore
        val (file, v) = svc.prepareRestore(ByteArrayInputStream(blob), pass)
        assertEquals(1, v.accounts); assertEquals(2, v.transactions)
        svc.commitRestore(file)
        val restored = AppDatabase.create(ctx)
        assertEquals(expected, restored.accounts().get(acc)!!.currentBalance)
        assertEquals(2, restored.transactions().count())
        assertTrue(LedgerRepository(restored).verifyIntegrity().isEmpty())
        restored.close()
    }

    @Test fun restoreRejectsNonDatabaseContent() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val db = AppDatabase.create(ctx)
        val svc = BackupService(ctx, db)
        val fake = BackupCrypto.encrypt(pass, ByteArray(2000) { 7 }, iterations = 20_000)
        try { svc.prepareRestore(ByteArrayInputStream(fake), pass); fail("should reject") } catch (e: BadBackupException) { assertTrue(e.message!!.contains("قاعدة بيانات")) }
        assertTrue(ctx.cacheDir.listFiles().orEmpty().none { it.name.startsWith("restore-") })   // temp file cleaned up
        db.close()
    }
}

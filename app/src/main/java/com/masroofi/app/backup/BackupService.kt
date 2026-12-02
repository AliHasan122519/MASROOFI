package com.masroofi.app.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.masroofi.app.data.db.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/**
 * Full-database encrypted backup. The SQLite file is checkpointed (WAL merged) and encrypted with a user passphrase.
 * Restore validates the decrypted file (SQLite header, integrity_check, schema version, required tables) before
 * touching the live database, and swaps the file only while Room is closed; the app then restarts.
 *
 * Limits (documented to the user): raw bank-notification texts are encrypted with a device-bound Keystore key, so after
 * restoring on another device they cannot be decrypted (the parsed transactions and balances are unaffected).
 * The PIN and biometric settings are intentionally not part of the backup.
 */
class BackupService(private val context: Context, private val db: AppDatabase) {
    private val dbFile: File get() = context.getDatabasePath(AppDatabase.NAME)

    suspend fun export(out: OutputStream, passphrase: CharArray): Int = withContext(Dispatchers.IO) {
        db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
        val plain = dbFile.readBytes()
        val blob = BackupCrypto.encrypt(passphrase, plain)
        out.write(blob); out.flush()
        blob.size
    }

    data class Validation(val accounts: Int, val transactions: Int)

    /** Decrypts and validates; returns the temp file ready to be swapped in. */
    suspend fun prepareRestore(input: InputStream, passphrase: CharArray): Pair<File, Validation> = withContext(Dispatchers.IO) {
        val blob = input.readBytes()
        if (blob.size > 512L * 1024 * 1024) throw BadBackupException("الملف كبير جداً")
        val plain = BackupCrypto.decrypt(passphrase, blob)
        val tmp = File(context.cacheDir, "restore-${System.nanoTime()}.db")
        tmp.writeBytes(plain)
        try {
            if (plain.size < 100 || String(plain.copyOf(15), Charsets.US_ASCII) != "SQLite format 3") throw BadBackupException("محتوى النسخة ليس قاعدة بيانات صالحة")
            val v = SQLiteDatabase.openDatabase(tmp.path, null, SQLiteDatabase.OPEN_READONLY)
            try {
                if (v.version != DB_VERSION) throw BadBackupException("النسخة من إصدار قاعدة بيانات مختلف (${v.version}) ولا يمكن استعادتها في هذا الإصدار")
                v.rawQuery("PRAGMA integrity_check", null).use { c -> if (!c.moveToFirst() || c.getString(0) != "ok") throw BadBackupException("فشل فحص سلامة قاعدة البيانات") }
                val names = v.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { c -> buildSet { while (c.moveToNext()) add(c.getString(0)) } }
                val required = listOf("accounts", "transactions", "balance_history", "users")
                if (!names.containsAll(required)) throw BadBackupException("بنية قاعدة البيانات ناقصة")
                val a = v.rawQuery("SELECT COUNT(*) FROM accounts", null).use { it.moveToFirst(); it.getInt(0) }
                val t = v.rawQuery("SELECT COUNT(*) FROM transactions", null).use { it.moveToFirst(); it.getInt(0) }
                tmp to Validation(a, t)
            } finally { v.close() }
        } catch (e: Throwable) { tmp.delete(); throw e }
    }

    /** Closes Room, replaces the database file, removes WAL/SHM. The caller must restart the process afterwards. */
    fun commitRestore(prepared: File) {
        val safety = File(context.cacheDir, "pre-restore.db")
        db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
        db.close()
        runCatching { dbFile.copyTo(safety, overwrite = true) }
        File(dbFile.path + "-wal").delete(); File(dbFile.path + "-shm").delete()
        prepared.copyTo(dbFile, overwrite = true)
        prepared.delete()
    }

    companion object { const val DB_VERSION = 1 }
}

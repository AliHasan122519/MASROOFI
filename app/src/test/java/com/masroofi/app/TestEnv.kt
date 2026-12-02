package com.masroofi.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.masroofi.app.data.db.AppDatabase
import com.masroofi.app.data.db.UserEntity
import com.masroofi.app.data.repo.*
import com.masroofi.app.domain.model.AccountType
import com.masroofi.app.domain.parser.RawMessage
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.concurrent.atomic.AtomicLong

/** In-memory (or file-backed) Room database + the real repositories; only the clock is fake. */
class TestEnv(val db: AppDatabase) {
    val now = AtomicLong(1_750_000_000_000L)
    val clock: () -> Long = { now.get() }
    val settings = SettingsRepository(db)
    val ledger = LedgerRepository(db, clock)
    val classifier = CategoryClassifier(db)
    val templates = TemplateRepository(db)
    val budget = BudgetService(db, settings, clock)
    val alerts = AlertCenter(db, settings, null, clock, budget)
    val ingestor = NotificationIngestor(db, ledger, templates, NoopCipher, classifier, alerts, settings, clock)
    val reconciliation = ReconciliationService(db, ledger, clock)
    val reports = ReportsRepository(db, clock)
    var userId = 0L
    private var seq = 0

    fun init() = runBlocking {
        classifier.seedDefaults()
        File("src/main/assets/bank_templates").listFiles()!!.forEach { templates.seed(it.readText()) }
        userId = db.users().insert(UserEntity(displayName = "اختبار", createdAt = now.get()))
    }

    fun account(bank: String = "alrajhi", bankName: String = "مصرف الراجحي", name: String = "الراجحي", last4: String = "1234", opening: Long = 500_000, type: AccountType = AccountType.DEBIT_CARD, cards: List<String> = emptyList()) = runBlocking {
        ledger.createAccount(userId, NewAccount(bank, bankName, name, type, last4, opening, cardLast4s = cards, createdAt = now.get()))
    }

    fun balance(id: Long) = runBlocking { db.accounts().get(id)!!.currentBalance }

    /** [sender] doubles as the SMS sender (title) so bank detection works; every call gets a fresh notification key unless given. */
    fun notify(body: String, sender: String = "AlRajhiBank", key: String? = "k${++seq}", pkg: String = "com.google.android.apps.messaging", advanceMs: Long = 60_000) = runBlocking {
        now.addAndGet(advanceMs)
        ingestor.ingest(RawMessage(pkg, sender, body, now.get(), key))
    }

    companion object {
        fun inMemory(): TestEnv {
            val ctx = ApplicationProvider.getApplicationContext<Context>()
            val db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).allowMainThreadQueries().build()
            return TestEnv(db).also { it.init() }
        }
    }
}

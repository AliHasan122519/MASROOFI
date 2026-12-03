package com.masroofi.app

import android.app.Application
import android.content.Context
import com.masroofi.app.data.db.AppDatabase
import com.masroofi.app.data.repo.*
import com.masroofi.app.platform.AndroidSystemNotifier
import com.masroofi.app.security.KeystoreCipher
import com.masroofi.app.security.PinManager
import com.masroofi.app.work.Scheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Manual dependency container (no DI framework: fewer moving parts, trivially testable). */
class AppContainer(val context: Context, val db: AppDatabase = AppDatabase.create(context), val cipher: PayloadCipher = KeystoreCipher()) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val pin = PinManager(context)
    val settings = SettingsRepository(db)
    val ledger = LedgerRepository(db)
    val classifier = CategoryClassifier(db)
    val templates = TemplateRepository(db)
    private val notifier = AndroidSystemNotifier(context)
    val budget = BudgetService(db, settings)
    val alerts = AlertCenter(db, settings, notifier, budget = budget)
    val ingestor = NotificationIngestor(db, ledger, templates, cipher, classifier, alerts, settings)
    var history = com.masroofi.app.data.repo.HistoryImporter(db, ledger, templates, ingestor, settings, com.masroofi.app.data.repo.AndroidSmsSource(context))
    val reconciliation = ReconciliationService(db, ledger)
    val reports = ReportsRepository(db)
    val reportBuilder = com.masroofi.app.export.ReportBuilder(db, reports)
    val exporter = com.masroofi.app.export.Exporter(context)
    val backup = com.masroofi.app.backup.BackupService(context, db)
    /** replaceable in tests (fake transport) */
    var updates = com.masroofi.app.update.UpdateService(context, settings)

    suspend fun initialize() {
        classifier.seedDefaults()
        runCatching { classifier.recheckOther() }          // another round of checks for everything waiting in «أخرى»
        templates.seedFromAssets(context)
        ingestor.processUnprocessed()
    }
}

class MasroofiApp : Application() {
    /** true only while this process has been unlocked by the person; a restarted process always starts locked */
    @Volatile var sessionUnlocked = false
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.scope.launch { runCatching { container.initialize() } }   // a bad seed file must never crash the launch
        Scheduler.cancelLegacyPeriodic(this)
        // the plaintext safety copy written before a restore is only needed briefly
        runCatching { java.io.File(cacheDir, "pre-restore.db").takeIf { it.exists() && System.currentTimeMillis() - it.lastModified() > 24 * 3_600_000L }?.delete() }
    }
}

val Context.container: AppContainer get() = (applicationContext as MasroofiApp).container

package com.masroofi.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.masroofi.app.AppContainer
import com.masroofi.app.MasroofiApp
import com.masroofi.app.core.Periods
import com.masroofi.app.data.db.*
import com.masroofi.app.data.repo.*
import com.masroofi.app.domain.model.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class TxFilter(
    val query: String = "", val from: Long? = null, val to: Long? = null, val minAmount: Long? = null, val maxAmount: Long? = null,
    val bankCode: String? = null, val accountId: Long? = null, val kind: TxKind? = null, val categoryId: Long? = null,
    val status: TxStatus? = null, val direction: TxDirection? = null, val treatment: Treatment? = null,
    /** only purchases the app could not categorise */
    val uncategorized: Boolean = false,
    /** exclude pending / rejected / reversed rows (what reports count) */
    val countedOnly: Boolean = false
) {
    val active get() = this != TxFilter()
}

/** Atomic start-up snapshot; the flow stays null until user, settings and accounts have all been read once (prevents onboarding flashes). */
data class Boot(val user: UserEntity?, val settings: Map<String, String>, val accounts: List<AccountEntity>)

@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModel @JvmOverloads constructor(app: Application, container: AppContainer? = null) : AndroidViewModel(app) {
    val c: AppContainer = container ?: (app as MasroofiApp).container
    private val db get() = c.db

    val boot: StateFlow<Boot?> = combine(db.users().observeUser(), c.settings.all, db.accounts().observeActive()) { u, st, a -> Boot(u, st, a) }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val user = db.users().observeUser().stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val settings = c.settings.all.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())
    val accounts = db.accounts().observeActive().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val categories = db.categories().observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val uncategorized = db.transactions().observeUncategorized().stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val uncategorizedCount = db.transactions().observeUncategorizedCount().stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    val reviewCount = db.captures().observeReviewCount().stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    val unread = db.misc().observeUnread().stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    val notifications = db.misc().observeNotifications(200).stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val templates = db.misc().observeTemplates().stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val recentTx = db.transactions().observeRecent(300).stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val reconciliations = db.misc().observeReconciliations().stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    // ---- simple home: the automatic monthly plan (a limit per category, spent vs remaining)
    /** This month's range; re-evaluated hourly so the plan rolls over at month end while the app is open. */
    private val month = flow { while (true) { emit(Periods.month(System.currentTimeMillis())); kotlinx.coroutines.delay(3_600_000L) } }.distinctUntilChanged()
    private val planInputs = combine(c.settings.all, db.accounts().observeActive(), db.planning().observeBudgets(), db.categories().observeAll()) { _, _, _, _ -> }
    /** Month spending totals (also when no plan exists yet). Only active while the screen is visible, so it costs no battery in the background. */
    val monthSummary: StateFlow<PeriodSummary?> = month.flatMapLatest { r -> db.transactions().observeLite(r.from, r.to).map { c.reports.summary(r) }.flowOn(kotlinx.coroutines.Dispatchers.Default) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val plan: StateFlow<com.masroofi.app.domain.budget.BudgetPlanner.Plan?> = month.flatMapLatest { r ->
        combine(db.transactions().observeLite(r.from, r.to), planInputs) { _, _ -> }.mapLatest { runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { c.budget.compute() } }.getOrNull() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    /** Spending per party and the income for a period (month or year), for the one page: no limits, only what happened. */
    fun partyTotals(r: Periods.Range) = db.transactions().observePartyTotals(r.from, r.to)
    fun incomeSum(r: Periods.Range) = db.transactions().observeSum(com.masroofi.app.domain.model.Treatment.INCOME, r.from, r.to)
    /** The one-page view: money split from what is actually on the cards. */
    val simplePlan: StateFlow<com.masroofi.app.domain.budget.BudgetPlanner.Plan?> = month.flatMapLatest { r ->
        combine(db.transactions().observeLite(r.from, r.to), planInputs) { _, _ -> }.mapLatest { runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { c.budget.compute(fromBalance = true) } }.getOrNull() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    fun monthRange() = Periods.month(System.currentTimeMillis())

    fun setMonthlyAmount(accountId: Long, amount: Long) = launch { c.budget.setMonthlyAmount(accountId, amount); c.alerts.checkBudgets(null) }
    fun setCategoryLimit(categoryId: Long, limit: Long?) = launch { c.budget.setLimit(categoryId, limit) }
    fun setSavingPct(p: Int) = launch { c.settings.put(SettingKeys.SAVING_PCT, com.masroofi.app.domain.budget.BudgetPlanner.clampSaving(p).toString()) }

    private fun launch(block: suspend () -> Unit) = viewModelScope.launch { runCatching { block() }.onFailure { _error.value = it.message ?: "حدث خطأ" } }
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error
    fun clearError() { _error.value = null }

    // ---------------------------------------------------------------- filter
    private val _filter = MutableStateFlow(TxFilter())
    val filter: StateFlow<TxFilter> = _filter
    fun setFilter(f: TxFilter) { _filter.value = f }
    val filtered: StateFlow<List<TransactionEntity>> = _filter.flatMapLatest { f -> db.transactions().observeFiltered(buildQuery(f)) }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private fun buildQuery(f: TxFilter): androidx.sqlite.db.SupportSQLiteQuery {
        val where = mutableListOf<String>(); val args = mutableListOf<Any>()
        if (f.query.isNotBlank()) { where += "(title LIKE ? OR merchant LIKE ? OR note LIKE ? OR referenceNo LIKE ?)"; repeat(4) { args += "%${f.query.trim()}%" } }
        f.from?.let { where += "occurredAt >= ?"; args += it }
        f.to?.let { where += "occurredAt <= ?"; args += it }
        f.minAmount?.let { where += "amount >= ?"; args += it }
        f.maxAmount?.let { where += "amount <= ?"; args += it }
        f.accountId?.let { where += "accountId = ?"; args += it }
        f.bankCode?.let { where += "accountId IN (SELECT id FROM accounts WHERE bankCode = ?)"; args += it }
        f.kind?.let { where += "kind = ?"; args += it.name }
        f.categoryId?.let { where += "categoryId = ?"; args += it }
        f.status?.let { where += "status = ?"; args += it.name }
        f.direction?.let { where += "direction = ?"; args += it.name }
        f.treatment?.let { where += "treatment = ?"; args += it.name }
        if (f.uncategorized) where += "($UNFILED AND treatment = 'EXPENSE')"
        if (f.countedOnly || f.uncategorized) where += "(status = 'POSTED' AND reversedById IS NULL AND kind != 'REVERSAL')"
        val sql = "SELECT * FROM transactions" + (if (where.isEmpty()) "" else " WHERE " + where.joinToString(" AND ")) + " ORDER BY occurredAt DESC, id DESC LIMIT 1000"
        return androidx.sqlite.db.SimpleSQLiteQuery(sql, args.toTypedArray())
    }

    // ---------------------------------------------------------------- onboarding / profile
    fun createProfile(name: String, email: String?, onDone: () -> Unit) = launch {
        db.users().insert(UserEntity(displayName = name.trim().ifBlank { "مستخدم" }, email = email?.trim()?.ifBlank { null }, createdAt = System.currentTimeMillis()))
        onDone()
    }

    fun addAccount(a: NewAccount, balanceUnknown: Boolean = false, onDone: (Long) -> Unit = {}) = launch {
        val uid = db.users().getUser()?.id ?: db.users().insert(UserEntity(displayName = "مستخدم", createdAt = System.currentTimeMillis()))
        val id = c.ledger.createAccount(uid, a)
        if (balanceUnknown) c.settings.putBool(SettingKeys.baselinePending(id), true)
        onDone(id)
    }
    /** Reads the card's past bank messages (permission already granted by the screen). Runs in the app scope so leaving the screen cannot cut it. */
    fun importHistory(accountIds: List<Long>, onDone: (com.masroofi.app.data.repo.ImportReport?) -> Unit) {
        c.scope.launch {
            val r = runCatching {
                val all = accountIds.map { c.history.import(it) }
                com.masroofi.app.data.repo.ImportReport(all.sumOf { it.bankMessages }, all.sumOf { it.recorded }, all.sumOf { it.duplicates }, all.sumOf { it.review }, all.sumOf { it.alreadyImported }, all.any { it.balanceFromMessages })
            }.getOrNull()
            onDone(r)
        }
    }
    val update = c.updates.state
    fun checkUpdate() = launch { c.updates.check() }
    fun autoCheckUpdate() = launch { c.updates.autoCheckIfDue() }
    /** runs in the app scope: leaving the screen must not kill a download or leave a half state behind */
    fun startUpdate(info: com.masroofi.app.update.UpdateInfo) { c.scope.launch { runCatching { c.updates.update(info) } } }
    fun confirmUpdateInstall() = c.updates.showConfirm()
    fun resumeUpdateInstall() = c.updates.resumeInstall()
    fun rememberNetwork(accountId: Long, network: String) = launch { c.settings.put(SettingKeys.cardNetwork(accountId), network) }
    /** User states the real balance now (e.g. for a card whose balance was left empty). */
    fun setBalance(accountId: Long, balance: Long) = launch {
        c.ledger.adoptBaseline(accountId, balance)
        c.settings.putBool(SettingKeys.baselinePending(accountId), false)
    }

    fun archiveAccount(id: Long) = launch { db.accounts().get(id)?.let { db.accounts().update(it.copy(archived = true)) } }
    fun updateAccount(a: AccountEntity) = launch { db.accounts().update(a) }
    fun addCardTail(accountId: Long, last4: String) = launch { c.ledger.addCard(accountId, last4) }

    // ---------------------------------------------------------------- transactions
    fun addManual(accountId: Long, dir: TxDirection, amount: Long, at: Long, title: String, merchant: String?, categoryId: Long?, note: String?, incomeKind: IncomeKind?, onDone: () -> Unit) = launch {
        // a manual expense with no category chosen is still filed automatically when the merchant/title is a known one
        val cat = categoryId ?: if (dir == TxDirection.DEBIT) c.classifier.classify(merchant?.takeIf { it.isNotBlank() } ?: title, TxKind.MANUAL_EXPENSE) else null
        val res = c.ledger.addManual(accountId, dir, amount, at, title, merchant, cat, note, incomeKind)
        if (res is PostResult.Posted) db.accounts().get(accountId)?.let { c.alerts.onPosted(res.tx, it) }
        if (!merchant.isNullOrBlank() && categoryId != null) c.classifier.learn(merchant, categoryId)
        onDone()
    }
    fun transfer(from: Long, to: Long, amount: Long, at: Long, note: String?, onDone: () -> Unit) = launch { c.ledger.createOwnTransfer(from, to, amount, at, note); onDone() }
    fun setCategory(tx: TransactionEntity, categoryId: Long?) = launch {
        db.transactions().setCategory(tx.id, categoryId)
        if (categoryId != null) c.classifier.learn(tx.merchant, categoryId)       // «أخرى» itself is never learned
    }
    fun setNote(txId: Long, note: String) = launch { db.transactions().setNote(txId, note.ifBlank { null }) }
    fun reverse(txId: Long, reason: String?) = launch { c.ledger.reverse(txId, reason) }
    fun voidPending(txId: Long) = launch { c.ledger.voidPending(txId) }
    fun promotePending(txId: Long) = launch { c.ledger.promotePending(txId) }
    fun reclassify(txId: Long, t: Treatment) = launch { c.ledger.reclassify(txId, t) }
    fun linkTransfer(a: Long, b: Long) = launch { c.ledger.linkAsTransfer(a, b) }
    fun unlinkTransfer(linkId: Long) = launch { c.ledger.unlinkTransfer(linkId) }
    suspend fun counterparts(tx: TransactionEntity) = c.ledger.findTransferCounterpart(tx, 24 * 3600_000L)

    // ---------------------------------------------------------------- captures
    fun reviewItems(): Flow<List<CapturedNotificationEntity>> = db.captures().observeByStatus(listOf(CaptureStatus.NEEDS_REVIEW, CaptureStatus.UNCLEAR))
    fun capturesRecent(): Flow<List<CapturedNotificationEntity>> = db.captures().observeRecent(200)
    fun confirmReview(capId: Long, accountId: Long, align: Boolean) = launch { c.ingestor.confirmReview(capId, accountId, align) }
    fun dismissCapture(capId: Long) = launch { c.ingestor.dismiss(capId) }

    // ---------------------------------------------------------------- categories & budgets & planning
    fun saveCategory(id: Long?, name: String, color: Long) = launch {
        if (id == null) db.categories().insert(CategoryEntity(name = name.trim(), colorArgb = color, sortOrder = 100 + categories.value.size))
        else db.categories().get(id)?.let { db.categories().update(it.copy(name = name.trim(), colorArgb = color)) }
    }
    fun deleteCategory(id: Long) = launch {
        val cat = db.categories().get(id) ?: return@launch
        if (cat.isDefault) throw IllegalStateException("لا يمكن حذف تصنيف افتراضي")
        val other = c.classifier.otherId()
        db.categories().deleteRulesFor(id)
        if (db.categories().usageCount(id) > 0) db.categories().update(cat.copy(deleted = true)) else db.categories().hardDelete(id)
        if (other != null) db.openHelper.writableDatabase.execSQL("UPDATE transactions SET categoryId=$other WHERE categoryId=$id")
    }

    // ---------------------------------------------------------------- settings
    fun put(key: String, value: String) = launch { c.settings.put(key, value) }
    fun putBool(key: String, v: Boolean) = launch { c.settings.putBool(key, v) }
    fun setMonitored(p: Set<String>) = launch { c.settings.setMonitoredPackages(p) }
    fun markAllRead() = launch { db.misc().markAllRead() }
    fun markRead(id: Long) = launch { db.misc().markRead(id) }
    fun clearNotifications() = launch { db.misc().clearNotifications() }

    fun importTemplate(json: String, onResult: (Result<String>) -> Unit) = viewModelScope.launch { onResult(c.templates.import(json).map { "تم حفظ قالب ${it.bankName} (الإصدار ${it.version})" }) }
    fun toggleTemplate(code: String, enabled: Boolean) = launch { c.templates.setEnabled(code, enabled) }

    fun deleteEverything(onDone: () -> Unit) = launch {
        db.clearAllTables()
        c.pin.clear()
        // exports, update files and the restore safety copy hold the same data: remove them too
        runCatching { c.context.cacheDir.listFiles()?.forEach { it.deleteRecursively() } }
        c.classifier.seedDefaults(); c.templates.seedFromAssets(c.context)
        onDone()
    }

    // ---------------------------------------------------------------- reconciliation
    fun diagnose(accountId: Long, bank: Long, onResult: (Long, List<Diagnosis>) -> Unit) = launch { val (id, d) = c.reconciliation.diagnose(accountId, bank); onResult(id, d) }
    fun applyAdjustment(id: Long, note: String?, onDone: () -> Unit) = launch { c.reconciliation.applyAdjustment(id, note); onDone() }
    fun dismissReconciliation(id: Long, explained: Boolean) = launch { c.reconciliation.dismiss(id, explained, null) }
    suspend fun integrity() = c.ledger.verifyIntegrity()
}

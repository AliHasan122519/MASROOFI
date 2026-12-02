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

/** Aggregated numbers for the dashboard. All come from the database; nothing is hard-coded. */
data class HomeState(
    val total: Long = 0, val income: Long = 0, val netExpense: Long = 0, val refunds: Long = 0,
    val budgetLimit: Long? = null, val savingsTotal: Long = 0, val savingsRatePct: Int? = null,
    val daily: List<DayPoint> = emptyList(), val byCategory: List<CategoryTotal> = emptyList(),
    val recent: List<TransactionEntity> = emptyList(), val reviewCount: Int = 0, val unread: Int = 0,
    val accounts: List<AccountEntity> = emptyList(), val alerts: List<String> = emptyList()
)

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

enum class HomePeriod(val arabic: String) { WEEK("الأسبوع"), MONTH("الشهر"), YEAR("السنة") }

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
    val budgets = db.planning().observeBudgets().stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val goals = db.planning().observeGoals().stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val goalTotals = db.planning().observeSavedTotals().map { l -> l.associate { it.goalId to it.total } }.stateIn(viewModelScope, SharingStarted.Lazily, emptyMap())
    val bills = db.planning().observeBills().stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val templates = db.misc().observeTemplates().stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val recentTx = db.transactions().observeRecent(300).stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val reconciliations = db.misc().observeReconciliations().stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    // ---- simple home: spending per category for the chosen period
    private val _period = MutableStateFlow(HomePeriod.MONTH)
    val period: StateFlow<HomePeriod> = _period
    fun setPeriod(p: HomePeriod) { _period.value = p }
    fun rangeOf(p: HomePeriod, now: Long = System.currentTimeMillis()) = when (p) { HomePeriod.WEEK -> Periods.week(now); HomePeriod.MONTH -> Periods.month(now); HomePeriod.YEAR -> Periods.year(now) }
    val periodSummary: StateFlow<PeriodSummary?> = _period.flatMapLatest { p ->
        val range = rangeOf(p)
        db.transactions().observeLite(range.from, range.to).map { c.reports.summary(range) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val tick = MutableStateFlow(0)
    fun refresh() { tick.value++ }

    val home: StateFlow<HomeState> = combine(
        db.accounts().observeTotal(), db.accounts().observeSavingsTotal(), db.transactions().observeRecent(8), tick, db.accounts().observeActive()
    ) { total, sav, recent, _, accs -> arrayOf(total, sav, recent, accs) }
        .flatMapLatest { arr ->
            val total = arr[0] as Long; val sav = arr[1] as Long
            @Suppress("UNCHECKED_CAST") val recent = arr[2] as List<TransactionEntity>
            @Suppress("UNCHECKED_CAST") val accs = arr[3] as List<AccountEntity>
            val range = Periods.month(System.currentTimeMillis())
            db.transactions().observeLite(range.from, range.to).combine(db.planning().observeBudgets()) { _, budgets ->
                val s = c.reports.summary(range)
                val limit = budgets.firstOrNull { it.categoryId == null && it.period == BudgetPeriod.MONTHLY }?.limitAmount
                val alerts = mutableListOf<String>()
                if (limit != null && limit > 0) {
                    val pct = (s.netExpense * 100 / limit).toInt()
                    if (pct >= 100) alerts += "تجاوزت ميزانية الشهر ($pct%)" else if (pct >= 70) alerts += "استهلكت $pct% من ميزانية الشهر"
                }
                accs.filter { it.type != AccountType.CREDIT_CARD && it.type != AccountType.CASH && it.currentBalance < 10_000 }.forEach { alerts += "رصيد ${it.name} منخفض" }
                HomeState(total, s.income, s.netExpense, s.refunds, limit, sav, s.savingsRatePct, s.daily, s.byCategory, recent, 0, 0, accs, alerts)
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, HomeState())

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
        if (f.uncategorized) where += "(categoryId IS NULL AND treatment = 'EXPENSE')"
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
        if (categoryId != null) c.classifier.learn(tx.merchant, categoryId)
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
    fun saveBudget(categoryId: Long?, period: BudgetPeriod, limit: Long) = launch {
        val existing = db.planning().activeBudgets().firstOrNull { it.categoryId == categoryId && it.period == period }
        if (existing != null) db.planning().updateBudget(existing.copy(limitAmount = limit)) else db.planning().insertBudget(BudgetEntity(categoryId = categoryId, period = period, limitAmount = limit, createdAt = System.currentTimeMillis()))
        c.alerts.checkBudgets(null)
    }
    fun deleteBudget(id: Long) = launch { db.planning().deleteBudget(id) }

    fun saveGoal(name: String, target: Long, end: Long?) = launch { db.planning().insertGoal(SavingsGoalEntity(name = name.trim(), targetAmount = target, startDate = System.currentTimeMillis(), endDate = end, createdAt = System.currentTimeMillis())) }
    fun contribute(goalId: Long, amount: Long, note: String?) = launch {
        db.planning().insertContribution(GoalContributionEntity(goalId = goalId, amount = amount, note = note, at = System.currentTimeMillis()))
        val g = db.planning().goal(goalId) ?: return@launch
        val saved = db.planning().savedFor(goalId)
        if (saved >= g.targetAmount && g.completedAt == null) {
            db.planning().updateGoal(g.copy(completedAt = System.currentTimeMillis()))
            c.alerts.alert(NotificationType.GOAL_ACHIEVED, "حققت هدفك: ${g.name} 🎉", "وصلت إلى ${com.masroofi.app.core.Money.formatSar(g.targetAmount)}", "goal-${g.id}")
        }
    }
    fun deleteGoal(id: Long) = launch { db.planning().deleteGoal(id) }

    fun saveBill(b: BillEntity) = launch { if (b.id == 0L) db.planning().insertBill(b) else db.planning().updateBill(b) }
    fun deleteBill(id: Long) = launch { db.planning().deleteBill(id) }
    /** Pay a bill: records a real expense on the chosen account and rolls recurring bills to the next due date. */
    fun payBill(bill: BillEntity, accountId: Long?, onDone: () -> Unit) = launch {
        var txId: Long? = null
        if (accountId != null) {
            val catId = bill.categoryId ?: db.categories().all().firstOrNull { it.name == DefaultCategories.BILLS }?.id
            val r = c.ledger.addManual(accountId, TxDirection.DEBIT, bill.amount, System.currentTimeMillis(), bill.name, bill.name, catId, "سداد التزام: ${bill.kind.arabic}")
            (r as? PostResult.Posted)?.let { txId = it.tx.id; db.accounts().get(accountId)?.let { a -> c.alerts.onPosted(it.tx, a) } }
        }
        val now = System.currentTimeMillis()
        val next = when (bill.recurrence) {
            Recurrence.MONTHLY -> java.time.Instant.ofEpochMilli(bill.dueDate).atZone(Periods.ZONE).plusMonths(1).toInstant().toEpochMilli()
            Recurrence.YEARLY -> java.time.Instant.ofEpochMilli(bill.dueDate).atZone(Periods.ZONE).plusYears(1).toInstant().toEpochMilli()
            Recurrence.NONE -> bill.dueDate
        }
        db.planning().updateBill(bill.copy(dueDate = next, lastPaidAt = now, lastPaidTxId = txId, active = bill.recurrence != Recurrence.NONE))
        onDone()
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
        c.classifier.seedDefaults(); c.templates.seedFromAssets(c.context)
        onDone()
    }

    // ---------------------------------------------------------------- reconciliation
    fun diagnose(accountId: Long, bank: Long, onResult: (Long, List<Diagnosis>) -> Unit) = launch { val (id, d) = c.reconciliation.diagnose(accountId, bank); onResult(id, d) }
    fun applyAdjustment(id: Long, note: String?, onDone: () -> Unit) = launch { c.reconciliation.applyAdjustment(id, note); onDone() }
    fun dismissReconciliation(id: Long, explained: Boolean) = launch { c.reconciliation.dismiss(id, explained, null) }
    suspend fun integrity() = c.ledger.verifyIntegrity()
}

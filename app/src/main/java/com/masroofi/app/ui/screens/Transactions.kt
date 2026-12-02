package com.masroofi.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.masroofi.app.data.db.AccountEntity
import com.masroofi.app.data.db.TransactionEntity
import com.masroofi.app.domain.model.*
import com.masroofi.app.ui.AppViewModel
import com.masroofi.app.ui.Banks
import com.masroofi.app.ui.TxFilter
import com.masroofi.app.ui.components.*
import com.masroofi.app.ui.nav.Routes
import com.masroofi.app.ui.theme.Palette
import kotlinx.coroutines.launch

/** Transactions list with search + filters. [preset] fixes a base filter (used by the expenses / income screens). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionsScreen(vm: AppViewModel, nav: NavController, title: String = "العمليات", preset: TxFilter = TxFilter(), onBack: (() -> Unit)? = null) {
    LaunchedEffect(preset) { vm.setFilter(preset) }
    DisposableEffect(Unit) { onDispose { vm.setFilter(TxFilter()) } }
    val filter by vm.filter.collectAsState()
    val list by vm.filtered.collectAsState()
    val accounts by vm.accounts.collectAsState()
    val cats by vm.categories.collectAsState()
    var sheet by remember { mutableStateOf(false) }
    val now = System.currentTimeMillis()

    val quick = listOf("الكل" to TxFilter(), "المصروفات" to TxFilter(treatment = Treatment.EXPENSE), "الدخل" to TxFilter(treatment = Treatment.INCOME), "غير مصنّفة" to TxFilter(uncategorized = true), "تحويلات داخلية" to TxFilter(treatment = Treatment.TRANSFER), "معلقة" to TxFilter(status = TxStatus.PENDING))
    ScreenScaffold(title, onBack = onBack, actions = {
        IconButton(onClick = { sheet = true }) { BadgedBox(badge = { if (filter != preset) Badge() }) { Icon(Icons.Rounded.FilterList, "تصفية") } }
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            OutlinedTextField(
                filter.query, { vm.setFilter(filter.copy(query = it)) }, singleLine = true, placeholder = { Text("ابحث بالاسم أو التاجر أو المرجع") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) }, shape = MaterialTheme.shapes.medium,
                trailingIcon = { if (filter.query.isNotEmpty()) IconButton({ vm.setFilter(filter.copy(query = "")) }) { Icon(Icons.Rounded.Close, "مسح") } },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            )
            if (preset == TxFilter()) Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                ChipRow(quick.map { (l, f) -> l to (filter.treatment == f.treatment && filter.status == f.status && filter.uncategorized == f.uncategorized) }) { i -> vm.setFilter(quick[i].second.copy(query = filter.query, accountId = filter.accountId, from = filter.from, to = filter.to)) }
            }
            if (list.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (filter.active) EmptyState(Icons.Rounded.SearchOff, "لا نتائج مطابقة", "غيّر البحث أو التصفية.", "مسح التصفية", { vm.setFilter(preset) })
                    else EmptyState(Icons.Rounded.ReceiptLong, "لا توجد عمليات بعد", "سجّل مصروفاً أو دخلاً، أو فعّل قراءة إشعارات البنك من الإعدادات.", "تسجيل مصروف", { nav.navigate(Routes.ADD_EXPENSE) })
                }
            } else {
                val groups = remember(list) { list.groupBy { Periods2.day(it.occurredAt) }.toList() }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        val shown = list.filter { it.status == TxStatus.POSTED && it.reversedById == null }
                        Text("${list.size} عملية • دخل ${shown.filter { it.treatment == Treatment.INCOME }.sumOf { it.amount }.sar()} • مصروف ${shown.filter { it.treatment == Treatment.EXPENSE }.sumOf { it.amount }.sar()}".let { if (com.masroofi.app.ui.components.LocalHideBalances.current) "${list.size} عملية" else it }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    groups.forEach { (_, txs) ->
                        item(key = "h" + txs.first().id) { Text(txs.first().occurredAt.dayLabel(now), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp)) }
                        item(key = "g" + txs.first().id) {
                            SoftCard { txs.forEachIndexed { i, t -> TxRow(t, accounts.firstOrNull { it.id == t.accountId }, cats.firstOrNull { it.id == t.categoryId }, { nav.navigate(Routes.tx(t.id)) }); if (i < txs.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) } }
                        }
                    }
                }
            }
        }
    }
    if (sheet) ModalBottomSheet(onDismissRequest = { sheet = false }) { FilterSheet(filter, accounts, cats.map { it.id to it.name }, { vm.setFilter(it) }, { sheet = false }) }
}

private object Periods2 { fun day(t: Long) = com.masroofi.app.core.Periods.today(t) }

@Composable
private fun FilterSheet(f: TxFilter, accounts: List<AccountEntity>, cats: List<Pair<Long, String>>, onApply: (TxFilter) -> Unit, close: () -> Unit) {
    var cur by remember { mutableStateOf(f) }
    var min by remember { mutableStateOf(f.minAmount?.let { Money2.plain(it) } ?: "") }
    var max by remember { mutableStateOf(f.maxAmount?.let { Money2.plain(it) } ?: "") }
    Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("تصفية العمليات", style = MaterialTheme.typography.titleMedium)
        DropdownField("الحساب", listOf<AccountEntity?>(null) + accounts, accounts.firstOrNull { it.id == cur.accountId }, { it?.name ?: "كل الحسابات" }, { cur = cur.copy(accountId = it?.id) }, placeholder = "كل الحسابات")
        DropdownField("البنك", listOf<String?>(null) + Banks.list.map { it.code }, cur.bankCode, { c -> c?.let { Banks.byCode(it)?.name } ?: "كل البنوك" }, { cur = cur.copy(bankCode = it) }, placeholder = "كل البنوك")
        DropdownField("نوع العملية", listOf<TxKind?>(null) + TxKind.entries, cur.kind, { it?.arabic ?: "كل الأنواع" }, { cur = cur.copy(kind = it) }, placeholder = "كل الأنواع")
        DropdownField("التصنيف", listOf<Pair<Long, String>?>(null) + cats, cats.firstOrNull { it.first == cur.categoryId }, { it?.second ?: "كل التصنيفات" }, { cur = cur.copy(categoryId = it?.first) }, placeholder = "كل التصنيفات")
        DropdownField("الحالة", listOf<TxStatus?>(null) + TxStatus.entries, cur.status, { it?.arabic ?: "كل الحالات" }, { cur = cur.copy(status = it) }, placeholder = "كل الحالات")
        DropdownField("الاتجاه", listOf<TxDirection?>(null, TxDirection.CREDIT, TxDirection.DEBIT), cur.direction, { when (it) { TxDirection.CREDIT -> "وارد (إيداع)"; TxDirection.DEBIT -> "صادر (خصم)"; null -> "الكل" } }, { cur = cur.copy(direction = it) }, placeholder = "الكل")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { AmountField(min, { min = it }, "من مبلغ") }
            Box(Modifier.weight(1f)) { AmountField(max, { max = it }, "إلى مبلغ") }
        }
        DateField("من تاريخ", cur.from ?: System.currentTimeMillis() - 30 * 86_400_000L, { cur = cur.copy(from = com.masroofi.app.core.Periods.startOfDay(com.masroofi.app.core.Periods.today(it))) })
        DateField("إلى تاريخ", cur.to ?: System.currentTimeMillis(), { cur = cur.copy(to = com.masroofi.app.core.Periods.endOfDay(com.masroofi.app.core.Periods.today(it))) })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            OutlinedButton({ onApply(TxFilter()); close() }, Modifier.weight(1f)) { Text("مسح الكل") }
            Button({ onApply(cur.copy(minAmount = parseAmountInput(min), maxAmount = parseAmountInput(max))); close() }, Modifier.weight(1f)) { Text("تطبيق") }
        }
    }
}

private object Money2 { fun plain(h: Long) = "%d.%02d".format(h / 100, h % 100) }

// ------------------------------------------------------------------------------------------------ details

@Composable
fun TransactionDetailsScreen(vm: AppViewModel, nav: NavController, id: Long) {
    val db = vm.c.db
    val tx by remember(id) { db.transactions().observe(id) }.collectAsState(null)
    val accounts by vm.accounts.collectAsState()
    val cats by vm.categories.collectAsState()
    val t = tx
    var dialog by remember { mutableStateOf<String?>(null) }
    var showRaw by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var counterparts by remember { mutableStateOf<List<TransactionEntity>>(emptyList()) }
    var raw by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(t?.id, t?.status, t?.transferLinkId) {
        if (t != null && t.treatment != Treatment.TRANSFER && t.status == TxStatus.POSTED && t.reversedById == null) counterparts = vm.counterparts(t)
        if (t?.capturedId != null) raw = db.captures().get(t.capturedId)?.let { vm.c.ingestor.decryptedText(it) }
    }
    ScreenScaffold("تفاصيل العملية", onBack = { nav.popBackStack() }) { pad ->
        if (t == null) { Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return@ScreenScaffold }
        val acc = accounts.firstOrNull { it.id == t.accountId } ?: remember(t.accountId) { null }
        val cat = cats.firstOrNull { it.id == t.categoryId }
        val credit = t.direction == TxDirection.CREDIT
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Hero {
                Text(t.title, color = Color.White, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(4.dp))
                MoneyText(t.amount, color = Color.White, sizeSp = 32)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
                    Pill(if (credit) "إيداع" else "خصم", Palette.GoldSoft, filled = false)
                    Pill(t.status.arabic, if (t.status == TxStatus.POSTED) Palette.GoldSoft else Palette.Warn)
                    Pill(t.treatment.arabic, Palette.GoldSoft)
                    if (t.reversedById != null) Pill("معكوسة", Color(0xFFFFB4A8))
                }
            }
            SoftCard {
                LabeledText("التاريخ والوقت", t.occurredAt.dateTimeText())
                LabeledText("الحساب", acc?.let { it.name + (it.last4?.let { l -> " •••• $l" } ?: "") } ?: "—")
                LabeledText("نوع العملية (من البنك)", t.kind.arabic)
                LabeledText("المصدر", t.source.arabic)
                t.merchant?.let { LabeledText("التاجر / الجهة", it) }
                t.cardLast4?.let { LabeledText("البطاقة", "•••• $it") }
                t.referenceNo?.let { LabeledText("رقم المرجع", it) }
                if (t.status == TxStatus.POSTED) {
                    LabeledRow("الرصيد قبل") { MoneyText(t.balanceBefore, sizeSp = 14) }
                    LabeledRow("الرصيد بعد") { MoneyText(t.balanceAfter, sizeSp = 14) }
                }
                t.reportedBalance?.let { r -> LabeledRow("الرصيد المذكور في إشعار البنك") { MoneyText(r, sizeSp = 14) } }
                LabeledRow("التصنيف") { Text(cat?.name ?: "بدون تصنيف", fontWeight = androidx.compose.ui.text.font.FontWeight.Medium) }
                t.note?.let { LabeledText("ملاحظة", it) }
            }
            if (t.reversedById != null) SoftCard(onClick = { nav.navigate(Routes.tx(t.reversedById)) }) { Text("هذه العملية معكوسة. اضغط لعرض عملية العكس.", style = MaterialTheme.typography.bodyMedium) }
            if (t.reversalOfId != null) SoftCard(onClick = { nav.navigate(Routes.tx(t.reversalOfId)) }) { Text("عملية عكسية للعملية الأصلية. اضغط لعرضها.", style = MaterialTheme.typography.bodyMedium) }
            if (t.treatment == Treatment.TRANSFER && t.transferLinkId != null) SoftCard {
                Text("تحويل بين حساباتك — لا يُحتسب مصروفاً ولا دخلاً", style = MaterialTheme.typography.titleSmall)
                TextButton({ dialog = "unlink" }) { Text("فك الربط") }
            }
            if (counterparts.isNotEmpty()) SoftCard {
                Text("هل هذا تحويل بين حساباتك؟", style = MaterialTheme.typography.titleSmall)
                Text("وُجدت عملية مقابلة بنفس المبلغ في حساب آخر:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                counterparts.forEach { c -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${c.title} • ${accounts.firstOrNull { it.id == c.accountId }?.name ?: ""} • ${c.occurredAt.dateTimeText()}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    TextButton({ vm.linkTransfer(t.id, c.id) }) { Text("ربط") }
                } }
            }
            raw?.let { r ->
                SoftCard(onClick = { showRaw = !showRaw }) {
                    Row(verticalAlignment = Alignment.CenterVertically) { Text("نص إشعار البنك الأصلي", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall); Icon(if (showRaw) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null) }
                    if (showRaw) Text(r, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall)
                }
            }
            // ---- actions
            if (t.kind != TxKind.REVERSAL && t.kind != TxKind.BALANCE_ADJUSTMENT) {
                Text("إجراءات", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ dialog = "category" }, Modifier.weight(1f)) { Icon(Icons.Rounded.Category, null); Spacer(Modifier.width(6.dp)); Text("التصنيف") }
                    OutlinedButton({ dialog = "note" }, Modifier.weight(1f)) { Icon(Icons.Rounded.EditNote, null); Spacer(Modifier.width(6.dp)); Text("ملاحظة") }
                }
                if (t.status == TxStatus.POSTED) OutlinedButton({ dialog = "treatment" }, Modifier.fillMaxWidth()) { Icon(Icons.Rounded.SwapVert, null); Spacer(Modifier.width(6.dp)); Text("تغيير طريقة الاحتساب في التقارير") }
                if (t.status == TxStatus.PENDING) {
                    Button({ vm.promotePending(t.id) }, Modifier.fillMaxWidth()) { Text("تأكيد اكتمال العملية (خصمها من الرصيد)") }
                    OutlinedButton({ dialog = "void" }, Modifier.fillMaxWidth()) { Text("إلغاء العملية المعلقة") }
                }
                if (t.status == TxStatus.POSTED && t.reversedById == null) OutlinedButton({ dialog = "reverse" }, Modifier.fillMaxWidth()) { Icon(Icons.Rounded.Undo, null); Spacer(Modifier.width(6.dp)); Text("عكس العملية (تصحيح)") }
                Text("العمليات لا تُحذف: التصحيح يتم بعملية عكسية تظل مسجلة في السجل.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(24.dp))
        }
        when (dialog) {
            "reverse" -> ReasonDialog("عكس العملية", "سيُنشأ قيد عكسي يعيد الرصيد، وتبقى العملية الأصلية ظاهرة في السجل.", "عكس", { dialog = null }) { vm.reverse(t.id, it); dialog = null }
            "void" -> ConfirmDialog("إلغاء العملية المعلقة", "لن تؤثر على الرصيد. متابعة؟", "إلغاء العملية", { vm.voidPending(t.id) }, { dialog = null }, danger = true)
            "unlink" -> ConfirmDialog("فك الربط", "ستعود العمليتان للاحتساب حسب نوعهما الأصلي.", "فك الربط", { t.transferLinkId?.let { vm.unlinkTransfer(it) } }, { dialog = null })
            "category" -> {
                AlertDialog(onDismissRequest = { dialog = null }, title = { Text("اختر التصنيف") },
                    text = { Column(Modifier.verticalScroll(rememberScrollState())) { (listOf<com.masroofi.app.data.db.CategoryEntity?>(null) + cats).forEach { c ->
                        TextButton({ vm.setCategory(t, c?.id); dialog = null }, Modifier.fillMaxWidth()) { Text(c?.name ?: "بدون تصنيف", Modifier.fillMaxWidth()) } } } },
                    confirmButton = {}, dismissButton = { TextButton({ dialog = null }) { Text("إغلاق") } })
            }
            "treatment" -> {
                AlertDialog(onDismissRequest = { dialog = null }, title = { Text("احتساب العملية في التقارير") },
                    text = { Column { listOf(Treatment.EXPENSE, Treatment.INCOME, Treatment.REFUND, Treatment.NEUTRAL).forEach { tr ->
                        TextButton({ vm.reclassify(t.id, tr); dialog = null }, Modifier.fillMaxWidth()) { Text(tr.arabic, Modifier.fillMaxWidth()) } } } },
                    confirmButton = {}, dismissButton = { TextButton({ dialog = null }) { Text("إغلاق") } })
            }
            "note" -> {
                var n by remember { mutableStateOf(t.note ?: "") }
                AlertDialog(onDismissRequest = { dialog = null }, title = { Text("ملاحظة") }, text = { OutlinedTextField(n, { n = it.take(300) }, modifier = Modifier.fillMaxWidth()) },
                    confirmButton = { TextButton({ vm.setNote(t.id, n); dialog = null }) { Text("حفظ") } }, dismissButton = { TextButton({ dialog = null }) { Text("إلغاء") } })
            }
        }
    }
}

@Composable
fun ReasonDialog(title: String, text: String, confirm: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Text(text); OutlinedTextField(reason, { reason = it.take(200) }, label = { Text("السبب (اختياري)") }, modifier = Modifier.fillMaxWidth()) } },
        confirmButton = { TextButton({ onConfirm(reason.ifBlank { "تصحيح" }) }) { Text(confirm, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onDismiss) { Text("إلغاء") } })
}

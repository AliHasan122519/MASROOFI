package com.masroofi.app.ui.screens

import androidx.compose.foundation.clickable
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
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.masroofi.app.data.db.AccountEntity
import com.masroofi.app.data.repo.Diagnosis
import com.masroofi.app.domain.ledger.Reason
import com.masroofi.app.domain.model.*
import com.masroofi.app.ui.AppViewModel
import com.masroofi.app.ui.components.*
import com.masroofi.app.ui.nav.Routes
import com.masroofi.app.ui.theme.Palette

/** Add expense (DEBIT) or income (CREDIT). Both write through the same audited ledger path as bank notifications. */
@Composable
fun AddTransactionScreen(vm: AppViewModel, nav: NavController, income: Boolean) {
    val accounts by vm.accounts.collectAsState()
    val cats by vm.categories.collectAsState()
    var account by remember(accounts) { mutableStateOf(accounts.firstOrNull()) }
    var amount by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var cat by remember(cats) { mutableStateOf<com.masroofi.app.data.db.CategoryEntity?>(null) }
    var kind by remember { mutableStateOf(IncomeKind.SALARY) }
    var at by remember { mutableStateOf(System.currentTimeMillis()) }
    var note by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf(false) }
    var warnNegative by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val value = parseAmountInput(amount)
    val amountErr = if (!submitted) null else if (value == null || value <= 0) "أدخل مبلغاً أكبر من صفر" else null
    val label = if (income) "تسجيل دخل" else "تسجيل مصروف"

    fun save() {
        val acc = account ?: return
        busy = true
        val merchant = title.trim().ifBlank { null }
        vm.addManual(
            acc.id, if (income) TxDirection.CREDIT else TxDirection.DEBIT, value!!, at,
            title.trim().ifBlank { if (income) kind.arabic else (cat?.name ?: "مصروف") }, if (income) null else merchant,
            if (income) null else cat?.id, note.trim().ifBlank { null }, if (income) kind else null
        ) { nav.popBackStack() }
    }

    ScreenScaffold(label, onBack = { nav.popBackStack() }) { pad ->
        if (accounts.isEmpty()) { Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { EmptyState(Icons.Rounded.CreditCard, "أضف حساباً أولاً", "لا يمكن تسجيل عملية دون حساب أو بطاقة.", "إضافة حساب", { nav.navigate(Routes.ADD_ACCOUNT) }) }; return@ScreenScaffold }
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            DropdownField("الحساب / البطاقة", accounts, account, { it.name + (it.last4?.let { l -> " •••• $l" } ?: "") }, { account = it })
            account?.let { Text("الرصيد الحالي: ${it.currentBalance.sar()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            AmountField(amount, { amount = it }, "المبلغ", error = amountErr)
            OutlinedTextField(title, { title = it.take(60) }, label = { Text(if (income) "الوصف (اختياري)" else "التاجر / الوصف") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small)
            if (income) DropdownField("نوع الدخل", IncomeKind.entries, kind, { it.arabic }, { kind = it })
            else DropdownField("التصنيف", cats, cat, { it.name }, { cat = it }, placeholder = "تلقائي حسب التاجر")
            DateField("التاريخ", at, { at = it })
            OutlinedTextField(note, { note = it.take(300) }, label = { Text("ملاحظة (اختياري)") }, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small)
            if (income && kind == IncomeKind.REFUND) Text("المبلغ المسترد يُخصم من المصروفات ولا يُحتسب دخلاً.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(
                onClick = {
                    submitted = true
                    val acc = account
                    if (acc != null && value != null && value > 0 && !busy) {
                        if (!income && acc.type != AccountType.CREDIT_CARD && acc.currentBalance - value < 0) warnNegative = true else save()
                    }
                },
                enabled = !busy, modifier = Modifier.fillMaxWidth().height(54.dp), shape = MaterialTheme.shapes.medium
            ) { Icon(Icons.Rounded.Check, null); Spacer(Modifier.width(8.dp)); Text("حفظ") }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (warnNegative) ConfirmDialog("الرصيد غير كافٍ", "المبلغ أكبر من الرصيد المسجل لهذا الحساب وسيصبح الرصيد سالباً. إن كان رصيدك الفعلي مختلفاً فاستخدم «مطابقة الرصيد» أولاً. هل تريد المتابعة؟", "متابعة", { save() }, { warnNegative = false })
}

@Composable
fun TransferScreen(vm: AppViewModel, nav: NavController) {
    val accounts by vm.accounts.collectAsState()
    var from by remember(accounts) { mutableStateOf(accounts.firstOrNull()) }
    var to by remember(accounts) { mutableStateOf(accounts.getOrNull(1)) }
    var amount by remember { mutableStateOf("") }
    var at by remember { mutableStateOf(System.currentTimeMillis()) }
    var note by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf(false) }
    var warn by remember { mutableStateOf(false) }
    val value = parseAmountInput(amount)
    val err = if (!submitted) null else when {
        from == null || to == null -> "اختر الحسابين"
        from?.id == to?.id -> "اختر حسابين مختلفين"
        value == null || value <= 0 -> "أدخل مبلغاً أكبر من صفر"
        else -> null
    }
    fun save() { vm.transfer(from!!.id, to!!.id, value!!, at, note.trim().ifBlank { null }) { nav.popBackStack() } }
    ScreenScaffold("تحويل بين حساباتي", onBack = { nav.popBackStack() }) { pad ->
        if (accounts.size < 2) { Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { EmptyState(Icons.Rounded.SwapHoriz, "تحتاج حسابين على الأقل", "أضف حساباً آخر لتتمكن من تسجيل تحويل بينهما.", "إضافة حساب", { nav.navigate(Routes.ADD_ACCOUNT) }) }; return@ScreenScaffold }
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SoftCard { Text("التحويل بين حساباتك لا يُحتسب مصروفاً ولا دخلاً؛ يُخصم من حساب ويُضاف للآخر ويظل مرتبطاً في السجل.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            DropdownField("من حساب", accounts, from, { it.name + " (" + it.currentBalance.sar() + ")" }, { from = it })
            DropdownField("إلى حساب", accounts.filter { it.id != from?.id }, to?.takeIf { it.id != from?.id }, { it.name + " (" + it.currentBalance.sar() + ")" }, { to = it })
            AmountField(amount, { amount = it }, "المبلغ", error = err)
            DateField("التاريخ", at, { at = it })
            OutlinedTextField(note, { note = it.take(200) }, label = { Text("ملاحظة (اختياري)") }, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small)
            Button(
                onClick = {
                    submitted = true
                    if (err == null && from != null && to != null && value != null && value > 0 && from!!.id != to!!.id) {
                        if (from!!.type != AccountType.CREDIT_CARD && from!!.currentBalance < value) warn = true else save()
                    }
                }, modifier = Modifier.fillMaxWidth().height(54.dp), shape = MaterialTheme.shapes.medium
            ) { Icon(Icons.Rounded.SwapHoriz, null); Spacer(Modifier.width(8.dp)); Text("تحويل") }
        }
    }
    if (warn) ConfirmDialog("الرصيد غير كافٍ", "رصيد الحساب المحوَّل منه أقل من المبلغ وسيصبح سالباً. متابعة؟", "متابعة", { save() }, { warn = false })
}

// ------------------------------------------------------------------------------------------------ review queue

@Composable
fun ReviewScreen(vm: AppViewModel, nav: NavController) {
    val items by remember { vm.reviewItems() }.collectAsState(emptyList())
    val accounts by vm.accounts.collectAsState()
    ScreenScaffold("تحتاج مراجعة", onBack = { nav.popBackStack() }) { pad ->
        if (items.isEmpty()) { Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { EmptyState(Icons.Rounded.TaskAlt, "لا شيء للمراجعة", "كل الإشعارات المقروءة إما مؤكدة أو تم تجاهلها.") }; return@ScreenScaffold }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text("لا يُعدَّل أي رصيد قبل اعتمادك لكل عملية هنا. اختر الحساب الصحيح ثم اعتمد أو تجاهل.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(items, key = { it.id }) { cap ->
                var summary by remember(cap.id) { mutableStateOf<com.masroofi.app.data.repo.ParsedSummary?>(null) }
                LaunchedEffect(cap.id) { summary = vm.c.ingestor.parsedOf(cap) }
                val text = remember(cap.id) { vm.c.ingestor.decryptedText(cap) }
                var acc by remember(accounts, cap.accountId, summary) { mutableStateOf(accounts.firstOrNull { it.id == cap.accountId } ?: accounts.firstOrNull { a -> a.bankCode == summary?.bankCode && a.last4 != null && a.last4 == (summary?.card ?: summary?.account) } ?: accounts.singleOrNull { it.bankCode == summary?.bankCode }) }
                var show by remember { mutableStateOf(false) }
                SoftCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Pill(cap.status.arabic, if (cap.status == CaptureStatus.UNCLEAR) Palette.Expense else Palette.Warn)
                        Spacer(Modifier.weight(1f))
                        Text(cap.receivedAt.dateTimeText(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    summary?.let { s ->
                        Spacer(Modifier.height(6.dp))
                        Text(s.kind?.let { runCatching { TxKind.valueOf(it).arabic }.getOrNull() } ?: "عملية غير محددة", style = MaterialTheme.typography.titleSmall)
                        s.amount?.let { MoneyText(it, sizeSp = 20) }
                        listOfNotNull(s.merchant, s.card?.let { "بطاقة •••• $it" }, s.reference?.let { "مرجع $it" }).takeIf { it.isNotEmpty() }?.let { Text(it.joinToString(" • "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        s.balanceAfter?.let { Text("الرصيد المذكور في الإشعار: ${it.sar()}", style = MaterialTheme.typography.bodySmall) }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("سبب المراجعة:", style = MaterialTheme.typography.labelMedium)
                    cap.reasons.split(",").filter { it.isNotBlank() }.forEach { r -> Text("• " + (runCatching { Reason.valueOf(r).arabic }.getOrDefault(r)), style = MaterialTheme.typography.bodySmall, color = Palette.Warn) }
                    text?.let { Text(if (show) "إخفاء النص ▲" else "عرض نص الإشعار ▼", Modifier.padding(top = 6.dp).clickableNoRipple { show = !show }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary); if (show) Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp)) }
                    Spacer(Modifier.height(8.dp))
                    DropdownField("الحساب الذي تُسجَّل عليه", accounts, acc, { it.name + (it.last4?.let { l -> " •••• $l" } ?: "") }, { acc = it })
                    val canConfirm = acc != null && summary?.amount != null && summary?.kind != null && summary?.kind != TxKind.REVERSAL.name
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({ acc?.let { vm.confirmReview(cap.id, it.id, false) } }, Modifier.weight(1f), enabled = canConfirm) { Text("اعتماد") }
                        OutlinedButton({ vm.dismissCapture(cap.id) }, Modifier.weight(1f)) { Text("تجاهل") }
                    }
                    if (canConfirm && summary?.balanceAfter != null) TextButton({ acc?.let { vm.confirmReview(cap.id, it.id, true) } }, enabled = acc != null) { Text("اعتماد ومطابقة رصيد الحساب مع رصيد الإشعار") }
                    if (!canConfirm) Text("لا يمكن الاعتماد: ينقص المبلغ أو نوع العملية أو الحساب.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier =
    this.clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClick = onClick)

// ------------------------------------------------------------------------------------------------ reconciliation

@Composable
fun ReconcileScreen(vm: AppViewModel, nav: NavController, accountId: Long) {
    val accounts by vm.accounts.collectAsState()
    val acc = accounts.firstOrNull { it.id == accountId }
    val past by vm.reconciliations.collectAsState()
    var bankText by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<Pair<Long, List<Diagnosis>>?>(null) }
    var confirmAdjust by remember { mutableStateOf(false) }
    var submitted by remember { mutableStateOf(false) }
    val bank = parseAmountInput(bankText)
    val recon = result?.let { r -> past.firstOrNull { it.id == r.first } }
    ScreenScaffold("مطابقة الرصيد", onBack = { nav.popBackStack() }) { pad ->
        if (acc == null) { Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return@ScreenScaffold }
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SoftCard {
                Text(acc.name, style = MaterialTheme.typography.titleSmall)
                LabeledRow("رصيد التطبيق المحسوب") { MoneyText(acc.currentBalance, sizeSp = 16, forceVisible = true) }
                Text("افتح تطبيق البنك وأدخل الرصيد الفعلي كما يظهر لديك. سنشرح الفرق من بياناتك المسجلة فقط، ولن يُعدَّل شيء دون موافقتك.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            AmountField(bankText, { bankText = it; result = null }, "الرصيد الفعلي في البنك", allowNegative = acc.type == AccountType.CREDIT_CARD, error = if (submitted && bank == null) "أدخل رصيداً صحيحاً" else null)
            Button({ submitted = true; bank?.let { b -> vm.diagnose(acc.id, b) { id, d -> result = id to d } } }, Modifier.fillMaxWidth().height(52.dp), shape = MaterialTheme.shapes.medium) { Text("مقارنة وتشخيص الفرق") }
            result?.let { (rid, diags) ->
                val diff = (bank ?: 0) - acc.currentBalance
                SoftCard {
                    if (diags.firstOrNull()?.code == "MATCH") { Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Rounded.CheckCircle, null, tint = Palette.Income); Spacer(Modifier.width(8.dp)); Text(diags.first().text, style = MaterialTheme.typography.titleSmall) } }
                    else {
                        LabeledRow("الفرق (البنك − التطبيق)") { MoneyText(diff, sizeSp = 16, color = if (diff > 0) Palette.Income else Palette.Expense, forceVisible = true) }
                        Text("الأسباب المحتملة (من بياناتك):", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
                        diags.forEach { d ->
                            Column(Modifier.padding(vertical = 4.dp)) {
                                Text("• " + d.text, style = MaterialTheme.typography.bodyMedium)
                                Row { d.txIds.forEach { id -> TextButton({ nav.navigate(Routes.tx(id)) }) { Text("عرض العملية") } }; if (d.capturedIds.isNotEmpty()) TextButton({ nav.navigate(Routes.REVIEW) }) { Text("فتح المراجعة") } }
                            }
                        }
                    }
                }
                if (diags.firstOrNull()?.code != "MATCH") {
                    SoftCard {
                        Text("إن لم تجد تفسيراً: يمكنك تسجيل «تسوية رصيد» موثقة تُظهر الفرق بوضوح في السجل. لا تُحتسب مصروفاً ولا دخلاً.", style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                            Button({ confirmAdjust = true }, Modifier.weight(1f)) { Text("تسوية الرصيد") }
                            OutlinedButton({ vm.dismissReconciliation(rid, true); result = null }, Modifier.weight(1f)) { Text("تم تفسير الفرق") }
                        }
                    }
                }
            }
            val mine = past.filter { it.accountId == acc.id && it.resolution != ReconcileResolution.OPEN }
            if (mine.isNotEmpty()) {
                SectionTitle("سجل المطابقات")
                SoftCard { mine.take(10).forEachIndexed { i, r -> Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(r.createdAt.dateTimeText(), style = MaterialTheme.typography.bodySmall); Text(when (r.resolution) { ReconcileResolution.ADJUSTED -> "تمت التسوية"; ReconcileResolution.EXPLAINED -> "تم تفسير الفرق"; ReconcileResolution.DISMISSED -> "تم التجاهل"; else -> "مفتوحة" }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    MoneyText(r.difference, sizeSp = 13, color = if (r.difference >= 0) Palette.Income else Palette.Expense)
                }; if (i < mine.take(10).lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) } }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (confirmAdjust && result != null) ConfirmDialog("تأكيد تسوية الرصيد", "سيصبح رصيد «${acc?.name}» ${bank?.sar() ?: ""} ويُسجل قيد تسوية بالفرق في السجل. هل تريد المتابعة؟", "تسوية", { vm.applyAdjustment(result!!.first, null) { result = null; bankText = "" } }, { confirmAdjust = false })
}

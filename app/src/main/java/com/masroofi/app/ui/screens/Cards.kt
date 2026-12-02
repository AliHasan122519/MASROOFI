package com.masroofi.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import com.masroofi.app.data.repo.NewAccount
import com.masroofi.app.domain.model.*
import com.masroofi.app.ui.AppViewModel
import com.masroofi.app.ui.Banks
import com.masroofi.app.ui.components.*
import com.masroofi.app.ui.nav.Routes
import com.masroofi.app.ui.theme.Palette

@Composable
fun CardsScreen(vm: AppViewModel, nav: NavController) {
    val accounts by vm.accounts.collectAsState()
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { TopAppBar(title = { Text("بطاقاتي وحساباتي", style = MaterialTheme.typography.titleLarge) }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)) },
        floatingActionButton = { ExtendedFloatingActionButton(onClick = { nav.navigate(Routes.ADD_ACCOUNT) }, icon = { Icon(Icons.Rounded.Add, null) }, text = { Text("إضافة") }, containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) }
    ) { pad ->
        if (accounts.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) {
                EmptyState(Icons.Rounded.CreditCard, "لا توجد بطاقات أو حسابات", "أضف أول بطاقة أو حساب وحدد رصيدك الافتتاحي ليبدأ التتبع من رصيد صحيح.", "إضافة بطاقة أو حساب", { nav.navigate(Routes.ADD_ACCOUNT) })
            }
        } else LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                SoftCard {
                    Text("الإجمالي المحسوب", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    MoneyText(accounts.filter { it.includeInTotal }.sumOf { it.currentBalance }, sizeSp = 26)
                    Text("${accounts.size} حساب وبطاقة • الأرصدة محسوبة من العمليات المسجلة", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(accounts, key = { it.id }) { a -> AccountCard(a, Modifier.fillMaxWidth()) { nav.navigate(Routes.account(a.id)) } }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddAccountScreen(vm: AppViewModel, nav: NavController, firstRun: Boolean = false, onDone: () -> Unit = {}, onSkip: (() -> Unit)? = null) {
    var bank by remember { mutableStateOf(Banks.list.first()) }
    var type by remember { mutableStateOf(AccountType.DEBIT_CARD) }
    var name by remember { mutableStateOf("") }
    var last4 by remember { mutableStateOf("") }
    var balance by remember { mutableStateOf("") }
    var limit by remember { mutableStateOf("") }
    var color by remember { mutableStateOf(bank.colorArgb) }
    var include by remember { mutableStateOf(true) }
    var savings by remember { mutableStateOf(false) }
    var submitted by remember { mutableStateOf(false) }

    val isCash = type == AccountType.CASH
    val opening = parseAmountInput(balance)
    val balErr = if (!submitted) null else when {
        opening == null -> "أدخل الرصيد الحالي (يمكن أن يكون صفراً)"
        opening < 0 && type != AccountType.CREDIT_CARD -> "الرصيد لا يكون سالباً لهذا النوع"
        else -> null
    }
    val last4Err = if (last4.isNotEmpty() && last4.length != 4) "أربعة أرقام بالضبط" else null
    val nameOk = name.isNotBlank()

    ScreenScaffold("إضافة بطاقة / حساب", onBack = if (firstRun) null else ({ nav.popBackStack() })) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (firstRun) SoftCard {
                Text("خطوة أخيرة: أضف أول حساب أو بطاقة", style = MaterialTheme.typography.titleSmall)
                Text("الرصيد الافتتاحي هو نقطة البداية؛ بعدها يتحدث الرصيد تلقائياً مع كل عملية مؤكدة. لا نطلب رقم البطاقة الكامل ولا أي كلمة مرور بنكية.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            DropdownField("البنك / الجهة", Banks.list, bank, { it.name }, { bank = it; color = it.colorArgb; if (it.code == "cash") type = AccountType.CASH })
            DropdownField("نوع الحساب", AccountType.entries, type, { it.arabic }, { type = it; savings = it == AccountType.SAVINGS })
            OutlinedTextField(name, { name = it.take(40) }, label = { Text("اسم يظهر لك (مثال: راتب الراجحي)") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small, isError = submitted && !nameOk, supportingText = { if (submitted && !nameOk) Text("الاسم مطلوب") })
            if (!isCash) OutlinedTextField(
                last4, { last4 = it.filter { c -> c.isDigit() }.take(4) }, label = { Text("آخر 4 أرقام من البطاقة/الحساب (اختياري)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small,
                isError = last4Err != null, supportingText = { Text(last4Err ?: "تُستخدم لمطابقة إشعارات البنك فقط. لا تُدخل الرقم كاملاً.") }
            )
            AmountField(balance, { balance = it }, if (type == AccountType.CREDIT_CARD) "الرصيد الحالي للبطاقة (سالب = مبلغ مستحق عليك)" else "الرصيد الافتتاحي (رصيدك الآن)", allowNegative = type == AccountType.CREDIT_CARD, error = balErr)
            if (type == AccountType.CREDIT_CARD) AmountField(limit, { limit = it }, "الحد الائتماني (اختياري)")
            Text("اللون", style = MaterialTheme.typography.labelLarge)
            ColorPicker(color) { color = it }
            SwitchRow("احتسابه ضمن إجمالي أموالي", checked = include, onChange = { include = it })
            SwitchRow("حساب ادخار", "تظهر أرصدته في «إجمالي المدخرات»", checked = savings, onChange = { savings = it })
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = {
                    submitted = true
                    if (nameOk && opening != null && last4Err == null && balErr == null && !(opening < 0 && type != AccountType.CREDIT_CARD)) {
                        vm.addAccount(
                            NewAccount(
                                bankCode = bank.code, bankName = bank.name, name = name.trim(), type = type, last4 = last4.takeIf { it.length == 4 }, openingBalance = opening,
                                colorArgb = color, includeInTotal = include, isSavings = savings || type == AccountType.SAVINGS,
                                creditLimit = if (type == AccountType.CREDIT_CARD) parseAmountInput(limit) else null,
                                cardLast4s = listOfNotNull(last4.takeIf { it.length == 4 })
                            )
                        ) { if (firstRun) onDone() else nav.popBackStack() }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(54.dp), shape = MaterialTheme.shapes.medium
            ) { Icon(Icons.Rounded.Check, null); Spacer(Modifier.width(8.dp)); Text("حفظ") }
            onSkip?.let { TextButton(it, Modifier.fillMaxWidth()) { Text("تخطي الآن وإضافة حساب لاحقاً") } }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun AccountDetailsScreen(vm: AppViewModel, nav: NavController, id: Long) {
    val db = vm.c.db
    val acc by remember(id) { db.accounts().observe(id) }.collectAsState(null)
    val cards by remember(id) { db.accounts().observeCards(id) }.collectAsState(emptyList())
    val txs by remember(id) { db.transactions().observeForAccount(id, 60) }.collectAsState(emptyList())
    val history by remember(id) { db.transactions().observeHistory(id, 30) }.collectAsState(emptyList())
    val cats by vm.categories.collectAsState()
    var confirmArchive by remember { mutableStateOf(false) }
    var addTail by remember { mutableStateOf(false) }
    var integrity by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val a = acc
    ScreenScaffold(a?.name ?: "الحساب", onBack = { nav.popBackStack() }) { pad ->
        if (a == null) { Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return@ScreenScaffold }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { AccountCard(a, Modifier.fillMaxWidth()) {} }
            item {
                SoftCard {
                    LabeledRow("الرصيد الافتتاحي") { MoneyText(a.openingBalance, sizeSp = 14) }
                    LabeledRow("إجمالي الإيداعات") { MoneyText(a.totalDeposits, sizeSp = 14, color = Palette.Income) }
                    LabeledRow("إجمالي الخصومات") { MoneyText(a.totalDebits, sizeSp = 14, color = Palette.Expense) }
                    LabeledText("آخر تحديث", a.lastUpdatedAt.dateTimeText())
                    a.creditLimit?.let { lim -> LabeledRow("الحد الائتماني") { MoneyText(lim, sizeSp = 14) } }
                    LabeledText("أرقام البطاقات المعروفة", if (cards.isEmpty()) "لا يوجد" else cards.joinToString("، ") { "•••• ${it.last4}" })
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { nav.navigate(Routes.reconcile(a.id)) }, Modifier.weight(1f)) { Icon(Icons.Rounded.Balance, null); Spacer(Modifier.width(6.dp)); Text("مطابقة الرصيد") }
                    OutlinedButton(onClick = { addTail = true }, Modifier.weight(1f)) { Icon(Icons.Rounded.AddCard, null); Spacer(Modifier.width(6.dp)); Text("رقم بطاقة") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    OutlinedButton(onClick = { scope.launch { val issues = vm.c.ledger.verifyIntegrity(a.id); integrity = if (issues.isEmpty()) "✓ الرصيد مطابق لسلسلة العمليات وسجل الأرصدة بالكامل" else "⚠ ${issues.size} مشكلة: " + issues.take(3).joinToString("؛ ") { it.message } } }, Modifier.weight(1f)) { Icon(Icons.Rounded.VerifiedUser, null); Spacer(Modifier.width(6.dp)); Text("فحص سلامة الرصيد") }
                    OutlinedButton(onClick = { confirmArchive = true }, Modifier.weight(1f)) { Icon(Icons.Rounded.Archive, null); Spacer(Modifier.width(6.dp)); Text("أرشفة") }
                }
                integrity?.let { Text(it, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            item { SectionTitle("العمليات") }
            if (txs.isEmpty()) item { SoftCard { EmptyState(Icons.Rounded.ReceiptLong, "لا توجد عمليات", "ستظهر عمليات هذا الحساب هنا.") } }
            else item { SoftCard { txs.forEachIndexed { i, t -> TxRow(t, a, cats.firstOrNull { it.id == t.categoryId }, { nav.navigate(Routes.tx(t.id)) }, showDate = true); if (i < txs.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) } } }
            item { SectionTitle("سجل تغيّر الرصيد") }
            item {
                SoftCard {
                    history.forEachIndexed { i, h ->
                        Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) { Text(historyReason(h.reason), style = MaterialTheme.typography.bodyMedium); Text(h.at.dateTimeText(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            Column(horizontalAlignment = Alignment.End) { MoneyText(h.delta, sizeSp = 13, color = if (h.delta >= 0) Palette.Income else Palette.Expense); Text("→ " + h.balanceAfter.sar(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                        if (i < history.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
    if (confirmArchive && a != null) ConfirmDialog("أرشفة الحساب", "سيُخفى «${a.name}» من القوائم والإجمالي مع بقاء عملياته محفوظة. هل تريد المتابعة؟", "أرشفة", { vm.archiveAccount(a.id); nav.popBackStack() }, { confirmArchive = false }, danger = true)
    if (addTail && a != null) {
        var tail by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { addTail = false }, title = { Text("إضافة آخر 4 أرقام") },
            text = { OutlinedTextField(tail, { tail = it.filter(Char::isDigit).take(4) }, label = { Text("آخر 4 أرقام") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)) },
            confirmButton = { TextButton(onClick = { if (tail.length == 4) { vm.addCardTail(a.id, tail); addTail = false } }, enabled = tail.length == 4) { Text("حفظ") } },
            dismissButton = { TextButton(onClick = { addTail = false }) { Text("إلغاء") } })
    }
}

private fun historyReason(r: String) = when (r) {
    "OPENING" -> "الرصيد الافتتاحي"
    "TX" -> "عملية"
    "PROMOTION" -> "اكتمال عملية معلقة"
    "REVERSAL" -> "عكس عملية"
    "ADJUSTMENT" -> "تسوية رصيد"
    else -> r
}

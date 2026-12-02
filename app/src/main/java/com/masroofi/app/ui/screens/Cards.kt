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
import androidx.compose.ui.platform.testTag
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
                    MoneyText(accounts.filter { it.includeInTotal && it.id !in LocalPendingBaselines.current }.sumOf { it.currentBalance }, sizeSp = 26)
                    Text("${accounts.size} حساب وبطاقة • الأرصدة تتحدّث من إشعارات البنك", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    var digits by remember { mutableStateOf("") }
    var balance by remember { mutableStateOf("") }
    var monthly by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf(false) }

    val isCash = type == AccountType.CASH
    val opening = parseAmountInput(balance)
    val digitsErr = when {
        isCash -> null
        digits.isEmpty() -> if (submitted) "اكتب آخر 4 أو 5 أرقام كما تظهر في رسالة البنك" else null
        digits.length !in 4..5 -> if (submitted || digits.length > 5) "اكتب 4 أو 5 أرقام" else null
        else -> null
    }
    val balErr = if (balance.isNotBlank() && opening == null) "مبلغ غير صحيح" else null
    val monthlyAmount = parseAmountInput(monthly)
    val monthlyErr = if (monthly.isNotBlank() && (monthlyAmount == null || monthlyAmount < 0)) "مبلغ غير صحيح" else null

    ScreenScaffold("إضافة بطاقة", onBack = if (firstRun) null else ({ nav.popBackStack() })) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (firstRun) SoftCard {
                Text("أضف بطاقتك وانتهى الأمر", style = MaterialTheme.typography.titleMedium)
                Text("يكفي اختيار البنك وكتابة آخر 4 أو 5 أرقام من البطاقة كما تظهر في رسائل البنك. بعدها يتعرّف التطبيق على كل إشعار ويسجّل مبلغه ويصنّفه تلقائياً.", style = MaterialTheme.typography.bodyMedium)
            }
            DropdownField("البنك", Banks.list, bank, { it.name }, { bank = it; if (it.code == "cash") type = AccountType.CASH else if (type == AccountType.CASH) type = AccountType.DEBIT_CARD })
            if (!isCash) OutlinedTextField(
                digits, { digits = com.masroofi.app.core.ArabicText.normalizeDigits(it).filter { c -> c in '0'..'9' }.take(6) }, label = { Text("آخر 4 أو 5 أرقام من البطاقة") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth().testTag("digits"), shape = MaterialTheme.shapes.small,
                isError = digitsErr != null, supportingText = { Text(digitsErr ?: "هذه الأرقام فقط تكفي للتعرّف على بطاقتك. لا تُدخل الرقم كاملاً.") }
            )
            DropdownField("نوع البطاقة", AccountType.entries, type, { it.arabic }, { type = it })
            OutlinedTextField(name, { name = it.take(40) }, label = { Text("اسم للبطاقة (اختياري)") }, placeholder = { Text(bank.name + if (digits.length >= 4) " ••••$digits" else "") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small)
            AmountField(monthly, { monthly = it }, "المبلغ الذي يصل البطاقة شهرياً (اختياري)", Modifier.testTag("monthly"), error = monthlyErr)
            Text("مثل الراتب أو المخصص الشهري. يوزّعه التطبيق على التصنيفات ويخبرك كم تصرف في كل تصنيف وكم تدّخر.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            AmountField(balance, { balance = it }, "الرصيد الحالي (اختياري)", allowNegative = type == AccountType.CREDIT_CARD, error = balErr)
            Text("إن تركت الرصيد فارغاً فسيأخذه التطبيق تلقائياً من أول إشعار يذكر الرصيد، ولن يُحتسب شيء بالتخمين.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(
                onClick = {
                    submitted = true
                    val digitsOk = isCash || digits.length in 4..5
                    if (digitsOk && balErr == null && monthlyErr == null) {
                        val unknown = opening == null
                        val tail = digits.takeIf { !isCash && it.length in 4..5 }
                        vm.addAccount(
                            NewAccount(
                                bankCode = bank.code, bankName = bank.name, name = name.trim().ifBlank { bank.name + (tail?.let { " ••••$it" } ?: "") }, type = type, last4 = tail,
                                openingBalance = opening ?: 0L, colorArgb = bank.colorArgb, includeInTotal = true, isSavings = type == AccountType.SAVINGS,
                                cardLast4s = listOfNotNull(tail)
                            ), balanceUnknown = unknown
                        ) { id ->
                            if (monthlyAmount != null && monthlyAmount > 0) vm.setMonthlyAmount(id, monthlyAmount)
                            if (firstRun) onDone() else nav.popBackStack()
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(56.dp).testTag("save"), shape = MaterialTheme.shapes.medium
            ) { Icon(Icons.Rounded.Check, null); Spacer(Modifier.width(8.dp)); Text("حفظ البطاقة", style = MaterialTheme.typography.titleSmall) }
            onSkip?.let { TextButton(it, Modifier.fillMaxWidth()) { Text("لاحقاً") } }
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
    var editMonthly by remember { mutableStateOf(false) }
    val st by vm.settings.collectAsState()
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
                    LabeledRow("المبلغ الشهري للميزانية") { TextButton(onClick = { editMonthly = true }, modifier = Modifier.testTag("edit-monthly")) { val m = st[com.masroofi.app.data.repo.SettingKeys.monthlyAmount(a.id)]?.toLongOrNull() ?: 0L; Text(if (m > 0) m.sar() else "حدّده") } }
                    LabeledText("آخر تحديث", a.lastUpdatedAt.dateTimeText())
                    a.creditLimit?.let { lim -> LabeledRow("الحد الائتماني") { MoneyText(lim, sizeSp = 14) } }
                    LabeledText("أرقام البطاقات المعروفة", (listOfNotNull(a.last4) + cards.map { it.last4 }).distinct().let { l -> if (l.isEmpty()) "لا يوجد" else l.joinToString("، ") { "•••• $it" } })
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
    if (editMonthly) MonthlyAmountsDialog(vm, onDismiss = { editMonthly = false })
    if (confirmArchive && a != null) ConfirmDialog("أرشفة الحساب", "سيُخفى «${a.name}» من القوائم والإجمالي مع بقاء عملياته محفوظة. هل تريد المتابعة؟", "أرشفة", { vm.archiveAccount(a.id); nav.popBackStack() }, { confirmArchive = false }, danger = true)
    if (addTail && a != null) {
        var tail by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { addTail = false }, title = { Text("إضافة بطاقة أخرى لنفس الحساب") },
            text = { OutlinedTextField(tail, { tail = com.masroofi.app.core.ArabicText.normalizeDigits(it).filter { c -> c in '0'..'9' }.take(6) }, label = { Text("آخر 4 أو 5 أرقام") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)) },
            confirmButton = { TextButton(onClick = { if (tail.length in 4..5) { vm.addCardTail(a.id, tail); addTail = false } }, enabled = tail.length in 4..5) { Text("حفظ") } },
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

package com.masroofi.app.ui.screens

import androidx.compose.foundation.background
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
import com.masroofi.app.domain.card.CardValidator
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

/** What the person typed when linking, after validation. The full number never leaves this screen. */
private data class Linked(val id: Long, val bankName: String, val network: CardValidator.Network?, val last4: String?, val expiry: String?, val balance: Long?, val name: String)

private fun groupCard(raw: String): String = com.masroofi.app.domain.card.CardValidator.digitsOnly(raw).take(19).chunked(4).joinToString(" ")
private fun groupExpiry(raw: String): String {
    val d = com.masroofi.app.domain.card.CardValidator.digitsOnly(raw).take(4)
    return if (d.length > 2) d.substring(0, 2) + "/" + d.substring(2) else d
}

/**
 * Official-style card linking: 1) choose the bank, 2) enter the card, 3) the app recognises it (or says plainly it is not a card),
 * then the card appears with its balance. The full number is checked in memory only; just the last digits are saved.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddAccountScreen(vm: AppViewModel, nav: NavController, firstRun: Boolean = false, onDone: () -> Unit = {}, onSkip: (() -> Unit)? = null) {
    var bank by remember { mutableStateOf<com.masroofi.app.ui.BankInfo?>(null) }
    var linked by remember { mutableStateOf<Linked?>(null) }
    var type by remember { mutableStateOf(AccountType.DEBIT_CARD) }
    var name by remember { mutableStateOf("") }
    var fullMode by remember { mutableStateOf(true) }
    var number by remember { mutableStateOf("") }
    var expiry by remember { mutableStateOf("") }
    var digits by remember { mutableStateOf("") }
    var balance by remember { mutableStateOf("") }
    var monthly by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf(false) }

    // card data must never end up in screenshots / the recents preview
    val activity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
    DisposableEffect(activity) {
        activity?.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            // give the window back to the person's own "screenshot protection" setting instead of dropping it
            val keep = runCatching { (activity?.application as com.masroofi.app.MasroofiApp).container.pin.secureScreen }.getOrDefault(true)
            if (!keep) activity?.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    val isCash = bank?.code == "cash"
    val check = if (!fullMode || isCash || number.isBlank()) null else CardValidator.validate(number, expiry.ifBlank { null })
    val numberBad = (check as? CardValidator.Result.Bad)?.problem
    // do not nag while the person is still typing a short number
    val numberErr = when {
        numberBad == null -> null
        numberBad == CardValidator.Problem.BAD_LENGTH && CardValidator.digitsOnly(number).length < 15 && !submitted -> null
        numberBad == CardValidator.Problem.BAD_EXPIRY && expiry.length < 5 && !submitted -> null
        else -> numberBad.arabic
    }
    val ok = check as? CardValidator.Result.Ok
    val digitsErr = when {
        fullMode || isCash -> null
        digits.isEmpty() -> if (submitted) "اكتب آخر 4 أو 5 أرقام كما تظهر في رسالة البنك" else null
        digits.length !in 4..5 -> if (submitted || digits.length > 5) "اكتب 4 أو 5 أرقام" else null
        else -> null
    }
    val opening = parseAmountInput(balance)
    val balErr = if (balance.isNotBlank() && opening == null) "مبلغ غير صحيح" else null
    val monthlyAmount = parseAmountInput(monthly)
    val monthlyErr = if (monthly.isNotBlank() && (monthlyAmount == null || monthlyAmount < 0)) "مبلغ غير صحيح" else null

    val title = when { linked != null -> "تم الربط"; bank == null -> "اختر البنك"; else -> "بيانات البطاقة" }
    val back: (() -> Unit)? = when {
        linked != null -> null
        bank != null -> ({ bank = null; submitted = false })
        firstRun -> null
        else -> ({ nav.popBackStack() })
    }
    ScreenScaffold(title, onBack = back) { pad ->
        val l = linked
        val b = bank
        when {
            l != null -> LinkedView(vm, nav, l, firstRun, onDone, onAnother = { linked = null; bank = null; number = ""; expiry = ""; digits = ""; balance = ""; monthly = ""; name = ""; submitted = false }, Modifier.padding(pad))
            b == null -> Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SoftCard {
                    Text(if (firstRun) "اربط بطاقتك" else "ربط بطاقة", style = MaterialTheme.typography.titleMedium)
                    Text("اختر البنك أولاً، ثم أدخل بيانات البطاقة ليتحقق التطبيق أنها بطاقة صحيحة ويتعرّف عليها. بعدها تظهر كل حوالة واردة وخصم وسحب وشراء مع تصنيفها تلقائياً.", style = MaterialTheme.typography.bodyMedium)
                }
                Banks.list.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { bk ->
                            ElevatedCard(
                                onClick = { bank = bk; type = if (bk.code == "cash") AccountType.CASH else if (type == AccountType.CASH) AccountType.DEBIT_CARD else type },
                                modifier = Modifier.weight(1f).height(72.dp).testTag("bank-${bk.code}"), shape = MaterialTheme.shapes.medium
                            ) {
                                Row(Modifier.fillMaxSize().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(14.dp).background(colorOf(bk.colorArgb), androidx.compose.foundation.shape.CircleShape))
                                    Spacer(Modifier.width(10.dp))
                                    Text(bk.name, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                                }
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                onSkip?.let { TextButton(it, Modifier.fillMaxWidth()) { Text("لاحقاً") } }
                Spacer(Modifier.height(24.dp))
            }
            else -> Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SoftCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(14.dp).background(colorOf(b.colorArgb), androidx.compose.foundation.shape.CircleShape)); Spacer(Modifier.width(10.dp))
                        Text(b.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        TextButton({ bank = null }) { Text("تغيير") }
                    }
                }
                if (!isCash) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(fullMode, { fullMode = true }, label = { Text("رقم البطاقة كاملاً (تحقق)") }, modifier = Modifier.testTag("mode-full"))
                        FilterChip(!fullMode, { fullMode = false }, label = { Text("آخر 4 أرقام فقط") }, modifier = Modifier.testTag("mode-short"))
                    }
                    if (fullMode) {
                        OutlinedTextField(
                            number, { number = groupCard(it) }, label = { Text("رقم البطاقة") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth().testTag("card-number"), shape = MaterialTheme.shapes.small,
                            isError = numberErr != null, supportingText = { Text(numberErr ?: if (ok != null) "✓ رقم بطاقة صحيح" else "16 رقماً كما هو مطبوع على البطاقة") }
                        )
                        OutlinedTextField(
                            expiry, { expiry = groupExpiry(it) }, label = { Text("تاريخ الانتهاء (شهر/سنة)") }, singleLine = true, placeholder = { Text("08/28") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth().testTag("expiry"), shape = MaterialTheme.shapes.small
                        )
                        if (ok != null) SoftCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.CheckCircle, null, tint = com.masroofi.app.ui.theme.Palette.Income); Spacer(Modifier.width(8.dp))
                                Column {
                                    Text("تم التعرّف على البطاقة", style = MaterialTheme.typography.titleSmall, modifier = Modifier.testTag("recognised"))
                                    Text("${ok.network.arabic} •••• ${ok.last4}" + (ok.expiry?.let { " • تنتهي $it" } ?: ""), style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    } else OutlinedTextField(
                        digits, { digits = com.masroofi.app.core.ArabicText.normalizeDigits(it).filter { c -> c in '0'..'9' }.take(6) }, label = { Text("آخر 4 أو 5 أرقام من البطاقة") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth().testTag("digits"), shape = MaterialTheme.shapes.small,
                        isError = digitsErr != null, supportingText = { Text(digitsErr ?: "هذه الأرقام تكفي للتعرّف على إشعاراتك، لكن لا يمكن التحقق منها.") }
                    )
                    Text("🔒 التطبيق للقراءة والتتبع فقط: لا يسحب ولا يحوّل ولا يدفع أي مبلغ من بطاقتك، وبياناتك لا تغادر جهازك أبداً (الإنترنت يُستخدم لتحديث التطبيق فقط). رقم البطاقة يُفحص في الذاكرة ثم يُنسى ويُحفظ آخر 4 أرقام فقط. لا تُدخل أبداً CVV ولا الرقم السري. الشاشة محمية من لقطات الشاشة.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    DropdownField("نوع البطاقة", AccountType.entries.filter { it != AccountType.CASH }, type, { it.arabic }, { type = it })
                }
                OutlinedTextField(name, { name = it.take(40) }, label = { Text("اسم للبطاقة (اختياري)") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small)
                AmountField(balance, { balance = it }, "الرصيد الحالي (اختياري)", Modifier.testTag("balance"), allowNegative = type == AccountType.CREDIT_CARD, error = balErr)
                Text("لا يستطيع التطبيق قراءة رصيدك من البنك مباشرة. اكتب رصيدك الآن، أو اتركه فارغاً ليأخذه من أول إشعار يذكر الرصيد، ولن يُحتسب شيء بالتخمين.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                AmountField(monthly, { monthly = it }, "المبلغ الذي يصل البطاقة شهرياً (اختياري)", Modifier.testTag("monthly"), error = monthlyErr)
                Text("مثل الراتب أو المخصص الشهري. يوزّعه التطبيق على التصنيفات ويخبرك كم تصرف في كل تصنيف وكم تدّخر.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(
                    onClick = {
                        submitted = true
                        val tail: String? = when {
                            isCash -> null
                            fullMode -> ok?.last4
                            digits.length in 4..5 -> digits
                            else -> null
                        }
                        val cardOk = isCash || tail != null
                        if (cardOk && balErr == null && monthlyErr == null) {
                            val unknown = opening == null
                            val label = name.trim().ifBlank { b.name + (tail?.let { " ••••$it" } ?: "") }
                            vm.addAccount(
                                NewAccount(
                                    bankCode = b.code, bankName = b.name, name = label, type = if (isCash) AccountType.CASH else type, last4 = tail,
                                    openingBalance = opening ?: 0L, colorArgb = b.colorArgb, includeInTotal = true, isSavings = type == AccountType.SAVINGS,
                                    cardLast4s = listOfNotNull(tail)
                                ), balanceUnknown = unknown
                            ) { id ->
                                if (monthlyAmount != null && monthlyAmount > 0) vm.setMonthlyAmount(id, monthlyAmount)
                                ok?.let { vm.rememberNetwork(id, it.network.name) }
                                linked = Linked(id, b.name, ok?.network, tail, ok?.expiry, opening, label)
                                number = ""; expiry = ""        // the full number is gone as soon as the card is linked
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(56.dp).testTag("save"), shape = MaterialTheme.shapes.medium
                ) { Icon(Icons.Rounded.Check, null); Spacer(Modifier.width(8.dp)); Text("ربط البطاقة", style = MaterialTheme.typography.titleSmall) }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun LinkedView(vm: AppViewModel, nav: NavController, l: Linked, firstRun: Boolean, onDone: () -> Unit, onAnother: () -> Unit, modifier: Modifier) {
    val accounts by vm.accounts.collectAsState()
    val acc = accounts.firstOrNull { it.id == l.id }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SoftCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CheckCircle, null, tint = com.masroofi.app.ui.theme.Palette.Income, modifier = Modifier.size(40.dp)); Spacer(Modifier.width(12.dp))
                Column {
                    Text("تم ربط البطاقة", style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("linked-title"))
                    Text(listOfNotNull(l.network?.arabic, l.last4?.let { "•••• $it" }, l.expiry?.let { "تنتهي $it" }).joinToString(" • ").ifBlank { l.bankName }, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        SoftCard {
            Text("الرصيد", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (l.balance != null && acc != null) MoneyText(acc.currentBalance, sizeSp = 28)
            else Text("غير محدد بعد — يأخذه التطبيق تلقائياً من أول إشعار يذكر الرصيد", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("balance-pending"))
        }
        SoftCard {
            Text("ماذا يحدث الآن؟", style = MaterialTheme.typography.titleSmall)
            Text("• كل إشعار بنكي لهذه البطاقة (حوالة واردة، شراء، خصم، سحب) يُقرأ تلقائياً\n• يظهر المبلغ بوضوح: دخل أو خرج\n• يُصنَّف تلقائياً، وما لا يعرفه يضعه في «أخرى» بعد ثلاث مراجعات", style = MaterialTheme.typography.bodyMedium)
        }
        if (l.bankName != "نقدي") HistoryImportCard(vm, listOf(l.id), auto = true)
        Button(onClick = { if (firstRun) onDone() else { nav.popBackStack(); nav.navigate(Routes.account(l.id)) } }, modifier = Modifier.fillMaxWidth().height(56.dp).testTag("linked-continue")) { Text(if (firstRun) "متابعة" else "عرض البطاقة") }
        OutlinedButton(onClick = onAnother, modifier = Modifier.fillMaxWidth().testTag("link-another")) { Text("ربط بطاقة أخرى") }
        Spacer(Modifier.height(24.dp))
    }
}

/** Offers to read the card's past bank messages once (optional SMS permission), so the card starts with its recent history. */
@Composable
fun HistoryImportCard(vm: AppViewModel, accountIds: List<Long>, auto: Boolean = false) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var busy by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<com.masroofi.app.data.repo.ImportReport?>(null) }
    var failed by remember { mutableStateOf(false) }
    var denied by remember { mutableStateOf(false) }
    fun run() { busy = true; failed = false; denied = false; vm.importHistory(accountIds) { r -> busy = false; report = r; failed = r == null } }
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok -> if (ok) run() else denied = true }
    // right after linking a card the import starts by itself (asking for the SMS permission once); the person can still decline
    LaunchedEffect(auto) {
        if (auto && accountIds.isNotEmpty()) {
            if (androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.READ_SMS) == android.content.pm.PackageManager.PERMISSION_GRANTED) run()
            else ask.launch(android.Manifest.permission.READ_SMS)
        }
    }
    SoftCard(modifier = Modifier.testTag("history-card")) {
        Text("استيراد عملياتك السابقة", style = MaterialTheme.typography.titleSmall)
        Text("يقرأ التطبيق مرة واحدة رسائل بنكك خلال آخر 90 يوماً، فتظهر لبطاقتك عملياتها السابقة ومصروفات الشهر فوراً. يطلب إذن قراءة الرسائل، ويقرأ رسائل البنوك المعروفة فقط التي تذكر أرقام بطاقتك، ولا يغادر شيء جهازك، ولا يُسحب أي مبلغ.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                if (androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.READ_SMS) == android.content.pm.PackageManager.PERMISSION_GRANTED) run()
                else ask.launch(android.Manifest.permission.READ_SMS)
            },
            enabled = !busy && accountIds.isNotEmpty(), modifier = Modifier.fillMaxWidth().testTag("history-import")
        ) { Text(if (busy) "جارٍ القراءة…" else "استيراد من الرسائل السابقة") }
        report?.let { r ->
            Text(
                if (r.bankMessages == 0 && r.alreadyImported == 0) "لم أجد رسائل سابقة لهذه البطاقة خلال 90 يوماً. تأكد من رقمها الأخير، وأن رسائل البنك في تطبيق الرسائل."
                else "قرأتُ ${r.bankMessages} رسالة: سُجّلت ${r.recorded} عملية" + (if (r.review > 0) "، و${r.review} تنتظر مراجعتك" else "") + (if (r.duplicates > 0) "، وتجاهلتُ ${r.duplicates} مكررة" else "") + (if (r.alreadyImported > 0) "، و${r.alreadyImported} سبق استيرادها" else "") + "." + (if (r.balanceFromMessages) " وأخذتُ الرصيد من آخر رسالة بنكية." else ""),
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("history-result")
            )
        }
        if (failed) Text("تعذّرت القراءة. حاول مرة أخرى.", style = MaterialTheme.typography.bodySmall, color = com.masroofi.app.ui.theme.Palette.Expense)
        if (denied) Text("لم يُمنح إذن الرسائل. إن لم يظهر الطلب: الإعدادات ← التطبيقات ← مصروفي ← ⋮ ← «السماح بالإعدادات المقيّدة»، ثم الأذونات ← الرسائل.", style = MaterialTheme.typography.bodySmall, color = com.masroofi.app.ui.theme.Palette.Expense)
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
    val st by vm.settings.collectAsState()
    var integrity by remember { mutableStateOf<String?>(null) }
    val monthRange = remember { com.masroofi.app.core.Periods.month(System.currentTimeMillis()) }
    var inOut by remember { mutableStateOf(0L to 0L) }
    LaunchedEffect(txs) { inOut = db.transactions().sumForAccount(Treatment.INCOME, id, monthRange.from, monthRange.to) to db.transactions().sumForAccount(Treatment.EXPENSE, id, monthRange.from, monthRange.to) }
    val scope = rememberCoroutineScope()
    val a = acc
    ScreenScaffold(a?.name ?: "الحساب", onBack = { nav.popBackStack() }) { pad ->
        if (a == null) { Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return@ScreenScaffold }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { AccountCard(a, Modifier.fillMaxWidth()) {} }
            item {
                SoftCard {
                    LabeledRow("دخل هذا الشهر") { MoneyText(inOut.first, sizeSp = 16, color = Palette.Income, modifier = Modifier.testTag("month-in")) }
                    LabeledRow("خرج هذا الشهر") { MoneyText(inOut.second, sizeSp = 16, color = Palette.Expense, modifier = Modifier.testTag("month-out")) }
                }
            }
            item {
                SoftCard {
                    LabeledRow("الرصيد الافتتاحي") { MoneyText(a.openingBalance, sizeSp = 14) }
                    LabeledRow("إجمالي الإيداعات") { MoneyText(a.totalDeposits, sizeSp = 14, color = Palette.Income) }
                    LabeledRow("إجمالي الخصومات") { MoneyText(a.totalDebits, sizeSp = 14, color = Palette.Expense) }
                    LabeledRow("المبلغ الشهري للميزانية") { TextButton(onClick = { nav.navigate(Routes.AMOUNTS) }, modifier = Modifier.testTag("edit-monthly")) { val m = st[com.masroofi.app.data.repo.SettingKeys.monthlyAmount(a.id)]?.toLongOrNull() ?: 0L; Text(if (m > 0) m.sar() else "حدّده") } }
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

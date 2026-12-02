package com.masroofi.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.masroofi.app.core.Periods
import com.masroofi.app.data.db.*
import com.masroofi.app.domain.model.*
import com.masroofi.app.ui.AppViewModel
import com.masroofi.app.ui.components.*
import com.masroofi.app.ui.iconFor
import com.masroofi.app.ui.nav.Routes
import com.masroofi.app.ui.theme.Palette

// ------------------------------------------------------------------------------------------------ budgets

@Composable
fun BudgetScreen(vm: AppViewModel, nav: NavController) {
    val budgets by vm.budgets.collectAsState()
    val cats by vm.categories.collectAsState()
    val tx by vm.recentTx.collectAsState()
    var editing by remember { mutableStateOf<BudgetEntity?>(null) }
    var adding by remember { mutableStateOf(false) }
    var spent by remember { mutableStateOf<Map<Long, Long>>(emptyMap()) }
    LaunchedEffect(budgets, tx) {
        val now = System.currentTimeMillis()
        spent = budgets.associate { b -> val r = Periods.of(b.period, now); b.id to vm.c.db.transactions().netSpend(b.categoryId, r.from, r.to) }
    }
    ScreenScaffold("الميزانية", onBack = { nav.popBackStack() }, floating = { ExtendedFloatingActionButton(onClick = { adding = true }, icon = { Icon(Icons.Rounded.Add, null) }, text = { Text("ميزانية") }) }) { pad ->
        if (budgets.isEmpty()) { Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { EmptyState(Icons.Rounded.PieChart, "لا توجد ميزانيات", "حدد حداً للإنفاق الشهري أو لتصنيف معين وسننبهك عند 70% و90% و100%.", "إضافة ميزانية", { adding = true }) }; return@ScreenScaffold }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(budgets, key = { it.id }) { b ->
                val used = spent[b.id] ?: 0L
                val pct = if (b.limitAmount > 0) (used * 100 / b.limitAmount).toInt() else 0
                val cat = cats.firstOrNull { it.id == b.categoryId }
                SoftCard(onClick = { editing = b }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(if (cat != null) iconFor(cat.iconKey) else Icons.Rounded.AccountBalanceWallet, cat?.let { colorOf(it.colorArgb) } ?: MaterialTheme.colorScheme.primary, 38)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) { Text(cat?.name ?: "الميزانية الكلية", style = MaterialTheme.typography.titleSmall); Text(b.period.arabic, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        Pill("$pct%", budgetColor(pct), filled = pct >= 90)
                    }
                    Spacer(Modifier.height(8.dp))
                    ProgressBar((pct / 100f).coerceIn(0f, 1f), color = budgetColor(pct))
                    Row(Modifier.padding(top = 6.dp)) {
                        Text("المستهلك: ", style = MaterialTheme.typography.bodySmall); MoneyText(used, sizeSp = 12)
                        Spacer(Modifier.weight(1f))
                        Text(if (used > b.limitAmount) "تجاوز بـ " else "المتبقي: ", style = MaterialTheme.typography.bodySmall); MoneyText(Math.abs(b.limitAmount - used), sizeSp = 12, color = if (used > b.limitAmount) Palette.Expense else Color.Unspecified)
                    }
                    Text("من ${b.limitAmount.sar()}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    if (adding || editing != null) BudgetDialog(editing, cats, { adding = false; editing = null }, { c, p, l -> vm.saveBudget(c, p, l); adding = false; editing = null }, editing?.let { b -> { vm.deleteBudget(b.id); editing = null } })
}

@Composable
private fun BudgetDialog(existing: BudgetEntity?, cats: List<CategoryEntity>, onDismiss: () -> Unit, onSave: (Long?, BudgetPeriod, Long) -> Unit, onDelete: (() -> Unit)?) {
    var cat by remember { mutableStateOf(cats.firstOrNull { it.id == existing?.categoryId }) }
    var period by remember { mutableStateOf(existing?.period ?: BudgetPeriod.MONTHLY) }
    var amount by remember { mutableStateOf(existing?.let { "%d.%02d".format(it.limitAmount / 100, it.limitAmount % 100) } ?: "") }
    var err by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (existing == null) "ميزانية جديدة" else "تعديل الميزانية") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DropdownField("التصنيف", listOf<CategoryEntity?>(null) + cats, cat, { it?.name ?: "كل المصروفات (ميزانية كلية)" }, { if (existing == null) cat = it }, placeholder = "كل المصروفات")
            DropdownField("الفترة", BudgetPeriod.entries, period, { it.arabic }, { if (existing == null) period = it })
            AmountField(amount, { amount = it; err = false }, "الحد الأعلى", error = if (err) "أدخل مبلغاً أكبر من صفر" else null)
        }
    }, confirmButton = { TextButton({ val v = parseAmountInput(amount); if (v == null || v <= 0) err = true else onSave(cat?.id, period, v) }) { Text("حفظ") } },
        dismissButton = { Row { onDelete?.let { TextButton(it) { Text("حذف", color = MaterialTheme.colorScheme.error) } }; TextButton(onDismiss) { Text("إلغاء") } } })
}

// ------------------------------------------------------------------------------------------------ categories

@Composable
fun CategoriesScreen(vm: AppViewModel, nav: NavController) {
    val cats by vm.categories.collectAsState()
    val err by vm.error.collectAsState()
    var edit by remember { mutableStateOf<CategoryEntity?>(null) }
    var adding by remember { mutableStateOf(false) }
    var del by remember { mutableStateOf<CategoryEntity?>(null) }
    ScreenScaffold("التصنيفات", onBack = { nav.popBackStack() }, floating = { ExtendedFloatingActionButton(onClick = { adding = true }, icon = { Icon(Icons.Rounded.Add, null) }, text = { Text("تصنيف") }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Text("يتعلّم التطبيق من تصنيفك: عند تغيير تصنيف عملية لتاجر معين يُطبَّق تلقائياً على عملياته القادمة.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(cats, key = { it.id }) { c ->
                SoftCard(onClick = { edit = c }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(iconFor(c.iconKey), colorOf(c.colorArgb), 38); Spacer(Modifier.width(10.dp))
                        Text(c.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        if (c.isDefault) Pill("افتراضي", MaterialTheme.colorScheme.onSurfaceVariant) else IconButton({ del = c }) { Icon(Icons.Rounded.DeleteOutline, "حذف", tint = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
    }
    if (adding || edit != null) {
        var name by remember(edit) { mutableStateOf(edit?.name ?: "") }
        var color by remember(edit) { mutableStateOf(edit?.colorArgb ?: PaletteChoices.first()) }
        AlertDialog(onDismissRequest = { adding = false; edit = null }, title = { Text(if (edit == null) "تصنيف جديد" else "تعديل التصنيف") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { OutlinedTextField(name, { name = it.take(30) }, label = { Text("الاسم") }, singleLine = true); ColorPicker(color) { color = it } }
        }, confirmButton = { TextButton({ if (name.isNotBlank()) { vm.saveCategory(edit?.id, name, color); adding = false; edit = null } }, enabled = name.isNotBlank()) { Text("حفظ") } },
            dismissButton = { TextButton({ adding = false; edit = null }) { Text("إلغاء") } })
    }
    del?.let { c -> ConfirmDialog("حذف التصنيف", "ستنتقل عملياته إلى «أخرى». العمليات نفسها لا تُحذف.", "حذف", { vm.deleteCategory(c.id) }, { del = null }, danger = true) }
    err?.let { e -> AlertDialog(onDismissRequest = { vm.clearError() }, title = { Text("تعذر التنفيذ") }, text = { Text(e) }, confirmButton = { TextButton({ vm.clearError() }) { Text("حسناً") } }) }
}

// ------------------------------------------------------------------------------------------------ goals & savings

@Composable
fun GoalsScreen(vm: AppViewModel, nav: NavController) {
    val goals by vm.goals.collectAsState()
    val totals by vm.goalTotals.collectAsState()
    var adding by remember { mutableStateOf(false) }
    var contrib by remember { mutableStateOf<SavingsGoalEntity?>(null) }
    var del by remember { mutableStateOf<SavingsGoalEntity?>(null) }
    ScreenScaffold("الأهداف", onBack = { nav.popBackStack() }, floating = { ExtendedFloatingActionButton(onClick = { adding = true }, icon = { Icon(Icons.Rounded.Add, null) }, text = { Text("هدف") }) }) { pad ->
        if (goals.isEmpty()) { Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { EmptyState(Icons.Rounded.Flag, "لا توجد أهداف", "حدد هدفاً (سفر، سيارة، طوارئ…) وتابع تقدمك بإضافة مبالغ مدخرة.", "إضافة هدف", { adding = true }) }; return@ScreenScaffold }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(goals, key = { it.id }) { g ->
                val saved = totals[g.id] ?: 0L
                val frac = if (g.targetAmount > 0) (saved.toFloat() / g.targetAmount).coerceIn(0f, 1f) else 0f
                SoftCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ProgressRing(frac, size = 64, label = "${(frac * 100).toInt()}%")
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(g.name, style = MaterialTheme.typography.titleSmall)
                            Row { MoneyText(saved, sizeSp = 13); Text(" من ", style = MaterialTheme.typography.bodySmall); MoneyText(g.targetAmount, sizeSp = 13) }
                            g.endDate?.let { Text("الموعد: ${it.dateText()}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            if (g.completedAt != null) Pill("تحقق ✓", Palette.Income)
                            else if (g.endDate != null && g.targetAmount > saved) {
                                val days = ((g.endDate - System.currentTimeMillis()) / 86_400_000L).coerceAtLeast(1)
                                val perMonth = (g.targetAmount - saved) * 30 / days
                                Text("تحتاج ≈ ${perMonth.sar()} شهرياً", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                            }
                        }
                        Column { IconButton({ contrib = g }) { Icon(Icons.Rounded.AddCircle, "إضافة مبلغ", tint = MaterialTheme.colorScheme.primary) }; IconButton({ del = g }) { Icon(Icons.Rounded.DeleteOutline, "حذف") } }
                    }
                }
            }
            item { Text("المبالغ المضافة للهدف هي تخصيص لأموالك ولا تنقل رصيداً بين الحسابات.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
    if (adding) {
        var name by remember { mutableStateOf("") }; var target by remember { mutableStateOf("") }; var end by remember { mutableStateOf<Long?>(null) }; var err by remember { mutableStateOf(false) }
        AlertDialog(onDismissRequest = { adding = false }, title = { Text("هدف جديد") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it.take(40) }, label = { Text("اسم الهدف") }, singleLine = true)
                AmountField(target, { target = it; err = false }, "المبلغ المستهدف", error = if (err) "أدخل مبلغاً صحيحاً" else null)
                DateField("الموعد المستهدف", end ?: (System.currentTimeMillis() + 180 * 86_400_000L), { end = it }, allowFuture = true)
                Text(if (end == null) "لم يُحدَّد موعد (اختر تاريخاً لتفعيله)" else "", style = MaterialTheme.typography.labelSmall)
            }
        }, confirmButton = { TextButton({ val v = parseAmountInput(target); if (name.isBlank() || v == null || v <= 0) err = true else { vm.saveGoal(name, v, end); adding = false } }) { Text("حفظ") } }, dismissButton = { TextButton({ adding = false }) { Text("إلغاء") } })
    }
    contrib?.let { g ->
        var amt by remember { mutableStateOf("") }; var err by remember { mutableStateOf(false) }
        AlertDialog(onDismissRequest = { contrib = null }, title = { Text("إضافة إلى «${g.name}»") }, text = { AmountField(amt, { amt = it; err = false }, "المبلغ", error = if (err) "أدخل مبلغاً أكبر من صفر" else null) },
            confirmButton = { TextButton({ val v = parseAmountInput(amt); if (v == null || v <= 0) err = true else { vm.contribute(g.id, v, null); contrib = null } }) { Text("إضافة") } }, dismissButton = { TextButton({ contrib = null }) { Text("إلغاء") } })
    }
    del?.let { g -> ConfirmDialog("حذف الهدف", "سيُحذف «${g.name}» مع سجل مبالغه.", "حذف", { vm.deleteGoal(g.id) }, { del = null }, danger = true) }
}

@Composable
fun SavingsScreen(vm: AppViewModel, nav: NavController) {
    val home by vm.home.collectAsState()
    val goals by vm.goals.collectAsState()
    val totals by vm.goalTotals.collectAsState()
    ScreenScaffold("المدخرات", onBack = { nav.popBackStack() }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Hero {
                Text("إجمالي المدخرات", color = Color.White.copy(alpha = .75f)); MoneyText(home.savingsTotal, color = Color.White, sizeSp = 32)
                Text("مجموع أرصدة الحسابات المعلّمة «ادخار»", color = Palette.GoldSoft, style = MaterialTheme.typography.bodySmall)
            }
            SoftCard {
                Text("هذا الشهر", style = MaterialTheme.typography.titleSmall)
                LabeledRow("الدخل") { MoneyText(home.income, sizeSp = 14, color = Palette.Income) }
                LabeledRow("صافي المصروف") { MoneyText(home.netExpense, sizeSp = 14, color = Palette.Expense) }
                LabeledRow("الادخار الفعلي") { MoneyText(home.income - home.netExpense, sizeSp = 14) }
                LabeledText("نسبة الادخار", home.savingsRatePct?.let { "$it%" } ?: "لا يوجد دخل مسجل")
            }
            val sav = home.accounts.filter { it.isSavings }
            SoftCard {
                Text("حسابات الادخار", style = MaterialTheme.typography.titleSmall)
                if (sav.isEmpty()) Text("لا توجد حسابات ادخار. عند إضافة حساب فعّل خيار «حساب ادخار».", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                sav.forEach { a -> Row(Modifier.padding(vertical = 6.dp)) { Text(a.name, Modifier.weight(1f)); MoneyText(a.currentBalance, sizeSp = 14) } }
            }
            SectionTitle("الأهداف", action = "إدارة") { nav.navigate(Routes.GOALS) }
            if (goals.isEmpty()) Text("لم تضف أهدافاً بعد.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            goals.take(4).forEach { g -> val saved = totals[g.id] ?: 0L; SoftCard { Row { Text(g.name, Modifier.weight(1f)); Text("${if (g.targetAmount > 0) saved * 100 / g.targetAmount else 0}%") }; ProgressBar((if (g.targetAmount > 0) saved.toFloat() / g.targetAmount else 0f).coerceIn(0f, 1f), Modifier.padding(top = 6.dp), height = 6) } }
            Spacer(Modifier.height(24.dp))
        }
    }
}

// ------------------------------------------------------------------------------------------------ bills

@Composable
fun BillsScreen(vm: AppViewModel, nav: NavController) {
    val bills by vm.bills.collectAsState()
    val accounts by vm.accounts.collectAsState()
    var edit by remember { mutableStateOf<BillEntity?>(null) }
    var adding by remember { mutableStateOf(false) }
    var pay by remember { mutableStateOf<BillEntity?>(null) }
    val now = System.currentTimeMillis()
    ScreenScaffold("الفواتير والالتزامات", onBack = { nav.popBackStack() }, floating = { ExtendedFloatingActionButton(onClick = { adding = true }, icon = { Icon(Icons.Rounded.Add, null) }, text = { Text("التزام") }) }) { pad ->
        if (bills.isEmpty()) { Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { EmptyState(Icons.Rounded.EventNote, "لا توجد التزامات", "أضف الإيجار والكهرباء والأقساط والاشتراكات لتصلك تذكيرات قبل الاستحقاق.", "إضافة التزام", { adding = true }) }; return@ScreenScaffold }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(bills, key = { it.id }) { b ->
                val days = Periods.today(b.dueDate).toEpochDay() - Periods.today(now).toEpochDay()
                val (label, color) = when { days < 0 -> "متأخر ${-days} يوم" to Palette.Expense; days == 0L -> "يستحق اليوم" to Palette.Expense; days <= b.reminderDays -> "بعد $days يوم" to Palette.Warn; else -> "بعد $days يوم" to Palette.Emerald700 }
                SoftCard(onClick = { edit = b }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Rounded.ReceiptLong, color, 40); Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) { Text(b.name, style = MaterialTheme.typography.titleSmall); Text("${b.kind.arabic} • ${b.recurrence.arabic} • ${b.dueDate.dateText()}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        Column(horizontalAlignment = Alignment.End) { MoneyText(b.amount, sizeSp = 15); Pill(label, color) }
                    }
                    Row(Modifier.padding(top = 6.dp)) { TextButton({ pay = b }) { Text("سداد") }; b.lastPaidAt?.let { Text("آخر سداد: ${it.dateText()}", Modifier.align(Alignment.CenterVertically), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
                }
            }
        }
    }
    if (adding || edit != null) BillDialog(edit, accounts, { adding = false; edit = null }, { vm.saveBill(it); adding = false; edit = null }, edit?.let { b -> { vm.deleteBill(b.id); edit = null } })
    pay?.let { b ->
        var acc by remember { mutableStateOf<AccountEntity?>(accounts.firstOrNull { it.id == b.accountId } ?: accounts.firstOrNull()) }
        AlertDialog(onDismissRequest = { pay = null }, title = { Text("سداد ${b.name}") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("سيُسجَّل مصروف بقيمة ${b.amount.sar()} من الحساب المختار" + if (b.recurrence != Recurrence.NONE) " وينتقل الاستحقاق للدورة القادمة." else ".")
                DropdownField("الحساب", accounts, acc, { it.name }, { acc = it })
            }
        }, confirmButton = { TextButton({ vm.payBill(b, acc?.id) { pay = null } }, enabled = acc != null) { Text("تسجيل السداد") } },
            dismissButton = { Row { TextButton({ vm.payBill(b, null) { pay = null } }) { Text("سُدِّدت خارج التطبيق") }; TextButton({ pay = null }) { Text("إلغاء") } } })
    }
}

@Composable
private fun BillDialog(existing: BillEntity?, accounts: List<AccountEntity>, onDismiss: () -> Unit, onSave: (BillEntity) -> Unit, onDelete: (() -> Unit)?) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var kind by remember { mutableStateOf(existing?.kind ?: BillKind.ELECTRICITY) }
    var amount by remember { mutableStateOf(existing?.let { "%d.%02d".format(it.amount / 100, it.amount % 100) } ?: "") }
    var due by remember { mutableStateOf(existing?.dueDate ?: (System.currentTimeMillis() + 7 * 86_400_000L)) }
    var rec by remember { mutableStateOf(existing?.recurrence ?: Recurrence.MONTHLY) }
    var days by remember { mutableStateOf((existing?.reminderDays ?: 3).toString()) }
    var err by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (existing == null) "التزام جديد" else "تعديل الالتزام") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
            OutlinedTextField(name, { name = it.take(40) }, label = { Text("الاسم") }, singleLine = true, isError = err && name.isBlank())
            DropdownField("النوع", BillKind.entries, kind, { it.arabic }, { kind = it })
            AmountField(amount, { amount = it; err = false }, "المبلغ", error = if (err && (parseAmountInput(amount) ?: 0) <= 0) "أدخل مبلغاً صحيحاً" else null)
            DateField("تاريخ الاستحقاق", due, { due = it }, allowFuture = true)
            DropdownField("التكرار", Recurrence.entries, rec, { it.arabic }, { rec = it })
            OutlinedTextField(days, { days = it.filter(Char::isDigit).take(2) }, label = { Text("التذكير قبل (أيام)") }, singleLine = true)
        }
    }, confirmButton = { TextButton({
        val v = parseAmountInput(amount)
        if (name.isBlank() || v == null || v <= 0) err = true else onSave((existing ?: BillEntity(name = "", kind = kind, amount = 0, dueDate = due)).copy(name = name.trim(), kind = kind, amount = v, dueDate = due, recurrence = rec, reminderDays = days.toIntOrNull() ?: 3, active = true))
    }) { Text("حفظ") } }, dismissButton = { Row { onDelete?.let { TextButton(it) { Text("حذف", color = MaterialTheme.colorScheme.error) } }; TextButton(onDismiss) { Text("إلغاء") } } })
}

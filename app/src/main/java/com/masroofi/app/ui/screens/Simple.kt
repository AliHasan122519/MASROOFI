package com.masroofi.app.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.navigation.NavController
import com.masroofi.app.data.repo.SettingKeys
import com.masroofi.app.domain.budget.BudgetPlanner
import com.masroofi.app.ui.AppViewModel
import com.masroofi.app.ui.components.*
import com.masroofi.app.ui.iconFor
import com.masroofi.app.ui.nav.Routes
import com.masroofi.app.ui.theme.LocalIsDark
import com.masroofi.app.ui.theme.Palette

/**
 * The whole app in one screen: this month's money split into a limit per category, with what is spent and what is left.
 * Everything is derived from operations read automatically from the bank notifications and the amount entered per card.
 */
@Composable
fun HomeScreen(vm: AppViewModel, nav: NavController) {
    val plan by vm.plan.collectAsState()
    val sum by vm.monthSummary.collectAsState()
    val cats by vm.categories.collectAsState()
    val settings by vm.settings.collectAsState()
    val review by vm.reviewCount.collectAsState()
    val updateState by vm.update.collectAsState()
    val unread by vm.unread.collectAsState()
    val accounts by vm.accounts.collectAsState()
    val recent by vm.recentTx.collectAsState()
    val uncatAll by vm.uncategorizedCount.collectAsState()
    val dark = LocalIsDark.current
    val ctx = LocalContext.current
    val hide = settings[SettingKeys.HIDE_BALANCES] == "1"
    val now = System.currentTimeMillis()
    val range = remember(now / 60_000) { vm.monthRange() }
    var access by remember { mutableStateOf(true) }
    fun refreshAccess() { access = NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName) }
    LaunchedEffect(Unit) { refreshAccess() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refreshAccess() }
    var editingId by remember { mutableStateOf<Long?>(null) }
    var showAll by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { nav.navigate(Routes.ADD_EXPENSE) }, containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
                icon = { Icon(Icons.Rounded.Add, null) }, text = { Text("مصروف يدوي", style = MaterialTheme.typography.labelLarge) })
        }
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("مصروفي", style = MaterialTheme.typography.headlineSmall)
                        Text(now.monthText(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { vm.put(SettingKeys.THEME, if (dark) "light" else "dark") }, modifier = Modifier.testTag("theme-toggle")) {
                        Icon(if (dark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode, if (dark) "الوضع الفاتح" else "الوضع الداكن")
                    }
                    IconButton(onClick = { vm.putBool(SettingKeys.HIDE_BALANCES, !hide) }) {
                        Icon(if (hide) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, if (hide) "إظهار المبالغ" else "إخفاء المبالغ")
                    }
                    BadgedBox(badge = { if (unread > 0) Badge { Text("$unread") } }) {
                        IconButton(onClick = { nav.navigate(Routes.NOTIFICATIONS) }) { Icon(Icons.Rounded.Notifications, "الإشعارات") }
                    }
                    IconButton(onClick = { nav.navigate(Routes.ME) }, modifier = Modifier.testTag("more")) { Icon(Icons.Rounded.Settings, "المزيد") }
                }
            }
            if (accounts.isEmpty()) item {
                SoftCard { EmptyState(Icons.Rounded.CreditCard, "أضف بطاقتك أولاً", "اكتب آخر 4 أو 5 أرقام من بطاقتك ليتعرّف التطبيق على إشعارات البنك.", "إضافة بطاقة", { nav.navigate(Routes.ADD_ACCOUNT) }) }
            } else {
                if (updateState.needsAttention()) item { UpdateCard(vm, compact = true) }
                item { PlanHero(plan, sum?.netExpense ?: 0L, sum?.txCount ?: 0, onEdit = { nav.navigate(Routes.AMOUNTS) }) }
                if (!access) item {
                    SoftCard(onClick = { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }, modifier = Modifier.testTag("access-card")) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconBadge(Icons.Rounded.NotificationsOff, Palette.Expense); Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("فعّل قراءة الإشعارات", style = MaterialTheme.typography.titleSmall)
                                Text("بدونها لن يسجّل التطبيق عمليات البنك تلقائياً. اضغط ثم فعّل «مصروفي».", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(Icons.Rounded.ChevronLeft, null)
                        }
                    }
                }
                if (plan == null) item {
                    SoftCard(onClick = { nav.navigate(Routes.AMOUNTS) }, modifier = Modifier.testTag("set-amount")) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconBadge(Icons.Rounded.Payments, Palette.Gold); Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("حدّد مبلغ بطاقتك الشهري", style = MaterialTheme.typography.titleSmall)
                                Text("ليوزّع التطبيق المبلغ على التصنيفات ويقول لك كم تصرف في كل تصنيف وكم تدّخر.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(Icons.Rounded.ChevronLeft, null)
                        }
                    }
                }
                if (uncatAll > 0) item {
                    SoftCard(onClick = { nav.navigate(Routes.UNCATEGORIZED) }, modifier = Modifier.testTag("uncat-card")) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconBadge(Icons.Rounded.HelpOutline, Palette.Warn); Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("$uncatAll عملية غير مصنّفة", style = MaterialTheme.typography.titleSmall)
                                Text("دقّقها التطبيق 3 مرات ولم يعرف جهتها فوضعها في «أخرى». صنّفها مرة واحدة وسيتذكّر الجهة.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(Icons.Rounded.ChevronLeft, null)
                        }
                    }
                }
                if (review > 0) item {
                    SoftCard(onClick = { nav.navigate(Routes.REVIEW) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconBadge(Icons.Rounded.FactCheck, Palette.Warn); Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("$review إشعار يحتاج مراجعتك", style = MaterialTheme.typography.titleSmall)
                                Text("لم يُسجَّل حتى تؤكده (بطاقة غير معروفة أو بيانات غير واضحة).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(Icons.Rounded.ChevronLeft, null)
                        }
                    }
                }
                item { SectionTitle(if (plan != null) "الحد والمتبقي لكل تصنيف" else "المصروفات حسب التصنيف") }
                if (plan != null) {
                    val lines = plan!!.lines
                    val active = lines.filter { it.spent > 0 }
                    val shown = if (showAll) lines else active.ifEmpty { lines.take(5) }
                    item {
                        SoftCard {
                            shown.forEachIndexed { i, l ->
                                val c = cats.firstOrNull { it.id == l.categoryId }
                                PlanRow(l, c?.let { colorOf(it.colorArgb) } ?: Palette.Warn, c?.let { iconFor(it.iconKey) } ?: Icons.Rounded.Category,
                                    onOpen = { nav.navigate(Routes.category(l.categoryId, range.from, range.to)) }, editing = editingId == l.categoryId,
                                    onEdit = { editingId = if (editingId == l.categoryId) null else l.categoryId },
                                    onSave = { v -> vm.setCategoryLimit(l.categoryId, v); editingId = null }, onAuto = { vm.setCategoryLimit(l.categoryId, null); editingId = null })
                                if (i < shown.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                            if (lines.size > shown.size || showAll) TextButton({ showAll = !showAll }, Modifier.fillMaxWidth().testTag("show-all")) { Text(if (showAll) "عرض الأقل" else "عرض كل التصنيفات (${lines.size})") }
                        }
                    }
                } else {
                    val rows = sum?.byCategory.orEmpty()
                    if (rows.isEmpty()) item {
                        SoftCard { EmptyState(Icons.Rounded.ReceiptLong, "لا توجد مصروفات هذا الشهر", "عند وصول إشعار من بنكك سيُسجَّل ويُصنَّف هنا تلقائياً.") }
                    } else {
                        val total = rows.sumOf { it.total }.coerceAtLeast(1L)
                        item {
                            SoftCard {
                                rows.forEachIndexed { i, t ->
                                    val c = cats.firstOrNull { it.id == t.categoryId }
                                    TotalRow(c?.name ?: "غير مصنّفة", c?.let { colorOf(it.colorArgb) } ?: Palette.Warn, c?.let { iconFor(it.iconKey) } ?: Icons.Rounded.HelpOutline, t.total, t.count, t.total.toFloat() / total) {
                                        if (c == null) nav.navigate(Routes.UNCATEGORIZED) else nav.navigate(Routes.category(c.id, range.from, range.to))
                                    }
                                    if (i < rows.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                }
                            }
                        }
                    }
                }
                if (recent.isNotEmpty()) {
                    item { SectionTitle("آخر العمليات", action = "عرض الكل") { nav.navigate(Routes.TRANSACTIONS) } }
                    item {
                        SoftCard {
                            val list = recent.take(5)
                            list.forEachIndexed { i, tx -> TxRow(tx, accounts.firstOrNull { it.id == tx.accountId }, cats.firstOrNull { it.id == tx.categoryId }, { nav.navigate(Routes.tx(tx.id)) }, showDate = true); if (i < list.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) }
                        }
                    }
                }
            }
        }
    }
}

/** Big card: how much of this month's plan is left. Falls back to plain "spent this month" until a monthly amount is known. */
@Composable
private fun PlanHero(plan: BudgetPlanner.Plan?, spentNoPlan: Long, count: Int, onEdit: () -> Unit) {
    val soft = Color.White.copy(alpha = .85f)
    Hero {
        if (plan == null) {
            Text("إجمالي مصروفات هذا الشهر", color = soft, style = MaterialTheme.typography.labelLarge)
            MoneyText(spentNoPlan, color = Color.White, sizeSp = 36)
            Spacer(Modifier.height(4.dp))
            Text("$count عملية", color = Palette.GoldSoft, style = MaterialTheme.typography.bodyMedium)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (plan.available >= 0) "المتبقي لك هذا الشهر" else "تجاوزت خطة الشهر بـ", color = soft, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = onEdit, modifier = Modifier.size(32.dp).testTag("edit-amounts")) { Icon(Icons.Rounded.Edit, "تعديل المبلغ الشهري", tint = Color.White) }
            }
            MoneyText(kotlin.math.abs(plan.available), color = Color.White, sizeSp = 36, modifier = Modifier.testTag("hero-remaining"))
            Text("من ${plan.spendable.sar()} للصرف • صرفت ${plan.spentTotal.sar()}", color = soft, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(10.dp))
            ProgressBar(plan.pct / 100f, color = if (plan.pct >= 100) Color(0xFFFF8A80) else if (plan.pct >= 85) Palette.GoldSoft else Color.White, height = 10, track = Color.White.copy(alpha = .22f))
            Spacer(Modifier.height(8.dp))
            val extra = buildList {
                if (plan.savings > 0) add("ادخار ${plan.savings.sar()} (\u200E${plan.savingPct}%\u200E)")
                if (plan.available > 0) add("يومياً ${plan.dailyAllowance.sar()}")
            }.joinToString(" • ")
            if (extra.isNotEmpty()) Text(extra, color = Palette.GoldSoft, style = MaterialTheme.typography.bodyMedium)
            if (plan.estimated) Text("دخلك الشهري التقريبي ${plan.pool.sar()} (متوسط عملياتك السابقة). اضغط ✎ لتعديله.", color = soft, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("income-estimated"))
            if (plan.balanceLimited) Text("الرصيد الفعلي في بطاقاتك أقل من متبقي الخطة، لذلك المتاح هو الرصيد.", color = soft, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** One category: "remaining X of Y" with a bar. Tap opens its operations; the pencil fixes the limit by hand, inline. */
@Composable
private fun PlanRow(
    l: BudgetPlanner.Line, color: Color, icon: androidx.compose.ui.graphics.vector.ImageVector, onOpen: () -> Unit,
    editing: Boolean, onEdit: () -> Unit, onSave: (Long) -> Unit, onAuto: () -> Unit
) {
    val barColor = budgetColor(l.pct)
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag("cat-${l.name}")) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable(onClick = onOpen)) {
            IconBadge(icon, color, 42); Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(l.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (l.over) "تجاوزت الحد بـ ${(l.spent - l.limit).sar()}" else "متبقي ${l.remaining.sar()} من ${l.limit.sar()}",
                    style = MaterialTheme.typography.bodySmall, color = if (l.over) Palette.Expense else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                MoneyText(l.spent, sizeSp = 16)
                Text("\u200E${l.pct}%", style = MaterialTheme.typography.labelSmall, color = barColor)
            }
            IconButton(onClick = onEdit, modifier = Modifier.size(36.dp).testTag("edit-${l.name}")) { Icon(Icons.Rounded.Edit, "تعديل حد ${l.name}", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp)) }
        }
        Spacer(Modifier.height(8.dp))
        ProgressBar(l.pct / 100f, color = barColor, height = 8)
        if (l.overridden && !editing) Text("حد محدد يدوياً", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (editing) {
            var text by remember(l.categoryId) { mutableStateOf(l.limit.inputText()) }
            val v = parseAmountInput(text)
            Spacer(Modifier.height(8.dp))
            AmountField(text, { text = it }, "الحد الشهري لـ ${l.name}", Modifier.testTag("limit-field"), error = if (text.isNotBlank() && v == null) "مبلغ غير صحيح" else null)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ v?.let(onSave) }, enabled = v != null && v >= 0, modifier = Modifier.testTag("limit-save")) { Text("حفظ") }
                if (l.overridden) OutlinedButton(onAuto, modifier = Modifier.testTag("limit-auto")) { Text("توزيع تلقائي") }
                TextButton(onEdit) { Text("إلغاء") }
            }
        }
    }
}

@Composable
private fun TotalRow(name: String, color: Color, icon: androidx.compose.ui.graphics.vector.ImageVector, total: Long, count: Int, share: Float, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp).testTag("cat-$name")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon, color, 42); Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("$count عملية • \u200E${(share * 100).toInt().coerceAtLeast(if (total > 0) 1 else 0)}%", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            MoneyText(total, sizeSp = 17)
            Icon(Icons.Rounded.ChevronLeft, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(8.dp))
        ProgressBar(share, color = color, height = 7)
    }
}

/** Per-card monthly money + savings share. The only setup the budget needs. */
@Composable
fun MonthlyAmountsScreen(vm: AppViewModel, nav: NavController) {
    val accounts = vm.accounts.collectAsState().value.filter { !it.isSavings }
    val st by vm.settings.collectAsState()
    val texts = remember { mutableStateMapOf<Long, String>() }
    var saving by remember { mutableIntStateOf(st[SettingKeys.SAVING_PCT]?.toIntOrNull() ?: BudgetPlanner.DEFAULT_SAVING_PCT) }
    accounts.forEach { a -> if (a.id !in texts) texts[a.id] = (st[SettingKeys.monthlyAmount(a.id)]?.toLongOrNull() ?: 0L).inputText() }
    val bad = accounts.any { a -> (texts[a.id] ?: "").isNotBlank() && parseAmountInput(texts[a.id] ?: "") == null }
    ScreenScaffold("مبلغك الشهري", onBack = { nav.popBackStack() }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SoftCard {
                Text("اكتب المبلغ الذي يصل (أو تخصصه) لكل بطاقة شهرياً. يقتطع التطبيق الادخار أولاً ثم يوزّع الباقي على التصنيفات، ويراعي رصيدك الفعلي حتى لا يعدك بما لا تملك.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            accounts.forEach { a ->
                AmountField(texts[a.id] ?: "", { texts[a.id] = it }, a.name, Modifier.testTag("amount-${a.id}"),
                    error = if ((texts[a.id] ?: "").isNotBlank() && parseAmountInput(texts[a.id] ?: "") == null) "مبلغ غير صحيح" else null)
            }
            Text("الادخار الشهري", style = MaterialTheme.typography.titleSmall)
            ChipRow(listOf(0, 10, 20, 30, 40).map { "$it%" to (it == saving) }) { saving = listOf(0, 10, 20, 30, 40)[it] }
            Text("الادخار هنا مبلغ يُترك جانباً ولا يدخل في حدود التصنيفات.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(
                onClick = {
                    accounts.forEach { a -> vm.setMonthlyAmount(a.id, parseAmountInput(texts[a.id] ?: "") ?: 0L) }
                    vm.setSavingPct(saving); nav.popBackStack()
                },
                enabled = !bad, modifier = Modifier.fillMaxWidth().height(56.dp).testTag("amounts-save"), shape = MaterialTheme.shapes.medium
            ) { Icon(Icons.Rounded.Check, null); Spacer(Modifier.width(8.dp)); Text("حفظ", style = MaterialTheme.typography.titleSmall) }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/**
 * The "other list": purchases whose merchant the app could not categorise. One tap on a category files the purchase
 * and teaches the app that merchant, so the same merchant is filed automatically (and retroactively) from then on.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UncategorizedScreen(vm: AppViewModel, nav: NavController) {
    val list by vm.uncategorized.collectAsState()
    val cats by vm.categories.collectAsState()
    val accounts by vm.accounts.collectAsState()
    ScreenScaffold("عمليات غير مصنّفة", onBack = { nav.popBackStack() }) { pad ->
        if (list.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) {
                EmptyState(Icons.Rounded.CheckCircle, "كل شيء مصنّف", "العمليات التي لا يتعرف التطبيق على جهتها ستظهر هنا لتصنّفها بضغطة واحدة.")
            }
        } else LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text("هذه العمليات وُضعت في «أخرى» بعد أن دقّقها التطبيق 3 مرات ولم يتعرف عليها. اختر تصنيفاً لكل عملية: سيتذكّر الجهة ويصنّف عملياتها القادمة والمشابهة تلقائياً، ويعيد فحص البقية.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(list, key = { it.id }) { tx ->
                SoftCard(modifier = Modifier.testTag("uncat-${tx.id}")) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(tx.merchant ?: tx.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(listOfNotNull(accounts.firstOrNull { it.id == tx.accountId }?.name, tx.occurredAt.dateText(), tx.kind.arabic).joinToString(" • "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                        }
                        MoneyText(tx.amount, color = Palette.Expense, sizeSp = 17)
                    }
                    Spacer(Modifier.height(10.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        cats.filter { it.name != com.masroofi.app.data.repo.DefaultCategories.OTHER }.forEach { c ->
                            AssistChip(onClick = { vm.setCategory(tx, c.id) }, label = { Text(c.name) }, leadingIcon = { Icon(iconFor(c.iconKey), null, tint = colorOf(c.colorArgb), modifier = Modifier.size(18.dp)) }, modifier = Modifier.testTag("pick-${tx.id}-${c.name}"))
                        }
                    }
                    TextButton({ nav.navigate(Routes.tx(tx.id)) }) { Text("التفاصيل") }
                }
            }
        }
    }
}

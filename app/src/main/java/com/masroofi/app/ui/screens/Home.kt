package com.masroofi.app.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.masroofi.app.core.Periods
import com.masroofi.app.data.db.AccountEntity
import com.masroofi.app.domain.model.*
import com.masroofi.app.ui.AppViewModel
import com.masroofi.app.ui.Banks
import com.masroofi.app.ui.components.*
import com.masroofi.app.ui.nav.Routes
import com.masroofi.app.ui.theme.Palette

@Composable
fun StatTile(title: String, modifier: Modifier = Modifier, icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, content: @Composable () -> Unit) {
    SoftCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon, tint, 34); Spacer(Modifier.width(8.dp))
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(8.dp)); content()
    }
}

@Composable
fun AccountCard(a: AccountEntity, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val bank = Banks.byCode(a.bankCode)
    val base = colorOf(a.colorArgb)
    Box(
        modifier.clip(RoundedCornerShape(22.dp)).background(Brush.linearGradient(listOf(base, base.copy(alpha = .78f), Palette.Emerald900))).clickable(onClick = onClick).padding(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(a.bankName, color = Color.White.copy(alpha = .9f), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f), maxLines = 1)
                Icon(if (a.type == AccountType.CASH) Icons.Rounded.Payments else Icons.Rounded.Contactless, null, tint = Palette.Gold, modifier = Modifier.size(22.dp))
            }
            Text(a.name, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            Spacer(Modifier.height(14.dp))
            MoneyText(a.currentBalance, color = Color.White, sizeSp = 22)
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(a.last4?.let { "•••• $it" } ?: "—", color = Color.White.copy(alpha = .75f), style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                Text(a.type.arabic, color = Palette.GoldSoft, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
fun HomeScreen(vm: AppViewModel, nav: NavController) {
    val s by vm.home.collectAsState()
    val user by vm.user.collectAsState()
    val settings by vm.settings.collectAsState()
    val cats by vm.categories.collectAsState()
    val unread by vm.unread.collectAsState()
    val review by vm.reviewCount.collectAsState()
    val hide = settings[com.masroofi.app.data.repo.SettingKeys.HIDE_BALANCES] == "1"
    val now = System.currentTimeMillis()
    val monthRange = remember(now / 3_600_000) { Periods.month(now) }
    var menu by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            Box {
                ExtendedFloatingActionButton(onClick = { menu = true }, containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
                    icon = { Icon(Icons.Rounded.Add, null) }, text = { Text("عملية جديدة") })
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("تسجيل مصروف") }, { menu = false; nav.navigate(Routes.ADD_EXPENSE) }, leadingIcon = { Icon(Icons.Rounded.RemoveCircleOutline, null, tint = Palette.Expense) })
                    DropdownMenuItem({ Text("تسجيل دخل") }, { menu = false; nav.navigate(Routes.ADD_INCOME) }, leadingIcon = { Icon(Icons.Rounded.AddCircleOutline, null, tint = Palette.Income) })
                    DropdownMenuItem({ Text("تحويل بين حساباتي") }, { menu = false; nav.navigate(Routes.TRANSFER) }, leadingIcon = { Icon(Icons.Rounded.SwapHoriz, null) })
                }
            }
        }
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("أهلاً ${user?.displayName ?: ""}", style = MaterialTheme.typography.titleLarge)
                        Text(now.monthText(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { vm.putBool(com.masroofi.app.data.repo.SettingKeys.HIDE_BALANCES, !hide) }) {
                        Icon(if (hide) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, if (hide) "إظهار الأرصدة" else "إخفاء الأرصدة")
                    }
                    BadgedBox(badge = { if (unread > 0) Badge { Text("$unread") } }) {
                        IconButton(onClick = { nav.navigate(Routes.NOTIFICATIONS) }) { Icon(Icons.Rounded.Notifications, "الإشعارات") }
                    }
                }
            }
            item {
                Hero {
                    Text("إجمالي أموالي", color = Color.White.copy(alpha = .75f), style = MaterialTheme.typography.labelLarge)
                    MoneyText(s.total, color = Color.White, sizeSp = 34)
                    Spacer(Modifier.height(4.dp))
                    Text("في ${s.accounts.count { it.includeInTotal }} حساب وبطاقة", color = Palette.GoldSoft, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        HeroChip("دخل الشهر", s.income, Icons.Rounded.SouthWest, Modifier.weight(1f))
                        HeroChip("مصروف الشهر", s.netExpense, Icons.Rounded.NorthEast, Modifier.weight(1f))
                    }
                }
            }
            if (review > 0) item {
                SoftCard(onClick = { nav.navigate(Routes.REVIEW) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Rounded.FactCheck, Palette.Warn); Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("$review عملية تحتاج مراجعتك", style = MaterialTheme.typography.titleSmall)
                            Text("لم تُحدَّث الأرصدة بها حتى تؤكدها", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.Rounded.ChevronLeft, null)
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("المتبقي من الميزانية", Modifier.weight(1f), Icons.Rounded.Savings, Palette.Gold) {
                        if (s.budgetLimit == null) Text("لم تحدد ميزانية", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        else MoneyText(s.budgetLimit!! - s.netExpense, sizeSp = 17, color = if (s.budgetLimit!! - s.netExpense < 0) Palette.Expense else MaterialTheme.colorScheme.onSurface)
                        s.budgetLimit?.let { lim -> Spacer(Modifier.height(6.dp)); val p = if (lim > 0) (s.netExpense * 100 / lim).toInt() else 0; ProgressBar((p / 100f), color = budgetColor(p), height = 6); Text("$p% مستهلك", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    StatTile("نسبة الادخار", Modifier.weight(1f), Icons.Rounded.TrendingUp, Palette.Emerald700) {
                        Text(s.savingsRatePct?.let { "$it%" } ?: "—", style = MaterialTheme.typography.titleLarge, color = if ((s.savingsRatePct ?: 0) < 0) Palette.Expense else MaterialTheme.colorScheme.onSurface)
                        Text(if (s.savingsRatePct == null) "لا يوجد دخل مسجل" else "من دخل الشهر", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("إجمالي المدخرات", Modifier.weight(1f), Icons.Rounded.Lock, Palette.Emerald800) { MoneyText(s.savingsTotal, sizeSp = 17); Text("في حسابات الادخار", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    StatTile("استردادات الشهر", Modifier.weight(1f), Icons.Rounded.Undo, Palette.Income) { MoneyText(s.refunds, sizeSp = 17); Text("خُصمت من المصروف", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            if (s.alerts.isNotEmpty()) item {
                SoftCard {
                    Text("تنبيهات مالية", style = MaterialTheme.typography.titleSmall)
                    s.alerts.forEach { a -> Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Rounded.WarningAmber, null, tint = Palette.Warn, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text(a, style = MaterialTheme.typography.bodyMedium) } }
                }
            }
            item {
                SoftCard {
                    Text("الحركة المالية هذا الشهر", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    val d = s.daily
                    LineAreaChart(
                        labels = d.map { it.date.dayOfMonth.toString() },
                        series = listOf(ChartSeries("الدخل", d.map { it.income }, Palette.Emerald700), ChartSeries("المصروف", d.map { it.expense }, Palette.Gold))
                    )
                }
            }
            if (s.accounts.isNotEmpty()) {
                item { SectionTitle("بطاقاتي وحساباتي", action = "عرض الكل") { nav.navigate(Routes.CARDS) } }
                item { LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(s.accounts, key = { it.id }) { a -> AccountCard(a, Modifier.width(260.dp)) { nav.navigate(Routes.account(a.id)) } } } }
            }
            item {
                SoftCard {
                    Text("المصروفات حسب التصنيف", style = MaterialTheme.typography.titleSmall)
                    if (s.byCategory.isEmpty()) Text("لا توجد مصروفات هذا الشهر", Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else {
                        val slices = s.byCategory.map { t -> val c = cats.firstOrNull { it.id == t.categoryId }; DonutSlice(c?.name ?: "أخرى", t.total, c?.let { colorOf(it.colorArgb) } ?: Color(0xFF78909C)) }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                            DonutChart(slices, size = 150, hideValues = hide)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                slices.take(5).forEach { sl -> Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(9.dp).clip(CircleShape).background(sl.color)); Spacer(Modifier.width(6.dp)); Text(sl.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), maxLines = 1); MoneyText(sl.value, sizeSp = 12) } }
                            }
                        }
                    }
                }
            }
            item { SectionTitle("آخر العمليات البنكية", action = "عرض الكل") { nav.navigate(Routes.TRANSACTIONS) } }
            if (s.recent.isEmpty()) item {
                SoftCard { EmptyState(Icons.Rounded.ReceiptLong, "لا توجد عمليات بعد", if (s.accounts.isEmpty()) "ابدأ بإضافة أول بطاقة أو حساب وأدخل رصيدك الافتتاحي." else "ستظهر هنا العمليات المسجلة أو المقروءة من إشعارات البنك.", if (s.accounts.isEmpty()) "إضافة بطاقة" else "تسجيل مصروف", { nav.navigate(if (s.accounts.isEmpty()) Routes.ADD_ACCOUNT else Routes.ADD_EXPENSE) }) }
            } else item {
                SoftCard { s.recent.forEachIndexed { i, tx -> TxRow(tx, s.accounts.firstOrNull { it.id == tx.accountId }, cats.firstOrNull { it.id == tx.categoryId }, { nav.navigate(Routes.tx(tx.id)) }, showDate = true); if (i < s.recent.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) } }
            }
        }
    }
}

@Composable
private fun HeroChip(label: String, value: Long, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier) {
    Row(modifier.clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = .10f)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Palette.Gold, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
        Column { Text(label, color = Color.White.copy(alpha = .7f), style = MaterialTheme.typography.labelSmall); MoneyText(value, color = Color.White, sizeSp = 15) }
    }
}

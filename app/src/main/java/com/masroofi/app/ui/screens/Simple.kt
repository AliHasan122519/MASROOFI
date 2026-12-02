package com.masroofi.app.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.masroofi.app.data.repo.SettingKeys
import com.masroofi.app.domain.model.Treatment
import com.masroofi.app.ui.AppViewModel
import com.masroofi.app.ui.HomePeriod
import com.masroofi.app.ui.components.*
import com.masroofi.app.ui.iconFor
import com.masroofi.app.ui.nav.Routes
import com.masroofi.app.ui.theme.LocalIsDark
import com.masroofi.app.ui.theme.Palette

/**
 * The whole app in one screen: how much was spent, split by category, for the week / month / year.
 * Everything is derived from operations read automatically from the bank notifications.
 */
@Composable
fun HomeScreen(vm: AppViewModel, nav: NavController) {
    val period by vm.period.collectAsState()
    val sum by vm.periodSummary.collectAsState()
    val cats by vm.categories.collectAsState()
    val settings by vm.settings.collectAsState()
    val review by vm.reviewCount.collectAsState()
    val unread by vm.unread.collectAsState()
    val accounts by vm.accounts.collectAsState()
    val recent by vm.recentTx.collectAsState()
    val uncatAll by vm.uncategorizedCount.collectAsState()
    val dark = LocalIsDark.current
    val hide = settings[SettingKeys.HIDE_BALANCES] == "1"
    val now = System.currentTimeMillis()
    val range = remember(period, now / 60_000) { vm.rangeOf(period, now) }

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
                }
            }
            item {
                ChipRow(HomePeriod.entries.map { it.arabic to (it == period) }) { vm.setPeriod(HomePeriod.entries[it]) }
            }
            item {
                Hero {
                    Text("إجمالي المصروفات " + when (period) { HomePeriod.WEEK -> "هذا الأسبوع"; HomePeriod.MONTH -> "هذا الشهر"; HomePeriod.YEAR -> "هذه السنة" }, color = Color.White.copy(alpha = .85f), style = MaterialTheme.typography.labelLarge)
                    MoneyText(sum?.grossExpense ?: 0L, color = Color.White, sizeSp = 36)
                    Spacer(Modifier.height(4.dp))
                    val n = sum?.byCategory?.sumOf { it.count } ?: 0
                    val refunds = sum?.refunds ?: 0L
                    Text(buildString { append("$n عملية"); if (refunds > 0 && !hide) append(" • استردادات ${refunds.sar()}") }, color = Palette.GoldSoft, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (uncatAll > 0) item {
                SoftCard(onClick = { nav.navigate(Routes.UNCATEGORIZED) }, modifier = Modifier.testTag("uncat-card")) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Rounded.HelpOutline, Palette.Warn); Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("$uncatAll عملية غير مصنّفة", style = MaterialTheme.typography.titleSmall)
                            Text("لم يتعرف التطبيق على جهتها. صنّفها مرة واحدة وسيتذكّر الجهة.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            if (accounts.isEmpty()) item {
                SoftCard { EmptyState(Icons.Rounded.CreditCard, "أضف بطاقتك أولاً", "اكتب آخر 4 أو 5 أرقام من بطاقتك ليتعرّف التطبيق على إشعارات البنك.", "إضافة بطاقة", { nav.navigate(Routes.ADD_ACCOUNT) }) }
            } else {
                item { SectionTitle("المصروفات حسب التصنيف") }
                val rows = sum?.byCategory.orEmpty()
                if (rows.isEmpty()) item {
                    SoftCard { EmptyState(Icons.Rounded.ReceiptLong, "لا توجد مصروفات في هذه الفترة", "عند وصول إشعار من بنكك سيُسجَّل ويُصنَّف هنا تلقائياً. تأكد من منح إذن «الوصول إلى الإشعارات» من الإعدادات.", "فتح الإعدادات", { nav.navigate(Routes.SETTINGS) }) }
                } else {
                    val total = rows.sumOf { it.total }.coerceAtLeast(1L)
                    item {
                        SoftCard {
                            rows.forEachIndexed { i, t ->
                                val c = cats.firstOrNull { it.id == t.categoryId }
                                CategoryRow(
                                    name = c?.name ?: "غير مصنّفة", color = c?.let { colorOf(it.colorArgb) } ?: Palette.Warn,
                                    icon = c?.let { iconFor(it.iconKey) } ?: Icons.Rounded.HelpOutline, total = t.total, count = t.count, share = t.total.toFloat() / total,
                                    onClick = { if (c == null) nav.navigate(Routes.UNCATEGORIZED) else nav.navigate(Routes.category(c.id, range.from, range.to)) }
                                )
                                if (i < rows.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                    }
                }
                if (recent.isNotEmpty()) {
                    item { SectionTitle("آخر العمليات", action = "عرض الكل") { nav.navigate(Routes.TRANSACTIONS) } }
                    item {
                        SoftCard {
                            val list = recent.take(6)
                            list.forEachIndexed { i, tx -> TxRow(tx, accounts.firstOrNull { it.id == tx.accountId }, cats.firstOrNull { it.id == tx.categoryId }, { nav.navigate(Routes.tx(tx.id)) }, showDate = true); if (i < list.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryRow(name: String, color: Color, icon: androidx.compose.ui.graphics.vector.ImageVector, total: Long, count: Int, share: Float, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp).testTag("cat-$name")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon, color, 42); Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("$count عملية • ${(share * 100).toInt().coerceAtLeast(if (total > 0) 1 else 0)}%", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            MoneyText(total, sizeSp = 17)
            Icon(Icons.Rounded.ChevronLeft, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(8.dp))
        ProgressBar(share, color = color, height = 7)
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
            item { Text("اختر تصنيفاً لكل عملية. سيتذكّر التطبيق الجهة ويصنّف عملياتها القادمة والمشابهة تلقائياً.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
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
                        cats.forEach { c ->
                            AssistChip(onClick = { vm.setCategory(tx, c.id) }, label = { Text(c.name) }, leadingIcon = { Icon(iconFor(c.iconKey), null, tint = colorOf(c.colorArgb), modifier = Modifier.size(18.dp)) }, modifier = Modifier.testTag("pick-${tx.id}-${c.name}"))
                        }
                    }
                    TextButton({ nav.navigate(Routes.tx(tx.id)) }) { Text("التفاصيل") }
                }
            }
        }
    }
}

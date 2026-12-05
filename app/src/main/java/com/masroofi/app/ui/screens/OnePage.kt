package com.masroofi.app.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.navigation.NavController
import com.masroofi.app.data.repo.SettingKeys
import com.masroofi.app.core.Periods
import com.masroofi.app.domain.model.AccountType
import com.masroofi.app.ui.AppViewModel
import com.masroofi.app.ui.components.*
import com.masroofi.app.ui.nav.Routes
import com.masroofi.app.ui.theme.Palette

/**
 * The whole app on ONE page: the money on the card (read automatically from the bank's messages, or typed once) and what was spent on each
 * party (shop, person, cash withdrawal) this month or this year. No limits, no plans: only what really happened. Every incoming transfer,
 * debit and withdrawal is recorded by itself. Everything else (cards, operations, reports, settings) hides behind the small menu.
 */
@Composable
fun OnePageScreen(vm: AppViewModel, nav: NavController) {
    val accounts by vm.accounts.collectAsState()
    val st by vm.settings.collectAsState()
    val review by vm.reviewCount.collectAsState()
    val uncategorized by vm.uncategorizedCount.collectAsState()
    val ctx = LocalContext.current
    var access by remember { mutableStateOf(true) }
    fun refreshAccess() { access = NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName) }
    LaunchedEffect(Unit) { refreshAccess() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refreshAccess() }
    var menu by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    val hideCard = st[SettingKeys.HIDE_CARD_BALANCE] == "1"
    var yearly by remember { mutableStateOf(false) }
    val range = remember(yearly) { if (yearly) Periods.year(System.currentTimeMillis()) else Periods.month(System.currentTimeMillis()) }
    val parties by remember(range) { vm.partyTotals(range) }.collectAsState(emptyList())
    val income by remember(range) { vm.incomeSum(range) }.collectAsState(0L)

    // the balance is "known" only for cards whose starting point is not still pending (a made-up number is never shown)
    val money = accounts.filter { it.includeInTotal && it.type != AccountType.CREDIT_CARD }
    val pendingIds = money.filter { st[SettingKeys.baselinePending(it.id)] == "1" }.map { it.id }.toSet()
    val known = money.filter { it.id !in pendingIds }
    val balance: Long? = if (known.isEmpty()) null else known.sumOf { it.currentBalance }

    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp).verticalScroll(rememberScrollState()).testTag("one-page"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("مصروفي", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            Box {
                IconButton({ menu = true }, Modifier.testTag("menu")) { Icon(Icons.Rounded.MoreVert, "المزيد") }
                DropdownMenu(menu, { menu = false }) {
                    listOf("بطاقاتي" to Routes.CARDS, "عملياتي" to Routes.TRANSACTIONS, "التقارير" to Routes.REPORTS, "الإعدادات" to Routes.SETTINGS, "المزيد" to Routes.ME).forEach { (t, r) ->
                        DropdownMenuItem({ Text(t) }, onClick = { menu = false; nav.navigate(r) }, modifier = Modifier.testTag("menu-$r"))
                    }
                }
            }
        }

        if (accounts.isEmpty()) {
            SoftCard { EmptyState(Icons.Rounded.CreditCard, "اربط بطاقتك", "اختر البنك واكتب آخر أرقام البطاقة، وسيظهر رصيدك وما صرفته على كل جهة هنا.", "ربط بطاقة", { nav.navigate(Routes.ADD_ACCOUNT) }) }
            return@Column
        }

        Hero {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("رصيدك في البطاقة", color = androidx.compose.ui.graphics.Color.White.copy(alpha = .85f), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                IconButton({ vm.putBool(SettingKeys.HIDE_CARD_BALANCE, !hideCard) }, Modifier.size(32.dp).testTag("hide-balance")) {
                    Icon(if (hideCard) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, if (hideCard) "إظهار رصيد البطاقة" else "إخفاء رصيد البطاقة", tint = androidx.compose.ui.graphics.Color.White)
                }
                IconButton({ editing = true }, Modifier.size(32.dp).testTag("edit-balance")) { Icon(Icons.Rounded.Edit, "اكتب رصيدك", tint = androidx.compose.ui.graphics.Color.White) }
            }
            if (balance != null && hideCard) Text("••••••", color = androidx.compose.ui.graphics.Color.White, fontSize = 38.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, modifier = Modifier.testTag("balance-hidden"))
            else if (balance != null) MoneyText(balance, color = androidx.compose.ui.graphics.Color.White, sizeSp = 38, modifier = Modifier.testTag("balance"))
            else Text("غير معروف بعد", color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.testTag("balance-unknown"))
            Text(
                if (balance != null) "يتحدّث تلقائياً من رسائل بنكك وإشعاراته" else "سيقرؤه التطبيق من أول رسالة بنكية تذكر الرصيد، أو اكتبه بقلم ✎",
                color = androidx.compose.ui.graphics.Color.White.copy(alpha = .85f), style = MaterialTheme.typography.bodySmall
            )
        }

        if (editing) {
            var text by remember { mutableStateOf(balance?.inputText().orEmpty()) }
            val v = parseAmountInput(text)
            val target = known.firstOrNull() ?: money.firstOrNull() ?: accounts.firstOrNull()
            SoftCard {
                AmountField(text, { text = it }, "رصيدك الحالي في البطاقة", Modifier.testTag("balance-field"), error = if (text.isNotBlank() && v == null) "مبلغ غير صحيح" else null)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({ if (v != null && target != null) { vm.setBalance(target.id, v); editing = false } }, enabled = v != null, modifier = Modifier.testTag("balance-save")) { Text("حفظ") }
                    TextButton({ editing = false }) { Text("إلغاء") }
                }
            }
        }

        if (!access) SoftCard(onClick = { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }, modifier = Modifier.testTag("access-card")) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.NotificationsOff, null, tint = Palette.Expense); Spacer(Modifier.width(8.dp))
                Text("فعّل قراءة الإشعارات ليعمل تلقائياً", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Icon(Icons.Rounded.ChevronLeft, null)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!yearly, { yearly = false }, label = { Text("هذا الشهر") }, modifier = Modifier.testTag("period-month"))
            FilterChip(yearly, { yearly = true }, label = { Text("هذه السنة") }, modifier = Modifier.testTag("period-year"))
        }
        val spent = parties.sumOf { it.total }
        val net = income - spent
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text("مكتسب", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                MoneyText(income, sizeSp = 18, color = Palette.Income, modifier = Modifier.testTag("income-total"))
            }
            Column(Modifier.weight(1f)) {
                Text("أنفقت", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                MoneyText(spent, sizeSp = 18, color = Palette.Expense, modifier = Modifier.testTag("spent-total"))
            }
            Column(Modifier.weight(1f)) {
                Text("الصافي", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                MoneyText(net, sizeSp = 18, color = if (net < 0) Palette.Expense else Palette.Income, modifier = Modifier.testTag("net-total"))
            }
        }
        if (parties.isEmpty()) Text("ستظهر هنا الجهات التي صرفت عليها فور وصول أول عملية من بنكك.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("no-parties"))
        else {
            val top = parties.take(7)
            val rest = parties.drop(7)
            top.forEach { PartyRow(it.merchant ?: "أخرى", it.total, it.count, spent) }
            if (rest.isNotEmpty()) PartyRow("جهات أخرى (${rest.size})", rest.sumOf { it.total }, rest.sumOf { it.count }, spent)
        }

        if (uncategorized > 0) TextButton({ nav.navigate(Routes.UNCATEGORIZED) }, Modifier.fillMaxWidth().testTag("uncat-link")) { Text("$uncategorized عملية تحتاج تصنيفك") }
        if (review > 0) TextButton({ nav.navigate(Routes.REVIEW) }, Modifier.fillMaxWidth().testTag("review-link")) { Text("$review عملية تحتاج نظرة منك") }
    }
}

@Composable
private fun PartyRow(name: String, total: Long, count: Int, all: Long) {
    Column(Modifier.fillMaxWidth().testTag("party-$name")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(if (count == 1) "عملية واحدة" else "$count عمليات", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            MoneyText(total, sizeSp = 18)
        }
        Spacer(Modifier.height(4.dp))
        ProgressBar(if (all > 0) (total.toFloat() / all).coerceIn(0f, 1f) else 0f, height = 6)
    }
}

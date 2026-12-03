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
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.navigation.NavController
import com.masroofi.app.data.repo.SettingKeys
import com.masroofi.app.domain.budget.SimpleSplit
import com.masroofi.app.domain.model.AccountType
import com.masroofi.app.ui.AppViewModel
import com.masroofi.app.ui.components.*
import com.masroofi.app.ui.nav.Routes
import com.masroofi.app.ui.theme.Palette

/**
 * The whole app on ONE page, no scrolling in normal use: the money on the card (read automatically from the bank's messages, or typed once),
 * split into plain headings (restaurants, groceries, things, bills, transport, other) with what is spent and what is left, and the rest saved.
 * Everything else (cards, operations, reports, settings) hides behind the small menu.
 */
@Composable
fun OnePageScreen(vm: AppViewModel, nav: NavController) {
    val plan by vm.simplePlan.collectAsState()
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

    // the balance is "known" only for cards whose starting point is not still pending (a made-up number is never shown)
    val money = accounts.filter { it.includeInTotal && it.type != AccountType.CREDIT_CARD }
    val pendingIds = money.filter { st[SettingKeys.baselinePending(it.id)] == "1" }.map { it.id }.toSet()
    val known = money.filter { it.id !in pendingIds }
    val balance: Long? = plan?.balance ?: if (known.isEmpty()) null else known.sumOf { it.currentBalance }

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
            SoftCard { EmptyState(Icons.Rounded.CreditCard, "اربط بطاقتك", "اختر البنك واكتب آخر أرقام البطاقة، وسيظهر رصيدك وتوزيعه هنا.", "ربط بطاقة", { nav.navigate(Routes.ADD_ACCOUNT) }) }
            return@Column
        }

        Hero {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("رصيدك في البطاقة", color = androidx.compose.ui.graphics.Color.White.copy(alpha = .85f), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                IconButton({ editing = true }, Modifier.size(32.dp).testTag("edit-balance")) { Icon(Icons.Rounded.Edit, "اكتب رصيدك", tint = androidx.compose.ui.graphics.Color.White) }
            }
            if (balance != null) MoneyText(balance, color = androidx.compose.ui.graphics.Color.White, sizeSp = 38, modifier = Modifier.testTag("balance"))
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

        val p = plan
        if (p != null) {
            val v = SimpleSplit.build(p)
            Text("توزيع رصيدك", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            v.rows.forEach { r -> SplitRow(r.name, r.limit, r.spent, r.pct, r.over) }
            // what is left after the headings is saved
            Row(Modifier.fillMaxWidth().testTag("row-${SimpleSplit.SAVINGS}"), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Savings, null, tint = Palette.Income); Spacer(Modifier.width(8.dp))
                Text(SimpleSplit.SAVINGS, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                MoneyText(v.savings, sizeSp = 18, color = Palette.Income)
            }
        } else if (balance == null) {
            SoftCard { Text("بعد معرفة رصيدك يوزّعه التطبيق هنا على المطاعم والمقاضي والأغراض وغيرها، والباقي ادخار.", style = MaterialTheme.typography.bodyMedium) }
        }

        if (uncategorized > 0) TextButton({ nav.navigate(Routes.UNCATEGORIZED) }, Modifier.fillMaxWidth().testTag("uncat-link")) { Text("$uncategorized عملية تحتاج تصنيفك") }
        if (review > 0) TextButton({ nav.navigate(Routes.REVIEW) }, Modifier.fillMaxWidth().testTag("review-link")) { Text("$review عملية تحتاج نظرة منك") }
    }
}

@Composable
private fun SplitRow(name: String, limit: Long, spent: Long, pct: Int, over: Boolean) {
    Column(Modifier.fillMaxWidth().testTag("row-$name")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            MoneyText(limit, sizeSp = 18)
        }
        Spacer(Modifier.height(4.dp))
        ProgressBar((pct / 100f).coerceIn(0f, 1f), color = budgetColor(pct), height = 8)
        Spacer(Modifier.height(6.dp))
        Text(
            if (over) "تجاوزت بـ ${(spent - limit).sar()}" else if (spent > 0) "صرفت ${spent.sar()} • متبقي ${(limit - spent).sar()}" else "لم تصرف شيئاً",
            style = MaterialTheme.typography.labelSmall, color = if (over) Palette.Expense else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

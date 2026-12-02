package com.masroofi.app.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.masroofi.app.core.Periods
import com.masroofi.app.data.repo.PeriodSummary
import com.masroofi.app.ui.AppViewModel
import com.masroofi.app.ui.components.*
import com.masroofi.app.ui.theme.Palette
import kotlinx.coroutines.launch
import java.time.LocalDate

enum class ReportPeriod(val arabic: String) { DAY("يومي"), WEEK("أسبوعي"), MONTH("شهري"), YEAR("سنوي");
    fun range(now: Long, offset: Int): Periods.Range {
        val today = Periods.today(now)
        return when (this) {
            DAY -> Periods.day(Periods.startOfDay(today.plusDays(offset.toLong())) + 1)
            WEEK -> Periods.week(Periods.startOfDay(today.plusWeeks(offset.toLong())) + 1)
            MONTH -> Periods.monthOffset(now, offset)
            YEAR -> Periods.year(Periods.startOfDay(today.plusYears(offset.toLong())) + 1)
        }
    }
    fun label(r: Periods.Range): String = when (this) {
        DAY -> r.from.dateText()
        WEEK -> r.from.dateText() + " – " + r.to.dateText()
        MONTH -> r.from.monthText()
        YEAR -> Periods.today(r.from).year.toString()
    }
}

@Composable
fun ReportsScreen(vm: AppViewModel, nav: NavController, onBack: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val accounts by vm.accounts.collectAsState()
    val cats by vm.categories.collectAsState()
    var period by remember { mutableStateOf(ReportPeriod.MONTH) }
    var offset by remember { mutableIntStateOf(0) }
    var accountId by remember { mutableStateOf<Long?>(null) }
    val now = System.currentTimeMillis()
    val range = remember(period, offset, now / 60_000) { period.range(now, offset) }
    val prevRange = remember(period, offset, now / 60_000) { period.range(now, offset - 1) }
    var summary by remember { mutableStateOf<PeriodSummary?>(null) }
    var prev by remember { mutableStateOf<PeriodSummary?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    val txVersion by vm.recentTx.collectAsState()   // re-query when data changes

    LaunchedEffect(range, accountId, txVersion) {
        summary = vm.c.reports.summary(range, accountId)
        prev = vm.c.reports.summary(prevRange, accountId)
    }
    fun export(pdf: Boolean) {
        scope.launch {
            busy = if (pdf) "PDF" else "Excel"
            runCatching {
                val data = vm.c.reportBuilder.build(range, period.label(range), accountId)
                val file = if (pdf) vm.c.exporter.pdf(data) else vm.c.exporter.xlsx(data)
                ctx.startActivity(vm.c.exporter.shareIntent(file, if (pdf) com.masroofi.app.export.Exporter.PDF else com.masroofi.app.export.Exporter.XLSX))
            }.onFailure { android.widget.Toast.makeText(ctx, "تعذر إنشاء الملف: ${it.message}", android.widget.Toast.LENGTH_LONG).show() }
            busy = null
        }
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background, topBar = { TopAppBar(title = { Text("التقارير", style = MaterialTheme.typography.titleLarge) }, navigationIcon = { if (onBack != null) IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "رجوع") } }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                ReportPeriod.entries.forEachIndexed { i, p ->
                    SegmentedButton(selected = period == p, onClick = { period = p; offset = 0 }, shape = SegmentedButtonDefaults.itemShape(i, ReportPeriod.entries.size)) { Text(p.arabic) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton({ offset-- }) { Icon(Icons.AutoMirrored.Rounded.ArrowForward, "السابق") }
                Text(period.label(range), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                IconButton({ offset++ }, enabled = offset < 0) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "التالي") }
            }
            DropdownField("الحساب", listOf<Long?>(null) + accounts.map { it.id }, accountId, { id -> id?.let { i -> accounts.firstOrNull { it.id == i }?.name } ?: "كل الحسابات" }, { accountId = it }, placeholder = "كل الحسابات")
            val s = summary
            if (s == null) { Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
            else if (s.txCount == 0) SoftCard { EmptyState(Icons.Rounded.Insights, "لا توجد بيانات لهذه الفترة", "سجّل عمليات أو غيّر الفترة لعرض التقرير.") }
            else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiTile("الدخل", s.income, Palette.Income, Icons.Rounded.SouthWest, Modifier.weight(1f), prev?.income, s.income)
                    KpiTile("صافي المصروف", s.netExpense, Palette.Expense, Icons.Rounded.NorthEast, Modifier.weight(1f), prev?.netExpense, s.netExpense, upIsBad = true)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SoftCard(Modifier.weight(1f)) {
                        Text("الادخار", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        MoneyText(s.savings, sizeSp = 18, color = if (s.savings < 0) Palette.Expense else MaterialTheme.colorScheme.onSurface)
                        Text(s.savingsRatePct?.let { "$it% من الدخل" } ?: "لا يوجد دخل", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    SoftCard(Modifier.weight(1f)) {
                        Text("متوسط يومي", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        MoneyText(s.avgDailyExpense, sizeSp = 18)
                        Text("${s.txCount} عملية", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (s.refunds > 0) Text("خُصم من المصروف ${s.refunds.sar()} مبالغ مستردة.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                s.topSpendDay?.let { Text("أعلى يوم إنفاقاً: ${it.date} (${it.expense.sar()})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }

                if (period != ReportPeriod.DAY && s.daily.size > 1) SoftCard {
                    Text("الدخل والمصروف", style = MaterialTheme.typography.titleSmall)
                    val (labels, inc, exp) = bucketed(s, period)
                    Spacer(Modifier.height(6.dp))
                    if (period == ReportPeriod.YEAR) BarGroupChart(labels, listOf(ChartSeries("الدخل", inc, Palette.Emerald700), ChartSeries("المصروف", exp, Palette.Gold)))
                    else LineAreaChart(labels, listOf(ChartSeries("الدخل", inc, Palette.Emerald700), ChartSeries("المصروف", exp, Palette.Gold)))
                }
                SoftCard {
                    Text("المصروف حسب التصنيف", style = MaterialTheme.typography.titleSmall)
                    if (s.byCategory.isEmpty()) Text("لا مصروفات", Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else {
                        val slices = s.byCategory.map { t -> val c = cats.firstOrNull { it.id == t.categoryId }; DonutSlice(c?.name ?: "بدون تصنيف", t.total, c?.let { colorOf(it.colorArgb) } ?: Color(0xFF78909C)) }
                        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            DonutChart(slices, size = 150, hideValues = LocalHideBalances.current)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                val total = slices.sumOf { it.value }.coerceAtLeast(1)
                                slices.take(6).forEach { sl -> Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(9.dp).clip(CircleShape).background(sl.color)); Spacer(Modifier.width(6.dp)); Text(sl.label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1); Text("${sl.value * 100 / total}%", style = MaterialTheme.typography.labelMedium) } }
                            }
                        }
                    }
                }
                prev?.let { p -> if (p.txCount > 0 || s.txCount > 0) SoftCard {
                    Text("مقارنة بالفترة السابقة", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    BarGroupChart(listOf("الدخل", "المصروف", "الادخار"), listOf(ChartSeries("هذه الفترة", listOf(s.income, s.netExpense, s.savings.coerceAtLeast(0)), Palette.Emerald700), ChartSeries("السابقة", listOf(p.income, p.netExpense, p.savings.coerceAtLeast(0)), Palette.Gold)), height = 170)
                } }
                if (s.topMerchants.isNotEmpty()) SoftCard {
                    Text("أعلى التجار إنفاقاً", style = MaterialTheme.typography.titleSmall)
                    val max = s.topMerchants.maxOf { it.total }.coerceAtLeast(1)
                    s.topMerchants.take(6).forEach { m ->
                        Column(Modifier.padding(top = 8.dp)) {
                            Row { Text(m.merchant ?: "—", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1); MoneyText(m.total, sizeSp = 13) }
                            ProgressBar(m.total.toFloat() / max, color = Palette.Gold, height = 5)
                        }
                    }
                }
            }
            Text("تصدير التقرير", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ export(true) }, Modifier.weight(1f), enabled = busy == null && summary != null) { Icon(Icons.Rounded.PictureAsPdf, null); Spacer(Modifier.width(6.dp)); Text(if (busy == "PDF") "جارٍ الإنشاء…" else "PDF") }
                OutlinedButton({ export(false) }, Modifier.weight(1f), enabled = busy == null && summary != null) { Icon(Icons.Rounded.TableChart, null); Spacer(Modifier.width(6.dp)); Text(if (busy == "Excel") "جارٍ الإنشاء…" else "Excel") }
            }
            Text("الملف يُنشأ على جهازك ولا يُرسل لأي خادم؛ المشاركة تتم باختيارك فقط.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun bucketed(s: PeriodSummary, p: ReportPeriod): Triple<List<String>, List<Long>, List<Long>> = when (p) {
    ReportPeriod.YEAR -> {
        val byMonth = s.daily.groupBy { it.date.monthValue }
        val months = (1..12).toList()
        val names = listOf("ي", "ف", "م", "أ", "ما", "يو", "يل", "غ", "س", "أك", "ن", "د")
        Triple(names, months.map { m -> byMonth[m].orEmpty().sumOf { it.income } }, months.map { m -> byMonth[m].orEmpty().sumOf { it.expense } })
    }
    ReportPeriod.WEEK -> {
        val dn = mapOf(java.time.DayOfWeek.SUNDAY to "أحد", java.time.DayOfWeek.MONDAY to "اثنين", java.time.DayOfWeek.TUESDAY to "ثلاثاء", java.time.DayOfWeek.WEDNESDAY to "أربعاء", java.time.DayOfWeek.THURSDAY to "خميس", java.time.DayOfWeek.FRIDAY to "جمعة", java.time.DayOfWeek.SATURDAY to "سبت")
        Triple(s.daily.map { dn[it.date.dayOfWeek] ?: "" }, s.daily.map { it.income }, s.daily.map { it.expense })
    }
    else -> Triple(s.daily.map { it.date.dayOfMonth.toString() }, s.daily.map { it.income }, s.daily.map { it.expense })
}

@Composable
private fun KpiTile(title: String, value: Long, color: Color, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, previous: Long?, current: Long, upIsBad: Boolean = false) {
    SoftCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) { IconBadge(icon, color, 30); Spacer(Modifier.width(8.dp)); Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Spacer(Modifier.height(6.dp))
        MoneyText(value, sizeSp = 18)
        val pct = if (previous != null && previous > 0) ((current - previous) * 100 / previous).toInt() else null
        if (pct != null) {
            val bad = if (upIsBad) pct > 0 else pct < 0
            Text((if (pct > 0) "▲ " else if (pct < 0) "▼ " else "") + "${Math.abs(pct)}% عن السابقة", style = MaterialTheme.typography.labelSmall, color = if (pct == 0) MaterialTheme.colorScheme.onSurfaceVariant else if (bad) Palette.Expense else Palette.Income)
        } else Text("لا مقارنة", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

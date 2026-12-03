package com.masroofi.app.ui.screens

import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import com.masroofi.app.BuildConfig
import com.masroofi.app.data.repo.SettingKeys
import com.masroofi.app.data.repo.bool
import com.masroofi.app.domain.model.NotificationType
import com.masroofi.app.notification.MasroofiNotificationListener
import com.masroofi.app.ui.AppViewModel
import com.masroofi.app.ui.components.*
import com.masroofi.app.ui.nav.Routes
import com.masroofi.app.ui.theme.Palette

@Composable
private fun MenuRow(icon: ImageVector, title: String, subtitle: String? = null, badge: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconBadge(icon, MaterialTheme.colorScheme.primary, 38); Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.bodyLarge); subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
        badge?.let { Pill(it, Palette.Warn) }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** "المزيد": a short list. Everything else is automatic. */
@Composable
fun MeScreen(vm: AppViewModel, nav: NavController) {
    val review by vm.reviewCount.collectAsState()
    val unread by vm.unread.collectAsState()
    val uncat by vm.uncategorizedCount.collectAsState()
    ScreenScaffold("المزيد", onBack = { nav.popBackStack() }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SoftCard {
                MenuRow(Icons.Rounded.HelpOutline, "عمليات غير مصنّفة", "لم يتعرف عليها التطبيق — صنّفها بضغطة", if (uncat > 0) "$uncat" else null) { nav.navigate(Routes.UNCATEGORIZED) }
                MenuRow(Icons.Rounded.FactCheck, "تحتاج مراجعة", "عمليات من الإشعارات لم تُعتمد بعد", if (review > 0) "$review" else null) { nav.navigate(Routes.REVIEW) }
                MenuRow(Icons.Rounded.Notifications, "الإشعارات", badge = if (unread > 0) "$unread جديد" else null) { nav.navigate(Routes.NOTIFICATIONS) }
                MenuRow(Icons.Rounded.BarChart, "التقارير والتصدير", "PDF و Excel") { nav.navigate(Routes.REPORTS) }
                MenuRow(Icons.Rounded.Category, "التصنيفات") { nav.navigate(Routes.CATEGORIES) }
            }
            SoftCard {
                MenuRow(Icons.Rounded.Settings, "الإعدادات") { nav.navigate(Routes.SETTINGS) }
                MenuRow(Icons.Rounded.Lock, "الأمان والخصوصية") { nav.navigate(Routes.PRIVACY) }
                MenuRow(Icons.Rounded.Backup, "النسخ الاحتياطي والاستعادة") { nav.navigate(Routes.BACKUP) }
                MenuRow(Icons.Rounded.Info, "حول التطبيق") { nav.navigate(Routes.ABOUT) }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
fun SettingsScreen(vm: AppViewModel, nav: NavController) {
    val ctx = LocalContext.current
    val st by vm.settings.collectAsState()
    var access by remember { mutableStateOf(false) }
    fun refreshAccess() { access = NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName) }
    LaunchedEffect(Unit) { refreshAccess() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refreshAccess() }
    val monitored = st[SettingKeys.MONITORED_PACKAGES]?.split(",")?.filter { it.isNotBlank() }.orEmpty()
    val listening = st.bool(SettingKeys.LISTENING_ENABLED, true)
    ScreenScaffold("الإعدادات", onBack = { nav.popBackStack() }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionTitle("تحديث التطبيق")
            UpdateCard(vm, compact = false, currentVersion = com.masroofi.app.BuildConfig.VERSION_NAME)
            SectionTitle("قراءة إشعارات البنوك")
            SoftCard {
                Text("يعمل في الخلفية دون فتح التطبيق وبلا أي استهلاك يُذكر للبطارية: يستلم الإشعار من النظام لحظة وصوله فقط. يقرأ إشعارات تطبيقات البنوك المعروفة ورسائل البنوك فقط، ويعالجها على جهازك دون إرسالها لأي خادم. رسائل OTP لا تُحفظ إطلاقاً.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                LabeledRow("إذن الوصول للإشعارات (النظام)") { Pill(if (access) "ممنوح" else "غير ممنوح", if (access) Palette.Income else Palette.Expense) }
                if (!access) Button({ ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }, Modifier.fillMaxWidth()) { Text("منح الإذن من إعدادات النظام") }
                if (!access) {
                    Text("إن ظهرت رسالة «لأمانك هذا الإعداد غير متاح»: افتح معلومات التطبيق ← اضغط ⋮ أعلى الشاشة ← «السماح بالإعدادات المقيّدة» ← ثم فعّل الإذن. هذا قيد من أندرويد على التطبيقات المثبّتة من خارج المتجر.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton({ ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }, Modifier.fillMaxWidth().testTag("restricted-settings")) { Text("فتح معلومات التطبيق (السماح بالإعدادات المقيّدة)") }
                }
                SwitchRow("تفعيل قراءة الإشعارات", if (!access) "يلزم منح الإذن أولاً" else null, listening && access, { vm.putBool(SettingKeys.LISTENING_ENABLED, it) }, enabled = access)
                MenuRow(Icons.Rounded.Apps, "تطبيقات إضافية", if (monitored.isEmpty()) "تطبيقات البنوك المعروفة ورسائل SMS تُقرأ تلقائياً — أضف تطبيقاً آخر عند الحاجة" else "${monitored.size} تطبيق إضافي") { nav.navigate(Routes.MONITORED) }
                SwitchRow("التسجيل التلقائي للعمليات المؤكدة", "إيقافه يجعل كل عملية تنتظر مراجعتك قبل تعديل الرصيد", st.bool(SettingKeys.AUTO_POST, true), { vm.putBool(SettingKeys.AUTO_POST, it) })
                MenuRow(Icons.Rounded.Apps, "آخر الإشعارات المستلمة", "لمعرفة سبب عدم التقاط حوالة أو عملية") { nav.navigate(Routes.DIAG) }
                MenuRow(Icons.Rounded.Science, "قوالب البنوك", "عرض/استيراد قوالب الإشعارات") { nav.navigate(Routes.TEMPLATES) }
            }
            run { val accs by vm.accounts.collectAsState(); if (accs.isNotEmpty()) HistoryImportCard(vm, accs.map { it.id }) }
            SectionTitle("المظهر")
            SoftCard {
                val theme = st[SettingKeys.THEME] ?: "system"
                ChipRow(listOf("حسب النظام" to (theme == "system"), "فاتح" to (theme == "light"), "داكن" to (theme == "dark"))) { vm.put(SettingKeys.THEME, listOf("system", "light", "dark")[it]) }
                SwitchRow("إخفاء الأرصدة والمبالغ", "يعرض نقاطاً بدل الأرقام في كل الشاشات", st.bool(SettingKeys.HIDE_BALANCES, false), { vm.putBool(SettingKeys.HIDE_BALANCES, it) })
            }
            SectionTitle("التنبيهات")
            SoftCard {
                SwitchRow("إشعارات النظام", "إظهار التنبيهات في شريط الإشعارات (المبالغ مخفية في الشاشة المقفلة)", st.bool(SettingKeys.SYSTEM_NOTIFICATIONS, true), { vm.putBool(SettingKeys.SYSTEM_NOTIFICATIONS, it) })
                listOf(
                    NotificationType.DEBIT to "خصم/مصروف", NotificationType.INCOMING to "حوالة/دخل وارد", NotificationType.LOW_BALANCE to "انخفاض الرصيد", NotificationType.NEEDS_REVIEW to "عملية تحتاج مراجعة"
                ).forEach { (t, label) -> SwitchRow(label, checked = st.bool(SettingKeys.alert(t), true), onChange = { vm.putBool(SettingKeys.alert(t), it) }) }
                val budgetTypes = listOf(NotificationType.BUDGET_70, NotificationType.BUDGET_90, NotificationType.BUDGET_100)
                SwitchRow("اقتراب حد التصنيف أو تجاوزه", checked = budgetTypes.all { st.bool(SettingKeys.alert(it), true) }, onChange = { on -> budgetTypes.forEach { vm.putBool(SettingKeys.alert(it), on) } })
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

// ------------------------------------------------------------------------------------------------ monitored apps

@Composable
fun MonitoredAppsScreen(vm: AppViewModel, nav: NavController) {
    val ctx = LocalContext.current
    val st by vm.settings.collectAsState()
    val selected = (st[SettingKeys.MONITORED_PACKAGES]?.split(",")?.filter { it.isNotBlank() } ?: emptyList()).toSet()
    var query by remember { mutableStateOf("") }
    data class App(val pkg: String, val label: String, val known: Boolean)
    val apps by produceState<List<App>?>(null) {
        val known = runCatching { vm.c.templates.definitions().flatMap { it.packages }.toSet() }.getOrDefault(emptySet())
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val pm = ctx.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(intent, 0).map { App(it.activityInfo.packageName, it.loadLabel(pm).toString(), it.activityInfo.packageName in known) }
                .filter { it.pkg != ctx.packageName }.distinctBy { it.pkg }.sortedWith(compareByDescending<App> { it.known || it.pkg in selected }.thenBy { it.label })
        }
    }
    ScreenScaffold("التطبيقات المراقبة", onBack = { nav.popBackStack() }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            Text("اختر تطبيقات البنوك فقط. لا تُختر تطبيقات المراسلة أو التواصل.", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(16.dp), placeholder = { Text("بحث") }, singleLine = true, leadingIcon = { Icon(Icons.Rounded.Search, null) })
            val list = apps
            if (list == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp)) {
                items(list.filter { query.isBlank() || it.label.contains(query, true) || it.pkg.contains(query, true) }, key = { it.pkg }) { a ->
                    Row(Modifier.fillMaxWidth().clickable { vm.setMonitored(if (a.pkg in selected) selected - a.pkg else selected + a.pkg) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(a.pkg in selected, { vm.setMonitored(if (it) selected + a.pkg else selected - a.pkg) })
                        Column(Modifier.weight(1f)) { Text(a.label); Text(a.pkg, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        if (a.known) Pill("تطبيق بنك معروف", Palette.Income)
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------ recent notifications (why was it missed?)

@Composable
fun RecentNotificationsScreen(vm: AppViewModel, nav: NavController) {
    val ctx = LocalContext.current
    val st by vm.settings.collectAsState()
    val selected = (st[SettingKeys.MONITORED_PACKAGES]?.split(",")?.filter { it.isNotBlank() } ?: emptyList()).toSet()
    var tick by remember { mutableIntStateOf(0) }
    val entries = remember(tick, st) { com.masroofi.app.notification.NotificationDiag.recent(ctx) }
    val connected = remember(tick) { com.masroofi.app.notification.NotificationDiag.lastConnected(ctx) }
    val fmt = remember { java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.ENGLISH) }
    fun label(pkg: String) = runCatching { ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
    ScreenScaffold("آخر الإشعارات المستلمة", onBack = { nav.popBackStack() }, actions = { IconButton({ tick++ }) { Icon(Icons.Rounded.Refresh, "تحديث") } }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                SoftCard {
                    Text("يُظهر هنا كل تطبيق أرسل إشعاراً فيه أرقام، وماذا فعل التطبيق به. لا يُحفظ نص الإشعار هنا، بل اسم التطبيق والوقت والنتيجة فقط.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    LabeledRow("آخر اتصال بخدمة الإشعارات") { Text(if (connected == 0L) "لم تتصل بعد" else fmt.format(java.util.Date(connected)), style = MaterialTheme.typography.bodySmall) }
                    if (connected == 0L) Text("لم تتصل الخدمة بعد: فعّل إذن الوصول للإشعارات أولاً، ثم أعد تشغيل الهاتف مرة إن لم تعمل.", style = MaterialTheme.typography.bodySmall, color = Palette.Expense)
                }
            }
            if (entries.isEmpty()) item { SoftCard { Text("لم يصل أي إشعار فيه أرقام بعد. أرسل لنفسك حوالة صغيرة أو انتظر عملية، ثم افتح هذه الشاشة وحدّثها.", style = MaterialTheme.typography.bodyMedium) } }
            items(entries, key = { it.pkg }) { e ->
                SoftCard {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(label(e.pkg), style = MaterialTheme.typography.titleSmall)
                                Text(e.pkg + " · " + fmt.format(java.util.Date(e.time)) + " · ×" + e.count, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Pill(e.verdict.label, if (e.verdict == com.masroofi.app.notification.NotificationDiag.Verdict.RECORDED) Palette.Income else Palette.Expense)
                        }
                        if (e.verdict == com.masroofi.app.notification.NotificationDiag.Verdict.UNKNOWN_APP) {
                            if (e.pkg in selected) Text("هذا التطبيق مراقَب الآن؛ ستُقرأ إشعاراته القادمة.", style = MaterialTheme.typography.bodySmall, color = Palette.Income)
                            else OutlinedButton({ vm.setMonitored(selected + e.pkg) }, Modifier.fillMaxWidth().testTag("watch-" + e.pkg)) { Text("هذا تطبيق البنك: راقبه") }
                        }
                        if (e.verdict == com.masroofi.app.notification.NotificationDiag.Verdict.NOT_FINANCIAL) Text("وصل الإشعار لكن صيغته غير مفهومة. أرسل لي نصه (بإخفاء الأرقام الحساسة) لأضيف الصيغة.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (e.verdict == com.masroofi.app.notification.NotificationDiag.Verdict.SMS_NOT_BANK) Text("اسم المرسل لا يطابق بنكاً معروفاً. أرسل لي اسم المرسل لأضيفه.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------ templates lab

@Composable
fun TemplatesScreen(vm: AppViewModel, nav: NavController) {
    val templates by vm.templates.collectAsState()
    var importing by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    ScreenScaffold("قوالب البنوك", onBack = { nav.popBackStack() }, actions = { IconButton({ importing = true }) { Icon(Icons.Rounded.FileUpload, "استيراد") } }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                SoftCard {
                    Text("القوالب تعرّف كيف يتعرف التطبيق على إشعار كل بنك. القوالب المضمّنة تحدد البنك فقط وتعتمد على قواعد عامة؛ لم أتحقق من صيغ رسائل البنوك الفعلية، لذلك جرّب إشعاراً حقيقياً هنا وعدّل القالب عند الحاجة. يمكن تحديث القوالب دون إعادة بناء التطبيق.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton({ testing = true }) { Icon(Icons.Rounded.Science, null); Spacer(Modifier.width(6.dp)); Text("اختبار نص إشعار") }
                        OutlinedButton({ importing = true }) { Text("استيراد قالب JSON") }
                    }
                }
            }
            items(templates, key = { it.id }) { t ->
                SoftCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text(t.bankName, style = MaterialTheme.typography.titleSmall); Text("${t.bankCode} • إصدار ${t.version} • ${if (t.builtIn) "مضمّن" else "مستورد"}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        Switch(t.enabled, { vm.toggleTemplate(t.bankCode, it) })
                    }
                }
            }
        }
    }
    if (importing) {
        var text by remember { mutableStateOf("") }; var msg by remember { mutableStateOf<String?>(null) }
        AlertDialog(onDismissRequest = { importing = false }, title = { Text("استيراد قالب") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(text, { text = it; msg = null }, Modifier.fillMaxWidth().heightIn(min = 160.dp), placeholder = { Text("الصق JSON القالب هنا") })
                msg?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        }, confirmButton = { TextButton({ vm.importTemplate(text) { r -> msg = r.fold({ it }, { "قالب غير صالح: ${it.message}" }); if (r.isSuccess) importing = false } }, enabled = text.isNotBlank()) { Text("استيراد") } }, dismissButton = { TextButton({ importing = false }) { Text("إغلاق") } })
    }
    if (testing) {
        var text by remember { mutableStateOf("") }; var result by remember { mutableStateOf<String?>(null) }
        val scope = rememberCoroutineScope()
        AlertDialog(onDismissRequest = { testing = false }, title = { Text("اختبار نص إشعار") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text("الصق نص إشعار حقيقي. لن يُحفظ ولن يؤثر على أي رصيد.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(text, { text = it; result = null }, Modifier.fillMaxWidth().heightIn(min = 130.dp))
                result?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        }, confirmButton = { TextButton({ scope.launch {
            val p = vm.c.templates.parser().parse(com.masroofi.app.domain.parser.RawMessage("", "", text, System.currentTimeMillis(), null))
            result = buildString {
                appendLine("البنك: ${p.bankName ?: "غير معروف"}")
                appendLine("النوع: ${p.kind?.arabic ?: "غير محدد"}")
                appendLine("المبلغ: ${p.amountHalalas?.let { com.masroofi.app.core.Money.formatSar(it) } ?: "—"}")
                appendLine("الحالة: ${p.status}")
                appendLine("التاجر: ${p.merchant ?: "—"}")
                appendLine("البطاقة/الحساب: ${p.cardLast4 ?: p.accountLast4 ?: "—"}")
                appendLine("المرجع: ${p.reference ?: "—"}")
                appendLine("الرصيد بعد: ${p.balanceAfterHalalas?.let { com.masroofi.app.core.Money.formatSar(it) } ?: "—"}")
                append("ملاحظات: ${p.issues.joinToString("، ") { it.name }.ifBlank { "لا شيء" }}")
            }
        } }, enabled = text.isNotBlank()) { Text("تحليل") } }, dismissButton = { TextButton({ testing = false }) { Text("إغلاق") } })
    }
}

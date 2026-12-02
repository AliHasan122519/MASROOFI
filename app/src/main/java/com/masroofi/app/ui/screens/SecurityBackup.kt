package com.masroofi.app.ui.screens

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.masroofi.app.BuildConfig
import com.masroofi.app.backup.BackupCrypto
import com.masroofi.app.data.repo.SettingKeys
import com.masroofi.app.data.repo.bool
import com.masroofi.app.security.PinManager
import com.masroofi.app.ui.AppViewModel
import com.masroofi.app.ui.components.*
import com.masroofi.app.ui.theme.Palette
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate

@Composable
private fun PinDialog(title: String, confirmNeeded: Boolean, onDismiss: () -> Unit, onDone: (String) -> String?) {
    var a by remember { mutableStateOf("") }; var b by remember { mutableStateOf("") }; var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(a, { a = it.filter(Char::isDigit).take(8) }, label = { Text("الرمز (4–8 أرقام)") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
            if (confirmNeeded) OutlinedTextField(b, { b = it.filter(Char::isDigit).take(8) }, label = { Text("أعد إدخال الرمز") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
            err?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }
    }, confirmButton = { TextButton({
        err = when { a.length < 4 -> "الرمز 4 أرقام على الأقل"; confirmNeeded && a != b -> "الرمزان غير متطابقين"; else -> onDone(a) }
    }) { Text("تأكيد") } }, dismissButton = { TextButton(onDismiss) { Text("إلغاء") } })
}

@Composable
fun PrivacySecurityScreen(vm: AppViewModel, nav: NavController, onSecureChanged: () -> Unit) {
    val ctx = LocalContext.current
    val pin = vm.c.pin
    val st by vm.settings.collectAsState()
    var tick by remember { mutableIntStateOf(0) }
    var dialog by remember { mutableStateOf<String?>(null) }
    var delete by remember { mutableStateOf(false) }
    val canBio = remember { BiometricManager.from(ctx).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS }
    key(tick) {
        ScreenScaffold("الأمان والخصوصية", onBack = { nav.popBackStack() }) { pad ->
            Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SoftCard {
                    Text("قفل التطبيق", style = MaterialTheme.typography.titleSmall)
                    if (!pin.isPinSet) {
                        Text("لم تعيّن رمز دخول. بدون رمز يمكن لأي شخص يفتح جهازك رؤية بياناتك.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Button({ dialog = "set" }, Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("تعيين رمز دخول") }
                    } else {
                        SwitchRow("طلب الرمز عند فتح التطبيق", checked = pin.lockEnabled, onChange = { pin.lockEnabled = it; tick++ })
                        SwitchRow("البصمة / الوجه", if (canBio) "بديل أسرع للرمز؛ الرمز يبقى متاحاً دائماً" else "غير متاحة أو غير مسجلة على هذا الجهاز", pin.biometricEnabled && canBio, { pin.biometricEnabled = it; tick++ }, enabled = canBio && pin.lockEnabled)
                        Text("إعادة القفل بعد الخروج بـ", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
                        val opts = listOf(0 to "فوراً", 30 to "30 ثانية", 60 to "دقيقة", 300 to "5 دقائق")
                        ChipRow(opts.map { it.second to (pin.lockTimeoutSeconds == it.first) }) { pin.lockTimeoutSeconds = opts[it].first; tick++ }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                            OutlinedButton({ dialog = "change" }, Modifier.weight(1f)) { Text("تغيير الرمز") }
                            OutlinedButton({ dialog = "remove" }, Modifier.weight(1f)) { Text("إزالة الرمز", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
                SoftCard {
                    Text("الخصوصية على الشاشة", style = MaterialTheme.typography.titleSmall)
                    SwitchRow("إخفاء الأرصدة والمبالغ", checked = st.bool(SettingKeys.HIDE_BALANCES, false), onChange = { vm.putBool(SettingKeys.HIDE_BALANCES, it) })
                    SwitchRow("منع لقطات الشاشة وإخفاء التطبيق في المهام الأخيرة", checked = pin.secureScreen, onChange = { pin.secureScreen = it; tick++; onSecureChanged() })
                }
                SoftCard {
                    Text("ما الذي يُخزَّن؟", style = MaterialTheme.typography.titleSmall)
                    listOf(
                        "كل بياناتك المالية في قاعدة بيانات على جهازك فقط.",
                        "نص إشعارات البنوك المالية يُحفظ مشفراً بمفتاح Android Keystore؛ رسائل OTP لا تُحفظ.",
                        "لا نخزّن رقم البطاقة كاملاً ولا كلمات مرور البنوك؛ فقط آخر 4 أرقام.",
                        "رمز الدخول لا يُخزَّن، بل بصمة مشتقة محمية بمفتاح غير قابل للتصدير.",
                        "لا يُرسل أي شيء لخادم ما لم تفعّل ميزة سحابية صراحةً (غير مفعّلة افتراضياً)."
                    ).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                SoftCard {
                    Text("منطقة الخطر", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
                    Text("حذف حسابك وكل بياناتك المالية من هذا الجهاز نهائياً. لا يمكن التراجع، فأنشئ نسخة احتياطية أولاً إن أردت.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton({ delete = true }, Modifier.fillMaxWidth().padding(top = 8.dp)) { Icon(Icons.Rounded.DeleteForever, null, tint = MaterialTheme.colorScheme.error); Spacer(Modifier.width(6.dp)); Text("حذف حسابي وكل بياناتي", color = MaterialTheme.colorScheme.error) }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
    when (dialog) {
        "set" -> PinDialog("تعيين رمز الدخول", true, { dialog = null }) { runCatching { pin.setPin(it); pin.lockEnabled = true }.exceptionOrNull()?.message ?: run { dialog = null; tick++; null } }
        "change" -> PinDialog("الرمز الجديد", true, { dialog = null }) { runCatching { pin.setPin(it) }.exceptionOrNull()?.message ?: run { dialog = null; tick++; null } }
        "remove" -> PinDialog("أدخل رمزك الحالي لإزالته", false, { dialog = null }) { code ->
            when (pin.verify(code)) { PinManager.Result.Ok -> { pin.clear(); dialog = null; tick++; null }; is PinManager.Result.Locked -> "محاولات كثيرة، حاول لاحقاً"; else -> "الرمز غير صحيح" }
        }
    }
    if (delete) {
        var word by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { delete = false }, title = { Text("حذف كل البيانات؟") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("سيُحذف الحساب والبطاقات والعمليات والميزانيات والأهداف والإعدادات من هذا الجهاز نهائياً. اكتب كلمة «حذف» للتأكيد.")
                OutlinedTextField(word, { word = it }, singleLine = true)
            }
        }, confirmButton = { TextButton({ vm.deleteEverything { val i = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK); ctx.startActivity(i); android.os.Process.killProcess(android.os.Process.myPid()) } }, enabled = word.trim() == "حذف") { Text("حذف نهائي", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ delete = false }) { Text("إلغاء") } })
    }
}

@Composable
private fun PassphraseDialog(title: String, confirm: Boolean, onDismiss: () -> Unit, onDone: (CharArray) -> Unit) {
    var a by remember { mutableStateOf("") }; var b by remember { mutableStateOf("") }; var show by remember { mutableStateOf(false) }
    val err = when { a.isNotEmpty() && a.length < BackupCrypto.MIN_PASSPHRASE -> "8 أحرف على الأقل"; confirm && b.isNotEmpty() && a != b -> "غير متطابقتين"; else -> null }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (confirm) Text("هذه الكلمة تشفّر النسخة. إن نسيتها لا يمكن استرجاع النسخة بأي طريقة.", style = MaterialTheme.typography.bodySmall, color = Palette.Warn)
            OutlinedTextField(a, { a = it }, label = { Text("كلمة مرور النسخة") }, singleLine = true, visualTransformation = if (show) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(), isError = err != null && a.length < 8, supportingText = { err?.let { Text(it) } })
            if (confirm) OutlinedTextField(b, { b = it }, label = { Text("أعد كلمة المرور") }, singleLine = true, visualTransformation = if (show) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation())
            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(show, { show = it }); Text("إظهار") }
        }
    }, confirmButton = { TextButton({ onDone(a.toCharArray()) }, enabled = a.length >= BackupCrypto.MIN_PASSPHRASE && (!confirm || a == b)) { Text("متابعة") } }, dismissButton = { TextButton(onDismiss) { Text("إلغاء") } })
}

@Composable
fun BackupScreen(vm: AppViewModel, nav: NavController) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var exportDialog by remember { mutableStateOf(false) }
    var exportPass by remember { mutableStateOf<CharArray?>(null) }
    var restoreUri by remember { mutableStateOf<Uri?>(null) }
    var prepared by remember { mutableStateOf<Pair<File, com.masroofi.app.backup.BackupService.Validation>?>(null) }

    val createLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val pass = exportPass; exportPass = null
        if (uri != null && pass != null) scope.launch {
            busy = true
            status = runCatching { ctx.contentResolver.openOutputStream(uri)!!.use { vm.c.backup.export(it, pass) }; "تم إنشاء النسخة المشفرة بنجاح ✓" }.getOrElse { "فشل إنشاء النسخة: ${it.message}" }
            pass.fill('0'); busy = false
        }
    }
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) restoreUri = uri }

    ScreenScaffold("النسخ الاحتياطي والاستعادة", onBack = { nav.popBackStack() }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SoftCard {
                Text("نسخة احتياطية مشفرة", style = MaterialTheme.typography.titleSmall)
                Text("تُنشأ على جهازك وتُحفظ حيث تختار (ذاكرة الجهاز أو Drive بيدك). مشفرة بكلمة مرور تحددها (AES-256-GCM) ولا تُرسل لأي خادم من التطبيق.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button({ exportDialog = true }, Modifier.fillMaxWidth().padding(top = 8.dp), enabled = !busy) { Icon(Icons.Rounded.Backup, null); Spacer(Modifier.width(6.dp)); Text("إنشاء نسخة احتياطية") }
            }
            SoftCard {
                Text("استعادة نسخة", style = MaterialTheme.typography.titleSmall)
                Text("تستبدل كل بياناتك الحالية بمحتوى النسخة ثم يُعاد تشغيل التطبيق. تُفحص سلامة النسخة قبل أي تغيير. رمز الدخول والبصمة لا يدخلان في النسخة. نصوص الإشعارات الخام المشفرة بمفتاح الجهاز لا تُقرأ بعد الاستعادة على جهاز آخر (لا يؤثر ذلك على العمليات والأرصدة).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton({ openLauncher.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth().padding(top = 8.dp), enabled = !busy) { Icon(Icons.Rounded.Restore, null); Spacer(Modifier.width(6.dp)); Text("اختيار نسخة للاستعادة") }
            }
            status?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            SoftCard {
                Text("نسخ سحابي تلقائي", style = MaterialTheme.typography.titleSmall)
                Text("Google Drive / Supabase غير مفعّلين في هذه النسخة. تحتاج إعداد مشروع سحابي وموافقتك الصريحة (انظر README). حالياً استخدم النسخة اليدوية أعلاه.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (exportDialog) PassphraseDialog("كلمة مرور النسخة", true, { exportDialog = false }) { pass ->
        exportDialog = false; exportPass = pass; createLauncher.launch("masroofi-backup-${LocalDate.now()}.msrf")
    }
    restoreUri?.let { uri ->
        PassphraseDialog("كلمة مرور النسخة", false, { restoreUri = null }) { pass ->
            restoreUri = null
            scope.launch {
                busy = true
                status = null
                runCatching { ctx.contentResolver.openInputStream(uri)!!.use { vm.c.backup.prepareRestore(it, pass) } }
                    .onSuccess { prepared = it }.onFailure { status = "تعذرت القراءة: ${it.message}" }
                pass.fill('0'); busy = false
            }
        }
    }
    prepared?.let { (file, v) ->
        AlertDialog(onDismissRequest = { file.delete(); prepared = null }, title = { Text("تأكيد الاستعادة") },
            text = { Text("النسخة سليمة وتحتوي ${v.accounts} حساب و${v.transactions} عملية. ستُستبدل كل بياناتك الحالية بها ويُعاد تشغيل التطبيق. هل تريد المتابعة؟") },
            confirmButton = { TextButton({
                prepared = null
                runCatching { vm.c.backup.commitRestore(file) }.onSuccess {
                    val i = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    ctx.startActivity(i); android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ android.os.Process.killProcess(android.os.Process.myPid()) }, 400)
                }.onFailure { status = "فشلت الاستعادة: ${it.message}" }
            }) { Text("استعادة", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ file.delete(); prepared = null }) { Text("إلغاء") } })
    }
}

@Composable
fun AboutScreen(nav: NavController) {
    ScreenScaffold("حول مصروفي", onBack = { nav.popBackStack() }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SoftCard {
                Row(verticalAlignment = Alignment.CenterVertically) { BrandMark(56); Spacer(Modifier.width(12.dp)); Column { Text("مصروفي | MASROOFI", style = MaterialTheme.typography.titleMedium); Text("الإصدار ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
            }
            SoftCard {
                Text("حدود هذه النسخة (بصراحة)", style = MaterialTheme.typography.titleSmall)
                listOf(
                    "قوالب البنوك المضمّنة تعرّف البنك وتعتمد على قواعد عامة لقراءة الإشعارات؛ لم تُختبر على رسائل البنوك الحقيقية. جرّب إشعارك الحقيقي من «قوالب البنوك» وستظهر أي عملية غير مؤكدة في «تحتاج مراجعة» ولا تُعدّل الرصيد.",
                    "لا يوجد ربط بنكي مباشر (Open Banking). الربط الحقيقي يتطلب مزود خدمة مرخّصاً واشتراكاً وموافقة العميل، ولم يُفعَّل.",
                    "المزامنة السحابية والنسخ التلقائي إلى Drive وتيليجرام وقراءة الفواتير بالكاميرا: هيكل فقط، غير مفعّلة افتراضياً وتتطلب إعداداً وموافقتك.",
                    "المساعد المالي يعمل بقواعد محلية على بياناتك ولا يستخدم نموذجاً سحابياً."
                ).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            SoftCard {
                Text("سياسة الخصوصية", style = MaterialTheme.typography.titleSmall)
                listOf(
                    "البيانات: تُخزَّن بياناتك المالية على جهازك فقط في قاعدة بيانات محلية. لا نجمع تحليلات ولا نرسل بياناتك لأي جهة.",
                    "إشعارات البنوك: تُقرأ بعد منحك إذن «الوصول للإشعارات» وتفعيلك الميزة داخل التطبيق، ومن التطبيقات التي تختارها فقط. تُعالج محلياً وتُخزَّن مشفرة؛ رسائل OTP تُتجاهل ولا تُحفظ.",
                    "ما لا نطلبه: لا نطلب كلمات مرور البنوك ولا رقم البطاقة كاملاً ولا CVV.",
                    "الميزات السحابية: غير مفعّلة افتراضياً؛ إن فعّلتها مستقبلاً فبموافقتك الصريحة وسيُبيَّن ما يُرسل بالضبط.",
                    "حقوقك: يمكنك تصدير تقاريرك، وإنشاء نسخة احتياطية مشفرة، وحذف حسابك وكل بياناتك نهائياً من «الأمان والخصوصية».",
                    "مراجعة قانونية: هذا نص تقني مبدئي وليس استشارة قانونية؛ يلزم اعتماده قانونياً قبل النشر العام."
                ).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            SoftCard {
                Text("الخطوط والتراخيص", style = MaterialTheme.typography.titleSmall)
                Text("خط دبي (Dubai) للعناوين والأرقام: ملف قدّمه مالك المشروع — تحقق من ترخيص تضمينه قبل النشر العام. خط تجوّل (Tajawal) للنصوص: رخصة SIL OFL 1.1. مكتبات AndroidX وCompose وRoom وWorkManager: Apache 2.0.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

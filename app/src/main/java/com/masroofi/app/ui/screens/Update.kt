package com.masroofi.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.masroofi.app.ui.AppViewModel
import com.masroofi.app.ui.components.*
import com.masroofi.app.ui.theme.Palette
import com.masroofi.app.update.UpdateState

/** The home screen only shows the card when there is something to act on. */
fun UpdateState.needsAttention() = this is UpdateState.Available || this is UpdateState.Downloading || this is UpdateState.NeedPermission || this is UpdateState.Installing || (this is UpdateState.Failed && info != null)

/**
 * The update card. [compact] (home screen) only appears when there is something to act on; the full card (settings) also lets
 * the person check by hand. Everything happens inside the app: tap "تحديث الآن" -> download -> Android's confirm dialog -> done.
 */
@Composable
fun UpdateCard(vm: AppViewModel, compact: Boolean, currentVersion: String? = null) {
    val state by vm.update.collectAsState()
    val ctx = LocalContext.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.resumeUpdateInstall() }
    val s = state
    if (compact && (s is UpdateState.Idle || s is UpdateState.Checking || s is UpdateState.UpToDate || (s is UpdateState.Failed && s.info == null))) return
    SoftCard(modifier = Modifier.testTag(if (compact) "update-card" else "update-settings")) {
        when (s) {
            is UpdateState.Idle -> {
                Text("التحديثات", style = MaterialTheme.typography.titleSmall)
                currentVersion?.let { Text("الإصدار الحالي $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Spacer(Modifier.height(8.dp))
                FilledTonalButton(onClick = { vm.checkUpdate() }, Modifier.fillMaxWidth().testTag("update-check")) { Icon(Icons.Rounded.Refresh, null); Spacer(Modifier.width(8.dp)); Text("التحقق من وجود تحديث") }
            }
            is UpdateState.Checking -> Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp); Spacer(Modifier.width(12.dp)); Text("جارٍ التحقق من التحديثات…") }
            is UpdateState.UpToDate -> {
                Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Rounded.CheckCircle, null, tint = Palette.Income); Spacer(Modifier.width(8.dp)); Text("أنت على آخر إصدار (${s.versionName})", Modifier.testTag("update-uptodate")) }
                TextButton(onClick = { vm.checkUpdate() }) { Text("تحقق مرة أخرى") }
            }
            is UpdateState.Available -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Rounded.SystemUpdate, Palette.Income); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) { Text("يتوفر إصدار جديد ${s.info.versionName}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.testTag("update-title")); Text("حسابك وبياناتك تبقى كما هي", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                if (s.info.notes.isNotEmpty()) Text(s.info.notes.take(6).joinToString("\n") { "• $it" }, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                Button(onClick = { vm.startUpdate(s.info) }, Modifier.fillMaxWidth().padding(top = 10.dp).testTag("update-now")) { Icon(Icons.Rounded.Download, null); Spacer(Modifier.width(8.dp)); Text("تحديث الآن") }
            }
            is UpdateState.Downloading -> {
                Text("جارٍ تنزيل ${s.info.versionName}… ${s.percent}%", style = MaterialTheme.typography.titleSmall, modifier = Modifier.testTag("update-progress"))
                LinearProgressIndicator(progress = { s.percent / 100f }, Modifier.fillMaxWidth().padding(top = 8.dp))
            }
            is UpdateState.NeedPermission -> {
                Text("خطوة واحدة لمرة واحدة", style = MaterialTheme.typography.titleSmall)
                Text("اسمح لمصروفي بتثبيت تحديثاته: فعّل «السماح من هذا المصدر» في الشاشة التالية ثم ارجع للتطبيق، وسيكمل التحديث تلقائياً.", style = MaterialTheme.typography.bodySmall)
                Button(onClick = { ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }, Modifier.fillMaxWidth().padding(top = 8.dp).testTag("update-permission")) { Text("السماح بالتثبيت") }
            }
            is UpdateState.Installing -> {
                Text("اكتمل التنزيل. أكّد التثبيت في نافذة النظام لإتمام التحديث.", style = MaterialTheme.typography.titleSmall, modifier = Modifier.testTag("update-installing"))
                if (s.needsTap) Button(onClick = { vm.confirmUpdateInstall() }, Modifier.fillMaxWidth().padding(top = 8.dp).testTag("update-confirm")) { Text("تأكيد التثبيت") }
            }
            is UpdateState.Failed -> {
                Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Rounded.ErrorOutline, null, tint = Palette.Expense); Spacer(Modifier.width(8.dp)); Text(s.message, Modifier.testTag("update-error"), style = MaterialTheme.typography.bodyMedium) }
                OutlinedButton(onClick = { s.info?.let { vm.startUpdate(it) } ?: vm.checkUpdate() }, Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("إعادة المحاولة") }
            }
        }
    }
}

/**
 * Shown over any screen the moment the app opens and a newer version exists: "يتوفر إصدار جديد" -> تحديث الآن -> download -> Android's
 * confirm -> done. "لاحقاً" hides it until the app is opened again; the home banner stays so the person can still update.
 */
@Composable
fun UpdateDialog(vm: AppViewModel) {
    val state by vm.update.collectAsState()
    var dismissedFor by remember { mutableStateOf<Int?>(null) }
    val s = state
    val offered = (s as? UpdateState.Available)?.info?.versionCode
    val show = s.needsAttention() && !(s is UpdateState.Available && dismissedFor == offered)
    if (!show) return
    AlertDialog(
        onDismissRequest = { if (s is UpdateState.Available) dismissedFor = offered },
        confirmButton = {},
        dismissButton = { if (s is UpdateState.Available) TextButton(onClick = { dismissedFor = offered }) { Text("لاحقاً") } },
        text = { Box(Modifier.testTag("update-dialog")) { UpdateCard(vm, compact = true) } }
    )
}

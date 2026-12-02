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


@Composable
fun NotificationsScreen(vm: AppViewModel, nav: NavController) {
    val list by vm.notifications.collectAsState()
    var confirmClear by remember { mutableStateOf(false) }
    ScreenScaffold("الإشعارات", onBack = { nav.popBackStack() }, actions = {
        IconButton({ vm.markAllRead() }) { Icon(Icons.Rounded.DoneAll, "تعليم الكل كمقروء") }
        IconButton({ confirmClear = true }) { Icon(Icons.Rounded.DeleteSweep, "مسح الكل") }
        IconButton({ nav.navigate(Routes.SETTINGS) }) { Icon(Icons.Rounded.Tune, "إعدادات التنبيهات") }
    }) { pad ->
        if (list.isEmpty()) { Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { EmptyState(Icons.Rounded.NotificationsNone, "لا توجد إشعارات", "ستظهر هنا تنبيهات العمليات وحدود التصنيفات والمراجعة.") }; return@ScreenScaffold }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list, key = { it.id }) { n ->
                SoftCard(onClick = {
                    vm.markRead(n.id)
                    when {
                        n.relatedTxId != null -> nav.navigate(Routes.tx(n.relatedTxId))
                        n.type == com.masroofi.app.domain.model.NotificationType.NEEDS_REVIEW -> nav.navigate(Routes.REVIEW)
                        n.type.name.startsWith("BUDGET") -> nav.navigate(Routes.HOME)
                    }
                }) {
                    Row(verticalAlignment = Alignment.Top) {
                        Box(Modifier.padding(top = 6.dp).size(9.dp).clip(androidx.compose.foundation.shape.CircleShape).background(if (n.read) Color.Transparent else MaterialTheme.colorScheme.secondary))
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(n.title, style = MaterialTheme.typography.titleSmall); Text(n.body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(n.createdAt.dateTimeText(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
    if (confirmClear) ConfirmDialog("مسح الإشعارات", "سيُمسح سجل الإشعارات داخل التطبيق فقط ولا تتأثر عملياتك.", "مسح", { vm.clearNotifications() }, { confirmClear = false }, danger = true)
}

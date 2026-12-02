package com.masroofi.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.masroofi.app.data.repo.AssistantReply
import com.masroofi.app.ui.AppViewModel
import com.masroofi.app.ui.components.*
import com.masroofi.app.ui.nav.Routes
import com.masroofi.app.ui.theme.Palette
import kotlinx.coroutines.launch

private data class Msg(val fromUser: Boolean, val text: String, val facts: List<String> = emptyList(), val hints: List<String> = emptyList())

@Composable
fun AssistantScreen(vm: AppViewModel, nav: NavController) {
    val msgs = remember { mutableStateListOf<Msg>() }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    fun ask(q: String) {
        if (q.isBlank() || busy) return
        msgs += Msg(true, q.trim()); input = ""; busy = true
        scope.launch {
            val r: AssistantReply = runCatching { vm.c.assistant.ask(q) }.getOrElse { AssistantReply("تعذر تحليل السؤال: ${it.message}") }
            msgs += Msg(false, r.text, r.facts, r.suggestions); busy = false
        }
    }
    LaunchedEffect(msgs.size) { if (msgs.isNotEmpty()) listState.animateScrollToItem(msgs.lastIndex) }
    ScreenScaffold("المساعد المالي", onBack = { nav.popBackStack() }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).imePadding()) {
            LazyColumn(Modifier.weight(1f), state = listState, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (msgs.isEmpty()) item {
                    SoftCard {
                        Row(verticalAlignment = Alignment.CenterVertically) { IconBadge(Icons.Rounded.AutoAwesome, Palette.Gold); Spacer(Modifier.width(10.dp)); Text("اسألني عن أموالك", style = MaterialTheme.typography.titleMedium) }
                        Text("أجيب من عملياتك المسجلة فقط، ولا أخترع أرقاماً. إن لم أجد بيانات سأقول ذلك.", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("أمثلة:", style = MaterialTheme.typography.labelLarge)
                    listOf("كم صرفت هذا الشهر؟", "كم صرفت على المطاعم؟", "كم بقي من ميزانيتي؟", "ما أكثر تصنيف أنفقت عليه؟", "كم دخلي هذا الشهر؟", "قارن مصروفي بالشهر الماضي", "كم رصيدي الآن؟").forEach { q ->
                        AssistChip(onClick = { ask(q) }, label = { Text(q) }, modifier = Modifier.padding(top = 4.dp))
                    }
                }
                items(msgs) { m -> Bubble(m) { ask(it) } }
                if (busy) item { Text("جارٍ التحليل…", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(input, { input = it }, Modifier.weight(1f), placeholder = { Text("اكتب سؤالك…") }, singleLine = true, shape = RoundedCornerShape(24.dp))
                Spacer(Modifier.width(8.dp))
                FilledIconButton({ ask(input) }, enabled = input.isNotBlank() && !busy) { Icon(Icons.AutoMirrored.Rounded.Send, "إرسال") }
            }
        }
    }
}

@Composable
private fun Bubble(m: Msg, onSuggest: (String) -> Unit) {
    val bg = if (m.fromUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface
    val fg = if (m.fromUser) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (m.fromUser) Arrangement.Start else Arrangement.End) {
        Column(Modifier.widthIn(max = 320.dp).clip(RoundedCornerShape(18.dp)).background(bg).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(m.text, color = fg, style = MaterialTheme.typography.bodyMedium)
            m.facts.forEach { Text("• $it", color = fg, style = MaterialTheme.typography.bodySmall) }
            m.hints.forEach { Text("💡 $it", color = if (m.fromUser) fg else MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.labelMedium) }
        }
    }
}

// ------------------------------------------------------------------------------------------------ notification centre

@Composable
fun NotificationsScreen(vm: AppViewModel, nav: NavController) {
    val list by vm.notifications.collectAsState()
    var confirmClear by remember { mutableStateOf(false) }
    ScreenScaffold("الإشعارات", onBack = { nav.popBackStack() }, actions = {
        IconButton({ vm.markAllRead() }) { Icon(Icons.Rounded.DoneAll, "تعليم الكل كمقروء") }
        IconButton({ confirmClear = true }) { Icon(Icons.Rounded.DeleteSweep, "مسح الكل") }
        IconButton({ nav.navigate(Routes.SETTINGS) }) { Icon(Icons.Rounded.Tune, "إعدادات التنبيهات") }
    }) { pad ->
        if (list.isEmpty()) { Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { EmptyState(Icons.Rounded.NotificationsNone, "لا توجد إشعارات", "ستظهر هنا تنبيهات العمليات والميزانية والفواتير والمراجعة.") }; return@ScreenScaffold }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list, key = { it.id }) { n ->
                SoftCard(onClick = {
                    vm.markRead(n.id)
                    when {
                        n.relatedTxId != null -> nav.navigate(Routes.tx(n.relatedTxId))
                        n.type == com.masroofi.app.domain.model.NotificationType.NEEDS_REVIEW -> nav.navigate(Routes.REVIEW)
                        n.type == com.masroofi.app.domain.model.NotificationType.BILL_DUE -> nav.navigate(Routes.BILLS)
                        n.type.name.startsWith("BUDGET") -> nav.navigate(Routes.BUDGET)
                        n.type == com.masroofi.app.domain.model.NotificationType.GOAL_ACHIEVED -> nav.navigate(Routes.GOALS)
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

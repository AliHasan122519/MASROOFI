package com.masroofi.app.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.masroofi.app.ui.components.*
import com.masroofi.app.ui.theme.DubaiFamily
import com.masroofi.app.ui.theme.Palette
import com.masroofi.app.security.PinManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun BrandMark(size: Int = 96) {
    Box(Modifier.size(size.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape((size * 0.28).dp)).background(Brush.linearGradient(listOf(Palette.Emerald800, Palette.Emerald900))), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.AccountBalanceWallet, null, tint = Palette.Gold, modifier = Modifier.size((size * 0.55).dp))
    }
}

@Composable
fun SplashScreen() {
    val a by animateFloatAsState(1f, tween(900), label = "a")
    val s by animateFloatAsState(1f, spring(dampingRatio = 0.55f, stiffness = 120f), label = "s")
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Palette.Emerald900, Color(0xFF082B21)))), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.alpha(a).scale(0.8f + 0.2f * s)) {
            Box(Modifier.size(104.dp).clip(CircleShape).background(Palette.Gold.copy(alpha = .15f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.AccountBalanceWallet, null, tint = Palette.Gold, modifier = Modifier.size(58.dp))
            }
            Spacer(Modifier.height(18.dp))
            Text("مصروفي", color = Color.White, fontFamily = DubaiFamily, fontSize = 38.sp)
            Text("MASROOFI", color = Palette.Gold, fontFamily = DubaiFamily, fontSize = 13.sp, letterSpacing = 6.sp)
        }
    }
}

private data class Page(val icon: ImageVector, val title: String, val body: String)

@Composable
fun WelcomeScreen(onStart: () -> Unit) {
    val pages = listOf(
        Page(Icons.Rounded.AccountBalanceWallet, "كل أموالك في مكان واحد", "أضف حساباتك وبطاقاتك بأي عدد، وأدخل رصيدك الحالي مرة واحدة فقط."),
        Page(Icons.Rounded.NotificationsActive, "تحديث تلقائي للرصيد", "يقرأ التطبيق إشعارات بنوكك بعد موافقتك، ويحدّث الرصيد فقط بعد التحقق من العملية ومنع تكرارها."),
        Page(Icons.Rounded.Lock, "بياناتك تبقى على جهازك", "المعالجة محلية ومشفّرة، ولا نطلب كلمات مرور البنوك ولا نخزّن أرقام البطاقات الكاملة.")
    )
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding().padding(24.dp)) {
        Spacer(Modifier.height(24.dp))
        HorizontalPager(pager, Modifier.weight(1f)) { i ->
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Box(Modifier.size(150.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                    Icon(pages[i].icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(76.dp))
                }
                Spacer(Modifier.height(32.dp))
                Text(pages[i].title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp))
                Text(pages[i].body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.Center) {
            repeat(pages.size) { i ->
                val w by animateDpAsState(if (pager.currentPage == i) 24.dp else 8.dp, label = "dot")
                Box(Modifier.padding(3.dp).height(8.dp).width(w).clip(CircleShape).background(if (pager.currentPage == i) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline))
            }
        }
        Button(
            onClick = { if (pager.currentPage < pages.lastIndex) scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } else onStart() },
            modifier = Modifier.fillMaxWidth().height(54.dp), shape = MaterialTheme.shapes.medium
        ) { Text(if (pager.currentPage < pages.lastIndex) "التالي" else "ابدأ الآن", style = MaterialTheme.typography.titleSmall) }
    }
}

@Composable
fun SignUpScreen(cloudAvailable: Boolean, onCreate: (name: String, email: String?) -> Unit) {
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var agreed by remember { mutableStateOf(false) }
    val emailOk = email.isBlank() || android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Spacer(Modifier.height(8.dp))
        BrandMark(72)
        Text("إنشاء حسابك", style = MaterialTheme.typography.headlineMedium)
        Text("ينشأ حسابك على هذا الجهاز ويعمل بدون إنترنت. ${if (cloudAvailable) "" else "المزامنة السحابية غير مفعّلة حالياً (تحتاج إعداد Supabase في المشروع)."}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(name, { name = it }, label = { Text("الاسم") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small, leadingIcon = { Icon(Icons.Rounded.Person, null) })
        OutlinedTextField(email, { email = it }, label = { Text("البريد الإلكتروني (اختياري)") }, singleLine = true, isError = !emailOk, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Email), leadingIcon = { Icon(Icons.Rounded.Email, null) },
            supportingText = { if (!emailOk) Text("صيغة البريد غير صحيحة") else Text("يُستخدم فقط لحسابك السحابي عند تفعيله") })
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(agreed, { agreed = it })
            Text("أوافق على سياسة الخصوصية وأفهم أن قراءة الإشعارات اختيارية وتتم محلياً.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        }
        Button(onClick = { onCreate(name, email.takeIf { it.isNotBlank() }) }, enabled = name.isNotBlank() && agreed && emailOk, modifier = Modifier.fillMaxWidth().height(54.dp), shape = MaterialTheme.shapes.medium) { Text("متابعة") }
    }
}

/** Sign-in screen for a returning user = unlock with PIN or biometrics. */
@Composable
fun LockScreen(pin: PinManager, userName: String, onBiometric: (() -> Unit)?, onUnlocked: () -> Unit) {
    var code by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var lockedFor by remember { mutableStateOf(0L) }
    LaunchedEffect(lockedFor) { if (lockedFor > 0) { delay(1000); lockedFor-- ; if (lockedFor == 0L) message = null } }
    LaunchedEffect(Unit) { onBiometric?.invoke() }
    fun submit() {
        when (val r = pin.verify(code)) {
            PinManager.Result.Ok -> onUnlocked()
            is PinManager.Result.Wrong -> { message = "الرمز غير صحيح"; code = "" }
            is PinManager.Result.Locked -> { lockedFor = r.seconds; message = "محاولات كثيرة. انتظر ${r.seconds} ثانية"; code = "" }
        }
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(32.dp))
        BrandMark(72)
        Spacer(Modifier.height(16.dp))
        Text("مرحباً $userName", style = MaterialTheme.typography.headlineSmall)
        Text("أدخل رمز الدخول لفتح مصروفي", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(maxOf(4, code.length.coerceAtMost(8))) { i -> Box(Modifier.size(14.dp).clip(CircleShape).background(if (i < code.length) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)) }
        }
        Text(message ?: " ", color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.weight(1f))
        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "bio", "0", "del")
        keys.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                row.forEach { k ->
                    Box(Modifier.size(70.dp).clip(CircleShape).background(if (k == "bio" && onBiometric == null) Color.Transparent else MaterialTheme.colorScheme.surface)
                        .let { m -> if (k == "bio" && onBiometric == null) m else m.clickable {
                            if (lockedFor > 0) return@clickable
                            when (k) { "del" -> code = code.dropLast(1); "bio" -> onBiometric?.invoke(); else -> if (code.length < 8) code += k }
                        } }, contentAlignment = Alignment.Center) {
                        when (k) {
                            "del" -> Icon(Icons.Rounded.Backspace, "حذف")
                            "bio" -> if (onBiometric != null) Icon(Icons.Rounded.Fingerprint, "بصمة", tint = MaterialTheme.colorScheme.primary)
                            else -> Text(k, fontFamily = DubaiFamily, fontSize = 24.sp)
                        }
                    }
                }
            }
        }
        Button(onClick = ::submit, enabled = code.length >= 4 && lockedFor == 0L, modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(52.dp), shape = MaterialTheme.shapes.medium) { Text("دخول") }
    }
}

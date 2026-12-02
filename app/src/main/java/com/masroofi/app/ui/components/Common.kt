package com.masroofi.app.ui.components

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.masroofi.app.ui.theme.DubaiFamily
import com.masroofi.app.ui.theme.Palette

/** Shows an amount, or bullets when the user hid balances. Figures use the Dubai face and are always LTR-isolated. */
@Composable
fun MoneyText(
    halalas: Long, modifier: Modifier = Modifier, color: Color = Color.Unspecified, sizeSp: Int = 16, signed: Boolean = false,
    forceVisible: Boolean = false, weight: FontWeight = FontWeight.Bold
) {
    val hide = LocalHideBalances.current && !forceVisible
    val sign = if (signed) (if (halalas > 0) "+" else if (halalas < 0) "" else "") else ""
    val text = if (hide) "••••••" else "‎$sign${halalas.sar()}"
    Text(text, modifier, color = color, fontFamily = DubaiFamily, fontWeight = weight, fontSize = sizeSp.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
fun ScreenScaffold(
    title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {},
    floating: @Composable () -> Unit = {}, content: @Composable (PaddingValues) -> Unit
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "رجوع") } },
                actions = actions,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background, scrolledContainerColor = MaterialTheme.colorScheme.background)
            )
        },
        floatingActionButton = floating, content = content
    )
}

@Composable
fun SoftCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = MaterialTheme.shapes.medium
    val base = modifier.fillMaxWidth().shadow(2.dp, shape, ambientColor = Color(0x14000000), spotColor = Color(0x1A000000)).clip(shape)
    Surface(
        modifier = if (onClick != null) base.clickable(onClick = onClick) else base,
        color = MaterialTheme.colorScheme.surface, shape = shape, tonalElevation = 0.dp
    ) { Column(Modifier.padding(16.dp), content = content) }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) TextButton(onClick = onAction) { Text(action, color = MaterialTheme.colorScheme.secondary) }
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, hint: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(72.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(34.dp))
        }
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (action != null && onAction != null) Button(onClick = onAction) { Text(action) }
    }
}

@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier, filled: Boolean = false) {
    Surface(modifier, shape = RoundedCornerShape(50), color = if (filled) color else color.copy(alpha = 0.14f)) {
        Text(text, Modifier.padding(horizontal = 10.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall, color = if (filled) Color.White else color)
    }
}

@Composable
fun IconBadge(icon: ImageVector, color: Color, size: Int = 44) {
    Box(Modifier.size(size.dp).clip(RoundedCornerShape(14.dp)).background(color.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = color, modifier = Modifier.size((size * 0.52).dp))
    }
}

/** Amount entry that accepts Western, Arabic-Indic and Persian digits and shows the parsed value. */
@Composable
fun AmountField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, allowNegative: Boolean = false, error: String? = null) {
    OutlinedTextField(
        value = value, onValueChange = { v -> onChange(v.filter { it.isDigit() || it in ".,٫٬" || (allowNegative && it == '-') || it in '٠'..'٩' || it in '۰'..'۹' }) },
        label = { Text(label) }, singleLine = true, modifier = modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), suffix = { Text("ر.س") },
        isError = error != null, supportingText = { error?.let { Text(it) } },
        shape = MaterialTheme.shapes.small
    )
}

fun parseAmountInput(s: String): Long? {
    val neg = s.trim().startsWith("-")
    val v = com.masroofi.app.core.AmountParser.parse(s.trim().removePrefix("-"))?.halalas ?: return null
    return if (neg) -v else v
}

@Composable
fun Hero(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Box(
        modifier.fillMaxWidth().shadow(8.dp, RoundedCornerShape(28.dp), ambientColor = Palette.Emerald900.copy(alpha = .3f), spotColor = Palette.Emerald900.copy(alpha = .35f))
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(listOf(Palette.Emerald900, Palette.Emerald800, Color(0xFF0D4A37))))
    ) {
        // subtle gold arc detail
        androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
            drawCircle(Palette.Gold.copy(alpha = 0.10f), radius = size.minDimension * 0.7f, center = androidx.compose.ui.geometry.Offset(size.width * 0.05f, -size.height * 0.1f))
            drawCircle(Palette.Gold.copy(alpha = 0.07f), radius = size.minDimension * 0.45f, center = androidx.compose.ui.geometry.Offset(size.width * 0.95f, size.height * 1.05f))
        }
        Column(Modifier.padding(20.dp), content = content)
    }
}

@Composable
fun LabeledRow(label: String, value: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        value()
    }
}

@Composable
fun LabeledText(label: String, value: String) = LabeledRow(label) { Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2) }

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit, danger: Boolean = false) {
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(text) },
        confirmButton = { TextButton(onClick = { onConfirm(); onDismiss() }) { Text(confirm, color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

@Composable
fun SwitchRow(title: String, subtitle: String? = null, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Composable
fun ChipRow(items: List<Pair<String, Boolean>>, onClick: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEachIndexed { i, (label, selected) ->
            FilterChip(selected = selected, onClick = { onClick(i) }, label = { Text(label) })
        }
    }
}

fun colorOf(argb: Long) = Color(argb.toInt())

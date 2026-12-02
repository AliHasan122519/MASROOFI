package com.masroofi.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.masroofi.app.core.Periods
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> DropdownField(
    label: String, options: List<T>, selected: T?, text: (T) -> String, onSelect: (T) -> Unit,
    modifier: Modifier = Modifier, error: String? = null, placeholder: String = "اختر"
) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(open, { open = !open }, modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = if (selected != null) text(selected) else if (options.any { it == null }) text(options.first { it == null }) else "", onValueChange = {}, readOnly = true, label = { Text(label) },
            placeholder = { Text(placeholder) }, isError = error != null, supportingText = { error?.let { Text(it) } },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) }, shape = MaterialTheme.shapes.small,
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
        )
        ExposedDropdownMenu(open, { open = false }) {
            options.forEach { o -> DropdownMenuItem({ Text(text(o)) }, { onSelect(o); open = false }) }
        }
    }
}

/** Read-only field that opens a Material date picker. [millis] is an instant; the picked day keeps the current time-of-day. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(label: String, millis: Long, onChange: (Long) -> Unit, modifier: Modifier = Modifier, allowFuture: Boolean = false) {
    var show by remember { mutableStateOf(false) }
    Box(modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = millis.dateText(), onValueChange = {}, readOnly = true, label = { Text(label) }, singleLine = true,
            trailingIcon = { Icon(Icons.Rounded.CalendarMonth, null) }, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()
        )
        Box(Modifier.matchParentSize().clip(MaterialTheme.shapes.small).clickable { show = true })
    }
    if (show) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = Periods.today(millis).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    if (allowFuture) return true
                    val d = Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate()
                    return !d.isAfter(Periods.today(System.currentTimeMillis()))
                }
            }
        )
        DatePickerDialog(
            onDismissRequest = { show = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { utc ->
                        val d: LocalDate = Instant.ofEpochMilli(utc).atZone(ZoneOffset.UTC).toLocalDate()
                        val now = System.currentTimeMillis()
                        onChange(if (d == Periods.today(now)) now else Periods.startOfDay(d) + 12 * 3_600_000L)
                    }
                    show = false
                }) { Text("تأكيد") }
            },
            dismissButton = { TextButton(onClick = { show = false }) { Text("إلغاء") } }
        ) { DatePicker(state) }
    }
}

val PaletteChoices = listOf(0xFF0B3D2E, 0xFF14704F, 0xFF0A4D8C, 0xFF1B3A6B, 0xFF7A4B1E, 0xFF283593, 0xFF4A148C, 0xFF5E35B1, 0xFFB71C1C, 0xFFE65100, 0xFF006064, 0xFF455A64)

@Composable
fun ColorPicker(selected: Long, onSelect: (Long) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PaletteChoices.forEach { c ->
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(colorOf(c)).clickable { onSelect(c) }
            ) { if (c == selected) Box(Modifier.align(androidx.compose.ui.Alignment.Center).size(12.dp).clip(CircleShape).background(Color.White)) }
        }
    }
}

package com.masroofi.app.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.masroofi.app.core.Money
import com.masroofi.app.ui.theme.Palette
import kotlin.math.*

data class ChartSeries(val name: String, val values: List<Long>, val color: Color)
data class DonutSlice(val label: String, val value: Long, val color: Color)

/** Interactive line/area chart: touch or drag to inspect a day. Time axis is kept left-to-right (data convention). */
@Composable
fun LineAreaChart(labels: List<String>, series: List<ChartSeries>, modifier: Modifier = Modifier, height: Int = 190) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        val n = labels.size
        if (n < 2 || series.all { s -> s.values.all { it == 0L } }) {
            Box(modifier.fillMaxWidth().height(height.dp), contentAlignment = Alignment.Center) {
                Text("لا توجد حركة كافية لعرض الرسم", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
            return@CompositionLocalProvider
        }
        var selected by remember(labels, series) { mutableStateOf<Int?>(null) }
        val progress by animateFloatAsState(1f, tween(700, easing = FastOutSlowInEasing), label = "line")
        val measurer = rememberTextMeasurer()
        val axis = MaterialTheme.colorScheme.onSurfaceVariant
        val grid = MaterialTheme.colorScheme.outlineVariant
        val surface = MaterialTheme.colorScheme.surface
        val tipStyle = TextStyle(fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface)
        val maxV = max(1L, series.maxOf { it.values.maxOrNull() ?: 0L }).let { niceCeil(it) }
        Column(modifier) {
            Canvas(
                Modifier.fillMaxWidth().height(height.dp)
                    .pointerInput(n) { detectTapGestures { o -> selected = indexAt(o.x, size.width.toFloat(), n, 36f) } }
                    .pointerInput(n) { detectDragGestures(onDragEnd = {}, onDrag = { c, _ -> selected = indexAt(c.position.x, size.width.toFloat(), n, 36f) }) }
            ) {
                val left = 36f; val bottom = size.height - 22f; val top = 10f; val right = size.width - 6f
                val w = right - left; val h = bottom - top
                for (i in 0..3) {
                    val y = top + h * i / 3f
                    drawLine(grid, Offset(left, y), Offset(right, y), 1f)
                    val v = maxV - maxV * i / 3
                    val t = measurer.measure(Money.compact(v), TextStyle(fontSize = 9.sp, color = axis))
                    drawText(t, topLeft = Offset(0f, y - t.size.height / 2f))
                }
                val idxs = listOf(0, n / 2, n - 1).distinct()
                idxs.forEach { i ->
                    val t = measurer.measure(labels[i], TextStyle(fontSize = 9.sp, color = axis))
                    val x = left + w * i / (n - 1f)
                    drawText(t, topLeft = Offset((x - t.size.width / 2f).coerceIn(0f, size.width - t.size.width), bottom + 4f))
                }
                series.forEach { s ->
                    val pts = s.values.mapIndexed { i, v -> Offset(left + w * i / (n - 1f), bottom - h * (v.toFloat() / maxV) * progress) }
                    val line = smoothPath(pts)
                    val area = Path().apply { addPath(line); lineTo(pts.last().x, bottom); lineTo(pts.first().x, bottom); close() }
                    drawPath(area, Brush.verticalGradient(listOf(s.color.copy(alpha = 0.22f), s.color.copy(alpha = 0f)), startY = top, endY = bottom))
                    drawPath(line, s.color, style = Stroke(width = 3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                selected?.let { i ->
                    val x = left + w * i / (n - 1f)
                    drawLine(axis.copy(alpha = .5f), Offset(x, top), Offset(x, bottom), 1.5f)
                    series.forEach { s ->
                        val y = bottom - h * (s.values[i].toFloat() / maxV)
                        drawCircle(surface, 7f, Offset(x, y)); drawCircle(s.color, 5f, Offset(x, y))
                    }
                    val lines = listOf(labels[i]) + series.map { "${it.name}: ${Money.format(it.values[i])}" }
                    val layouts = lines.map { measurer.measure(it, tipStyle) }
                    val tw = layouts.maxOf { it.size.width } + 20f; val th = layouts.sumOf { it.size.height } + 16f
                    val tx = (x - tw / 2f).coerceIn(left, size.width - tw)
                    drawRoundRect(surface, Offset(tx, top), Size(tw, th), androidx.compose.ui.geometry.CornerRadius(14f))
                    drawRoundRect(grid, Offset(tx, top), Size(tw, th), androidx.compose.ui.geometry.CornerRadius(14f), style = Stroke(1.5f))
                    var yy = top + 8f
                    layouts.forEach { l -> drawText(l, topLeft = Offset(tx + 10f, yy)); yy += l.size.height }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.Center) {
                series.forEach { s ->
                    Box(Modifier.padding(horizontal = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(s.color)); Spacer(Modifier.width(6.dp))
                            Text(s.name, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}

private fun indexAt(x: Float, width: Float, n: Int, left: Float): Int {
    val w = width - left - 6f
    return (((x - left) / w) * (n - 1)).roundToInt().coerceIn(0, n - 1)
}

private fun niceCeil(v: Long): Long {
    val r = v / 100.0
    val pow = 10.0.pow(floor(log10(max(r, 1.0))))
    val m = r / pow
    val nice = when { m <= 1 -> 1.0; m <= 2 -> 2.0; m <= 2.5 -> 2.5; m <= 5 -> 5.0; else -> 10.0 }
    return (nice * pow * 100).toLong()
}

private fun smoothPath(pts: List<Offset>): Path = Path().apply {
    if (pts.isEmpty()) return@apply
    moveTo(pts[0].x, pts[0].y)
    for (i in 1 until pts.size) {
        val p0 = pts[i - 1]; val p1 = pts[i]
        val cx = (p0.x + p1.x) / 2f
        cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
    }
}

/** Donut with tap-to-select slice; centre shows the selected slice (or the total). */
@Composable
fun DonutChart(slices: List<DonutSlice>, modifier: Modifier = Modifier, size: Int = 180, centerTitle: String = "الإجمالي", hideValues: Boolean = false) {
    val total = slices.sumOf { it.value }.coerceAtLeast(1)
    var selected by remember(slices) { mutableStateOf<Int?>(null) }
    val anim by animateFloatAsState(1f, tween(800, easing = FastOutSlowInEasing), label = "donut")
    Box(modifier.size(size.dp), contentAlignment = Alignment.Center) {
        Canvas(
            Modifier.fillMaxSize().pointerInput(slices) {
                detectTapGestures { o ->
                    val c = Offset(this.size.width / 2f, this.size.height / 2f)
                    val dx = o.x - c.x; val dy = o.y - c.y
                    val dist = sqrt(dx * dx + dy * dy)
                    val r = min(this.size.width, this.size.height) / 2f
                    if (dist < r * 0.5f || dist > r) { selected = null; return@detectTapGestures }
                    var ang = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat() + 90f
                    if (ang < 0) ang += 360f
                    var acc = 0f
                    selected = slices.indexOfFirst { s -> val sw = 360f * s.value / total; val hit = ang >= acc && ang < acc + sw; acc += sw; hit }.takeIf { it >= 0 }
                }
            }
        ) {
            val stroke = this.size.minDimension * 0.17f
            val rect = Size(this.size.minDimension - stroke, this.size.minDimension - stroke)
            val tl = Offset(stroke / 2f, stroke / 2f)
            var start = -90f
            slices.forEachIndexed { i, s ->
                val sweep = 360f * s.value / total * anim
                val gap = if (slices.size > 1) 2.5f else 0f
                val sel = selected == i
                drawArc(s.color.copy(alpha = if (selected == null || sel) 1f else 0.35f), start + gap / 2, max(0.5f, sweep - gap), false, tl, rect,
                    style = Stroke(stroke * (if (sel) 1.12f else 1f), cap = StrokeCap.Butt))
                start += sweep
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val s = selected?.let { slices.getOrNull(it) }
            Text(s?.label ?: centerTitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Text(if (hideValues) "••••" else "‎" + Money.compact(s?.value ?: slices.sumOf { it.value }), style = MaterialTheme.typography.titleMedium)
            if (s != null) Text("${s.value * 100 / total}%", style = MaterialTheme.typography.labelSmall, color = s.color)
        }
    }
}

/** Grouped bars (e.g. income vs expense per month) with value labels. */
@Composable
fun BarGroupChart(labels: List<String>, series: List<ChartSeries>, modifier: Modifier = Modifier, height: Int = 190) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        if (labels.isEmpty() || series.all { s -> s.values.all { it == 0L } }) {
            Box(modifier.fillMaxWidth().height(height.dp), contentAlignment = Alignment.Center) { Text("لا توجد بيانات للمقارنة", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            return@CompositionLocalProvider
        }
        var selected by remember(labels, series) { mutableStateOf<Int?>(null) }
        val anim by animateFloatAsState(1f, tween(700, easing = FastOutSlowInEasing), label = "bars")
        val measurer = rememberTextMeasurer()
        val axis = MaterialTheme.colorScheme.onSurfaceVariant
        val maxV = niceCeil(max(1L, series.maxOf { it.values.maxOrNull() ?: 0L }))
        Column(modifier) {
            Canvas(Modifier.fillMaxWidth().height(height.dp).pointerInput(labels) {
                detectTapGestures { o -> selected = ((o.x / size.width) * labels.size).toInt().coerceIn(0, labels.size - 1) }
            }) {
                val bottom = size.height - 22f; val top = 14f; val h = bottom - top
                val gw = size.width / labels.size
                labels.forEachIndexed { gi, lab ->
                    val barW = (gw * 0.7f) / series.size
                    series.forEachIndexed { si, s ->
                        val v = s.values.getOrElse(gi) { 0 }
                        val bh = h * (v.toFloat() / maxV) * anim
                        val x = gi * gw + gw * 0.15f + si * barW
                        drawRoundRect(s.color.copy(alpha = if (selected == null || selected == gi) 1f else 0.4f), Offset(x + 2f, bottom - bh), Size(barW - 4f, bh), androidx.compose.ui.geometry.CornerRadius(8f))
                        if (selected == gi && v > 0) {
                            val t = measurer.measure(Money.compact(v), TextStyle(fontSize = 10.sp, color = s.color))
                            drawText(t, topLeft = Offset(x + (barW - t.size.width) / 2f, max(0f, bottom - bh - t.size.height - 2f)))
                        }
                    }
                    val t = measurer.measure(lab, TextStyle(fontSize = 10.sp, color = axis))
                    drawText(t, topLeft = Offset(gi * gw + (gw - t.size.width) / 2f, bottom + 4f))
                }
                drawLine(axis.copy(alpha = .3f), Offset(0f, bottom), Offset(size.width, bottom), 1f)
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.Center) {
                series.forEach { s ->
                    Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(s.color)); Spacer(Modifier.width(6.dp)); Text(s.name, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
fun ProgressBar(fraction: Float, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary, height: Int = 10, track: Color = MaterialTheme.colorScheme.surfaceVariant) {
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(600), label = "pb")
    Box(modifier.fillMaxWidth().height(height.dp).clip(RoundedCornerShape(50)).background(track)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(f).clip(RoundedCornerShape(50)).background(color))
    }
}

@Composable
fun ProgressRing(fraction: Float, modifier: Modifier = Modifier, size: Int = 84, color: Color = Palette.Emerald700, label: String? = null) {
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(800), label = "ring")
    val track = MaterialTheme.colorScheme.surfaceVariant
    Box(modifier.size(size.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val st = this.size.minDimension * 0.13f
            val r = Size(this.size.minDimension - st, this.size.minDimension - st)
            drawArc(track, 0f, 360f, false, Offset(st / 2, st / 2), r, style = Stroke(st))
            drawArc(color, -90f, 360f * f, false, Offset(st / 2, st / 2), r, style = Stroke(st, cap = StrokeCap.Round))
        }
        Text(label ?: "${(f * 100).roundToInt()}%", style = MaterialTheme.typography.titleSmall)
    }
}

fun budgetColor(pct: Int): Color = when { pct >= 100 -> Palette.Expense; pct >= 90 -> Color(0xFFE67E22); pct >= 70 -> Palette.Warn; else -> Palette.Emerald700 }

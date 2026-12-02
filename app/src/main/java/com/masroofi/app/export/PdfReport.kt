package com.masroofi.app.export

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import com.masroofi.app.R
import com.masroofi.app.core.Money
import com.masroofi.app.core.Periods
import com.masroofi.app.domain.model.TxDirection
import com.masroofi.app.domain.model.TxStatus
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.time.format.DateTimeFormatter

/** A4 PDF generated with the platform PdfDocument. Text goes through StaticLayout (RTL paragraph direction) so Arabic shapes and orders correctly. */
class PdfReport(private val context: Context) {
    private val W = 595; private val H = 842; private val M = 36f
    private val emerald = Color.parseColor("#0B3D2E"); private val gold = Color.parseColor("#C9A24B"); private val ink = Color.parseColor("#16231D"); private val muted = Color.parseColor("#6B7A72")
    private val inc = Color.parseColor("#14704F"); private val exp = Color.parseColor("#C0392B")
    private val dubai: Typeface = ResourcesCompat.getFont(context, R.font.dubai_bold) ?: Typeface.DEFAULT_BOLD
    private val body: Typeface = ResourcesCompat.getFont(context, R.font.tajawal_regular) ?: Typeface.DEFAULT
    private val dt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(Periods.ZONE)

    private fun paint(size: Float, color: Int = ink, face: Typeface = body) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; this.color = color; typeface = face }

    /** Where pages are drawn. Production = PdfDocument; tests use bitmaps so the layout can be inspected without a device. */
    interface PageSink { fun start(number: Int): Canvas; fun finish(number: Int) }
    private class Pg(val number: Int, val canvas: Canvas)

    private lateinit var sink: PageSink
    private var pg: Pg? = null
    private var y = 0f
    private var pageNo = 0

    private fun newPage() {
        pg?.let { footer(it); sink.finish(it.number) }
        pageNo++; pg = Pg(pageNo, sink.start(pageNo)); y = M
    }
    private fun footer(p: Pg) {
        val f = paint(8f, muted)
        p.canvas.drawLine(M, H - 30f, W - M, H - 30f, Paint().apply { color = Color.LTGRAY; strokeWidth = 0.5f })
        drawText(p.canvas, "مصروفي — تقرير مولّد محلياً على جهازك • صفحة ${p.number}", M, H - 26f, W - 2 * M, f, center = true)
    }
    private fun ensure(h: Float) { if (pg == null || y + h > H - 40f) newPage() }

    /** Draws text in a box of [width] (RTL paragraph direction, right aligned unless [center] / [left]). Returns height used. */
    private fun drawText(c: Canvas, text: String, x: Float, top: Float, width: Float, p: TextPaint, center: Boolean = false, left: Boolean = false, maxLines: Int = 3): Float {
        val align = when { center -> Layout.Alignment.ALIGN_CENTER; left -> Layout.Alignment.ALIGN_OPPOSITE; else -> Layout.Alignment.ALIGN_NORMAL }
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, p, width.toInt().coerceAtLeast(1))
            .setAlignment(align).setTextDirection(TextDirectionHeuristics.RTL).setEllipsize(TextUtils.TruncateAt.END).setMaxLines(maxLines).build()
        c.save(); c.translate(x, top); layout.draw(c); c.restore()
        return layout.height.toFloat()
    }

    private fun sar(h: Long) = "‎" + Money.formatSar(h)

    fun write(d: ReportData, out: File) {
        val doc = PdfDocument(); val open = HashMap<Int, PdfDocument.Page>()
        try {
            render(d, object : PageSink {
                override fun start(number: Int): Canvas = doc.startPage(PdfDocument.PageInfo.Builder(W, H, number).create()).also { open[number] = it }.canvas
                override fun finish(number: Int) { open.remove(number)?.let { doc.finishPage(it) } }
            })
            FileOutputStream(out).use { doc.writeTo(it) }
        } finally { doc.close() }
    }

    fun render(d: ReportData, pageSink: PageSink) {
        sink = pageSink; pg = null; pageNo = 0
        newPage()
        val c = pg!!.canvas
        // header band
        c.drawRect(RectF(0f, 0f, W.toFloat(), 92f), Paint().apply { color = emerald })
        c.drawRect(RectF(0f, 92f, W.toFloat(), 95f), Paint().apply { color = gold })
        drawText(c, "مصروفي | MASROOFI", M, 18f, W - 2 * M, paint(20f, Color.WHITE, dubai))
        drawText(c, "${d.title} — ${d.periodLabel}", M, 50f, W - 2 * M, paint(12f, Color.parseColor("#F1E3BC")))
        drawText(c, "الحساب: ${d.accountLabel} • أُنشئ في ${dt.format(Instant.ofEpochMilli(d.generatedAt))}", M, 68f, W - 2 * M, paint(9f, Color.WHITE))
        y = 110f

        val s = d.summary
        // KPI row
        val kpis = listOf("الدخل" to sar(s.income), "صافي المصروف" to sar(s.netExpense), "الادخار" to sar(s.savings), "نسبة الادخار" to (s.savingsRatePct?.let { "‎$it%" } ?: "—"))
        val bw = (W - 2 * M - 3 * 8f) / 4
        kpis.forEachIndexed { i, (label, value) ->
            val left = W - M - (i + 1) * bw - i * 8f
            c.drawRoundRect(RectF(left, y, left + bw, y + 54f), 10f, 10f, Paint().apply { color = Color.parseColor("#F2EDE0") })
            drawText(c, label, left + 6, y + 8f, bw - 12, paint(9f, muted), center = true, maxLines = 1)
            drawText(c, value, left + 6, y + 26f, bw - 12, paint(12f, if (i == 0) inc else if (i == 1) exp else ink, dubai), center = true, maxLines = 1)
        }
        y += 68f
        val line = paint(10f)
        listOf("المبالغ المستردة (خُصمت من المصروف)" to sar(s.refunds), "إجمالي المصروف قبل الاسترداد" to sar(s.grossExpense), "متوسط المصروف اليومي" to sar(s.avgDailyExpense), "عدد العمليات" to "${s.txCount}").forEach { (k, v) ->
            drawText(pg!!.canvas, k, W / 2f, y, W / 2f - M, line); drawText(pg!!.canvas, v, M, y, W / 2f - M, line, left = true); y += 15f
        }
        s.topSpendDay?.let { drawText(pg!!.canvas, "أعلى يوم إنفاقاً: ${it.date} (${sar(it.expense)})", M, y, W - 2 * M, line); y += 15f }
        y += 8f

        // categories
        section("المصروفات حسب التصنيف")
        val total = s.byCategory.sumOf { it.total }.coerceAtLeast(1)
        if (s.byCategory.isEmpty()) { drawText(pg!!.canvas, "لا توجد مصروفات في هذه الفترة.", M, y, W - 2 * M, line); y += 18f }
        s.byCategory.forEach { cat ->
            ensure(20f)
            val cv = pg!!.canvas
            val pct = (cat.total * 100 / total).toInt()
            drawText(cv, d.categoryNames[cat.categoryId] ?: "بدون تصنيف", W / 2f + 40f, y, W / 2f - M - 40f, line, maxLines = 1)
            drawText(cv, "${sar(cat.total)}  (\u200E$pct%)", M, y, 150f, line, left = true, maxLines = 1)
            val barLeft = M + 155f; val barRight = W / 2f + 34f
            cv.drawRoundRect(RectF(barLeft, y + 3f, barRight, y + 11f), 4f, 4f, Paint().apply { color = Color.parseColor("#E6E1D2") })
            cv.drawRoundRect(RectF(barRight - (barRight - barLeft) * pct / 100f, y + 3f, barRight, y + 11f), 4f, 4f, Paint().apply { color = emerald })
            y += 18f
        }
        y += 6f
        if (s.topMerchants.isNotEmpty()) {
            section("أعلى التجار إنفاقاً")
            s.topMerchants.take(8).forEach { m ->
                ensure(16f); drawText(pg!!.canvas, m.merchant ?: "—", W / 2f, y, W / 2f - M, line, maxLines = 1); drawText(pg!!.canvas, "${sar(m.total)} • ${m.count}", M, y, W / 2f - M, line, left = true, maxLines = 1); y += 15f
            }
            y += 6f
        }

        // transactions table
        section("سجل العمليات")
        val cols = listOf(M, M + 62f, M + 150f, M + 300f, M + 380f) // x of: amount, date, title(right-aligned region), ...
        fun row(date: String, title: String, cat: String, kind: String, amount: String, header: Boolean = false, color: Int = ink) {
            ensure(18f)
            val cv = pg!!.canvas; val p = paint(if (header) 9f else 8.5f, if (header) Color.WHITE else color, if (header) dubai else body)
            if (header) cv.drawRect(RectF(M, y - 2f, W - M, y + 14f), Paint().apply { this.color = emerald })
            drawText(cv, title, W - M - 190f, y, 186f, p, maxLines = 1)
            drawText(cv, cat, W - M - 290f, y, 96f, p, maxLines = 1)
            drawText(cv, kind, W - M - 350f, y, 58f, p, maxLines = 1)
            drawText(cv, date, M + 78f, y, 100f, p, maxLines = 1, left = true)
            drawText(cv, amount, M, y, 76f, p, maxLines = 1, left = true)
            y += 16f
        }
        row("التاريخ", "الوصف", "التصنيف", "النوع", "المبلغ", header = true)
        d.transactions.forEach { t ->
            val sign = if (t.direction == TxDirection.CREDIT) "+" else "-"
            val dim = t.status != TxStatus.POSTED || t.reversedById != null
            row(dt.format(Instant.ofEpochMilli(t.occurredAt)), t.title, d.categoryNames[t.categoryId] ?: "—", t.treatment.arabic + if (t.status == TxStatus.PENDING) " (معلقة)" else if (t.reversedById != null) " (معكوسة)" else "", "‎$sign${Money.format(t.amount)}",
                color = when { dim -> muted; t.direction == TxDirection.CREDIT -> inc else -> exp })
        }
        if (d.transactions.isEmpty()) { drawText(pg!!.canvas, "لا توجد عمليات.", M, y, W - 2 * M, line); y += 16f }
        ensure(30f)
        y += 8f
        drawText(pg!!.canvas, "التحويلات بين حساباتك لا تُحتسب دخلاً ولا مصروفاً. العمليات المعلقة والمعكوسة لا تؤثر على الإجماليات.", M, y, W - 2 * M, paint(8f, muted))
        pg?.let { footer(it); sink.finish(it.number) }
        pg = null
    }

    private fun section(title: String) {
        ensure(34f)
        val cv = pg!!.canvas
        cv.drawRect(RectF(W - M - 4f, y, W - M, y + 14f), Paint().apply { color = gold })
        drawText(cv, title, M, y, W - 2 * M - 10f, paint(12f, emerald, dubai), maxLines = 1)
        y += 22f
    }
}

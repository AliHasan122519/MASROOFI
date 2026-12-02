package com.masroofi.app.export

import com.masroofi.app.core.Periods
import com.masroofi.app.domain.model.Treatment
import com.masroofi.app.domain.model.TxDirection
import java.io.OutputStream
import java.time.Instant
import java.time.format.DateTimeFormatter

object XlsxReport {
    private val dt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(Periods.ZONE)

    fun write(out: OutputStream, d: ReportData) {
        val s = d.summary
        val h = XlsxWriter.S_HEADER
        val summary = XSheet("الملخص", listOf(30.0, 20.0), listOf(
            listOf(XCell.Text(d.title, XlsxWriter.S_BOLD)),
            listOf(XCell.Text("الفترة"), XCell.Text(d.periodLabel)),
            listOf(XCell.Text("الحساب"), XCell.Text(d.accountLabel)),
            listOf(XCell.Text("تاريخ الإنشاء"), XCell.Text(dt.format(Instant.ofEpochMilli(d.generatedAt)))),
            emptyList(),
            listOf(XCell.Text("البند", h), XCell.Text("المبلغ (ر.س)", h)),
            listOf(XCell.Text("إجمالي الدخل"), XCell.Money(s.income)),
            listOf(XCell.Text("إجمالي المصروفات"), XCell.Money(s.grossExpense)),
            listOf(XCell.Text("المبالغ المستردة"), XCell.Money(s.refunds)),
            listOf(XCell.Text("صافي المصروفات", XlsxWriter.S_BOLD), XCell.Money(s.netExpense, XlsxWriter.S_MONEY_BOLD)),
            listOf(XCell.Text("الادخار (الدخل − صافي المصروف)", XlsxWriter.S_BOLD), XCell.Money(s.savings, XlsxWriter.S_MONEY_BOLD)),
            listOf(XCell.Text("نسبة الادخار %"), s.savingsRatePct?.let { XCell.Num(it.toLong()) } ?: XCell.Text("—")),
            listOf(XCell.Text("متوسط المصروف اليومي"), XCell.Money(s.avgDailyExpense)),
            listOf(XCell.Text("عدد العمليات"), XCell.Num(s.txCount.toLong())),
            emptyList(),
            listOf(XCell.Text("ملاحظة: التحويلات بين حساباتك لا تُحتسب دخلاً ولا مصروفاً، وتسويات الرصيد مستثناة.", XlsxWriter.S_DEFAULT))
        ))
        val cat = XSheet("التصنيفات", listOf(28.0, 18.0, 12.0, 12.0), buildList {
            add(listOf(XCell.Text("التصنيف", h), XCell.Text("المصروف (ر.س)", h), XCell.Text("عدد العمليات", h), XCell.Text("النسبة %", h)))
            val total = s.byCategory.sumOf { it.total }
            s.byCategory.forEach { c -> add(listOf(XCell.Text(d.categoryNames[c.categoryId] ?: "بدون تصنيف"), XCell.Money(c.total), XCell.Num(c.count.toLong()), if (total > 0) XCell.Num(c.total * 100 / total) else XCell.Empty)) }
        })
        val merch = XSheet("أعلى التجار", listOf(30.0, 18.0, 12.0), buildList {
            add(listOf(XCell.Text("التاجر", h), XCell.Text("المصروف (ر.س)", h), XCell.Text("عدد العمليات", h)))
            s.topMerchants.forEach { m -> add(listOf(XCell.Text(m.merchant ?: "—"), XCell.Money(m.total), XCell.Num(m.count.toLong()))) }
        })
        val daily = XSheet("حسب اليوم", listOf(14.0, 16.0, 16.0), buildList {
            add(listOf(XCell.Text("اليوم", h), XCell.Text("الدخل (ر.س)", h), XCell.Text("المصروف (ر.س)", h)))
            s.daily.forEach { p -> add(listOf(XCell.Text(p.date.toString()), XCell.Money(p.income), XCell.Money(p.expense))) }
        })
        val tx = XSheet("العمليات", listOf(18.0, 22.0, 30.0, 18.0, 14.0, 16.0, 16.0, 16.0, 22.0), buildList {
            add(listOf("التاريخ", "الحساب", "الوصف", "التصنيف", "الاتجاه", "المبلغ (ر.س)", "الاحتساب", "الحالة", "المرجع").map { XCell.Text(it, h) })
            d.transactions.forEach { t ->
                add(listOf(
                    XCell.Text(dt.format(Instant.ofEpochMilli(t.occurredAt))), XCell.Text(d.accountNames[t.accountId] ?: ""), XCell.Text(t.title),
                    XCell.Text(d.categoryNames[t.categoryId] ?: "—"), XCell.Text(if (t.direction == TxDirection.CREDIT) "إيداع" else "خصم"),
                    XCell.Money(t.amount), XCell.Text(t.treatment.arabic), XCell.Text(t.status.arabic + if (t.reversedById != null) " (معكوسة)" else ""), XCell.Text(t.referenceNo ?: "")
                ))
            }
        })
        XlsxWriter.write(out, listOf(summary, cat, merch, daily, tx))
    }
}

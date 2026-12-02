package com.masroofi.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.masroofi.app.core.Periods
import com.masroofi.app.data.db.CategoryTotal
import com.masroofi.app.data.db.MerchantTotal
import com.masroofi.app.data.db.TransactionEntity
import com.masroofi.app.data.repo.DayPoint
import com.masroofi.app.data.repo.PeriodSummary
import com.masroofi.app.domain.model.*
import com.masroofi.app.export.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class ExportTest {
    private fun data(): ReportData {
        val r = Periods.Range(0, 1, "M")
        val tx = listOf(
            TransactionEntity(id = 1, accountId = 1, kind = TxKind.POS_PURCHASE, direction = TxDirection.DEBIT, amount = 4_250, status = TxStatus.POSTED, treatment = Treatment.EXPENSE, source = TxSource.NOTIFICATION, occurredAt = 1_700_000_000_000, title = "هايبر بندة & <أسواق>", categoryId = 1, referenceNo = "A12", fingerprint = "f1", createdAt = 0),
            TransactionEntity(id = 2, accountId = 1, kind = TxKind.SALARY, direction = TxDirection.CREDIT, amount = 1_000_000, status = TxStatus.POSTED, treatment = Treatment.INCOME, source = TxSource.MANUAL, occurredAt = 1_700_100_000_000, title = "راتب", fingerprint = "f2", createdAt = 0)
        )
        val s = PeriodSummary(r, 1_000_000, 4_250, 0, 4_250, 995_750, 99, 142, null, listOf(CategoryTotal(1, 4_250, 1)), listOf(MerchantTotal("هايبر بندة", 4_250, 1)), listOf(DayPoint(LocalDate.of(2024, 1, 1), 1_000_000, 4_250)), 2)
        return ReportData("تقرير مصروفي", "يناير 2024", "كل الحسابات", 1_700_000_000_000, s, mapOf(1L to "البقالة", null to "بدون تصنيف"), mapOf(1L to "الراجحي"), tx)
    }

    @Test fun decimalIsExact() {
        assertEquals("0.05", XlsxWriter.decimal(5)); assertEquals("-1234.50", XlsxWriter.decimal(-123_450)); assertEquals("92233720368547758.07", XlsxWriter.decimal(Long.MAX_VALUE))
    }

    @Test fun xlsxIsValidZipWithExpectedParts() {
        val bos = ByteArrayOutputStream(); XlsxReport.write(bos, data())
        val f = File("build/export-test").apply { mkdirs() }.resolve("report.xlsx"); f.writeBytes(bos.toByteArray())
        val names = java.util.zip.ZipInputStream(f.inputStream()).use { z -> generateSequence { z.nextEntry }.map { it.name }.toList() }
        assertTrue(names.containsAll(listOf("[Content_Types].xml", "xl/workbook.xml", "xl/styles.xml", "xl/worksheets/sheet1.xml", "xl/worksheets/sheet5.xml")))
    }

    /** PdfDocument itself is not available under Robolectric, so the page layout is rendered to bitmaps (real Skia text shaping). */
    @Test fun pdfLayoutRendersArabicPages() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val dir = File("build/export-test").apply { mkdirs() }
        val bitmaps = mutableMapOf<Int, android.graphics.Bitmap>()
        PdfReport(ctx).render(data(), object : PdfReport.PageSink {
            override fun start(number: Int): android.graphics.Canvas { val b = android.graphics.Bitmap.createBitmap(595 * 2, 842 * 2, android.graphics.Bitmap.Config.ARGB_8888); bitmaps[number] = b; return android.graphics.Canvas(b).apply { scale(2f, 2f); drawColor(android.graphics.Color.WHITE) } }
            override fun finish(number: Int) { java.io.FileOutputStream(dir.resolve("page$number.png")).use { bitmaps[number]!!.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
        })
        assertEquals(1, bitmaps.size)
        assertTrue(dir.resolve("page1.png").length() > 5_000)
    }
}

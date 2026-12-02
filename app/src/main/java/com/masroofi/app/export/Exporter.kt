package com.masroofi.app.export

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/** Writes reports to the app cache (private) and hands them to the system share sheet through a FileProvider. */
class Exporter(private val context: Context) {
    private val dir get() = File(context.cacheDir, "exports").apply { mkdirs() }

    private fun clean() { dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 24 * 3600_000L }?.forEach { it.delete() } }

    private fun name(d: ReportData, ext: String) = "masroofi-" + d.periodLabel.replace(Regex("[^\\p{L}\\p{N}]+"), "-").trim('-').take(40) + "." + ext

    suspend fun pdf(d: ReportData): File = withContext(Dispatchers.IO) { clean(); File(dir, name(d, "pdf")).also { PdfReport(context).write(d, it) } }
    suspend fun xlsx(d: ReportData): File = withContext(Dispatchers.IO) { clean(); File(dir, name(d, "xlsx")).also { f -> FileOutputStream(f).use { XlsxReport.write(it, d) } } }

    fun shareIntent(file: File, mime: String): Intent {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        return Intent.createChooser(
            Intent(Intent.ACTION_SEND).apply { type = mime; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }, "مشاركة التقرير"
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    companion object { const val PDF = "application/pdf"; const val XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" }
}

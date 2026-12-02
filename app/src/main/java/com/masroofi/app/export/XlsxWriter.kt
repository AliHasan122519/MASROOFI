package com.masroofi.app.export

import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Cell model for the dependency-free XLSX writer. Amounts are written from Long halalas without floating point. */
sealed class XCell {
    data class Text(val s: String, val style: Int = XlsxWriter.S_DEFAULT) : XCell()
    data class Money(val halalas: Long, val style: Int = XlsxWriter.S_MONEY) : XCell()
    data class Num(val v: Long, val style: Int = XlsxWriter.S_DEFAULT) : XCell()
    object Empty : XCell()
}

class XSheet(val name: String, val widths: List<Double>, val rows: List<List<XCell>>, val rtl: Boolean = true)

/**
 * Minimal, valid OOXML spreadsheet writer (no Apache POI: it is huge and slow on Android). Sheets are right-to-left,
 * strings are inline (no shared string table), money is stored as an exact decimal number built from integer halalas.
 */
object XlsxWriter {
    const val S_DEFAULT = 0
    const val S_BOLD = 1
    const val S_MONEY = 2
    const val S_MONEY_BOLD = 3
    const val S_HEADER = 4

    fun decimal(halalas: Long): String {
        val neg = halalas < 0
        val abs = if (halalas == Long.MIN_VALUE) throw IllegalArgumentException("overflow") else Math.abs(halalas)
        return (if (neg) "-" else "") + (abs / 100) + "." + (abs % 100).toString().padStart(2, '0')
    }

    private fun esc(s: String): String {
        val sb = StringBuilder(s.length + 8)
        for (ch in s) {
            when {
                ch == '&' -> sb.append("&amp;"); ch == '<' -> sb.append("&lt;"); ch == '>' -> sb.append("&gt;"); ch == '"' -> sb.append("&quot;")
                ch.code < 0x20 && ch != '\n' && ch != '\t' -> {}      // invalid in XML 1.0
                ch.code == 0xFFFE || ch.code == 0xFFFF -> {}
                else -> sb.append(ch)
            }
        }
        // XLSX/Excel treat a leading = + - @ as a formula only for formula cells; inline strings are safe. Keep as is.
        return sb.toString()
    }

    private fun colName(i: Int): String { var n = i; val sb = StringBuilder(); do { sb.insert(0, ('A' + n % 26)); n = n / 26 - 1 } while (n >= 0); return sb.toString() }

    private fun safeSheetName(n: String) = n.replace(Regex("[\\[\\]:*?/\\\\]"), " ").take(31).ifBlank { "Sheet" }

    fun write(out: OutputStream, sheets: List<XSheet>) {
        require(sheets.isNotEmpty())
        val names = sheets.map { safeSheetName(it.name) }
        require(names.toSet().size == names.size) { "duplicate sheet names" }
        ZipOutputStream(out).use { z ->
            z.setLevel(Deflater.DEFAULT_COMPRESSION)
            fun put(path: String, content: String) { z.putNextEntry(ZipEntry(path)); z.write(content.toByteArray(Charsets.UTF_8)); z.closeEntry() }
            put("[Content_Types].xml", buildString {
                append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
                append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/>""")
                append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
                append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
                sheets.indices.forEach { append("""<Override PartName="/xl/worksheets/sheet${it + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""") }
                append("</Types>")
            })
            put("_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
            put("xl/workbook.xml", buildString {
                append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>""")
                names.forEachIndexed { i, n -> append("""<sheet name="${esc(n)}" sheetId="${i + 1}" r:id="rId${i + 1}"/>""") }
                append("</sheets></workbook>")
            })
            put("xl/_rels/workbook.xml.rels", buildString {
                append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
                sheets.indices.forEach { append("""<Relationship Id="rId${it + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet${it + 1}.xml"/>""") }
                append("""<Relationship Id="rId${sheets.size + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>""")
            })
            put("xl/styles.xml", STYLES)
            sheets.forEachIndexed { idx, sh -> put("xl/worksheets/sheet${idx + 1}.xml", sheetXml(sh)) }
        }
    }

    private fun sheetXml(sh: XSheet): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        append("""<sheetViews><sheetView ${if (sh.rtl) "rightToLeft=\"1\" " else ""}workbookViewId="0"/></sheetViews><sheetFormatPr defaultRowHeight="15"/>""")
        if (sh.widths.isNotEmpty()) { append("<cols>"); sh.widths.forEachIndexed { i, w -> append("""<col min="${i + 1}" max="${i + 1}" width="$w" customWidth="1"/>""") }; append("</cols>") }
        append("<sheetData>")
        sh.rows.forEachIndexed { r, row ->
            append("""<row r="${r + 1}">""")
            row.forEachIndexed { c, cell ->
                val ref = colName(c) + (r + 1)
                when (cell) {
                    is XCell.Text -> append("""<c r="$ref" s="${cell.style}" t="inlineStr"><is><t xml:space="preserve">${esc(cell.s)}</t></is></c>""")
                    is XCell.Money -> append("""<c r="$ref" s="${cell.style}"><v>${decimal(cell.halalas)}</v></c>""")
                    is XCell.Num -> append("""<c r="$ref" s="${cell.style}"><v>${cell.v}</v></c>""")
                    XCell.Empty -> {}
                }
            }
            append("</row>")
        }
        append("</sheetData></worksheet>")
    }

    private const val STYLES = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
        """<fonts count="3"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font></fonts>""" +
        """<fills count="3"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill><fill><patternFill patternType="solid"><fgColor rgb="FF0B3D2E"/><bgColor indexed="64"/></patternFill></fill></fills>""" +
        """<borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>""" +
        """<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>""" +
        """<cellXfs count="5"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/><xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/>""" +
        """<xf numFmtId="4" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/><xf numFmtId="4" fontId="1" fillId="0" borderId="0" xfId="0" applyNumberFormat="1" applyFont="1"/>""" +
        """<xf numFmtId="0" fontId="2" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1"/></cellXfs>""" +
        """<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>"""
}

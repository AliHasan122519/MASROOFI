package com.masroofi.app.core

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * All money in the app is a [Long] number of halalas (1 SAR = 100 halalas). No floating point is ever used for
 * balances, so sums are exact. Overflow is trapped via the *Exact operations.
 */
object Money {
    const val SCALE = 100L

    fun fromRiyals(r: BigDecimal): Long = r.setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact()
    fun fromRiyals(text: String): Long? = AmountParser.parse(text)?.halalas
    fun toBigDecimal(halalas: Long): BigDecimal = BigDecimal.valueOf(halalas, 2)

    fun add(a: Long, b: Long): Long = Math.addExact(a, b)
    fun sub(a: Long, b: Long): Long = Math.subtractExact(a, b)

    /** "6,425.00" (Western digits, thousands grouping, always 2 decimals). Negative shown as "-1,200.00". */
    fun format(halalas: Long): String {
        val neg = halalas < 0
        val abs = if (halalas == Long.MIN_VALUE) Long.MAX_VALUE else Math.abs(halalas)
        val whole = abs / SCALE
        val frac = abs % SCALE
        val grouped = whole.toString().reversed().chunked(3).joinToString(",").reversed()
        return (if (neg) "-" else "") + grouped + "." + frac.toString().padStart(2, '0')
    }

    /** "6,425.00 ر.س" */
    fun formatSar(halalas: Long): String = format(halalas) + " ر.س"

    /** Compact for charts: 1.2K / 3.4M */
    fun compact(halalas: Long): String {
        val r = Math.abs(halalas) / 100.0
        val s = when {
            r >= 1_000_000 -> String.format(java.util.Locale.US, "%.1fM", r / 1_000_000)
            r >= 1_000 -> String.format(java.util.Locale.US, "%.1fK", r / 1_000)
            else -> String.format(java.util.Locale.US, "%.0f", r)
        }
        return if (halalas < 0) "-$s" else s
    }
}

data class ParsedAmount(val halalas: Long, val ambiguous: Boolean)

/**
 * Parses amounts written with Western / Arabic-Indic / Persian digits and different separators:
 * "1,500.00", "1500", "١٬٥٠٠٫٥٠", "1.500,00", "75.5".
 */
object AmountParser {
    fun parse(raw: String): ParsedAmount? {
        var s = ArabicText.normalizeDigits(raw).trim()
        s = s.replace(" ", "").replace(" ", "")
        if (s.isEmpty() || !s.any { it.isDigit() }) return null
        if (!s.all { it.isDigit() || it == ',' || it == '.' }) return null
        val lastDot = s.lastIndexOf('.')
        val lastComma = s.lastIndexOf(',')
        var ambiguous = false
        val intPart: String
        val fracPart: String
        when {
            lastDot >= 0 && lastComma >= 0 -> {
                val decIdx = maxOf(lastDot, lastComma)
                intPart = s.substring(0, decIdx).replace(".", "").replace(",", "")
                fracPart = s.substring(decIdx + 1)
            }
            lastComma >= 0 -> {
                val parts = s.split(',')
                val after = parts.last()
                if (parts.size > 2 || after.length == 3) {
                    // thousands separators only ("1,500" / "1,500,000")
                    if (!parts.drop(1).all { it.length == 3 }) return null
                    intPart = parts.joinToString(""); fracPart = ""
                } else { // "12,5" / "12,50" decimal comma
                    intPart = parts[0]; fracPart = after
                }
            }
            lastDot >= 0 -> {
                val parts = s.split('.')
                if (parts.size > 2) {
                    if (!parts.drop(1).all { it.length == 3 }) return null
                    intPart = parts.joinToString(""); fracPart = ""
                } else {
                    intPart = parts[0]; fracPart = parts[1]
                    if (fracPart.length == 3) ambiguous = true // "1.500": thousands or 3 decimals?
                }
            }
            else -> { intPart = s; fracPart = "" }
        }
        if (intPart.isEmpty() && fracPart.isEmpty()) return null
        if (fracPart.length > 3 || !(intPart + fracPart).all { it.isDigit() }) return null
        return try {
            val bd = BigDecimal((intPart.ifEmpty { "0" }) + "." + fracPart.ifEmpty { "0" })
            if (ambiguous) {
                // An ambiguous "1.500" is read as 1.5 but the caller must route it to review.
            }
            ParsedAmount(Money.fromRiyals(bd), ambiguous)
        } catch (e: ArithmeticException) { null } catch (e: NumberFormatException) { null }
    }
}

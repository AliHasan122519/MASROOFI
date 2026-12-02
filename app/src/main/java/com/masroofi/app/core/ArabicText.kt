package com.masroofi.app.core

import java.security.MessageDigest

object ArabicText {
    private val tashkeel = Regex("[\\u0610-\\u061A\\u064B-\\u065F\\u0670\\u06D6-\\u06ED\\u0640]")

    /** Arabic-Indic (٠-٩) and Persian (۰-۹) digits and separators -> ASCII. */
    fun normalizeDigits(s: String): String {
        val sb = StringBuilder(s.length)
        for (ch in s) {
            sb.append(
                when (ch) {
                    in '٠'..'٩' -> '0' + (ch - '٠')
                    in '۰'..'۹' -> '0' + (ch - '۰')
                    '٫' -> '.'      // Arabic decimal separator ٫
                    '٬' -> ','      // Arabic thousands separator ٬
                    '،' -> ','      // Arabic comma ،
                    '‎', '‏', '‪', '‫', '‬', '‭', '‮', '⁦', '⁧', '⁨', '⁩', '\uFEFF' -> ' '
                    else -> ch
                }
            )
        }
        return sb.toString()
    }

    /** Matching-normal form: ASCII digits, no diacritics/tatweel, unified alef/yaa/taa-marbuta, lower-case Latin. */
    fun normalizeForMatch(s: String): String {
        var t = normalizeDigits(s)
        t = tashkeel.replace(t, "")
        val sb = StringBuilder(t.length)
        for (ch in t) {
            sb.append(
                when (ch) {
                    'أ', 'إ', 'آ', 'ٱ' -> 'ا'
                    'ى' -> 'ي'
                    'ة' -> 'ه'
                    'ؤ' -> 'و'
                    'ئ' -> 'ي'
                    ' ' -> ' '
                    else -> ch.lowercaseChar()
                }
            )
        }
        return sb.toString()
    }

    /** Collapses whitespace/punctuation for merchant comparison and fingerprints. */
    fun normalizeMerchant(s: String?): String {
        if (s.isNullOrBlank()) return ""
        return normalizeForMatch(s).replace(Regex("[^\\p{L}]+"), " ").trim().replace(Regex("\\s+"), " ")
    }

    fun sha256(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}

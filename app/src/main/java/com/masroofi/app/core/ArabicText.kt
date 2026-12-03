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

    /**
     * Linear-time clean-up for untrusted text: invisible/bidi marks become spaces, a run of blanks becomes one blank (or one
     * line break if it holds one), a run of the same symbol is cut to 6, and the text is capped at [MAX_TEXT] characters.
     */
    const val MAX_TEXT = 3000
    fun squeeze(s: String): String {
        val out = StringBuilder(minOf(s.length, MAX_TEXT))
        var i = 0
        var sameRun = 0
        var prev = '\u0000'
        while (i < s.length && out.length < MAX_TEXT) {
            var c = s[i]
            if (c in '\u200E'..'\u200F' || c in '\u202A'..'\u202E' || c in '\u2066'..'\u2069' || c == '\uFEFF') c = ' '
            if (c.isWhitespace()) {
                var sawNewline = false
                while (i < s.length && (s[i].isWhitespace() || s[i] in '\u200E'..'\u200F' || s[i] in '\u202A'..'\u202E' || s[i] in '\u2066'..'\u2069' || s[i] == '\uFEFF')) { if (s[i] == '\n' || s[i] == '\r') sawNewline = true; i++ }
                out.append(if (sawNewline) '\n' else ' '); prev = ' '; sameRun = 0
                continue
            }
            sameRun = if (c == prev) sameRun + 1 else 1
            prev = c
            if (c.isLetterOrDigit() || sameRun <= 6) out.append(c)
            i++
        }
        return out.toString()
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

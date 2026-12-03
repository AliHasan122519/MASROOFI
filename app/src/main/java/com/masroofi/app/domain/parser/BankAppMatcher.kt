package com.masroofi.app.domain.parser

import com.masroofi.app.core.ArabicText

/**
 * Recognises an INSTALLED app as a bank's app from the name shown under its icon ("مصرف الراجحي", "Alinma", "stc bank"…), so the person never has to
 * pick bank apps by hand: once a card of that bank is linked, that app's notifications are read. Pure (no Android) so it can be tested.
 */
object BankAppMatcher {
    fun matches(appLabel: String, def: BankTemplateDef): Boolean {
        val label = ArabicText.normalizeForMatch(appLabel)
        if (label.isBlank()) return false
        val words = (listOf(def.bankName) + def.senders + def.keywords).map { ArabicText.normalizeForMatch(it) }.filter { it.length >= 3 }.distinct()
        return words.any { w ->
            // short Latin names must be whole words ("sab", "snb"), so "Sabah" or "Gibran" never look like a bank
            if (w.length <= 5 && w.all { it in 'a'..'z' || it in '0'..'9' }) Regex("(?<![a-z0-9])" + Regex.escape(w) + "(?![a-z0-9])").containsMatchIn(label)
            else label.contains(w)
        }
    }

    /** package -> label of the installed apps that belong to one of [banks] (the banks the person linked a card for). */
    fun find(apps: Map<String, String>, defs: List<BankTemplateDef>, banks: Set<String>): Map<String, String> {
        val wanted = defs.filter { it.bankCode in banks }
        if (wanted.isEmpty()) return emptyMap()
        return apps.filter { (_, label) -> wanted.any { matches(label, it) } }
    }
}

package com.masroofi.app.domain.parser

import com.masroofi.app.core.AmountParser
import com.masroofi.app.core.ArabicText
import com.masroofi.app.core.Money
import com.masroofi.app.domain.model.TxDirection
import com.masroofi.app.domain.model.TxKind
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Template-driven parser for Saudi bank notifications.
 * Pipeline: bank detection -> noise/OTP rejection -> status -> kind -> amount (labelled) -> card/account ->
 * merchant -> reference -> balance -> date. The parser never touches the database and never guesses silently:
 * every uncertainty becomes an [Issue].
 */
class NotificationParser(private val templates: List<BankTemplateDef>) {

    companion object {
        val RIYADH: ZoneId = ZoneId.of("Asia/Riyadh")
        private val otp = Regex("((?:رمز|كود) ?(?:ال)?(?:تحقق|تاكيد|امان|سري|دخول|تفعيل|مصادقه|عمليه|دفع|مرور|وصول)|الرمز ?(?:ال)?سري|كلمه ?(?:ال)?(?:مرور|سر) ?(?:ال)?(?:مؤقته|لمره)|\\botps?\\b|one[- ]time|(?:confirmation|security|authentication|verification|access|activation) ?(?:code|pin|password)|\\bpasscode\\b|\\bcvv2?\\b|\\bpin\\b|3-?d ?secure)")
        private val moneyWords = Regex("(sar|\\bsr\\b|ر\\.?\\s?س|ريال(?:\\s*سعودي)?|﷼|usd|aed|eur|gbp|\\$|درهم|دولار|يورو|مبلغ|amount|بمبلغ|رصيد|balance)")

        private val SAR = setOf("SAR", "SR", "ر.س", "رس", "ريال", "﷼")
    }

    // Rule order matters: first match wins. Patterns are written against *normalized* text.
    private data class GRule(val id: String, val regex: Regex, val kind: TxKind?, val status: ParsedStatus? = null, val dir: TxDirection? = null)

    private fun g(id: String, pattern: String, kind: TxKind?, status: ParsedStatus? = null, dir: TxDirection? = null) =
        GRule(id, Regex(ArabicText.normalizeForMatch(pattern), RegexOption.IGNORE_CASE), kind, status, dir)

    private val globalRules: List<GRule> = listOf(
        g("reversal", "(عكس|عكسيه|تصحيح\\s*قيد|reversal|reversed|correction|chargeback)", TxKind.REVERSAL),
        g("purchase_cancel", "(الغاء|الغي|ملغي|ملغاه|cancel+ed|cancel+ation|void(ed)?).{0,25}(شراء|عمليه|مشتريات|purchase|transaction|payment)|(شراء|عمليه|purchase).{0,25}(ملغي|ملغاه|cancel+ed|void)", TxKind.PURCHASE_CANCEL),
        g("cashback", "(cash\\s*back|كاش\\s*باك|استرداد\\s*نقدي)", TxKind.REFUND),
        g("refund", "(استرداد|استرجاع|مردود|refund|money\\s*back|credit\\s*adjustment)", TxKind.REFUND),
        g("salary", "(ايداع\\s*(الراتب|راتب)|راتب|رواتب|salary|payroll)", TxKind.SALARY),
        g("deposit_cash", "(ايداع\\s*نقدي|cash\\s*deposit|ايداع\\s*(عبر|بواسطه)\\s*(الصراف|جهاز))", TxKind.CASH_DEPOSIT),
        g("withdraw", "(سحب|صراف|\\batm\\b|cash\\s*withdraw|withdrawal)", TxKind.CASH_WITHDRAWAL),
        g("transfer_in", "(حواله(?:\\s+[^\\s]+){0,2}\\s+(?:وارده|واردة)|حواله\\s*(وارده|واردة)|تحويل\\s*(وارد|وارده)|استلام\\s*(حواله|تحويل|مبلغ)|incoming\\s*(transfer|payment)|received\\s*(a\\s*)?(transfer|payment|from)|credited|تم\\s*ايداع|ايداع\\s*(حواله|تحويل)|وصلتك\\s*حواله|تم\\s*تحويل\\s*مبلغ\\s*الي\\s*حسابك)", TxKind.INCOMING_TRANSFER),
        g("transfer_out", "(حواله(?:\\s+[^\\s]+){0,2}\\s+(?:صادره|صادرة)|حواله\\s*(صادره|صادرة)|تحويل\\s*(صادر|صادره)|outgoing\\s*(transfer|payment)|transfer(red)?\\s*(sent|out|to)|sent\\s*(to|a\\s*transfer)|تم\\s*تحويل|ارسال\\s*(حواله|مبلغ)|حواله\\s*(الي|الى)|سداد\\s*حواله)", TxKind.OUTGOING_TRANSFER),
        g("transfer_generic", "(transfers?\\b|حواله|تحويل)", TxKind.OUTGOING_TRANSFER),
        g("bill", "(سداد|sadad|bill\\s*payment|فاتوره\\s*رقم)", TxKind.BILL_PAYMENT),
        g("installment", "(قسط|اقساط|installment|\\bemi\\b)", TxKind.BILL_PAYMENT),
        g("deposit", "(ايداع|deposit)", TxKind.CASH_DEPOSIT),
        g("intl", "(دولي|دوليه|international|خارج\\s*المملكه|foreign|cross[- ]border)", TxKind.INTERNATIONAL_PURCHASE),
        g("online", "(انترنت|الانترنت|اونلاين|online|e-?commerce|الكتروني|internet|web\\s*purchase|apple\\s*pay.*online)", TxKind.ONLINE_PURCHASE),
        g("pos", "(نقاط\\s*البيع|\\bpos\\b|شراء|مشتريات|purchase|mada|مدى|spend|spent|payment\\s*(at|to)|apple\\s*pay|stc\\s*pay|google\\s*pay|دفع)", TxKind.POS_PURCHASE),
        g("hold", "(حجز|محجوز|on\\s*hold|hold\\s*of|authori[sz]ation|preauth|pre-auth)", TxKind.POS_PURCHASE),
        g("fee", "(رسوم|عموله|fee|fees|service\\s*charge|bank\\s*charges?|ضريبه\\s*القيمه)", TxKind.FEE),
        g("charged", "(charged|تم\\s*تحصيل)", TxKind.POS_PURCHASE),
        g("credit_other", "(تم\\s*اضافه|اضافه\\s*(مبلغ|رصيد|الي)|دائن|credit\\s*(of|to|advice)|added\\s*to)", TxKind.CREDIT_OTHER),
        g("debit_other", "(خصم|مدين|debit(?!\\s*card)|deduct(ed|ion)?)", TxKind.DEBIT_OTHER)
    )

    private val promoRe = Regex(ArabicText.normalizeForMatch("(%|٪|عرض|عروض|كود|promo|offer|discount|تخفيض|استفد|وفر|تسوق|اشترك|enjoy|up\\s*to|بحد\\s*اقصي|تذكير|reminder|موعد\\s*(?:السداد|سداد|الاستحقاق|استحقاق)|يستحق|مستحق|due\\s*(?:on|date|by|in)|is\\s*due|will\\s*be\\s*due|ستخصم|will\\s*be\\s*(?:debited|deducted))"), RegexOption.IGNORE_CASE)
    // a completed-operation cue: when present the message reports something that really happened, not an advert or a reminder
    private val doneRe = Regex(ArabicText.normalizeForMatch("(تم\\s*(?:ال)?(?:خصم|سحب|شراء|ايداع|تحويل|تسديد|سداد|استرداد|استرجاع|اضافه)|تمت|was\\s*(?:debited|credited|charged)|has\\s*been\\s*(?:debited|credited|charged)|\\bdebited\\b|\\bcredited\\b|\\bcharged\\b|\\bpaid\\b)"), RegexOption.IGNORE_CASE)
    private val rejectedRe = Regex(ArabicText.normalizeForMatch("(مرفوض|مرفوضه|رفض|declined|rejected|failed|فشل|لم\\s*تتم|غير\\s*ناجح|insufficient|رصيد\\s*غير\\s*كاف)"), RegexOption.IGNORE_CASE)
    private val pendingRe = Regex(ArabicText.normalizeForMatch("(معلق|معلقه|قيد\\s*(المعالجه|التنفيذ)|محجوز|حجز|pending|pre-?authori[sz]ation|authori[sz]ation\\s*(?:hold|request|pending)|on\\s*hold|hold\\s*of|preauth|pre-auth)"), RegexOption.IGNORE_CASE)

    // ---------------------------------------------------------------- public API
    fun detectTemplate(msg: RawMessage): BankTemplateDef? {
        val norm = ArabicText.normalizeForMatch(ArabicText.squeeze(msg.fullText))
        val title = ArabicText.normalizeForMatch(msg.title)
        templates.firstOrNull { t -> t.packages.any { it.equals(msg.packageName, true) } }?.let { return it }
        templates.firstOrNull { t -> t.senders.any { s -> keywordHit(title, s) } }?.let { return it }
        return templates.firstOrNull { t -> t.keywords.any { k -> keywordHit(norm, k) } }
    }

    /** Sender-only recognition (the SMS "title"): used for SMS apps, where body text alone proves nothing. */
    fun detectBySender(msg: RawMessage): BankTemplateDef? {
        val title = ArabicText.normalizeForMatch(ArabicText.squeeze(msg.title))
        return templates.firstOrNull { t -> t.senders.any { s -> keywordHit(title, s) } }
    }

    /** Short latin keywords (sab, gib, snb …) must be whole words, otherwise "Sabah" or "Gibran" would look like a bank. */
    private fun keywordHit(norm: String, keyword: String): Boolean {
        if (keyword.isBlank()) return false
        val k = ArabicText.normalizeForMatch(keyword)
        if (k.length <= 5 && k.all { it in 'a'..'z' || it in '0'..'9' }) return Regex("(?<![a-z0-9])" + Regex.escape(k) + "(?![a-z0-9])").containsMatchIn(norm)
        return norm.contains(k)
    }

    fun parse(msg: RawMessage): ParsedMessage {
        // bounded and de-padded first: a hostile SMS full of spaces or symbols must never be able to stall the regexes
        val text = ArabicText.squeeze(msg.fullText)
        val norm = ArabicText.normalizeForMatch(text)
        val issues = mutableListOf<Issue>()
        val template = detectTemplate(msg)

        // Gate: OTP / security codes are never financial transactions and are never stored.
        if (otp.containsMatchIn(norm)) return notFinancial(template)
        if (!moneyWords.containsMatchIn(norm) && !globalRules.any { it.regex.containsMatchIn(norm) }) return notFinancial(template)

        if (template == null) issues += Issue.BANK_UNKNOWN

        // ---- status
        val status = when {
            rejectedRe.containsMatchIn(norm) -> ParsedStatus.REJECTED
            pendingRe.containsMatchIn(norm) -> ParsedStatus.PENDING
            else -> ParsedStatus.COMPLETED
        }

        // ---- kind
        var kind: TxKind? = null
        var ruleId: String? = null
        var statusOverride: ParsedStatus? = null
        template?.kindRules?.forEach { r ->
            if (kind == null) {
                val re = runCatching { Regex(ArabicText.normalizeForMatch(r.pattern), RegexOption.IGNORE_CASE) }.getOrNull()
                if (re != null && re.containsMatchIn(norm)) {
                    kind = runCatching { TxKind.valueOf(r.kind) }.getOrNull()
                    ruleId = "${template.bankCode}:${r.id}"
                    statusOverride = r.status?.let { s -> runCatching { ParsedStatus.valueOf(s) }.getOrNull() }
                }
            }
        }
        if (kind == null) {
            for (r in globalRules) {
                if (r.regex.containsMatchIn(norm)) {
                    // FEE is only the answer when nothing more specific was found (purchases often mention fees).
                    kind = r.kind; ruleId = "global:${r.id}"; break
                }
            }
        }

        // Online/International refinement of a plain purchase.
        if (kind == TxKind.POS_PURCHASE || kind == TxKind.ONLINE_PURCHASE) {
            val rIntl = globalRules.first { it.id == "intl" }.regex
            val rOnl = globalRules.first { it.id == "online" }.regex
            kind = when {
                rIntl.containsMatchIn(norm) -> TxKind.INTERNATIONAL_PURCHASE
                rOnl.containsMatchIn(norm) -> TxKind.ONLINE_PURCHASE
                else -> kind
            }
        }

        // Transfer direction cues beat the first keyword ("حوالة" may be in or out).
        if (kind == TxKind.OUTGOING_TRANSFER || kind == TxKind.INCOMING_TRANSFER) {
            val inCue = Regex(ArabicText.normalizeForMatch("(وارد|وارده|received|incoming|inward|credited|الي\\s*حسابك|لحسابك|الى\\s*حسابك|\\bfrom\\b(?!\\s*(?:your\\s*)?(?:account|acct|a/c|card|\\d))|من\\s*:)"), RegexOption.IGNORE_CASE).containsMatchIn(norm)
            val outCue = Regex(ArabicText.normalizeForMatch("(صادر|صادره|sent|outgoing|outward|debited|من\\s*حسابك|من\\s*حسابكم|transfer(red)?\\s*to|\\bfrom\\s*(?:your\\s*)?(?:account|acct|a/c|card|\\d)|الي\\s*:|الى\\s*:|to\\s*:)"), RegexOption.IGNORE_CASE).containsMatchIn(norm)
            kind = when {
                inCue && !outCue -> TxKind.INCOMING_TRANSFER
                outCue && !inCue -> TxKind.OUTGOING_TRANSFER
                else -> kind
            }
            if (inCue == outCue && ruleId?.startsWith("global:transfer") == true && !hasExplicitDirectionWord(norm)) {
                issues += Issue.DIRECTION_UNKNOWN
            }
        }

        // a discount / offer advert is not a deduction from the account
        if (kind != null && kind != TxKind.REVERSAL && promoRe.containsMatchIn(norm) && !doneRe.containsMatchIn(norm)) kind = null
        if (kind == null) issues += Issue.KIND_UNKNOWN
        val direction = kind?.direction
        if (kind != null && direction == null && kind != TxKind.REVERSAL) issues += Issue.DIRECTION_UNKNOWN
        if (kind == TxKind.REVERSAL) issues += Issue.REVERSAL_NEEDS_ORIGINAL

        // ---- fields
        val overrides = template?.fields ?: FieldPatternsDef()
        val amountRes = extractAmounts(text, norm, kind, overrides)
        issues += amountRes.issues
        val currency = amountRes.currency
        if (amountRes.txnHalalas != null && currency != null && currency !in listOf("SAR")) issues += Issue.FOREIGN_CURRENCY

        val (card, account) = extractCardAndAccount(text, norm, overrides)
        if (card == null && account == null) issues += Issue.CARD_NOT_FOUND
        val merchant = extractMerchant(text, overrides)
        if (merchant == null && kind in setOf(TxKind.POS_PURCHASE, TxKind.ONLINE_PURCHASE, TxKind.INTERNATIONAL_PURCHASE)) issues += Issue.MERCHANT_NOT_FOUND
        if (kind == TxKind.DEBIT_OTHER && merchant != null && Regex("(لدى|عند|\\bat\\b)", RegexOption.IGNORE_CASE).containsMatchIn(text)) kind = TxKind.POS_PURCHASE
        val reference = extractReference(text, overrides)
        val (occurredAt, dateIssues) = extractDate(text, overrides)
        issues += dateIssues
        if (amountRes.balanceHalalas == null) issues += Issue.BALANCE_NOT_FOUND

        return ParsedMessage(
            bankCode = template?.bankCode, bankName = template?.bankName, templateId = template?.let { "${it.bankCode}@${it.version}" },
            kind = kind, direction = direction, status = statusOverride ?: status,
            amountHalalas = amountRes.txnHalalas, currency = currency ?: if (amountRes.txnHalalas != null) "SAR" else null,
            occurredAt = occurredAt, merchant = merchant, cardLast4 = card, accountLast4 = account,
            reference = reference, balanceAfterHalalas = amountRes.balanceHalalas, issues = issues.distinct(), matchedRule = ruleId,
            hasTime = hasTimeOfDay(text)
        )
    }

    private fun hasTimeOfDay(text: String) = timeRe.containsMatchIn(ArabicText.normalizeDigits(text))

    private fun hasExplicitDirectionWord(norm: String) =
        Regex(ArabicText.normalizeForMatch("(وارد|صادر|received|sent|incoming|outgoing|credited|debited)")).containsMatchIn(norm)

    private fun notFinancial(t: BankTemplateDef?) = ParsedMessage(
        t?.bankCode, t?.bankName, null, null, null, ParsedStatus.COMPLETED, null, null, null, null, null, null, null, null,
        listOf(Issue.NOT_FINANCIAL)
    )

    // ---------------------------------------------------------------- amounts
    private enum class Label { AMOUNT, BALANCE, LIMIT, FEE, NONE }
    private data class Cand(val start: Int, val end: Int, val halalas: Long, val ambiguous: Boolean, val label: Label, val currency: String?)
    private class AmountResult(val txnHalalas: Long?, val balanceHalalas: Long?, val currency: String?, val issues: List<Issue>)

    private val numberRe = Regex("(?<![\\d.,])(\\d{1,3}(?:,\\d{3})+(?:\\.\\d+)?|\\d+(?:[.,]\\d+)*)(?![\\d])")
    private val currencyWord = "(sar|sr|ر\\.?\\s?س|ريال(?:\\s*سعودي)?|﷼|usd|aed|eur|gbp|kwd|bhd|omr|qar|egp|\\$|€|£|درهم|دولار|يورو|جنيه)"
    private val curAfter = Regex("^\\s{0,2}$currencyWord", RegexOption.IGNORE_CASE)
    private val curBefore = Regex("$currencyWord\\s{0,2}\\.?\\s{0,2}:?\\s{0,2}$", RegexOption.IGNORE_CASE)

    private val labelBalance = Regex(ArabicText.normalizeForMatch("(الرصيد|رصيدك|رصيد|balance|avl\\.?\\s*bal|available\\s*bal)"))
    private val labelLimit = Regex(ArabicText.normalizeForMatch("(المتبقي|المتبقيه|remaining|outstanding|الحد\\s*(الائتماني|المتاح|الشهري|اليومي)?|حد\\s*(ائتماني)?|credit\\s*limit|limit|الحد)"))
    private val labelFee = Regex(ArabicText.normalizeForMatch("(رسوم|عموله|fee|fees|vat|ضريبه)"))
    private val labelAmount = Regex(ArabicText.normalizeForMatch("(بمبلغ|المبلغ|مبلغ|بقيمه|القيمه|قيمه|القسط|قسط|installment|amount|amt|purchase\\s*of|(?:^|\\s)ب)\\s*$"))

    private fun currencyOf(raw: String): String {
        val c = raw.trim().uppercase().replace(" ", "")
        return when {
            c in setOf("SAR", "SR", "ر.س", "رس", "ريال", "ريالسعودي", "ريالسعودى", "﷼", "ر.س.", "ر س") || c.startsWith("ر.س") || c.startsWith("رس") -> "SAR"
            c == "$" || c == "دولار" -> "USD"
            c == "€" || c == "يورو" -> "EUR"
            c == "£" -> "GBP"
            c == "درهم" -> "AED"
            c == "جنيه" -> "EGP"
            else -> c
        }
    }

    /** Replaces dates, times, card tails, reference numbers and phone-like blobs with blanks so they never become amounts. */
    private fun mask(norm: String): String {
        var t = norm
        val patterns = listOf(
            "\\d{4}[-/.]\\d{1,2}[-/.]\\d{1,2}", "\\d{1,2}[-/.]\\d{1,2}[-/.]\\d{2,4}", "\\d{1,2}:\\d{2}(?::\\d{2})?",
            "(?:\\*+|x{2,}|•+|\\.{3})\\s*\\d{3,6}", "(?:بطاقه|بطاقتك|(?:بالبطاقه ?)?(?:المنتهيه|منتهيه)(?:ب|بـ)?|card|ending|acct|account|حساب|رقم ?(?:البطاقه|الحساب))[\\s*x•.:#]{0,10}(?:(?:رقم|no\\.?|in|with|ending|ب)[\\s*x•.:#]{0,10})?\\d{3,}",
            "(?:ref(?:erence)?|rrn|auth(?:orization)?|مرجع|المرجع|رقم ?(?:المرجع|العمليه|الحواله))[\\s:#]{0,6}(?:(?:no\\.?|number|رقم)[\\s:#]{0,6})?[a-z0-9-]{4,}",
            "\\+?\\d{9,}"
        )
        for (p in patterns) {
            t = Regex(p, RegexOption.IGNORE_CASE).replace(t) { " ".repeat(it.value.length) }
        }
        return t
    }

    private fun extractAmounts(original: String, norm: String, kind: TxKind?, ov: FieldPatternsDef): AmountResult {
        val issues = mutableListOf<Issue>()
        val masked = mask(norm)
        val cands = mutableListOf<Cand>()
        for (m in numberRe.findAll(masked)) {
            val parsed = AmountParser.parse(m.value) ?: continue
            if (parsed.halalas <= 0L) continue
            val before = masked.substring(maxOf(0, m.range.first - 40), m.range.first)
            val after = masked.substring(m.range.last + 1, minOf(masked.length, m.range.last + 12))
            val curA = curAfter.find(after)?.groupValues?.get(1)
            val curB = curBefore.find(before)?.groupValues?.get(1)
            val cur = (curB ?: curA)?.let { currencyOf(it) }
            // Look-back window: stop at previous numeric candidate / line break so labels belong to this number.
            var windowStart = before.lastIndexOfAny(charArrayOf('\n', '|'))
            windowStart = if (windowStart >= 0) windowStart + 1 else 0
            val prevNum = Regex("\\d").findAll(before.substring(windowStart)).lastOrNull()
            val window = before.substring(windowStart).let { w -> if (prevNum != null) w.substring(prevNum.range.last + 1) else w }
            val clean = curBefore.replace(window, "").trimEnd(' ', ':', '-', '=')
            val label = when {
                labelBalance.containsMatchIn(clean.takeLast(22)) -> Label.BALANCE
                labelLimit.containsMatchIn(clean.takeLast(22)) -> Label.LIMIT
                labelFee.containsMatchIn(clean.takeLast(14)) -> Label.FEE
                labelAmount.containsMatchIn(clean.takeLast(14)) -> Label.AMOUNT
                else -> Label.NONE
            }
            if (cur == null && label == Label.NONE) continue // bare number with no money context
            cands += Cand(m.range.first, m.range.last, parsed.halalas, parsed.ambiguous, label, cur)
        }

        // custom overrides (group 1 = amount)
        for (p in ov.amount) {
            val m = runCatching { Regex(ArabicText.normalizeForMatch(p), RegexOption.IGNORE_CASE).find(norm) }.getOrNull() ?: continue
            val v = m.groupValues.getOrNull(1)?.let { AmountParser.parse(it) } ?: continue
            cands.removeAll { it.label == Label.AMOUNT }
            cands += Cand(m.range.first, m.range.last, v.halalas, v.ambiguous, Label.AMOUNT, "SAR")
        }
        var balance: Long? = null
        for (p in ov.balance) {
            val m = runCatching { Regex(ArabicText.normalizeForMatch(p), RegexOption.IGNORE_CASE).find(norm) }.getOrNull() ?: continue
            balance = m.groupValues.getOrNull(1)?.let { AmountParser.parse(it) }?.halalas
            if (balance != null) break
        }
        balance = balance ?: cands.lastOrNull { it.label == Label.BALANCE }?.halalas

        val txnCands = cands.filter { it.label == Label.AMOUNT }
            .ifEmpty { if (kind == TxKind.FEE) cands.filter { it.label == Label.FEE } else emptyList() }
            .ifEmpty { cands.filter { it.label == Label.NONE } }
        val distinct = txnCands.map { it.halalas }.distinct()
        val chosen: Cand? = when {
            txnCands.isEmpty() -> { issues += Issue.AMOUNT_MISSING; null }
            distinct.size == 1 -> txnCands.first()
            else -> {
                // Several different labelled values: if they are all labelled AMOUNT but differ, it's ambiguous.
                // Exception: foreign purchase "USD 25 (SAR 93.75)" -> prefer the SAR value.
                val sar = txnCands.filter { it.currency == "SAR" }
                if (sar.map { it.halalas }.distinct().size == 1) sar.first() else { issues += Issue.AMOUNT_AMBIGUOUS; null }
            }
        }
        // Foreign purchase that also prints the SAR equivalent: the account is debited in SAR, so use that figure.
        val sarAlt = if (chosen != null && chosen.currency != null && chosen.currency != "SAR")
            cands.filter { it.currency == "SAR" && (it.label == Label.AMOUNT || it.label == Label.NONE) }.map { it.halalas }.distinct() else emptyList()
        val resolved: Cand? = if (sarAlt.size == 1) cands.first { it.currency == "SAR" && it.halalas == sarAlt[0] && (it.label == Label.AMOUNT || it.label == Label.NONE) } else chosen
        if (resolved?.ambiguous == true) issues += Issue.AMOUNT_FORMAT_AMBIGUOUS
        // For foreign purchases with both currencies present, report SAR.
        val cur = resolved?.currency ?: if (resolved != null) "SAR" else null
        return AmountResult(resolved?.halalas, balance, cur, issues)
    }

    // ---------------------------------------------------------------- card / account
    private val tailRe = Regex("(?:\\*+|x{2,}|•+|\\.{3}|…)\\s*(\\d{4,6})(?!\\d|[.,٫]\\d)", RegexOption.IGNORE_CASE)
    private val cardLabelRe = Regex(ArabicText.normalizeForMatch("(?:بطاقه|بطاقتك|(?:المنتهيه|منتهيه)\\s*(?:ب|بـ)?|بطاقه\\s*رقم|card|ending(?:\\s*(?:in|with))?|مدى|mada|visa|mastercard|ماستر|فيزا)[\\s*x•.…:#-]{0,10}(?:(?:رقم|no\\.?|ب)[\\s*x•.…:#-]{0,10})?(\\d{4,6})(?!\\d|[.,٫]\\d)|(?:^|\\s)(?:by|عبر|via|من|الى|الي|الي)\\s*[:：]\\s*[*x•]*(\\d{4,6})(?![\\d/.:-])|(?:^|\\s)ل\\s*ـ?\\s*[*x•]*(\\d{4,6})(?![\\d/.:-])|(?<![\\d*x•])(\\d{4,6})\\s*;\\s*(?:mada|مدى|visa|mastercard)"), RegexOption.IGNORE_CASE)
    private val acctLabelRe = Regex(ArabicText.normalizeForMatch("(?:حساب(?:ك|كم)?|acct|account|a/c|iban)[\\s*x•.…:#-]{0,10}(?:(?:رقم|no\\.?|ب)[\\s*x•.…:#-]{0,10})?(\\d{4,6})(?!\\d|[.,٫]\\d)"), RegexOption.IGNORE_CASE)

    private fun extractCardAndAccount(original: String, norm: String, ov: FieldPatternsDef): Pair<String?, String?> {
        var card: String? = null
        var acct: String? = null
        for (p in ov.card) card = card ?: runCatching { Regex(ArabicText.normalizeForMatch(p), RegexOption.IGNORE_CASE).find(norm)?.groupValues?.getOrNull(1) }.getOrNull()
        for (p in ov.account) acct = acct ?: runCatching { Regex(ArabicText.normalizeForMatch(p), RegexOption.IGNORE_CASE).find(norm)?.groupValues?.getOrNull(1) }.getOrNull()
        acct = acct ?: acctLabelRe.find(norm)?.groupValues?.get(1)
        card = card ?: cardLabelRe.find(norm)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }
        if (card == null && acct == null) {
            val m = tailRe.find(norm)?.groupValues?.get(1)
            if (m != null) {
                // "*1234" with no label: ambiguous between card/account; treat as card tail (matching accepts both).
                card = m
            }
        }
        return card to acct
    }

    // ---------------------------------------------------------------- merchant
    private val merchantLabel = Regex(
        "(?:لدى|عند|المتجر|التاجر|الجهه|المستفيد|اسم\\s*المستفيد|merchant|beneficiary|at|from|to|من|الى|إلى|الي)\\s*[:：-]?\\s*",
        RegexOption.IGNORE_CASE
    )
    private val merchantStop = Regex(
        "\\s*(?:\\n|\\r|\\||بتاريخ|بتأريخ|في\\s*\\d|في\\s*[:：]|\\bon\\s+\\d|\\bdate\\b|التاريخ|\\d{1,2}[-/.]\\d{1,2}[-/.]\\d{2,4}|\\d{1,2}:\\d{2}|رقم|\\bref\\b|المرجع|الرصيد|\\bbalance\\b|بطاقه|بطاقة|\\bcard\\b|\\bavailable\\b|\\bavl\\b|\\blimit\\b|\\bon\\s+(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)|\\.\\s|;|مبلغ|المبلغ|\\bamount\\b|\\bsar\\b|ر\\.?س|ريال|مدى|\\*{2,}|حساب|\\baccount\\b)",
        RegexOption.IGNORE_CASE
    )

    private fun extractMerchant(text: String, ov: FieldPatternsDef): String? {
        for (p in ov.merchant) {
            val m = runCatching { Regex(p, RegexOption.IGNORE_CASE).find(text) }.getOrNull()?.groupValues?.getOrNull(1)?.trim()
            if (!m.isNullOrBlank()) return clean(m)
        }
        // Prefer explicit merchant labels in priority order.
        val labels = listOf("لدى", "عند", "المتجر", "التاجر", "merchant", "المستفيد", "اسم المستفيد", "beneficiary", "الجهة", "لـ", "at", "من", "إلى", "الى", "الي", "to", "from")
        for (l in labels) {
            val re = Regex("(?:^|[\\s:،,\\n])" + Regex.escape(l) + "\\s*[:：-]?\\s*", RegexOption.IGNORE_CASE)
            for (m in re.findAll(text)) {
                val rest = text.substring(m.range.last + 1)
                val stop = merchantStop.find(rest)
                val cand = clean((if (stop != null) rest.substring(0, stop.range.first) else rest.lineSequence().first()).trim())
                if (cand.length >= 2 && !cand.all { it.isDigit() || it in " ,.-" } && !isCurrencyOrNoise(cand)) return cand
            }
        }
        return null
    }

    private fun isCurrencyOrNoise(s: String): Boolean {
        val n = ArabicText.normalizeForMatch(s)
        return Regex("^(sar|sr|ريال|ر\\.?س|مدى|حسابك|حسابكم|حساب|your account|the account|account|card)$").matches(n.trim())
    }
    private fun clean(s: String) = s.trim().trim(':', '-', '.', ',', '،', '*').replace(Regex("\\s+"), " ").take(60)

    // ---------------------------------------------------------------- reference
    private val refRes = listOf(
        Regex("(?:رقم\\s*(?:المرجع|العملية|العمليه|الحوالة|الحواله|المعاملة|المعامله)|المرجع|مرجع|\\bref(?:erence)?\\b(?:\\s*(?:no\\.?|number|#))?|\\brrn\\b|\\btrace\\b|\\bauth(?:orization)?\\b\\s*(?:code|no\\.?)?)[\\s:#：-]{0,6}([A-Za-z0-9][A-Za-z0-9\\-_/]{1,30})", RegexOption.IGNORE_CASE)
    )
    private fun extractReference(text: String, ov: FieldPatternsDef): String? {
        for (p in ov.reference) runCatching { Regex(p, RegexOption.IGNORE_CASE).find(text)?.groupValues?.getOrNull(1) }.getOrNull()?.let { return it.trim() }
        val t = ArabicText.normalizeDigits(text)
        for (r in refRes) for (m in r.findAll(t)) {
            val v = m.groupValues.getOrNull(1) ?: continue
            // a real reference always contains a digit ("Refund" must never become the reference "und")
            if (v.any { it.isDigit() } && !v.equals("no", true)) return v.trim()
        }
        return null
    }

    // ---------------------------------------------------------------- date
    private val dateYmd = Regex("(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})")
    private val dateDmy = Regex("(?<!\\d)(\\d{1,2})[-/.](\\d{1,2})[-/.](\\d{4}|\\d{2})(?!\\d)")
    private val timeRe = Regex("(\\d{1,2}):(\\d{2})(?::(\\d{2}))?(?:[ \\t]*(am|pm|ص|م)(?!\\p{L}))?", RegexOption.IGNORE_CASE)

    private fun extractDate(text: String, ov: FieldPatternsDef): Pair<Long?, List<Issue>> {
        val t = ArabicText.normalizeDigits(text)
        val issues = mutableListOf<Issue>()
        var y: Int? = null; var mo: Int? = null; var d: Int? = null
        dateYmd.find(t)?.let { m ->
            y = m.groupValues[1].toInt(); mo = m.groupValues[2].toInt(); d = m.groupValues[3].toInt()
        } ?: dateDmy.find(t)?.let { m ->
            var a = m.groupValues[1].toInt(); var b = m.groupValues[2].toInt(); var yy = m.groupValues[3].toInt()
            if (yy < 100) yy += 2000
            if (b > 12 && a <= 12) { val tmp = a; a = b; b = tmp } // mm/dd/yy
            d = a; mo = b; y = yy
        }
        if (y != null && (y!! in 1300..1500)) { issues += Issue.DATE_HIJRI_IGNORED; y = null }
        if (y == null) { issues += Issue.DATE_MISSING; return null to issues }
        val tm = timeRe.find(t)
        var hh = 0; var mm = 0; var ss = 0
        if (tm != null) {
            hh = tm.groupValues[1].toInt(); mm = tm.groupValues[2].toInt(); ss = tm.groupValues[3].ifEmpty { "0" }.toInt()
            val ap = tm.groupValues[4].lowercase()
            if ((ap == "pm" || ap == "م") && hh < 12) hh += 12
            if ((ap == "am" || ap == "ص") && hh == 12) hh = 0
        }
        return try {
            LocalDateTime.of(y!!, mo!!, d!!, hh.coerceIn(0, 23), mm.coerceIn(0, 59), ss.coerceIn(0, 59))
                .atZone(RIYADH).toInstant().toEpochMilli() to issues
        } catch (e: Exception) { issues += Issue.DATE_MISSING; null to issues }
    }
}

package com.masroofi.app.domain.parser

import com.masroofi.app.domain.model.TxDirection
import com.masroofi.app.domain.model.TxKind
import kotlinx.serialization.Serializable

/** Raw text of an incoming bank notification / SMS notification. */
data class RawMessage(
    val packageName: String,
    val title: String,
    val body: String,
    val receivedAt: Long,
    val sourceKey: String? = null
) {
    val fullText: String get() = listOf(title, body).filter { it.isNotBlank() }.joinToString("\n")
}

enum class ParsedStatus { COMPLETED, PENDING, REJECTED }

enum class Issue(val hard: Boolean, val arabic: String) {
    NOT_FINANCIAL(true, "ليست رسالة مالية"),
    BANK_UNKNOWN(true, "لم يُتعرَّف على البنك"),
    KIND_UNKNOWN(true, "لم يُتعرَّف على نوع العملية"),
    DIRECTION_UNKNOWN(true, "اتجاه الحركة غير واضح"),
    AMOUNT_MISSING(true, "لم يُعثر على المبلغ"),
    AMOUNT_AMBIGUOUS(true, "أكثر من مبلغ محتمل"),
    AMOUNT_FORMAT_AMBIGUOUS(true, "صيغة المبلغ غير واضحة"),
    FOREIGN_CURRENCY(true, "عملة غير الريال السعودي"),
    REVERSAL_NEEDS_ORIGINAL(true, "عملية عكسية تحتاج ربطاً بعملية أصلية"),
    DATE_MISSING(false, "لا يوجد تاريخ في النص"),
    DATE_HIJRI_IGNORED(false, "تاريخ هجري تم تجاهله"),
    CARD_NOT_FOUND(false, "لم تُذكر البطاقة"),
    BALANCE_NOT_FOUND(false, "لا يوجد رصيد في الإشعار"),
    MERCHANT_NOT_FOUND(false, "لم يُذكر المتجر")
}

data class ParsedMessage(
    val bankCode: String?,
    val bankName: String?,
    val templateId: String?,
    val kind: TxKind?,
    val direction: TxDirection?,
    val status: ParsedStatus,
    val amountHalalas: Long?,
    val currency: String?,
    val occurredAt: Long?,
    val merchant: String?,
    val cardLast4: String?,
    val accountLast4: String?,
    val reference: String?,
    val balanceAfterHalalas: Long?,
    val issues: List<Issue>,
    val matchedRule: String? = null,
    /** false when the text carries a date but no time of day (the stored time is then only an approximation) */
    val hasTime: Boolean = true
) {
    val hardIssues: List<Issue> get() = issues.filter { it.hard }
    val isFinancial: Boolean get() = Issue.NOT_FINANCIAL !in issues
}

// ---------------- Bank template DSL (JSON, updatable without rebuilding the app) ----------------

@Serializable
data class BankTemplateDef(
    val schema: Int = 1,
    val bankCode: String,
    val bankName: String,
    val version: Int,
    /** Android package names of the bank's app (best effort; the user also chooses which apps to monitor). */
    val packages: List<String> = emptyList(),
    /** SMS sender ids / notification titles used by the bank. */
    val senders: List<String> = emptyList(),
    /** Words that identify the bank inside the text itself. */
    val keywords: List<String> = emptyList(),
    /** Extra rules placed BEFORE the global rules (higher priority first). */
    val kindRules: List<KindRuleDef> = emptyList(),
    /** Optional regex overrides; group 1 is the captured value. */
    val fields: FieldPatternsDef = FieldPatternsDef(),
    val notes: String = ""
)

@Serializable
data class KindRuleDef(
    val id: String,
    /** Regex over the normalized text (digits->ASCII, diacritics removed, alef/yaa/taa unified, lower-cased). */
    val pattern: String,
    val kind: String,
    val status: String? = null
)

@Serializable
data class FieldPatternsDef(
    val amount: List<String> = emptyList(),
    val merchant: List<String> = emptyList(),
    val card: List<String> = emptyList(),
    val account: List<String> = emptyList(),
    val reference: List<String> = emptyList(),
    val balance: List<String> = emptyList(),
    val date: List<String> = emptyList()
)

package com.masroofi.app.domain.ledger

import com.masroofi.app.core.Money
import com.masroofi.app.domain.model.AccountType
import com.masroofi.app.domain.model.CaptureStatus
import com.masroofi.app.domain.model.TxDirection
import com.masroofi.app.domain.model.TxKind
import com.masroofi.app.domain.parser.Issue
import com.masroofi.app.domain.parser.ParsedMessage
import com.masroofi.app.domain.parser.ParsedStatus

enum class Reason(val arabic: String) {
    BANK_UNKNOWN("لم يُعرف البنك"),
    KIND_UNKNOWN("نوع العملية غير واضح"),
    DIRECTION_UNKNOWN("اتجاه الحركة غير واضح"),
    AMOUNT_MISSING("لم يُعثر على مبلغ العملية"),
    AMOUNT_AMBIGUOUS("وُجد أكثر من مبلغ محتمل"),
    AMOUNT_FORMAT("صيغة المبلغ غير مؤكدة"),
    AMOUNT_TOO_LARGE("مبلغ كبير بصورة غير معتادة"),
    FOREIGN_CURRENCY("العملة ليست الريال السعودي"),
    CURRENCY_MISMATCH("عملة الحساب تختلف عن عملة العملية"),
    REVERSAL_NO_ORIGINAL("عملية عكسية لم يُعثر على أصلها"),
    ACCOUNT_NOT_FOUND("لا يوجد حساب/بطاقة مطابقة"),
    ACCOUNT_AMBIGUOUS("أكثر من حساب محتمل"),
    CARD_TAIL_UNKNOWN("آخر أرقام البطاقة غير مسجلة لديك"),
    SMS_WITHOUT_CARD("رسالة نصية بلا رقم بطاقة: أكّدها يدوياً (قد تكون رسالة مزيّفة)"),
    BALANCE_MISMATCH("الرصيد في الإشعار يختلف عن الرصيد المحسوب"),
    NEGATIVE_BALANCE("سيصبح الرصيد سالباً دون إشعار رصيد للتحقق"),
    SOFT_DUPLICATE("قد تكون مكررة (نفس البيانات بلا مرجع أو وقت)"),
    PENDING_MATCH_AMBIGUOUS("عدة عمليات معلقة محتملة"),
    HARD_DUPLICATE("مكررة (نفس الإشعار/المرجع)"),
    NOT_FINAL("العملية غير مكتملة"),
    REJECTED_BY_BANK("رفضها البنك"),
    NOT_FINANCIAL("ليست رسالة مالية")
}

/** Minimal view of an account used for matching (keeps this package free of Room/Android). */
data class AccountView(
    val id: Long, val bankCode: String, val last4: String?, val cardTails: List<String>, val type: AccountType,
    val balance: Long, val currency: String,
    /** false while the user has not told us the starting balance: the balance cross-check is skipped (never guessed). */
    val baselineKnown: Boolean = true
)

enum class DupState { NONE, HARD, SOFT }
sealed class AccountMatch {
    data class Unique(val account: AccountView, val byTail: Boolean) : AccountMatch()
    data class Ambiguous(val candidates: List<AccountView>) : AccountMatch()
    data class TailUnknown(val bankAccounts: List<AccountView>) : AccountMatch()
    object None : AccountMatch()
}

enum class Effect { APPLY, PENDING_RECORD, REJECT_RECORD, NONE }

data class Verification(
    val status: CaptureStatus,
    val reasons: List<Reason>,
    val account: AccountView?,
    val effect: Effect,
    val balanceVerified: Boolean = false,
    val expectedBalance: Long? = null,
    /** the bank printed a balance different from ours: the operation is still recorded and the balance is set to the bank's figure */
    val alignBalanceTo: Long? = null
)

/**
 * Multi-stage verification. Stages (all must pass for automatic posting):
 *  1. kind/direction  2. amount sanity  3. account match  4. balance cross-check  5. duplicate state
 * Anything uncertain => NEEDS_REVIEW; anything that cannot be understood => UNCLEAR (never touches balances).
 */
object VerificationEngine {
    const val MAX_AUTO_AMOUNT = 100_000_000L // 1,000,000.00 SAR

    /**
     * Banks print the last 4 or 5 digits of a card (sometimes 6); the user may have typed 4 or 5. Two tails match when
     * their common trailing part (at least 4 digits) is identical, so "2345" matches "12345" and "12345" matches "12345".
     */
    fun tailMatches(a: String?, b: String?): Boolean {
        if (a.isNullOrBlank() || b.isNullOrBlank()) return false
        val n = minOf(a.length, b.length)
        return n >= 4 && a.takeLast(n) == b.takeLast(n)
    }

    /** Bank not recognised from the text (e.g. a bank-app push with no bank name): only an unambiguous card/account tail may decide. */
    private fun matchByTailOnly(p: ParsedMessage, accounts: List<AccountView>): AccountMatch {
        val tails = listOfNotNull(p.cardLast4, p.accountLast4).filter { it.length >= 4 }
        if (tails.isEmpty()) return AccountMatch.None
        val hit = accounts.filter { a -> tails.any { t -> tailMatches(a.last4, t) || a.cardTails.any { c -> tailMatches(c, t) } } }
        return if (hit.size == 1) AccountMatch.Unique(hit.first(), true) else AccountMatch.None
    }

    fun matchAccount(p: ParsedMessage, accounts: List<AccountView>): AccountMatch {
        val bank = p.bankCode ?: return matchByTailOnly(p, accounts)
        val bankAccounts = accounts.filter { it.bankCode == bank }
        val tails = listOfNotNull(p.cardLast4, p.accountLast4)
        if (tails.isNotEmpty()) {
            val hit = bankAccounts.filter { a -> tails.any { t -> tailMatches(a.last4, t) || a.cardTails.any { c -> tailMatches(c, t) } } }
            return when {
                hit.size == 1 -> AccountMatch.Unique(hit.first(), true)
                hit.size > 1 -> AccountMatch.Ambiguous(hit)
                bankAccounts.isEmpty() -> AccountMatch.None
                else -> AccountMatch.TailUnknown(bankAccounts)
            }
        }
        return when (bankAccounts.size) {
            0 -> AccountMatch.None
            1 -> AccountMatch.Unique(bankAccounts.first(), false)
            else -> AccountMatch.Ambiguous(bankAccounts)
        }
    }

    fun evaluate(p: ParsedMessage, accounts: List<AccountView>, dup: DupState, reversalOriginalFound: Boolean = false): Verification {
        if (!p.isFinancial) return Verification(CaptureStatus.DISMISSED, listOf(Reason.NOT_FINANCIAL), null, Effect.NONE)
        if (dup == DupState.HARD) return Verification(CaptureStatus.DUPLICATE, listOf(Reason.HARD_DUPLICATE), null, Effect.NONE)

        val unclear = mutableListOf<Reason>()
        val review = mutableListOf<Reason>()
        // Stage 1 & 2: kind, direction, amount
        for (i in p.issues) when (i) {
            Issue.KIND_UNKNOWN -> unclear += Reason.KIND_UNKNOWN
            Issue.DIRECTION_UNKNOWN -> review += Reason.DIRECTION_UNKNOWN
            Issue.AMOUNT_MISSING -> unclear += Reason.AMOUNT_MISSING
            Issue.AMOUNT_AMBIGUOUS -> unclear += Reason.AMOUNT_AMBIGUOUS
            Issue.AMOUNT_FORMAT_AMBIGUOUS -> review += Reason.AMOUNT_FORMAT
            Issue.FOREIGN_CURRENCY -> review += Reason.FOREIGN_CURRENCY
            Issue.BANK_UNKNOWN -> review += Reason.BANK_UNKNOWN
            Issue.REVERSAL_NEEDS_ORIGINAL -> if (!reversalOriginalFound) review += Reason.REVERSAL_NO_ORIGINAL
            else -> {}
        }
        if (unclear.isNotEmpty()) return Verification(CaptureStatus.UNCLEAR, unclear.distinct(), null, Effect.NONE)
        val amount = p.amountHalalas ?: return Verification(CaptureStatus.UNCLEAR, listOf(Reason.AMOUNT_MISSING), null, Effect.NONE)
        if (amount > MAX_AUTO_AMOUNT) review += Reason.AMOUNT_TOO_LARGE

        // Stage 3: account
        val match = matchAccount(p, accounts)
        // Money coming IN never waits for the person: when the bank names an account/IBAN tail we do not know (or two accounts fit),
        // it goes to the bank's main money account (a card that is not a credit card; the oldest one). The balance is then not forced to the bank's figure.
        val incoming = p.direction == TxDirection.CREDIT
        var guessed = false
        fun mainAccount(c: List<AccountView>): AccountView? = c.filter { it.type != AccountType.CREDIT_CARD }.minByOrNull { it.id }?.also { guessed = true }
        val account: AccountView? = when (match) {
            is AccountMatch.Unique -> match.account
            is AccountMatch.Ambiguous -> (if (incoming) mainAccount(match.candidates) else null) ?: run { review += Reason.ACCOUNT_AMBIGUOUS; null }
            is AccountMatch.TailUnknown -> (if (incoming) mainAccount(match.bankAccounts) else null) ?: run { review += Reason.CARD_TAIL_UNKNOWN; null }
            AccountMatch.None -> { review += Reason.ACCOUNT_NOT_FOUND; null }
        }
        if (account != null && p.currency != null && account.currency != p.currency && Issue.FOREIGN_CURRENCY !in p.issues) review += Reason.CURRENCY_MISMATCH

        // Rejected / pending are recorded but never applied.
        if (p.status == ParsedStatus.REJECTED) {
            return if (account != null && review.none { it != Reason.BANK_UNKNOWN })
                Verification(CaptureStatus.REJECTED, listOf(Reason.REJECTED_BY_BANK), account, Effect.REJECT_RECORD)
            else Verification(CaptureStatus.REJECTED, listOf(Reason.REJECTED_BY_BANK), null, Effect.NONE)
        }
        if (dup == DupState.SOFT && !incoming) review += Reason.SOFT_DUPLICATE
        if (p.status == ParsedStatus.PENDING) {
            return if (account != null && review.isEmpty())
                Verification(CaptureStatus.PENDING_HOLD, listOf(Reason.NOT_FINAL), account, Effect.PENDING_RECORD)
            else Verification(CaptureStatus.NEEDS_REVIEW, (review + Reason.NOT_FINAL).distinct(), account, Effect.NONE)
        }

        // Stage 4: balance cross-check
        var verified = false
        var expected: Long? = null
        var align: Long? = null
        if (account != null && p.direction != null) {
            expected = Money.add(account.balance, p.direction.sign * amount)
            val reported = p.balanceAfterHalalas
            if (!account.baselineKnown) {
                // starting balance unknown: nothing to cross-check against; the first reported balance becomes the baseline
            } else if (reported != null && account.type != AccountType.CREDIT_CARD && !guessed) {
                // the bank's own figure wins: a difference never holds the operation back, the balance is simply set to what the bank says
                if (reported == expected) verified = true else align = reported
            }
        }
        if (review.isNotEmpty()) return Verification(CaptureStatus.NEEDS_REVIEW, review.distinct(), account, Effect.NONE, false, expected)
        return Verification(CaptureStatus.CONFIRMED, emptyList(), account, Effect.APPLY, verified, expected, align)
    }
}

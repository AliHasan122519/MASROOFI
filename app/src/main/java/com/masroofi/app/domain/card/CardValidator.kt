package com.masroofi.app.domain.card

import java.time.YearMonth

/**
 * Pure (no Android) card-number check used when the person links a card.
 *
 * What it can really prove: the number has the structure of a real payment card (length, Luhn check digit, a known network
 * prefix) and the expiry date is sensible. What it can NOT prove: that the card exists at a given bank or has money on it —
 * no bank API is involved. The full number is only ever held in memory while this runs; only the last digits are kept.
 */
object CardValidator {
    enum class Network(val arabic: String) { MADA("مدى"), VISA("فيزا"), MASTERCARD("ماستركارد"), AMEX("أمريكان إكسبريس"), UNKNOWN("بطاقة") }

    enum class Problem(val arabic: String) {
        EMPTY("اكتب رقم البطاقة"),
        NOT_DIGITS("هذا ليس رقم بطاقة: يجب أن يحتوي أرقاماً فقط"),
        BAD_LENGTH("هذا ليس رقم بطاقة: عدد الأرقام غير صحيح (البطاقة 16 رقماً عادةً)"),
        BAD_PATTERN("هذا ليس رقم بطاقة صحيحاً: أرقام مكرّرة أو متسلسلة"),
        BAD_CHECKSUM("هذا ليس رقم بطاقة صحيحاً: راجع الأرقام، فيها خطأ"),
        BAD_EXPIRY("تاريخ الانتهاء غير صحيح (اكتبه هكذا: 08/28)"),
        EXPIRED("هذه البطاقة منتهية الصلاحية")
    }

    sealed interface Result {
        data class Ok(val network: Network, val last4: String, val last5: String, val expiry: String?) : Result
        data class Bad(val problem: Problem) : Result
    }

    /** Arabic-Indic digits to Latin, then only digits are kept. */
    fun digitsOnly(s: String): String = buildString {
        for (c in s) when (c) {
            in '0'..'9' -> append(c)
            in '٠'..'٩' -> append('0' + (c - '٠'))
            in '۰'..'۹' -> append('0' + (c - '۰'))
        }
    }

    fun validate(rawNumber: String, rawExpiry: String? = null, now: YearMonth = YearMonth.now()): Result {
        val trimmed = rawNumber.trim()
        if (trimmed.isEmpty()) return Result.Bad(Problem.EMPTY)
        // only spaces and dashes may separate groups; any other character means this is not a card number
        if (trimmed.any { !(it.isDigit() || it == ' ' || it == '-' || it in '٠'..'٩' || it in '۰'..'۹') }) return Result.Bad(Problem.NOT_DIGITS)
        val n = digitsOnly(trimmed)
        if (n.length !in 15..19) return Result.Bad(Problem.BAD_LENGTH)
        if (n.all { it == n[0] } || "01234567890123456789".contains(n) || "98765432109876543210".contains(n)) return Result.Bad(Problem.BAD_PATTERN)
        val net = network(n)
        if (net == Network.AMEX && n.length != 15) return Result.Bad(Problem.BAD_LENGTH)
        if (net != Network.AMEX && n.length == 15) return Result.Bad(Problem.BAD_LENGTH)
        if (!luhn(n)) return Result.Bad(Problem.BAD_CHECKSUM)

        var expiry: String? = null
        if (!rawExpiry.isNullOrBlank()) {
            val d = digitsOnly(rawExpiry)
            if (d.length != 4 && d.length != 6) return Result.Bad(Problem.BAD_EXPIRY)
            val mm = d.substring(0, 2).toInt()
            val yy = d.substring(2).let { if (it.length == 2) 2000 + it.toInt() else it.toInt() }
            if (mm !in 1..12 || yy > now.year + 15) return Result.Bad(Problem.BAD_EXPIRY)
            if (YearMonth.of(yy, mm).isBefore(now)) return Result.Bad(Problem.EXPIRED)
            expiry = "%02d/%02d".format(mm, yy % 100)
        }
        return Result.Ok(net, n.takeLast(4), n.takeLast(5), expiry)
    }

    fun luhn(n: String): Boolean {
        var sum = 0; var alt = false
        for (i in n.indices.reversed()) {
            var d = n[i] - '0'
            if (alt) { d *= 2; if (d > 9) d -= 9 }
            sum += d; alt = !alt
        }
        return sum % 10 == 0
    }

    // prefixes (6 digits) that Saudi mada cards are known to start with; others are recognised by the Visa/Mastercard rules
    private val madaPrefixes = setOf(
        "440647", "440795", "446404", "457865", "604906", "636120", "410621", "409201", "417633", "400861",
        "428671", "428672", "428673", "588845", "588846", "588847", "588848", "588849", "588850"
    )

    fun network(n: String): Network {
        val p6 = n.take(6)
        return when {
            p6 in madaPrefixes || p6.startsWith("9682") -> Network.MADA
            n.startsWith("34") || n.startsWith("37") -> Network.AMEX
            n.startsWith("4") -> Network.VISA
            n.take(2).toIntOrNull() in 51..55 || n.take(4).toIntOrNull() in 2221..2720 -> Network.MASTERCARD
            else -> Network.UNKNOWN
        }
    }

    /** Last digits only, for display: •••• 1234 */
    fun masked(last4: String) = "•••• $last4"
}

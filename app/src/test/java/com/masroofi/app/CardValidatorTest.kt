package com.masroofi.app

import com.masroofi.app.domain.card.CardValidator
import com.masroofi.app.domain.card.CardValidator.Network
import com.masroofi.app.domain.card.CardValidator.Problem
import com.masroofi.app.domain.card.CardValidator.Result
import org.junit.Assert.*
import org.junit.Test
import java.time.YearMonth

class CardValidatorTest {
    private val now = YearMonth.of(2026, 12)
    private fun bad(n: String, e: String? = null) = (CardValidator.validate(n, e, now) as Result.Bad).problem
    private fun ok(n: String, e: String? = null) = CardValidator.validate(n, e, now) as Result.Ok

    @Test fun realTestNumbersAreRecognisedWithNetwork() {
        assertEquals(Network.VISA, ok("4111 1111 1111 1111").network)
        assertEquals(Network.MASTERCARD, ok("5555-5555-5555-4444").network)
        assertEquals(Network.MASTERCARD, ok("2223003122003222").network)
        assertEquals(Network.AMEX, ok("378282246310005").network)
        val v = ok("4111111111111111"); assertEquals("1111", v.last4); assertEquals("11111", v.last5)
    }

    @Test fun madaPrefixIsRecognisedWhenLuhnPasses() {
        // 9682 prefix, Luhn-valid number built for the test
        var n = "968208123456789"; for (d in 0..9) if (CardValidator.luhn(n + d)) { n += d; break }
        assertEquals(16, n.length); assertEquals(Network.MADA, ok(n).network)
    }

    @Test fun arabicIndicDigitsAreAccepted() {
        assertEquals("1111", ok("٤١١١ ١١١١ ١١١١ ١١١١").last4)
    }

    @Test fun notACardIsRejectedWithClearReason() {
        assertEquals(Problem.EMPTY, bad(""))
        assertEquals(Problem.NOT_DIGITS, bad("hello world"))
        assertEquals(Problem.NOT_DIGITS, bad("4111 1111 1111 111a"))
        assertEquals(Problem.BAD_LENGTH, bad("1234"))
        assertEquals(Problem.BAD_LENGTH, bad("41111111111111111111"))
        assertEquals(Problem.BAD_PATTERN, bad("0000000000000000"))
        assertEquals(Problem.BAD_PATTERN, bad("1111111111111111"))
        assertEquals(Problem.BAD_PATTERN, bad("1234567890123456"))
        assertEquals(Problem.BAD_CHECKSUM, bad("4111111111111112"))
        assertEquals(Problem.BAD_CHECKSUM, bad("4532015112830367"))   // one digit off
        // the typical typo: swapped neighbours
        assertEquals(Problem.BAD_CHECKSUM, bad("4111111111111121"))
    }

    @Test fun amexMustBeFifteenAndOthersSixteen() {
        assertEquals(Problem.BAD_LENGTH, bad("3782822463100050"))
    }

    @Test fun expiryIsChecked() {
        assertEquals("08/28", ok("4111111111111111", "08/28").expiry)
        assertEquals("08/28", ok("4111111111111111", "0828").expiry)
        assertEquals("12/26", ok("4111111111111111", "12/26").expiry)          // this month is still valid
        assertEquals(Problem.EXPIRED, bad("4111111111111111", "11/26"))
        assertEquals(Problem.BAD_EXPIRY, bad("4111111111111111", "13/28"))
        assertEquals(Problem.BAD_EXPIRY, bad("4111111111111111", "00/28"))
        assertEquals(Problem.BAD_EXPIRY, bad("4111111111111111", "8/2"))
        assertEquals(Problem.BAD_EXPIRY, bad("4111111111111111", "08/60"))
        assertNull(ok("4111111111111111", null).expiry)
    }

    @Test fun resultNeverContainsTheFullNumber() {
        val r = ok("4111111111111111", "08/28")
        assertFalse(r.toString().contains("411111111111"))
    }
}

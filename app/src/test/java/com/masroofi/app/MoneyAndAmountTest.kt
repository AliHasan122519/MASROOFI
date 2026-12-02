package com.masroofi.app

import com.masroofi.app.core.AmountParser
import com.masroofi.app.core.ArabicText
import com.masroofi.app.core.Money
import org.junit.Assert.*
import org.junit.Test

class MoneyAndAmountTest {
    private fun h(s: String) = AmountParser.parse(s)?.halalas

    @Test fun westernFormats() {
        assertEquals(150_000L, h("1,500.00"))
        assertEquals(150_000L, h("1500"))
        assertEquals(7_550L, h("75.5"))
        assertEquals(100_000_000L, h("1,000,000"))
        assertEquals(1_234_567L, h("12,345.67"))
    }
    @Test fun arabicIndicDigitsAndSeparators() {
        assertEquals(150_050L, h("١٬٥٠٠٫٥٠"))
        assertEquals(500_000L, h("٥٠٠٠"))
        assertEquals(150_000L, h("۱٬۵۰۰"))
    }
    @Test fun europeanFormats() {
        assertEquals(150_000L, h("1.500,00"))
        assertEquals(1_250L, h("12,5"))
        assertEquals(150_000_000L, h("1.500.000"))
    }
    @Test fun ambiguousThreeDecimalsIsFlagged() {
        val p = AmountParser.parse("1.500")!!
        assertTrue(p.ambiguous)
    }
    @Test fun invalid() {
        assertNull(h("abc")); assertNull(h("")); assertNull(h("12a"))
    }
    @Test fun formatting() {
        assertEquals("6,425.00", Money.format(642_500))
        assertEquals("0.05", Money.format(5))
        assertEquals("-1,200.50", Money.format(-120_050))
        assertEquals("6,425.00 ر.س", Money.formatSar(642_500))
    }
    @Test fun exactArithmeticNoFloatDrift() {
        var total = 0L
        repeat(1000) { total = Money.add(total, Money.fromRiyals("0.10")!!) }
        assertEquals(10_000L, total) // 100.00 exactly (0.1*1000 in Double would drift)
    }
    @Test fun normalization() {
        assertEquals("1500", ArabicText.normalizeDigits("١٥٠٠"))
        assertEquals(ArabicText.normalizeForMatch("إيداع"), ArabicText.normalizeForMatch("ايداع"))
        assertEquals(ArabicText.normalizeForMatch("حوالة"), ArabicText.normalizeForMatch("حواله"))
    }
}

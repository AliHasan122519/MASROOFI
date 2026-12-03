package com.masroofi.app

import com.masroofi.app.domain.model.TxDirection.*
import com.masroofi.app.domain.model.TxKind
import com.masroofi.app.domain.parser.Issue
import com.masroofi.app.domain.parser.ParsedStatus
import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneId
import java.time.Instant

/** Each case below was a real misreading found by the independent review: wrong sign, phantom money, lost transaction. */
class ReviewRegressionTest {
    private val p = TestTemplates.parser()
    private fun parse(title: String, body: String) = p.parse(TestTemplates.msg(title, body))

    @Test fun otpIsNeverATransactionEvenWithAnAmount() {
        for (b in listOf(
            "Your OTP is 123456 for purchase of SAR 150.00 at AMAZON using card ending 1234. Do not share it.",
            "رمز التحقق 123456 لعملية شراء بمبلغ 150.00 ريال لدى امازون بطاقة 1234"
        )) assertTrue(b, !parse("AlRajhiBank", b).isFinancial)
    }

    @Test fun atmCashDepositIsMoneyIn() {
        for (b in listOf(
            "Cash deposit via ATM SAR 1,000.00 account 1234",
            "تم ايداع نقدي بمبلغ 1,000.00 ريال عبر الصراف الالي في حسابك 1234",
            "ايداع عبر جهاز الصراف مبلغ 300 ريال"
        )) { val r = parse("AlRajhiBank", b); assertEquals(b, CREDIT, r.direction); assertEquals(b, TxKind.CASH_DEPOSIT, r.kind) }
        assertEquals(DEBIT, parse("AlRajhiBank", "سحب نقدي من الصراف مبلغ 300 ريال بطاقة 1234").direction)
    }

    @Test fun adsAndRemindersNeverCreateMoney() {
        for (b in listOf(
            "استفد من عرض كاش باك 5% على مشترياتك حتى 200 ريال",
            "Enjoy 10% cashback on your purchases up to SAR 150 this weekend",
            "تذكير: موعد سداد فاتورة الكهرباء 350.00 ريال يوم 25/10/2025",
            "Reminder: your installment SAR 1,500 is due on 25/10/2025"
        )) { val r = parse("AlRajhiBank", b); assertNull(b, r.kind); assertTrue(b, Issue.KIND_UNKNOWN in r.issues) }
        // a real cashback credit and a real purchase still read normally
        assertEquals(TxKind.REFUND, parse("AlRajhiBank", "تم استرداد نقدي 25.00 ريال إلى بطاقتك 1234").kind)
        assertEquals(TxKind.POS_PURCHASE, parse("AlRajhiBank", "شراء\nعبر:1234;مدى\nبـSAR 45.50\nلـPanda\n26/6/19 10:00").kind)
    }

    @Test fun refundIsNotAReferenceAndReferencesNeedDigits() {
        val r = parse("AlRajhiBank", "Refund of SAR 45.00 from AMAZON to your card ending 1234")
        assertNull(r.reference); assertEquals(TxKind.REFUND, r.kind)
        assertNull(parse("AlRajhiBank", "Purchase of SAR 45.00 at preferred store card 1234").reference)
        assertEquals("ABC123", parse("AlRajhiBank", "Purchase SAR 45 at KFC card 1234 Ref: ABC123").reference)
    }

    @Test fun englishOutgoingTransferIsNotIncome() {
        assertEquals(DEBIT, parse("AlRajhiBank", "Transfer of SAR 500.00 from your account 1234 to Ahmed Ali").direction)
        assertEquals(DEBIT, parse("AlRajhiBank", "Transfer of SAR 500.00 from account 1234").direction)
        assertEquals(CREDIT, parse("AlRajhiBank", "Incoming transfer\nAmount: SAR 2,500.00\nTo account: 1357\nFrom: SALEH").direction)
    }

    @Test fun timeOfDayIsNotMisreadFromFollowingWords() {
        fun hour(b: String) = Instant.ofEpochMilli(parse("AlRajhiBank", b).occurredAt!!).atZone(ZoneId.of("Asia/Riyadh")).let { it.hour * 100 + it.minute }
        assertEquals(1205, hour("Purchase SAR 15 at KFC card 1234 12/10/25 12:05 Amount SAR 15"))
        assertEquals(915, hour("Purchase SAR 15 at KFC card 1234 12/10/25 09:15\nمبلغ 15"))
        assertEquals(2115, hour("Purchase SAR 15 at KFC card 1234 12/10/25 09:15 PM"))
        assertEquals(2115, hour("شراء 15 ريال لدى KFC بطاقة 1234 12/10/25 09:15 م"))
    }

    @Test fun dateWithoutTimeIsMarked() {
        val r = parse("AlRajhiBank", "Purchase SAR 15.00 at COFFEE card 1234 on 12/10/25")
        assertFalse(r.hasTime); assertNotNull(r.occurredAt)
        assertTrue(parse("AlRajhiBank", "Purchase SAR 15.00 at COFFEE card 1234 12/10/25 10:20").hasTime)
    }

    @Test fun authorizationCodeDoesNotMakeItPending() {
        val r = parse("AlRajhiBank", "Purchase\nPOS\nBy:1234;mada\nAmount:SAR 45.00\nAt:Panda\nAuthorization code: 889977")
        assertEquals(ParsedStatus.COMPLETED, r.status)
        assertEquals(ParsedStatus.PENDING, parse("AlRajhiBank", "Pre-authorization hold SAR 45.00 at HOTEL card 1234").status)
    }

    @Test fun shortBankKeywordsNeedWholeWords() {
        assertNull(p.detectTemplate(TestTemplates.msg("Sabah", "Hi, can you transfer 100 SAR to me tonight?")))
        assertNull(p.detectTemplate(TestTemplates.msg("Mom", "Gibran owes me 200 SAR")))
    }

    @Test fun chargedPurchaseIsAPurchaseAndMerchantStopsAtSentenceEnd() {
        val r = parse("AlRajhiBank", "Your card ending 1234 was charged SAR 55.00 at UBER. Available limit SAR 900")
        assertEquals(TxKind.POS_PURCHASE, r.kind); assertEquals("UBER", r.merchant)
        assertEquals(TxKind.FEE, parse("SNB", "Service charge SAR 5.00 deducted from account 5678").kind)
    }

    @Test fun cardTailAfterEndedByIsRead() {
        assertEquals("5678", parse("SNB", "تم شراء بقيمة 99.00 ريال من متجر نون بالبطاقة المنتهية 5678").cardLast4)
    }

    // ---- security review: hostile text must never stall the parser
    private fun fast(body: String, title: String = "AlRajhiBank") {
        val t0 = System.nanoTime(); parse(title, body); detect(title, body)
        val ms = (System.nanoTime() - t0) / 1_000_000
        assertTrue("took ${ms}ms for ${body.take(30)}", ms < 1500)
    }
    private fun detect(title: String, body: String) = p.detectTemplate(TestTemplates.msg(title, body))

    @Test(timeout = 20_000) fun hostileSpacesAndSymbolsDoNotStallTheParser() {
        fast("AlRajhi SAR 5 ref" + " ".repeat(20_000) + "!")
        fast("SAR 5 المنتهية" + " ".repeat(5_000) + "x")
        fast("SAR 5 بطاقة" + " ".repeat(5_000) + "x")
        fast("SAR 5 " + "*".repeat(60_000))
        fast("SAR 5 " + ": ".repeat(5_000))
        fast("SAR 5 " + "المنتهية ".repeat(500))
        fast("SAR 5 " + "ref ".repeat(800) + "؟")
        fast("SAR 5 card" + "\u200e \u200f".repeat(5_000))
        fast("SAR 5 account" + ". ".repeat(5_000) + "x")
    }

    @Test fun moreOtpWordingsAreNeverFinancial() {
        for (b in listOf("رمز التأكيد 123456 لعملية شراء بمبلغ 50 ريال", "كود التحقق 4455 مبلغ 80 ريال", "الرمز السري 7788 للعملية بمبلغ 200 ريال",
            "رمز الأمان 1234 amount SAR 90", "Your confirmation code is 5566 for SAR 300", "Security code 8899 purchase SAR 70", "3D Secure code 1122 SAR 55", "PIN 4455 for purchase SAR 12"))
            assertFalse(b, parse("AlRajhiBank", b).isFinancial)
        // a merchant whose name merely contains "otp" is still a purchase
        assertTrue(parse("AlRajhiBank", "شراء\nعبر:1234;مدى\nبـSAR 45\nلـHOTPOT Cafe\n26/6/19 10:00").isFinancial)
    }

    @Test fun updatePathCannotHideDotSegmentsInPercentEncoding() {
        val base = "https://raw.githubusercontent.com/AliHasan122519/MASROOFI/ccr-7851ed75-m6r3a4/releases/"
        assertTrue(com.masroofi.app.update.UpdatePolicy.isAllowed(base + "a.apk"))
        assertFalse(com.masroofi.app.update.UpdatePolicy.isAllowed(base + "%2e%2e/%2e%2e/OtherRepo/x.apk"))
        assertFalse(com.masroofi.app.update.UpdatePolicy.isAllowed(base + ".%2E/x.apk"))
    }

    @Test fun pastedTemplatePatternsAreChecked() {
        com.masroofi.app.data.repo.RegexGuard.check("مبلغ[:\\s]*(\\d+)")
        assertThrows(IllegalArgumentException::class.java) { com.masroofi.app.data.repo.RegexGuard.check("(a|aa)+$") }
        assertThrows(IllegalArgumentException::class.java) { com.masroofi.app.data.repo.RegexGuard.check("x".repeat(500)) }
    }
}

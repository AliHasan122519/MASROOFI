package com.masroofi.app

import com.masroofi.app.TestTemplates.msg
import com.masroofi.app.domain.model.TxDirection
import com.masroofi.app.domain.model.TxKind
import com.masroofi.app.domain.parser.Issue
import com.masroofi.app.domain.parser.ParsedStatus
import org.junit.Assert.*
import org.junit.Test

/** NOTE: the message texts below are synthetic samples of common phrasings, not captured real bank messages. */
class NotificationParserTest {
    private val parser = TestTemplates.parser()

    @Test fun templatesLoadForAllBanks() {
        assertEquals(12, TestTemplates.load().size)
    }

    @Test fun posPurchaseArabic() {
        val p = parser.parse(msg("AlRajhiBank", "شراء عبر نقاط البيع\nمبلغ: SAR 75.00\nبطاقة: ***1234\nلدى: STARBUCKS\nبتاريخ 12/05/25 14:33\nالرصيد: 6,425.00 SAR"))
        assertEquals("alrajhi", p.bankCode)
        assertEquals(TxKind.POS_PURCHASE, p.kind)
        assertEquals(TxDirection.DEBIT, p.direction)
        assertEquals(7_500L, p.amountHalalas)
        assertEquals("1234", p.cardLast4)
        assertEquals("STARBUCKS", p.merchant)
        assertEquals(642_500L, p.balanceAfterHalalas)
        assertEquals(ParsedStatus.COMPLETED, p.status)
        assertTrue(p.hardIssues.isEmpty())
        assertNotNull(p.occurredAt)
    }

    @Test fun incomingTransferWithArabicDigits() {
        val p = parser.parse(msg("SNB", "حوالة واردة بمبلغ ١٬٥٠٠٫٠٠ ريال إلى حسابك ****٥٦٧٨ من: محمد احمد\nالرصيد: ٦٬٥٠٠٫٠٠ ريال"))
        assertEquals("snb", p.bankCode)
        assertEquals(TxKind.INCOMING_TRANSFER, p.kind)
        assertEquals(TxDirection.CREDIT, p.direction)
        assertEquals(150_000L, p.amountHalalas)
        assertEquals(650_000L, p.balanceAfterHalalas)
        assertEquals("5678", p.accountLast4 ?: p.cardLast4)
        assertEquals("محمد احمد", p.merchant)
    }

    @Test fun cashWithdrawal() {
        val p = parser.parse(msg("Riyad Bank", "سحب نقدي من الصراف الآلي بمبلغ 200.00 SAR بطاقة مدى *4321 الرصيد المتاح 6,225.00 SAR"))
        assertEquals(TxKind.CASH_WITHDRAWAL, p.kind)
        assertEquals(20_000L, p.amountHalalas)
        assertEquals(622_500L, p.balanceAfterHalalas)
        assertEquals("4321", p.cardLast4)
    }

    @Test fun refund() {
        val p = parser.parse(msg("Alinma", "استرداد مبلغ 50.00 ريال الى بطاقتك *1234 من AMAZON"))
        assertEquals(TxKind.REFUND, p.kind)
        assertEquals(TxDirection.CREDIT, p.direction)
        assertEquals(5_000L, p.amountHalalas)
    }

    @Test fun purchaseCancel() {
        val p = parser.parse(msg("Alinma", "تم إلغاء عملية شراء بمبلغ 75.00 SAR لدى STARBUCKS بطاقة *1234"))
        assertEquals(TxKind.PURCHASE_CANCEL, p.kind)
        assertEquals(TxDirection.CREDIT, p.direction)
    }

    @Test fun creditLimitAndBalanceAreNotTheAmount() {
        val p = parser.parse(msg("BSF", "عملية شراء إنترنت بمبلغ 150.00 SAR من NOON بطاقة ائتمانية *9876 الحد الائتماني: 20,000.00 الرصيد المتاح: 18,200.00"))
        assertEquals(TxKind.ONLINE_PURCHASE, p.kind)
        assertEquals(15_000L, p.amountHalalas)
        assertEquals(1_820_000L, p.balanceAfterHalalas)
    }

    @Test fun otpIsNeverFinancial() {
        val p = parser.parse(msg("AlRajhiBank", "رمز التحقق 482913 لا تشاركه مع أحد"))
        assertFalse(p.isFinancial)
    }

    @Test fun marketingWithoutMoneyIgnored() {
        assertFalse(parser.parse(msg("Alinma", "عرض خاص لعملائنا الكرام، زوروا الفرع")).isFinancial)
    }

    @Test fun pendingTransactionIsPending() {
        val p = parser.parse(msg("SAB", "تم حجز مبلغ 300.00 SAR لدى HOTEL ABC عملية معلقة بطاقة *1111"))
        assertEquals(ParsedStatus.PENDING, p.status)
    }

    @Test fun declinedTransaction() {
        val p = parser.parse(msg("ANB", "عملية شراء مرفوضة بمبلغ 500.00 SAR لدى STORE X بطاقة *2222"))
        assertEquals(ParsedStatus.REJECTED, p.status)
    }

    @Test fun foreignCurrencyFlagged() {
        val p = parser.parse(msg("BSF", "International purchase USD 25.00 at NETFLIX card *3333"))
        assertEquals(TxKind.INTERNATIONAL_PURCHASE, p.kind)
        assertTrue(Issue.FOREIGN_CURRENCY in p.issues)
        assertEquals("USD", p.currency)
    }

    @Test fun foreignPurchaseWithSarEquivalentUsesSar() {
        val p = parser.parse(msg("BSF", "شراء دولي بمبلغ USD 25.00 (SAR 93.75) لدى NETFLIX بطاقة *3333"))
        assertEquals(9_375L, p.amountHalalas)
        assertEquals("SAR", p.currency)
        assertFalse(Issue.FOREIGN_CURRENCY in p.issues)
    }

    @Test fun twoDifferentAmountsAreAmbiguous() {
        val p = parser.parse(msg("GIB", "عملية بمبلغ 100.00 SAR ومبلغ 200.00 SAR"))
        assertTrue(Issue.AMOUNT_AMBIGUOUS in p.issues || p.hardIssues.isNotEmpty())
        assertNull(p.amountHalalas)
    }

    @Test fun referenceExtractedAndNotAmount() {
        val p = parser.parse(msg("AlRajhiBank", "حوالة صادرة 1,000.00 SAR إلى: خالد رقم المرجع: 7788991234 الرصيد 3,000.00 SAR"))
        assertEquals(TxKind.OUTGOING_TRANSFER, p.kind)
        assertEquals(100_000L, p.amountHalalas)
        assertEquals("7788991234", p.reference)
        assertEquals(300_000L, p.balanceAfterHalalas)
    }

    @Test fun cardTailDigitsAreNeverTheAmount() {
        val p = parser.parse(msg("SNB", "Purchase SAR 40.00 at PANDA card ending 4455"))
        assertEquals(4_000L, p.amountHalalas)
        assertEquals("4455", p.cardLast4)
        assertEquals(TxKind.POS_PURCHASE, p.kind)
    }

    @Test fun dateParsingDayFirstAndIso() {
        val a = parser.parse(msg("SNB", "Purchase SAR 40.00 at PANDA card *4455 on 2025-05-12 14:33"))
        val b = parser.parse(msg("SNB", "Purchase SAR 40.00 at PANDA card *4455 on 12/05/2025 14:33"))
        assertNotNull(a.occurredAt); assertEquals(a.occurredAt, b.occurredAt)
    }

    @Test fun unknownBankStillParsesButFlags() {
        val p = parser.parse(msg("XYZ", "Purchase SAR 40.00 at PANDA card *4455", pkg = "unknown.pkg"))
        assertTrue(Issue.BANK_UNKNOWN in p.issues)
        assertEquals(4_000L, p.amountHalalas)
    }

    @Test fun feeKind() {
        val p = parser.parse(msg("Alinma", "تم خصم رسوم بنكية بمبلغ 11.50 ريال من حسابك *1234"))
        assertEquals(TxKind.FEE, p.kind)
        assertEquals(1_150L, p.amountHalalas)
    }

    @Test fun reversalNeedsOriginal() {
        val p = parser.parse(msg("Alinma", "عملية عكسية لمبلغ 75.00 SAR بطاقة *1234 رقم المرجع 556677"))
        assertEquals(TxKind.REVERSAL, p.kind)
        assertTrue(Issue.REVERSAL_NEEDS_ORIGINAL in p.issues)
    }

    @Test fun salaryDeposit() {
        val p = parser.parse(msg("Riyad Bank", "تم إيداع الراتب بمبلغ 12,000.00 ريال في حسابك ****1357"))
        assertEquals(TxKind.SALARY, p.kind)
        assertEquals(1_200_000L, p.amountHalalas)
    }
}

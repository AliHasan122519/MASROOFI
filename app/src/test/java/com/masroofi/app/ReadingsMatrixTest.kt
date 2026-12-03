package com.masroofi.app

import com.masroofi.app.domain.model.TxKind
import com.masroofi.app.domain.model.TxKind.*
import org.junit.Assert.fail
import org.junit.Test

/** Every common way a Saudi bank says: money in / purchase / deduction / withdrawal — amount, direction, tail and merchant must be right. */
class ReadingsMatrixTest {
    private data class C(val title: String, val body: String, val kind: TxKind, val halalas: Long, val tail: String? = null, val merchant: String? = null)

    private val cases = listOf(
        // ---- purchases
        C("AlRajhiBank", "شراء\nعبر:1234;مدى\nبـSAR 45.50\nلـPanda\n26/6/19 10:00", POS_PURCHASE, 4550, "1234", "Panda"),
        C("AlRajhiBank", "شراء انترنت\nعبر:1234;مدى-ابل باي\nبـSAR 1,250.75\nلـamazon.sa\n26/6/19 10:00", ONLINE_PURCHASE, 125075, "1234", "amazon.sa"),
        C("SNB", "عملية شراء بمبلغ 87.00 ريال لدى جرير ببطاقة مدى 5678 الرصيد 2,310.55 ريال", POS_PURCHASE, 8700, "5678", "جرير"),
        C("RiyadBank", "شراء بمبلغ 23.00 SAR لدى STARBUCKS بطاقة 4321 الرصيد 900.00 SAR", POS_PURCHASE, 2300, "4321", "STARBUCKS"),
        C("Alinma", "Purchase\nAmount: SAR 25.00\nCard: 1357\nAt: NAMSHI\nBalance: SAR 400.00", POS_PURCHASE, 2500, "1357", "NAMSHI"),
        C("SAB", "تم خصم 150.00 SAR من بطاقتك المنتهية بـ 2468 لدى PANDA HYPERMARKET", POS_PURCHASE, 15000, "2468", "PANDA HYPERMARKET"),
        C("BSF", "شراء نقاط بيع\nبمبلغ 99 ر.س\nمن: HUNGERSTATION\nبطاقة *9753", POS_PURCHASE, 9900, "9753", "HUNGERSTATION"),
        C("ANB", "Purchase of SAR 310.40 at SAUDI ELECTRICITY card ending 8642", POS_PURCHASE, 31040, "8642", "SAUDI ELECTRICITY"),
        // ---- withdrawals
        C("AlRajhiBank", "سحب:صراف آلي\nبطاقة:1234;مدى\nمبلغ:SAR 500\nمكان السحب:RIYADH\n26/6/19 19:00", CASH_WITHDRAWAL, 50000, "1234"),
        C("SNB", "سحب نقدي بمبلغ 300.00 ريال من الصراف الآلي ببطاقة مدى 5678", CASH_WITHDRAWAL, 30000, "5678"),
        C("RiyadBank", "ATM Cash Withdrawal of SAR 1,000.00 card 4321", CASH_WITHDRAWAL, 100000, "4321"),
        // ---- money in
        C("AlRajhiBank", "حوالة محلية واردة\nمبلغ:SAR 8000\nالى:1234\nمن:ACME CORP\n26/6/19 20:00", INCOMING_TRANSFER, 800000, "1234", "ACME CORP"),
        C("AlRajhiBank", "حوالة داخلية واردة\nبـSAR 1170\nلـ1234\nمن:Ahmad\n26/3/1 09:00", INCOMING_TRANSFER, 117000, "1234"),
        C("SNB", "تم إيداع مبلغ 5,000.00 ريال في حسابك رقم 5678 حوالة واردة من محمد", INCOMING_TRANSFER, 500000, "5678"),
        C("Alinma", "Incoming transfer\nAmount: SAR 2,500.00\nTo account: 1357\nFrom: SALEH", INCOMING_TRANSFER, 250000, "1357"),
        C("RiyadBank", "إيداع راتب بمبلغ 12,000.00 SAR في حسابك 4321", SALARY, 1200000, "4321"),
        C("BSF", "ايداع نقدي بمبلغ 700 ريال حسابك 9753", CASH_DEPOSIT, 70000, "9753"),
        C("SNB", "استرداد مبلغ 87.00 ريال إلى بطاقتك 5678 من جرير", REFUND, 8700, "5678"),
        // ---- transfers out
        C("AlRajhiBank", "حوالة محلية صادرة\nمصرف:ANB\nمن:1234\nمبلغ:SAR 100\nالى:BARQ\nالرسوم:SAR 0.58\n26/3/3 22:44", OUTGOING_TRANSFER, 10000, "1234"),
        C("SNB", "تم تحويل مبلغ 400.00 ريال من حسابك 5678 الى سلطان", OUTGOING_TRANSFER, 40000, "5678"),
        // ---- number styles
        C("SNB", "عملية شراء بمبلغ ٤٥٫٥٠ ريال لدى جرير ببطاقة مدى ٥٦٧٨", POS_PURCHASE, 4550, "5678", "جرير"),
        C("SNB", "شراء بمبلغ SAR1,234.50 لدى IKEA بطاقة 5678", POS_PURCHASE, 123450, "5678", "IKEA"),
        C("RiyadBank", "شراء بمبلغ ر.س 45 لدى النهدي بطاقة 4321", POS_PURCHASE, 4500, "4321", "النهدي"),
        C("Alinma", "Purchase SAR 7.5 at KFC card 1357", POS_PURCHASE, 750, "1357", "KFC"),
        C("SNB", "حوالة واردة 2,000 ريال إلى حسابك 5678 من خالد", INCOMING_TRANSFER, 200000, "5678"),
        // ---- deductions
        C("AlRajhiBank", "خصم: قسط تمويل\nالقسط: 2304.58 SAR\nمن: 1234\nالمبلغ المتبقي: SAR 13827.48", BILL_PAYMENT, 230458, "1234"),
        C("SNB", "تم خصم مبلغ 35.00 ريال من حسابك 5678 رسوم خدمة", FEE, 3500, "5678"),
        C("RiyadBank", "خصم 60.00 SAR من حسابك 4321 اشتراك", DEBIT_OTHER, 6000, "4321"),
        C("Alinma", "Debit of SAR 15.00 from account 1357", DEBIT_OTHER, 1500, "1357"),
        C("SAB", "سداد فاتورة سداد 340.00 ريال من بطاقة 2468 شركة الكهرباء", BILL_PAYMENT, 34000, "2468")
    )

    @Test fun matrix() {
        val p = TestTemplates.parser()
        val bad = StringBuilder()
        for (c in cases) {
            val r = p.parse(TestTemplates.msg(c.title, c.body))
            val tailGot = r.cardLast4 ?: r.accountLast4
            val problems = buildList {
                if (r.kind != c.kind) add("kind ${r.kind}≠${c.kind}")
                if (r.amountHalalas != c.halalas) add("amount ${r.amountHalalas}≠${c.halalas}")
                if (c.tail != null && tailGot != c.tail) add("tail $tailGot≠${c.tail}")
                if (c.merchant != null && r.merchant?.contains(c.merchant, true) != true) add("merchant ${r.merchant}≠${c.merchant}")
            }
            if (problems.isNotEmpty()) bad.appendLine("${c.title}: ${c.body.replace("\n", " | ").take(80)}  => ${problems.joinToString("; ")}")
        }
        if (bad.isNotEmpty()) fail("misread ${bad.lines().count { it.isNotBlank() }} of ${cases.size}:\n$bad")
    }
}

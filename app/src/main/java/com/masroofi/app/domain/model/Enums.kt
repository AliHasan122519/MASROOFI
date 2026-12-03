package com.masroofi.app.domain.model

/** What the bank said happened (immutable fact about a transaction). */
enum class TxKind(val arabic: String, val direction: TxDirection?) {
    INCOMING_TRANSFER("حوالة واردة", TxDirection.CREDIT),
    OUTGOING_TRANSFER("حوالة صادرة", TxDirection.DEBIT),
    SALARY("راتب", TxDirection.CREDIT),
    CASH_DEPOSIT("إيداع نقدي", TxDirection.CREDIT),
    CASH_WITHDRAWAL("سحب نقدي", TxDirection.DEBIT),
    POS_PURCHASE("شراء (نقاط بيع)", TxDirection.DEBIT),
    ONLINE_PURCHASE("شراء إلكتروني", TxDirection.DEBIT),
    INTERNATIONAL_PURCHASE("شراء دولي", TxDirection.DEBIT),
    BILL_PAYMENT("سداد فاتورة", TxDirection.DEBIT),
    REFUND("استرداد مبلغ", TxDirection.CREDIT),
    PURCHASE_CANCEL("إلغاء عملية شراء", TxDirection.CREDIT),
    FEE("رسوم بنكية", TxDirection.DEBIT),
    OWN_TRANSFER_OUT("تحويل بين حساباتي (صادر)", TxDirection.DEBIT),
    OWN_TRANSFER_IN("تحويل بين حساباتي (وارد)", TxDirection.CREDIT),
    REVERSAL("عملية عكسية/تصحيحية", null),
    BALANCE_ADJUSTMENT("تسوية رصيد", null),
    MANUAL_INCOME("دخل مسجّل يدوياً", TxDirection.CREDIT),
    MANUAL_EXPENSE("مصروف مسجّل يدوياً", TxDirection.DEBIT),
    DEBIT_OTHER("خصم من الحساب", TxDirection.DEBIT),
    CREDIT_OTHER("إضافة للحساب", TxDirection.CREDIT);
}

enum class TxDirection(val sign: Int) { CREDIT(1), DEBIT(-1) }

/** Whether the transaction affects the balance. Only POSTED does. */
enum class TxStatus(val arabic: String) {
    POSTED("مكتملة"),
    PENDING("معلقة"),
    REJECTED("مرفوضة")
}

/** How reports treat the transaction (separate from [TxKind] so linking transfers never rewrites bank facts). */
enum class Treatment(val arabic: String) {
    EXPENSE("مصروف"),
    INCOME("دخل"),
    TRANSFER("تحويل داخلي"),
    REFUND("استرداد"),
    NEUTRAL("تسوية")
}

enum class TxSource(val arabic: String) {
    MANUAL("يدوي"),
    NOTIFICATION("إشعار بنكي"),
    TRANSFER("تحويل داخلي"),
    RECONCILIATION("مطابقة رصيد"),
    IMPORT("استيراد")
}

enum class AccountType(val arabic: String) {
    CURRENT("حساب جاري"),
    SAVINGS("حساب ادخار"),
    DEBIT_CARD("بطاقة مدى/خصم"),
    CREDIT_CARD("بطاقة ائتمانية"),
    PREPAID("بطاقة مسبقة الدفع"),
    WALLET("محفظة رقمية"),
    CASH("نقد")
}

enum class CaptureStatus(val arabic: String) {
    RECEIVED("مستلم"),
    CONFIRMED("مؤكدة"),
    NEEDS_REVIEW("تحتاج مراجعة"),
    UNCLEAR("غير واضحة"),
    DUPLICATE("مكررة"),
    PENDING_HOLD("معلقة"),
    REJECTED("مرفوضة"),
    DISMISSED("تم تجاهلها")
}

enum class IncomeKind(val arabic: String, val isRealIncome: Boolean) {
    SALARY("الراتب الشهري", true),
    BONUS("مكافأة", true),
    EXTRA("دخل إضافي", true),
    FREELANCE("عمل حر", true),
    GIFT("هدية نقدية", true),
    TRANSFER_IN("حوالة واردة", true),
    REFUND("مبلغ مسترد", false),
    OTHER("مصدر آخر", true)
}

enum class BudgetPeriod(val arabic: String) { WEEKLY("أسبوعية"), MONTHLY("شهرية"), YEARLY("سنوية") }
enum class Recurrence(val arabic: String) { NONE("مرة واحدة"), MONTHLY("شهرياً"), YEARLY("سنوياً") }
enum class BillKind(val arabic: String) {
    RENT("الإيجار"), ELECTRICITY("الكهرباء"), WATER("الماء"), INTERNET("الإنترنت"), PHONE("الهاتف"),
    INSTALLMENT("الأقساط"), SUBSCRIPTION("الاشتراكات"), OTHER("التزام آخر")
}
enum class NotificationType { NEW_TRANSACTION, INCOMING, DEBIT, LOW_BALANCE, BUDGET_70, BUDGET_90, BUDGET_100, BILL_DUE, GOAL_ACHIEVED, NEEDS_REVIEW, RECONCILIATION_DIFF, SYSTEM }
enum class ReconcileResolution { OPEN, ADJUSTED, DISMISSED, EXPLAINED }

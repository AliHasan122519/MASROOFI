package com.masroofi.app.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.graphics.vector.ImageVector
import com.masroofi.app.domain.model.TxKind

data class BankInfo(val code: String, val name: String, val colorArgb: Long)

object Banks {
    val list = listOf(
        BankInfo("alrajhi", "مصرف الراجحي", 0xFF0A4D8C),
        BankInfo("snb", "البنك الأهلي السعودي", 0xFF0B6E4F),
        BankInfo("alinma", "مصرف الإنماء", 0xFF7A4B1E),
        BankInfo("riyad", "بنك الرياض", 0xFF1B3A6B),
        BankInfo("urpay", "يور باي (urpay)", 0xFF00897B),
        BankInfo("stcbank", "stc bank", 0xFF5E35B1),
        BankInfo("albilad", "بنك البلاد", 0xFF2E7D32),
        BankInfo("bsf", "البنك السعودي الفرنسي", 0xFF00796B),
        BankInfo("sab", "البنك السعودي الأول", 0xFFB71C1C),
        BankInfo("aljazira", "بنك الجزيرة", 0xFFE65100),
        BankInfo("anb", "البنك العربي الوطني", 0xFF283593),
        BankInfo("gib", "بنك الخليج الدولي", 0xFF4A148C),
        BankInfo("saib", "البنك السعودي للاستثمار", 0xFF006064),
        BankInfo("other", "بنك/جهة أخرى", 0xFF455A64),
        BankInfo("cash", "نقد", 0xFF6D4C41)
    )
    fun byCode(code: String) = list.firstOrNull { it.code == code }
}

fun iconFor(key: String): ImageVector = when (key) {
    "restaurant" -> Icons.Rounded.Restaurant
    "coffee" -> Icons.Rounded.LocalCafe
    "shopping" -> Icons.Rounded.ShoppingBag
    "grocery" -> Icons.Rounded.ShoppingCart
    "fuel" -> Icons.Rounded.LocalGasStation
    "transport" -> Icons.Rounded.DirectionsCar
    "bill" -> Icons.Rounded.ReceiptLong
    "health" -> Icons.Rounded.LocalHospital
    "school" -> Icons.Rounded.School
    "entertainment" -> Icons.Rounded.Movie
    "flight" -> Icons.Rounded.Flight
    "subscriptions" -> Icons.Rounded.Subscriptions
    "clothes" -> Icons.Rounded.Checkroom
    "home" -> Icons.Rounded.Home
    "flag" -> Icons.Rounded.Flag
    "care" -> Icons.Rounded.Spa
    "fee" -> Icons.Rounded.AccountBalance
    "cash" -> Icons.Rounded.Payments
    else -> Icons.Rounded.Category
}

fun iconForKind(kind: TxKind): ImageVector = when (kind) {
    TxKind.INCOMING_TRANSFER, TxKind.OWN_TRANSFER_IN -> Icons.Rounded.CallReceived
    TxKind.OUTGOING_TRANSFER, TxKind.OWN_TRANSFER_OUT -> Icons.Rounded.CallMade
    TxKind.SALARY, TxKind.MANUAL_INCOME -> Icons.Rounded.Payments
    TxKind.CASH_DEPOSIT -> Icons.Rounded.SavedSearch
    TxKind.CASH_WITHDRAWAL -> Icons.Rounded.Atm
    TxKind.POS_PURCHASE, TxKind.MANUAL_EXPENSE -> Icons.Rounded.CreditCard
    TxKind.ONLINE_PURCHASE -> Icons.Rounded.Language
    TxKind.INTERNATIONAL_PURCHASE -> Icons.Rounded.Public
    TxKind.BILL_PAYMENT -> Icons.Rounded.ReceiptLong
    TxKind.REFUND, TxKind.PURCHASE_CANCEL -> Icons.Rounded.Undo
    TxKind.FEE -> Icons.Rounded.Percent
    TxKind.DEBIT_OTHER -> Icons.Rounded.CallMade
    TxKind.CREDIT_OTHER -> Icons.Rounded.CallReceived
    TxKind.REVERSAL -> Icons.Rounded.History
    TxKind.BALANCE_ADJUSTMENT -> Icons.Rounded.Balance
}

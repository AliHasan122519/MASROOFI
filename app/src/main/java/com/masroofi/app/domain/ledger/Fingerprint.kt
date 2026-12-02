package com.masroofi.app.domain.ledger

import com.masroofi.app.core.ArabicText
import com.masroofi.app.domain.model.TxDirection

/**
 * Transaction identity used for duplicate prevention. Amount alone is never enough: two identical coffee purchases are
 * legitimate. Identity is (bank + reference + direction) when a reference exists, otherwise a composite of
 * bank, account, direction, amount, merchant and the minute of occurrence.
 */
object Fingerprint {
    fun byReference(bankCode: String, reference: String, direction: TxDirection): String =
        ArabicText.sha256("REF|$bankCode|${reference.trim().uppercase()}|${direction.name}")

    fun byFields(
        bankCode: String?, accountId: Long, direction: TxDirection, amount: Long, merchant: String?, occurredAtMillis: Long, bucketMillis: Long
    ): String = ArabicText.sha256(
        "FP|${bankCode ?: "-"}|$accountId|${direction.name}|$amount|${ArabicText.normalizeMerchant(merchant)}|${occurredAtMillis / bucketMillis}"
    )

    const val MINUTE = 60_000L
    /** Used when the notification text itself carries no timestamp. */
    const val COARSE_BUCKET = 120_000L

    fun unique(prefix: String, seed: String): String = ArabicText.sha256("$prefix|$seed|${java.util.UUID.randomUUID()}")
}

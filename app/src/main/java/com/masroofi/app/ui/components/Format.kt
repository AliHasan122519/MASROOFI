package com.masroofi.app.ui.components

import androidx.compose.runtime.compositionLocalOf
import com.masroofi.app.core.Money
import com.masroofi.app.core.Periods
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

val LocalHideBalances = compositionLocalOf { false }
/** Accounts whose starting balance is still unknown (it is filled in by the first bank-reported balance). */
val LocalPendingBaselines = compositionLocalOf<Set<Long>> { emptySet() }

private val ar: Locale = Locale.forLanguageTag("ar-SA-u-nu-latn-ca-gregory")
private val fDate = DateTimeFormatter.ofPattern("d MMMM yyyy", ar).withZone(Periods.ZONE)
private val fShort = DateTimeFormatter.ofPattern("d MMM", ar).withZone(Periods.ZONE)
private val fTime = DateTimeFormatter.ofPattern("hh:mm a", ar).withZone(Periods.ZONE)
private val fMonth = DateTimeFormatter.ofPattern("MMMM yyyy", ar).withZone(Periods.ZONE)

fun Long.sar(): String = Money.formatSar(this)
/** Text for an amount input field (no currency, no trailing zeros). */
fun Long.inputText(): String = if (this <= 0) "" else Money.toBigDecimal(this).stripTrailingZeros().toPlainString()
fun Long.dateText(): String = fDate.format(Instant.ofEpochMilli(this))
fun Long.shortDate(): String = fShort.format(Instant.ofEpochMilli(this))
fun Long.timeText(): String = fTime.format(Instant.ofEpochMilli(this))
fun Long.monthText(): String = fMonth.format(Instant.ofEpochMilli(this))
fun Long.dateTimeText(): String = dateText() + " • " + timeText()
fun Long.dayLabel(now: Long): String {
    val d = Periods.today(this); val t = Periods.today(now)
    return when {
        d == t -> "اليوم"
        d == t.minusDays(1) -> "أمس"
        else -> dateText()
    }
}

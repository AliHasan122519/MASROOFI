package com.masroofi.app.core

import com.masroofi.app.domain.model.BudgetPeriod
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** All reporting windows are computed in Saudi time (UTC+3, no DST). */
object Periods {
    val ZONE: ZoneId = ZoneId.of("Asia/Riyadh")

    data class Range(val from: Long, val to: Long, val key: String) {
        operator fun contains(t: Long) = t in from..to
    }

    fun today(now: Long): LocalDate = Instant.ofEpochMilli(now).atZone(ZONE).toLocalDate()
    fun startOfDay(d: LocalDate): Long = d.atStartOfDay(ZONE).toInstant().toEpochMilli()
    fun endOfDay(d: LocalDate): Long = d.plusDays(1).atStartOfDay(ZONE).toInstant().toEpochMilli() - 1

    fun day(now: Long): Range { val d = today(now); return Range(startOfDay(d), endOfDay(d), "D-$d") }

    /** Saudi week starts on Sunday. */
    fun week(now: Long): Range {
        val d = today(now)
        val start = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
        return Range(startOfDay(start), endOfDay(start.plusDays(6)), "W-$start")
    }

    fun month(now: Long): Range {
        val d = today(now).withDayOfMonth(1)
        return Range(startOfDay(d), endOfDay(d.plusMonths(1).minusDays(1)), "M-${d.year}-${d.monthValue}")
    }

    fun monthOffset(now: Long, offset: Int): Range {
        val d = today(now).withDayOfMonth(1).plusMonths(offset.toLong())
        return Range(startOfDay(d), endOfDay(d.plusMonths(1).minusDays(1)), "M-${d.year}-${d.monthValue}")
    }

    fun year(now: Long): Range {
        val d = today(now).withDayOfYear(1)
        return Range(startOfDay(d), endOfDay(d.plusYears(1).minusDays(1)), "Y-${d.year}")
    }

    fun of(period: BudgetPeriod, now: Long): Range = when (period) {
        BudgetPeriod.WEEKLY -> week(now)
        BudgetPeriod.MONTHLY -> month(now)
        BudgetPeriod.YEARLY -> year(now)
    }

    fun daysInRange(r: Range): Int = ((r.to - r.from) / 86_400_000L).toInt() + 1
}

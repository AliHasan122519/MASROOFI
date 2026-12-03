package com.masroofi.app.domain.budget

/**
 * Pure (no Android, no database) monthly spending plan.
 *
 * Money the person has each month (salary / allowance placed on the card) is split into
 *   savings share  +  a limit per category,
 * so every category shows "remaining X of Y". Nothing is guessed about the person: the inputs are the amount they entered
 * (or income the app actually saw), the real balance, and what was really spent.
 *
 * Splitting rule (documented, deterministic):
 *  - [savingPct] of the pool is kept aside (default 20%) — the rest is spendable.
 *  - Categories the user fixed by hand keep exactly that limit.
 *  - The remaining spendable money is shared by weight: 50% a sensible default weight per category and, once at least one
 *    earlier month of real spending exists, 50% the person's own past share. Everyday-life categories (restaurants, cafés,
 *    entertainment) never drop below 60% of their default share, so the plan saves without depriving.
 */
object BudgetPlanner {
    /** Default share of spendable money (relative weights). Unknown / user-made categories get [DEFAULT_OTHER_WEIGHT]. */
    val DEFAULT_WEIGHTS: Map<String, Int> = mapOf(
        "البقالة" to 18, "الفواتير" to 14, "المطاعم" to 10, "التسوق" to 8, "الوقود" to 8, "المنزل" to 6, "الترفيه" to 6,
        "المواصلات" to 5, "الصحة" to 5, "المقاهي" to 5, "التعليم" to 4, "الملابس" to 4, "السفر" to 4,
        "الاشتراكات" to 3, "سحب نقدي" to 3, "العناية الشخصية" to 2, "رسوم بنكية" to 1, "أخرى" to 4
    )
    const val DEFAULT_OTHER_WEIGHT = 3
    /** Categories that are protected from being squeezed by past behaviour. */
    val COMFORT: Set<String> = setOf("المطاعم", "المقاهي", "الترفيه")
    const val DEFAULT_SAVING_PCT = 20
    const val MAX_SAVING_PCT = 60

    data class Cat(val id: Long, val name: String)

    data class Input(
        /** all money available this month (halalas) */
        val pool: Long,
        val savingPct: Int = DEFAULT_SAVING_PCT,
        val categories: List<Cat>,
        /** limits the user fixed by hand */
        val overrides: Map<Long, Long> = emptyMap(),
        /** net spending this month per category (expenses minus refunds) */
        val spentByCategory: Map<Long, Long> = emptyMap(),
        /** net spending this month in total (including purchases with no category) */
        val spentTotal: Long = 0,
        /** past months' spending per category, used to personalise the split; empty = no history yet */
        val history: Map<Long, Long> = emptyMap(),
        /** real money on the cards right now (null = unknown) */
        val balance: Long? = null,
        /** days left in the month including today (>=1) */
        val daysLeft: Int = 1
    )

    data class Line(
        val categoryId: Long, val name: String, val limit: Long, val spent: Long, val overridden: Boolean
    ) {
        val remaining get() = limit - spent
        val over get() = spent > limit
        /** 0..n (can exceed 100); 100 when there is spending but no limit */
        val pct get() = if (limit > 0) (spent * 100 / limit).toInt() else if (spent > 0) 100 else 0
    }

    data class Plan(
        val pool: Long, val savingPct: Int, val savings: Long, val spendable: Long, val spentTotal: Long,
        /** what is left of the monthly plan (can be negative) */
        val remaining: Long,
        /** what can really be spent now: the plan's remainder, capped by the money actually on the cards */
        val available: Long, val balanceLimited: Boolean,
        val dailyAllowance: Long, val lines: List<Line>, val personalised: Boolean,
        /** the pool is the app's estimate of the monthly income from past months (the person entered none) */
        val estimated: Boolean = false,
        /** real money on the cards (null = unknown), for the one-page view */
        val balance: Long? = null
    ) {
        val pct get() = if (spendable > 0) (spentTotal * 100 / spendable).toInt() else if (spentTotal > 0) 100 else 0
    }

    fun clampSaving(p: Int) = p.coerceIn(0, MAX_SAVING_PCT)

    fun plan(i: Input): Plan? {
        if (i.pool <= 0) return null
        val saving = clampSaving(i.savingPct)
        val savings = i.pool * saving / 100
        val spendable = i.pool - savings

        val cats = i.categories
        val fixed = cats.filter { it.id in i.overrides }.associate { it.id to i.overrides.getValue(it.id).coerceAtLeast(0) }
        val free = (spendable - fixed.values.sum()).coerceAtLeast(0)
        val flexible = cats.filter { it.id !in fixed }

        val defaultW = flexible.associate { it.id to (DEFAULT_WEIGHTS[it.name] ?: DEFAULT_OTHER_WEIGHT).toDouble() }
        val defSum = defaultW.values.sum().coerceAtLeast(1.0)
        val histTotal = flexible.sumOf { (i.history[it.id] ?: 0L).coerceAtLeast(0) }.toDouble()
        val personalised = histTotal > 0
        val weights = flexible.associate { c ->
            val d = defaultW.getValue(c.id) / defSum
            var w = if (personalised) 0.5 * d + 0.5 * ((i.history[c.id] ?: 0L).coerceAtLeast(0) / histTotal) else d
            if (c.name in COMFORT) w = maxOf(w, 0.6 * d)
            c.id to w
        }
        val wSum = weights.values.sum().coerceAtLeast(1e-9)

        // whole riyals only (readable), the few leftover riyals go to the biggest category
        val unit = 100L
        val limits = flexible.associate { c -> c.id to ((free * weights.getValue(c.id) / wSum).toLong() / unit * unit) }.toMutableMap()
        val leftover = free - limits.values.sum()
        flexible.maxByOrNull { weights.getValue(it.id) }?.let { limits[it.id] = limits.getValue(it.id) + leftover }

        val lines = cats.map { c ->
            val ov = c.id in fixed
            Line(c.id, c.name, if (ov) fixed.getValue(c.id) else limits[c.id] ?: 0L, (i.spentByCategory[c.id] ?: 0L).coerceAtLeast(0), ov)
        }.sortedWith(compareByDescending<Line> { it.spent > 0 }.thenByDescending { if (it.spent > 0) it.spent else it.limit })

        val remaining = spendable - i.spentTotal
        val bal = i.balance?.coerceAtLeast(0)
        val limited = bal != null && bal < remaining
        val available = if (bal != null) minOf(remaining, bal) else remaining
        val daily = available.coerceAtLeast(0) / i.daysLeft.coerceAtLeast(1)
        return Plan(i.pool, saving, savings, spendable, i.spentTotal, remaining, available, limited, daily, lines, personalised)
    }
}

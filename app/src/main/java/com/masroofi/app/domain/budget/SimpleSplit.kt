package com.masroofi.app.domain.budget

/**
 * The one-page view: the many detailed categories are folded into a handful of plain words, and what is left after them is savings.
 * Pure (no Android): the amounts come from [BudgetPlanner.Plan].
 */
object SimpleSplit {
    /** shown name -> detailed categories folded into it. Anything not listed falls under [OTHER]. */
    val GROUPS: List<Pair<String, Set<String>>> = listOf(
        "المطاعم" to setOf("المطاعم", "المقاهي"),
        "المقاضي" to setOf("البقالة"),
        "الأغراض" to setOf("التسوق", "الملابس", "المنزل", "العناية الشخصية"),
        "الفواتير" to setOf("الفواتير", "الاشتراكات"),
        "المواصلات" to setOf("الوقود", "المواصلات")
    )
    const val OTHER = "أخرى"
    const val SAVINGS = "الادخار"

    data class Row(val name: String, val limit: Long, val spent: Long) {
        val remaining get() = limit - spent
        val over get() = spent > limit
        val pct get() = if (limit > 0) (spent * 100 / limit).toInt() else if (spent > 0) 100 else 0
    }

    data class View(val rows: List<Row>, val savings: Long, val savingPct: Int)

    fun build(plan: BudgetPlanner.Plan): View {
        val byGroup = LinkedHashMap<String, LongArray>()
        (GROUPS.map { it.first } + OTHER).forEach { byGroup[it] = longArrayOf(0, 0) }
        for (l in plan.lines) {
            val g = GROUPS.firstOrNull { l.name in it.second }?.first ?: OTHER
            byGroup.getValue(g)[0] += l.limit; byGroup.getValue(g)[1] += l.spent
        }
        val rows = byGroup.map { (n, a) -> Row(n, a[0], a[1]) }
        return View(rows, plan.savings, plan.savingPct)
    }
}

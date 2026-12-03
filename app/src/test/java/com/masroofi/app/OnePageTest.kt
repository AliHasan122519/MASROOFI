package com.masroofi.app

import com.masroofi.app.domain.budget.BudgetPlanner
import com.masroofi.app.domain.budget.SimpleSplit
import com.masroofi.app.domain.parser.BankAppMatcher
import com.masroofi.app.domain.parser.BankTemplateDef
import org.junit.Assert.*
import org.junit.Test

class OnePageTest {
    private val cats = listOf("المطاعم", "المقاهي", "البقالة", "التسوق", "الملابس", "الفواتير", "الوقود", "المواصلات", "الترفيه", "الصحة", "أخرى").mapIndexed { i, n -> BudgetPlanner.Cat(i + 1L, n) }

    private fun plan(pool: Long, spent: Map<String, Long> = emptyMap()) = BudgetPlanner.plan(BudgetPlanner.Input(
        pool = pool, categories = cats, spentByCategory = spent.mapKeys { e -> cats.first { it.name == e.key }.id }, spentTotal = spent.values.sum()))!!

    @Test fun fiftyRiyalsAreSplitIntoPlainHeadingsAndTheRestIsSaved() {
        val p = plan(5_000)                                   // 50 SAR
        val v = SimpleSplit.build(p)
        assertEquals(listOf("المطاعم", "المقاضي", "الأغراض", "الفواتير", "المواصلات", "أخرى"), v.rows.map { it.name })
        assertEquals("every halala is accounted for", 5_000L, v.rows.sumOf { it.limit } + v.savings)
        assertEquals(1_000L, v.savings)                       // the default 20% is kept aside
        assertTrue(v.rows.all { it.limit >= 0 })
    }

    @Test fun detailedCategoriesFoldIntoTheirHeading() {
        val v = SimpleSplit.build(plan(100_000, mapOf("المطاعم" to 3_000L, "المقاهي" to 1_500L, "الوقود" to 2_000L, "الترفيه" to 700L)))
        fun row(n: String) = v.rows.first { it.name == n }
        assertEquals(4_500L, row("المطاعم").spent)            // restaurants + cafés
        assertEquals(2_000L, row("المواصلات").spent)          // fuel + transport
        assertEquals(700L, row("أخرى").spent)                 // entertainment falls under "other"
    }

    private fun def(code: String, name: String, senders: List<String> = emptyList(), keywords: List<String> = emptyList()) =
        BankTemplateDef(bankCode = code, bankName = name, version = 1, senders = senders, keywords = keywords)

    @Test fun anInstalledBankAppIsRecognisedByItsNameOnlyForLinkedBanks() {
        val defs = listOf(def("alrajhi", "مصرف الراجحي", listOf("AlRajhiBank", "Al Rajhi"), listOf("الراجحي", "rajhi")), def("sab", "ساب", listOf("SAB"), listOf("sab")))
        val apps = mapOf("p.rajhi" to "مصرف الراجحي", "p.sabah" to "Sabah News", "p.maps" to "Maps", "p.sab" to "SAB Mobile")
        assertEquals(setOf("p.rajhi"), BankAppMatcher.find(apps, defs, setOf("alrajhi")).keys)
        assertEquals(setOf("p.sab"), BankAppMatcher.find(apps, defs, setOf("sab")).keys)         // "Sabah" is not SAB
        assertTrue(BankAppMatcher.find(apps, defs, emptySet()).isEmpty())
    }
}

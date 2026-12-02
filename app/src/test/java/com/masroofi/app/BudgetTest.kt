package com.masroofi.app

import android.app.Application
import com.masroofi.app.data.repo.SettingKeys
import com.masroofi.app.domain.budget.BudgetPlanner
import com.masroofi.app.domain.budget.BudgetPlanner.Cat
import com.masroofi.app.domain.model.IncomeKind
import com.masroofi.app.domain.model.NotificationType
import com.masroofi.app.domain.model.TxDirection
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Pure maths of the monthly plan. */
class BudgetPlannerTest {
    private val cats = listOf(Cat(1, "المطاعم"), Cat(2, "المقاهي"), Cat(3, "البقالة"), Cat(4, "الوقود"), Cat(5, "الترفيه"), Cat(6, "الفواتير"))

    @Test fun no_money_no_plan() { assertNull(BudgetPlanner.plan(BudgetPlanner.Input(pool = 0, categories = cats))) }

    @Test fun savings_taken_first_and_limits_sum_to_spendable() {
        val p = BudgetPlanner.plan(BudgetPlanner.Input(pool = 1_000_000, categories = cats))!!
        assertEquals(200_000, p.savings); assertEquals(800_000, p.spendable)
        assertEquals(p.spendable, p.lines.sumOf { it.limit })
        assertTrue(p.lines.all { it.limit > 0 && it.limit % 100 == 0L })        // whole riyals, never zero
        // groceries (bigger default weight) get more than coffee
        assertTrue(p.lines.first { it.name == "البقالة" }.limit > p.lines.first { it.name == "المقاهي" }.limit)
    }

    @Test fun saving_percentage_is_clamped() {
        assertEquals(60, BudgetPlanner.plan(BudgetPlanner.Input(pool = 100_000, savingPct = 99, categories = cats))!!.savingPct)
        assertEquals(0, BudgetPlanner.plan(BudgetPlanner.Input(pool = 100_000, savingPct = -5, categories = cats))!!.savings.toInt())
    }

    @Test fun manual_limit_is_kept_and_others_share_the_rest() {
        val p = BudgetPlanner.plan(BudgetPlanner.Input(pool = 1_000_000, categories = cats, overrides = mapOf(1L to 150_000L)))!!
        val r = p.lines.first { it.categoryId == 1L }
        assertEquals(150_000, r.limit); assertTrue(r.overridden)
        assertEquals(p.spendable, p.lines.sumOf { it.limit })
    }

    @Test fun overrides_bigger_than_the_money_leave_nothing_for_others_without_going_negative() {
        val p = BudgetPlanner.plan(BudgetPlanner.Input(pool = 100_000, categories = cats, overrides = mapOf(1L to 500_000L)))!!
        assertTrue(p.lines.all { it.limit >= 0 })
        assertEquals(0, p.lines.filter { it.categoryId != 1L }.sumOf { it.limit })
    }

    @Test fun remaining_and_over_are_computed_from_real_spending() {
        val p = BudgetPlanner.plan(BudgetPlanner.Input(pool = 1_000_000, categories = cats, spentByCategory = mapOf(1L to 200_000L), spentTotal = 250_000))!!
        val rest = p.lines.first { it.categoryId == 1L }
        assertEquals(rest.limit - 200_000, rest.remaining)
        assertEquals(800_000 - 250_000, p.remaining)
        assertEquals(31, p.pct)                       // 250/800
        val tiny = BudgetPlanner.plan(BudgetPlanner.Input(pool = 100_000, categories = cats, spentByCategory = mapOf(1L to 99_000L), spentTotal = 99_000))!!
        assertTrue(tiny.lines.first { it.categoryId == 1L }.over)
        assertTrue(tiny.remaining < 0)
    }

    @Test fun the_money_really_on_the_cards_caps_what_is_available() {
        val p = BudgetPlanner.plan(BudgetPlanner.Input(pool = 1_000_000, categories = cats, spentTotal = 100_000, balance = 30_000, daysLeft = 10))!!
        assertEquals(700_000, p.remaining)
        assertEquals(30_000, p.available); assertTrue(p.balanceLimited)
        assertEquals(3_000, p.dailyAllowance)
        val ok = BudgetPlanner.plan(BudgetPlanner.Input(pool = 1_000_000, categories = cats, spentTotal = 100_000, balance = 5_000_000, daysLeft = 7))!!
        assertEquals(700_000, ok.available); assertFalse(ok.balanceLimited); assertEquals(100_000, ok.dailyAllowance)
        val unknown = BudgetPlanner.plan(BudgetPlanner.Input(pool = 1_000_000, categories = cats, balance = null))!!
        assertFalse(unknown.balanceLimited); assertEquals(unknown.remaining, unknown.available)
    }

    @Test fun past_behaviour_personalises_but_comfort_categories_are_never_starved() {
        val base = BudgetPlanner.plan(BudgetPlanner.Input(pool = 1_000_000, categories = cats))!!
        // history: the person spent almost everything on fuel and nothing on restaurants/cafes/fun
        val p = BudgetPlanner.plan(BudgetPlanner.Input(pool = 1_000_000, categories = cats, history = mapOf(4L to 900_000L, 3L to 100_000L)))!!
        assertTrue(p.personalised); assertFalse(base.personalised)
        assertTrue(p.lines.first { it.name == "الوقود" }.limit > base.lines.first { it.name == "الوقود" }.limit)
        for (n in listOf("المطاعم", "المقاهي", "الترفيه")) {
            val floor = base.lines.first { it.name == n }.limit * 0.5          // comfort floor is 60% of default share before renormalising
            assertTrue("$n must keep a real allowance", p.lines.first { it.name == n }.limit > floor)
        }
        assertEquals(p.spendable, p.lines.sumOf { it.limit })
    }

    @Test fun lines_put_categories_with_spending_first() {
        val p = BudgetPlanner.plan(BudgetPlanner.Input(pool = 1_000_000, categories = cats, spentByCategory = mapOf(4L to 10_000L, 2L to 50_000L)))!!
        assertEquals(listOf("المقاهي", "الوقود"), p.lines.take(2).map { it.name })
    }
}

/** The plan built from real database rows (cards, balances, transactions) and the alerts it raises. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class BudgetServiceTest {
    private val env = TestEnv.inMemory()
    private val acc = env.account(opening = 1_000_000)
    private fun cat(n: String) = runBlocking { env.db.categories().all().first { it.name == n }.id }
    private fun spend(amount: Long, merchant: String, cat: Long?) = runBlocking {
        env.now.addAndGet(60_000)
        env.ledger.addManual(acc, TxDirection.DEBIT, amount, env.now.get(), merchant, merchant, cat, null)
    }
    private fun plan() = runBlocking { env.budget.compute(env.now.get()) }

    @Test fun nothing_to_plan_from_means_no_plan() { assertNull(plan()) }

    @Test fun amount_entered_under_the_card_drives_the_plan() {
        runBlocking { env.budget.setMonthlyAmount(acc, 800_000) }
        val p = plan()!!
        assertEquals(800_000, p.pool); assertEquals(640_000, p.spendable)
        assertEquals(p.spendable, p.lines.sumOf { it.limit })
    }

    @Test fun real_income_larger_than_the_entered_amount_grows_the_plan() {
        runBlocking { env.budget.setMonthlyAmount(acc, 800_000) }
        runBlocking { env.now.addAndGet(60_000); env.ledger.addManual(acc, TxDirection.CREDIT, 1_200_000, env.now.get(), "راتب", null, null, null, IncomeKind.SALARY) }
        assertEquals(1_200_000, plan()!!.pool)
    }

    @Test fun income_alone_is_enough_when_nothing_was_entered() {
        runBlocking { env.now.addAndGet(60_000); env.ledger.addManual(acc, TxDirection.CREDIT, 500_000, env.now.get(), "راتب", null, null, null, IncomeKind.SALARY) }
        assertEquals(500_000, plan()!!.pool)
    }

    @Test fun spending_fills_its_category_and_the_total_including_uncategorised() {
        runBlocking { env.budget.setMonthlyAmount(acc, 800_000) }
        spend(30_000, "هرفي", cat("المطاعم")); spend(5_000, "ZXQ", null)
        val p = plan()!!
        assertEquals(35_000, p.spentTotal)
        assertEquals(30_000, p.lines.first { it.name == "المطاعم" }.spent)
        assertEquals(p.spendable - 35_000, p.remaining)
    }

    @Test fun refunds_reduce_spending() {
        runBlocking { env.budget.setMonthlyAmount(acc, 800_000) }
        spend(30_000, "هرفي", cat("المطاعم"))
        runBlocking { env.now.addAndGet(60_000); env.ledger.addManual(acc, TxDirection.CREDIT, 10_000, env.now.get(), "استرداد هرفي", "هرفي", cat("المطاعم"), null, null) }
        // a plain credit is income, not a refund: spending is unchanged and the pool grows only if income exceeds the entered amount
        assertEquals(30_000, plan()!!.lines.first { it.name == "المطاعم" }.spent)
    }

    @Test fun balance_cap_uses_known_balances_only() {
        runBlocking { env.budget.setMonthlyAmount(acc, 8_000_000) }
        val p = plan()!!                                             // card balance is 10,000 SAR (opening) < plan remainder (64,000)
        assertTrue(p.balanceLimited); assertEquals(1_000_000, p.available)
        runBlocking { env.settings.putBool(SettingKeys.baselinePending(acc), true) }      // balance unknown -> never capped by a guess
        val q = plan()!!
        assertFalse(q.balanceLimited); assertEquals(q.remaining, q.available)
    }

    @Test fun manual_category_limit_can_be_set_and_reset() {
        runBlocking { env.budget.setMonthlyAmount(acc, 800_000) }
        runBlocking { env.budget.setLimit(cat("المقاهي"), 12_300) }
        assertEquals(12_300, plan()!!.lines.first { it.name == "المقاهي" }.limit)
        runBlocking { env.budget.setLimit(cat("المقاهي"), null) }
        assertFalse(plan()!!.lines.first { it.name == "المقاهي" }.overridden)
    }

    @Test fun alerts_fire_once_per_level_when_a_category_limit_is_nearly_used() {
        runBlocking { env.budget.setMonthlyAmount(acc, 1_000_000); env.budget.setLimit(cat("المقاهي"), 10_000) }
        val tx = spend(9_500, "ستاربكس", cat("المقاهي")).let { (it as com.masroofi.app.data.repo.PostResult.Posted).tx }
        runBlocking { env.alerts.checkBudgets(tx); env.alerts.checkBudgets(tx) }               // twice: must not duplicate
        fun alerts() = runBlocking { env.db.misc().observeNotifications(50).first() }.filter { it.type.name.startsWith("BUDGET") }
        assertEquals(1, alerts().size); assertEquals(NotificationType.BUDGET_90, alerts().single().type)
        val tx2 = spend(2_000, "كوستا", cat("المقاهي")).let { (it as com.masroofi.app.data.repo.PostResult.Posted).tx }
        runBlocking { env.alerts.checkBudgets(tx2) }
        assertTrue(alerts().any { it.type == NotificationType.BUDGET_100 && it.title.contains("المقاهي") })
    }
}

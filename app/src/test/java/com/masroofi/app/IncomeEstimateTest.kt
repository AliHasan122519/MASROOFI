package com.masroofi.app

import com.masroofi.app.core.Periods
import com.masroofi.app.data.repo.*
import com.masroofi.app.domain.model.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class IncomeEstimateTest {
    private lateinit var env: TestEnv
    private var acc = 0L

    @Before fun setUp() { env = TestEnv.inMemory(); acc = env.account(opening = 0) }
    @After fun tearDown() { env.db.close() }

    private fun income(monthsBack: Int, amount: Long, tag: String) = runBlocking {
        val at = Periods.monthOffset(env.now.get(), -monthsBack).from + 10 * 86_400_000L
        env.ledger.post(NewTx(acc, TxKind.SALARY, TxDirection.CREDIT, amount, source = TxSource.NOTIFICATION, occurredAt = at, title = "راتب", fingerprint = "inc-$tag"))
    }

    @Test fun nothingKnownMeansNoInventedPlan() {
        assertNull(runBlocking { env.budget.compute(env.now.get()) })
    }

    @Test fun planIsBuiltOnTheAverageOfPastMonthsWhenNothingWasEntered() {
        income(1, 1_000_000, "a"); income(2, 800_000, "b"); income(3, 900_000, "c")
        val plan = runBlocking { env.budget.compute(env.now.get()) }!!
        assertTrue(plan.estimated)
        assertEquals(900_000L, plan.pool)                       // (10,000 + 8,000 + 9,000) / 3 riyals
        assertEquals(720_000L, plan.spendable)                  // minus the default 20% saving
        assertTrue(plan.lines.any { it.name == "المطاعم" && it.limit > 0 })
    }

    @Test fun anAmountTheUserEnteredAlwaysWins() {
        income(1, 1_000_000, "a")
        runBlocking { env.budget.setMonthlyAmount(acc, 500_000) }
        val plan = runBlocking { env.budget.compute(env.now.get()) }!!
        assertFalse(plan.estimated); assertEquals(500_000L, plan.pool)
    }
}

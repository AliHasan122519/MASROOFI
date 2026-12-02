package com.masroofi.app

import com.masroofi.app.core.Periods
import com.masroofi.app.data.repo.DefaultCategories
import com.masroofi.app.data.repo.SettingKeys
import com.masroofi.app.domain.model.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The "very simple" promise: card digits identify the card, amounts are recorded and filed automatically, unknowns go to a list. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SimpleModeTest {
    private lateinit var env: TestEnv
    @Before fun setUp() { env = TestEnv.inMemory() }
    @After fun tearDown() { env.db.close() }

    private fun buy(merchant: String, amount: String, card: String, ref: String, balance: String? = null) =
        "شراء عبر نقاط البيع\nمبلغ: SAR $amount\nبطاقة: ***$card\nلدى: $merchant\nرقم المرجع: $ref" + (balance?.let { "\nالرصيد: $it SAR" } ?: "")

    private fun catName(id: Long?) = runBlocking { env.db.categories().all().firstOrNull { it.id == id }?.name }
    private fun txs() = runBlocking { env.db.transactions().all() }.sortedBy { it.id }

    // ------------------------------------------------------------------ 4 / 5 digit card matching
    @Test fun five_digit_card_is_matched_by_a_four_digit_notification() {
        val a = env.account(last4 = "12345")
        val r = env.notify(buy("STARBUCKS", "20.00", "2345", "T1"))
        assertEquals(CaptureStatus.CONFIRMED, r.status)
        assertEquals(a, txs().single().accountId)
    }

    @Test fun five_digit_notification_matches_a_four_digit_card() {
        val a = env.account(last4 = "2345")
        val r = env.notify(buy("STARBUCKS", "20.00", "12345", "T2"))
        assertEquals(CaptureStatus.CONFIRMED, r.status)
        assertEquals(a, txs().single().accountId)
    }

    @Test fun five_digit_to_five_digit_exact_match() {
        env.account(last4 = "12345")
        assertEquals(CaptureStatus.CONFIRMED, env.notify(buy("STARBUCKS", "20.00", "12345", "T3")).status)
    }

    @Test fun different_five_digits_with_same_last_four_do_not_match() {
        env.account(last4 = "12345")
        val r = env.notify(buy("STARBUCKS", "20.00", "92345", "T4"))
        assertEquals(CaptureStatus.NEEDS_REVIEW, r.status)
        assertTrue(txs().isEmpty())
    }

    @Test fun two_cards_each_recognised_by_own_digits_and_filed_separately() {
        val a = env.account(last4 = "1111", name = "الأولى")
        val b = env.account(last4 = "22222", name = "الثانية")
        env.notify(buy("STARBUCKS", "10.00", "1111", "U1")); env.notify(buy("HERFY", "40.00", "2222", "U2"))
        val t = txs()
        assertEquals(a, t[0].accountId); assertEquals(b, t[1].accountId)
        assertEquals(500_000 - 1_000, env.balance(a)); assertEquals(500_000 - 4_000, env.balance(b))
    }

    @Test fun card_with_four_digit_mix_inside_amount_is_not_mistaken_for_a_tail() {
        env.account(last4 = "1500")
        // "مدى 1500.00" is an amount, not a card tail: the card line says 1234 which is unknown -> review, never auto-posted to the 1500 card
        val r = env.notify("شراء مدى 1500.00 SAR بطاقة ***7777 لدى جرير رقم المرجع: V1")
        assertEquals(CaptureStatus.NEEDS_REVIEW, r.status)
    }

    // ------------------------------------------------------------------ categories
    @Test fun merchant_dictionary_files_common_saudi_merchants() {
        val cases = mapOf(
            "STARBUCKS" to DefaultCategories.list[1].name, "ماكدونالدز" to "المطاعم", "AL BAIK" to "المطاعم", "مطعم الشرق" to "المطاعم",
            "NETFLIX.COM" to "الاشتراكات", "VOX CINEMAS" to "الترفيه", "Panda Retail" to "البقالة", "ARAMCO STATION 12" to "الوقود",
            "UBER TRIP" to "المواصلات", "NAHDI PHARMACY" to "الصحة", "STC PAY" to "الفواتير", "JARIR BOOKSTORE" to "التسوق"
        )
        for ((m, expected) in cases) assertEquals("merchant $m", expected, env.classifier.dictionaryCategory(m))
        assertNull(env.classifier.dictionaryCategory("ZXQ TRADING EST"))
        assertNull(env.classifier.dictionaryCategory(null))
    }

    @Test fun cafes_are_their_own_category_separate_from_restaurants() {
        assertEquals("المقاهي", env.classifier.dictionaryCategory("DUNKIN DONUTS"))
        assertEquals("المطاعم", env.classifier.dictionaryCategory("KFC"))
    }

    @Test fun unknown_merchant_goes_to_the_uncategorised_list_not_to_other() {
        env.account()
        env.notify(buy("ZXQ TRADING", "33.00", "1234", "W1"))
        env.notify(buy("STARBUCKS", "12.00", "1234", "W2"))
        val list = runBlocking { env.db.transactions().observeUncategorized().first() }
        assertEquals(1, list.size); assertEquals("ZXQ TRADING", list[0].merchant); assertNull(list[0].categoryId)
        assertEquals(1, runBlocking { env.db.transactions().observeUncategorizedCount().first() })
        assertEquals("المقاهي", catName(txs()[1].categoryId))
    }

    @Test fun choosing_a_category_once_teaches_the_merchant_and_files_old_and_new_purchases() {
        env.account()
        env.notify(buy("ZXQ TRADING", "33.00", "1234", "X1"))
        env.notify(buy("ZXQ TRADING", "17.00", "1234", "X2"))
        val home = runBlocking { env.db.categories().all() }.first { it.name == "المنزل" }
        val first = txs()[0]
        val filed = runBlocking { env.classifier.learn(first.merchant, home.id).also { env.db.transactions().setCategory(first.id, home.id) } }
        assertEquals(2, filed)                                            // the sibling purchase was filed retroactively
        env.notify(buy("ZXQ TRADING", "5.00", "1234", "X3"))              // and the next one is automatic
        txs().forEach { assertEquals(home.id, it.categoryId) }
        assertEquals(0, runBlocking { env.db.transactions().observeUncategorizedCount().first() })
    }

    @Test fun bank_facts_file_fees_cash_and_bills_but_unknown_transfers_stay_unfiled() {
        env.account()
        env.notify("سحب نقدي من الصراف الآلي بمبلغ 200.00 SAR بطاقة مدى *1234 رقم المرجع: C1")
        assertEquals(DefaultCategories.CASH, catName(txs().single().categoryId))
        assertEquals(DefaultCategories.FEES, catName(runBlocking { env.classifier.classify(null, TxKind.FEE) }))
        assertEquals(DefaultCategories.BILLS, catName(runBlocking { env.classifier.classify("شركة مجهولة", TxKind.BILL_PAYMENT) }))
        assertNull(runBlocking { env.classifier.classify("شخص", TxKind.OUTGOING_TRANSFER) })
        assertNull(runBlocking { env.classifier.classify("راتب", TxKind.SALARY) })                  // income is never an expense category
    }

    @Test fun per_category_totals_add_up_exactly_including_the_unfiled_group() {
        env.account()
        env.notify(buy("HERFY", "30.50", "1234", "Y1")); env.notify(buy("KFC", "19.75", "1234", "Y2"))
        env.notify(buy("STARBUCKS", "22.00", "1234", "Y3")); env.notify(buy("ZXQ TRADING", "8.25", "1234", "Y4"))
        val s = runBlocking { env.reports.summary(Periods.month(env.now.get())) }
        val byName = s.byCategory.associate { (catName(it.categoryId) ?: "غير مصنّفة") to it.total }
        assertEquals(5_025L, byName["المطاعم"]); assertEquals(2_200L, byName["المقاهي"]); assertEquals(825L, byName["غير مصنّفة"])
        assertEquals(s.grossExpense, s.byCategory.sumOf { it.total }); assertEquals(8_050L, s.grossExpense)
        assertEquals(2, s.byCategory.first { catName(it.categoryId) == "المطاعم" }.count)
    }

    // ------------------------------------------------------------------ unknown starting balance
    @Test fun blank_balance_is_filled_from_the_first_bank_reported_balance() {
        val a = env.account(opening = 0)
        runBlocking { env.settings.putBool(SettingKeys.baselinePending(a), true) }
        val r = env.notify(buy("STARBUCKS", "75.00", "1234", "Z1", balance = "6,425.00"))
        assertEquals(CaptureStatus.CONFIRMED, r.status)
        assertEquals(642_500, env.balance(a))                                              // equals what the bank printed
        assertEquals(650_000, runBlocking { env.db.accounts().get(a)!!.openingBalance })     // baseline = balance before this purchase
        assertFalse(runBlocking { env.settings.getBool(SettingKeys.baselinePending(a), true) })
        assertTrue(runBlocking { env.ledger.verifyIntegrity() }.isEmpty())
        // from now on the normal cross-check applies: a wrong printed balance is held for review
        assertEquals(CaptureStatus.NEEDS_REVIEW, env.notify(buy("HERFY", "10.00", "1234", "Z2", balance = "1.00")).status)
    }

    @Test fun blank_balance_without_reported_balance_still_records_the_amount_without_guessing() {
        val a = env.account(opening = 0)
        runBlocking { env.settings.putBool(SettingKeys.baselinePending(a), true) }
        assertEquals(CaptureStatus.CONFIRMED, env.notify(buy("STARBUCKS", "10.00", "1234", "Z3")).status)
        assertTrue(runBlocking { env.settings.getBool(SettingKeys.baselinePending(a), false) })   // still waiting for a real balance
        assertEquals(1_000L, runBlocking { env.reports.summary(Periods.month(env.now.get())) }.grossExpense)
    }

    @Test fun user_can_state_the_real_balance_later() {
        val a = env.account(opening = 0)
        runBlocking { env.settings.putBool(SettingKeys.baselinePending(a), true); env.ledger.adoptBaseline(a, 123_400); env.settings.putBool(SettingKeys.baselinePending(a), false) }
        assertEquals(123_400, env.balance(a))
        assertTrue(runBlocking { env.ledger.verifyIntegrity() }.isEmpty())
    }
}

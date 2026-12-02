package com.masroofi.app.data.repo

import com.masroofi.app.core.ArabicText
import com.masroofi.app.core.Money
import com.masroofi.app.core.Periods
import com.masroofi.app.data.db.AppDatabase
import com.masroofi.app.domain.model.BudgetPeriod
import com.masroofi.app.domain.model.TxStatus
import kotlinx.coroutines.flow.first

data class AssistantReply(val text: String, val facts: List<String> = emptyList(), val suggestions: List<String> = emptyList())

/**
 * Rule-based Arabic financial assistant. Every number comes from a database query executed for the question; if the data
 * does not exist it says so instead of inventing anything. (An optional remote LLM would only be allowed to rephrase these
 * facts and only with explicit user consent — see docs.)
 */
class FinancialAssistant(private val db: AppDatabase, private val reports: ReportsRepository, private val clock: () -> Long = System::currentTimeMillis) {

    private data class Range(val r: Periods.Range, val label: String)

    private fun n(s: String) = ArabicText.normalizeForMatch(s)

    private fun detectRange(q: String): Range {
        val now = clock()
        return when {
            q.contains("امس") -> { val d = Periods.today(now).minusDays(1); Range(Periods.Range(Periods.startOfDay(d), Periods.endOfDay(d), "D"), "أمس") }
            q.contains("اليوم") -> Range(Periods.day(now), "اليوم")
            Regex("(الاسبوع|اسبوع)").containsMatchIn(q) && Regex("(الماضي|السابق|الفايت)").containsMatchIn(q) -> {
                val w = Periods.week(now); val prev = Periods.Range(w.from - 7 * 86_400_000L, w.to - 7 * 86_400_000L, "W-prev"); Range(prev, "الأسبوع الماضي")
            }
            Regex("(الاسبوع|اسبوع)").containsMatchIn(q) -> Range(Periods.week(now), "هذا الأسبوع")
            Regex("(السنه|العام)").containsMatchIn(q) -> Range(Periods.year(now), "هذه السنة")
            Regex("(الشهر)").containsMatchIn(q) && Regex("(الماضي|السابق|الفايت)").containsMatchIn(q) -> Range(Periods.monthOffset(now, -1), "الشهر الماضي")
            else -> Range(Periods.month(now), "هذا الشهر")
        }
    }

    suspend fun ask(question: String): AssistantReply {
        val q = n(question)
        val range = detectRange(q)
        val cats = db.categories().all().filter { !it.deleted }
        val accounts = db.accounts().active()

        if (db.transactions().count() == 0 && accounts.isEmpty()) {
            return AssistantReply("لا توجد بيانات بعد. أضف بطاقتك أو حسابك وأدخل رصيدك الافتتاحي ثم سجّل عملياتك لأستطيع تحليلها.")
        }

        // ---- balances
        if (Regex("(بقي|متبقي|رصيدي|رصيد|الرصيد).*(بطاق|حساب|راجحي|اهلي|رياض|انماء|بلاد|فرنسي|اول|جزيره|عربي|خليج)").containsMatchIn(q) || Regex("كم بقي في").containsMatchIn(q)) {
            val hit = accounts.filter { a -> n(a.name).let { nm -> nm.length > 1 && q.contains(nm) } || n(a.bankName).let { bn -> bn.split(" ").any { w -> w.length > 3 && q.contains(w) } } }
            val list = hit.ifEmpty { accounts }
            val facts = list.map { "${it.name} (${it.bankName}${it.last4?.let { l -> " • $l" } ?: ""}): ${Money.formatSar(it.currentBalance)}" }
            val title = if (hit.isEmpty()) "هذه أرصدة جميع حساباتك:" else "الرصيد المسجل في تطبيق مصروفي:"
            return AssistantReply(title, facts, listOf("الرصيد محسوب من العمليات المسجلة؛ استخدم «مطابقة الرصيد» للتأكد من مطابقته للبنك."))
        }
        if (Regex("(مجموع|اجمالي|كل).*(ارصد|فلوس|اموال|حساب|بطاق)|اجمالي اموالي|كم عندي").containsMatchIn(q)) {
            val total = accounts.filter { it.includeInTotal }.sumOf { it.currentBalance }
            return AssistantReply("إجمالي أموالك في ${accounts.count { it.includeInTotal }} حساب/بطاقة: ${Money.formatSar(total)}", accounts.map { "${it.name}: ${Money.formatSar(it.currentBalance)}" })
        }

        // ---- budget
        if (Regex("(ميزانيت|الميزانيه|بقي من)").containsMatchIn(q) && !Regex("بطاق").containsMatchIn(q)) {
            val b = db.planning().activeBudgets().firstOrNull { it.categoryId == null && it.period == BudgetPeriod.MONTHLY }
                ?: return AssistantReply("لم تحدد ميزانية شهرية كلية بعد. أنشئها من صفحة الميزانية لأتمكن من حساب المتبقي.")
            val spent = db.transactions().netSpend(null, Periods.month(clock()).from, Periods.month(clock()).to).coerceAtLeast(0)
            val left = b.limitAmount - spent
            return AssistantReply(
                if (left >= 0) "بقي من ميزانيتك الشهرية ${Money.formatSar(left)}" else "تجاوزت ميزانيتك الشهرية بمقدار ${Money.formatSar(-left)}",
                listOf("الميزانية: ${Money.formatSar(b.limitAmount)}", "المصروف حتى الآن: ${Money.formatSar(spent)}", "نسبة الاستهلاك: ${spent * 100 / b.limitAmount}%")
            )
        }

        // ---- savings / income
        if (Regex("(ادخرت|ادخار|وفرت|توفير)").containsMatchIn(q)) {
            val s = reports.summary(range.r)
            val rate = s.savingsRatePct?.let { "نسبة الادخار $it%" } ?: "لا يوجد دخل مسجل لحساب النسبة"
            return AssistantReply("${if (s.savings >= 0) "ادخرت" else "عجز"} ${Money.formatSar(Math.abs(s.savings))} ${range.label}", listOf("الدخل: ${Money.formatSar(s.income)}", "المصروفات (صافي): ${Money.formatSar(s.netExpense)}", rate))
        }
        if (Regex("(دخلي|دخل|استلمت|راتبي|وصلني)").containsMatchIn(q)) {
            val s = reports.summary(range.r)
            return AssistantReply("دخلك الفعلي ${range.label}: ${Money.formatSar(s.income)}", listOf("لا يشمل التحويلات بين حساباتك ولا الاستردادات"))
        }

        // ---- comparison
        if (Regex("(زاد|زادت|ارتفع|ارتفعت|انخفض|نقص|مقارنه|عن الشهر السابق|اكثر من الشهر|اقل من الشهر)").containsMatchIn(q)) {
            val c = reports.compareMonths(clock())
            val pct = c.expenseChangePct() ?: return AssistantReply("لا توجد مصروفات للشهر السابق للمقارنة.", listOf("هذا الشهر: ${Money.formatSar(c.current.netExpense)}"))
            val text = when {
                pct > 0 -> "نعم، ارتفعت مصروفاتك بنسبة $pct% عن الشهر السابق."
                pct < 0 -> "لا، انخفضت مصروفاتك بنسبة ${-pct}% عن الشهر السابق."
                else -> "مصروفاتك مطابقة للشهر السابق."
            }
            val catChanges = c.current.byCategory.mapNotNull { cur ->
                val prev = c.previous.byCategory.firstOrNull { it.categoryId == cur.categoryId }?.total ?: return@mapNotNull null
                if (prev > 0) cur to (((cur.total - prev) * 100) / prev).toInt() else null
            }.sortedByDescending { it.second }
            val facts = mutableListOf("هذا الشهر: ${Money.formatSar(c.current.netExpense)}", "الشهر السابق: ${Money.formatSar(c.previous.netExpense)}")
            catChanges.firstOrNull { it.second >= 20 }?.let { (cur, p) -> facts += "ارتفعت مصروفات ${cats.firstOrNull { it.id == cur.categoryId }?.name ?: "أخرى"} بنسبة $p%" }
            return AssistantReply(text, facts)
        }

        // ---- top things
        if (Regex("(اكثر|اعلى).*(اشتري|اشتريه|متجر|محل|تصنيف|بند|صرف|انفق)").containsMatchIn(q) || Regex("اكثر شي").containsMatchIn(q)) {
            val s = reports.summary(range.r)
            if (s.byCategory.isEmpty()) return AssistantReply("لا توجد مصروفات مسجلة ${range.label}.")
            val facts = mutableListOf<String>()
            s.byCategory.take(3).forEach { facts += "${cats.firstOrNull { c -> c.id == it.categoryId }?.name ?: "أخرى"}: ${Money.formatSar(it.total)} (${it.count} عملية)" }
            s.topMerchants.take(3).forEach { facts += "المتجر ${it.merchant}: ${Money.formatSar(it.total)} (${it.count} مرة)" }
            val topCat = cats.firstOrNull { it.id == s.byCategory.first().categoryId }?.name ?: "أخرى"
            return AssistantReply("أكثر تصنيف صرفت عليه ${range.label} هو «$topCat».", facts)
        }

        // ---- spending on a category
        val catHit = cats.firstOrNull { c -> q.contains(n(c.name)) || c.name.split(" ", "و").any { w -> w.length > 2 && q.contains(n(w)) } }
            ?: DefaultCategories.list.firstOrNull { d -> d.keywords.any { k -> k.length > 3 && q.contains(n(k)) } }?.let { d -> cats.firstOrNull { it.name == d.name } }
            ?: if (q.contains("قهوه")) cats.firstOrNull { it.name.contains("القهوة") } else if (q.contains("مطعم") || q.contains("مطاعم")) cats.firstOrNull { it.name == "المطاعم" } else null
        if (catHit != null && Regex("(صرفت|انفقت|مصروف|كم|دفعت)").containsMatchIn(q)) {
            val net = db.transactions().netSpend(catHit.id, range.r.from, range.r.to)
            val prev = Periods.monthOffset(clock(), -1)
            val prevNet = db.transactions().netSpend(catHit.id, prev.from, prev.to)
            val facts = mutableListOf<String>()
            val budget = db.planning().activeBudgets().firstOrNull { it.categoryId == catHit.id && it.period == BudgetPeriod.MONTHLY }
            budget?.let { facts += "ميزانية ${catHit.name}: ${Money.formatSar(it.limitAmount)} — المتبقي ${Money.formatSar(it.limitAmount - net)}" }
            if (range.label == "هذا الشهر" && prevNet > 0) {
                val pct = ((net - prevNet) * 100 / prevNet).toInt()
                facts += if (pct >= 0) "ارتفع مقارنة بالشهر السابق (${Money.formatSar(prevNet)}) بنسبة $pct%" else "انخفض مقارنة بالشهر السابق (${Money.formatSar(prevNet)}) بنسبة ${-pct}%"
            }
            return AssistantReply("أنفقت ${Money.formatSar(net)} على ${catHit.name} ${range.label}.", facts)
        }

        // ---- generic spending
        if (Regex("(صرفت|مصروف|مصاريف|انفقت|صرفي|دفعت|اصرف)").containsMatchIn(q)) {
            val s = reports.summary(range.r)
            val facts = mutableListOf("إجمالي الدخل: ${Money.formatSar(s.income)}", "عدد العمليات: ${s.txCount}")
            if (s.refunds > 0) facts += "منها استردادات: ${Money.formatSar(s.refunds)} (خُصمت من المصروف)"
            s.byCategory.take(3).forEach { facts += "${cats.firstOrNull { c -> c.id == it.categoryId }?.name ?: "أخرى"}: ${Money.formatSar(it.total)}" }
            val sugg = mutableListOf<String>()
            s.byCategory.firstOrNull { it.categoryId != null && cats.firstOrNull { c -> c.id == it.categoryId }?.name in listOf("التسوق", "الترفيه", "المطاعم", "القهوة والمشروبات") }?.let {
                sugg += "أكبر بند اختياري هو ${cats.first { c -> c.id == it.categoryId }.name} (${Money.formatSar(it.total)}) — تقليله هو أسهل طريق للتوفير."
            }
            return AssistantReply("صرفت ${Money.formatSar(s.netExpense)} ${range.label}.", facts, sugg)
        }

        // ---- last transactions
        if (Regex("(اخر|آخر).*(عمليات|عمليه|حركات|مشتريات)").containsMatchIn(q)) {
            val recent = db.transactions().observeRecent(5).first().filter { it.status == TxStatus.POSTED }
            if (recent.isEmpty()) return AssistantReply("لا توجد عمليات مسجلة بعد.")
            return AssistantReply("آخر عملياتك:", recent.map { "${it.title}: ${if (it.direction.sign > 0) "+" else "-"}${Money.formatSar(it.amount)}" })
        }

        return AssistantReply(
            "لم أفهم سؤالك تماماً. يمكنني الإجابة عن: المصروفات والدخل والادخار وأرصدة البطاقات والميزانية والمقارنة مع الشهر السابق وأكثر التصنيفات والمتاجر.",
            suggestions = listOf("كم صرفت هذا الشهر؟", "كم أنفقت على المطاعم؟", "كم بقي في بطاقتي؟", "هل مصروفاتي زادت عن الشهر السابق؟")
        )
    }
}

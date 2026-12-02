package com.masroofi.app.data.repo

import com.masroofi.app.core.ArabicText
import com.masroofi.app.data.db.AppDatabase
import com.masroofi.app.data.db.CategoryEntity
import com.masroofi.app.data.db.MerchantRuleEntity
import com.masroofi.app.domain.model.TxDirection
import com.masroofi.app.domain.model.TxKind

object DefaultCategories {
    data class Def(val name: String, val color: Long, val icon: String, val keywords: List<String>)

    val list = listOf(
        Def("المطاعم", 0xFFE76F51, "restaurant", listOf(
            "مطعم", "restaurant", "kfc", "mcdonald", "ماكدونالدز", "ماكدونالد", "burger", "برجر", "البيك", "albaik", "al baik", "هرفي", "herfy",
            "كودو", "kudu", "pizza", "بيتزا", "domino", "دومينوز", "شاورما", "shawarma", "مندي", "mandi", "hardee", "popeyes", "subway",
            "صب واي", "نانديز", "nando", "papa john", "بابا جونز", "little caesars", "ليتل سيزرز", "الطازج", "شواية", "مشويات", "taco", "تاكو", "hungerstation", "هنقرستيشن", "jahez", "جاهز", "keeta", "كيتا", "toyou", "تويو", "wingstop", "five guys", "shake shack", "pf chang", "cheesecake factory", "applebee"
        )),
        Def("المقاهي", 0xFF8D6E63, "coffee", listOf(
            "starbucks", "ستاربكس", "dunkin", "دانكن", "cafe", "كافيه", "كافي ", "coffee", "قهوه", "tim hortons", "تيم هورتنز", "barn", "بارنز",
            "half million", "هاف مليون", "دكتور كيف", "dr cafe", "كوفي", "عصير", "juice", "costa", "كوستا", "krispy", "كريسبي", "baskin", "باسكن",
            "مخبز", "bakery", "حلويات", "sweets", "ايسكريم", "ice cream", "ديزرت", "dessert", "% arabica", "arabica", "اراكيا", "blue bottle", "caribou", "كاريبو", "gloria jeans", "جلوريا"
        )),
        Def("البقالة", 0xFF43A047, "grocery", listOf(
            "panda", "بنده", "tamimi", "التميمي", "danube", "الدانوب", "carrefour", "كارفور", "lulu", "لولو", "othaim", "العثيم", "بقاله", "grocery",
            "supermarket", "سوبرماركت", "هايبر", "hyper", "nesto", "نستو", "بن داود", "bin dawood", "المزرعه", "al mazraa", "كنوز", "ثمرات", "بقالة", "ميني ماركت", "minimarket", "دلة", "mrsool", "مرسول", "نعناع", "ninja", "نينجا"
        )),
        Def("التسوق", 0xFF7E57C2, "shopping", listOf(
            "amazon", "امازون", "noon", "نون", "jarir", "جرير", "shein", "شي ان", "centrepoint", "سنتربوينت", "electronics", "الكترونيات", "ebay", "aliexpress",
            "extra stores", "اكسترا", "ikea", "temu", "تيمو", "sephora", "سيفورا", "nice one", "نايس ون", "goldenscent", "جولدن سنت", "باث اند بودي", "bath & body"
        )),
        Def("الوقود", 0xFFF9A825, "fuel", listOf(
            "aramco", "ارامكو", "sasco", "ساسكو", "petrol", "بنزين", "adnoc", "naft", "نفط", "محطه وقود", "الدريس", "aldrees", "fuel", "وقود", "woqod", "وقود", "petromin", "بترومين", "الحبيب للوقود"
        )),
        Def("المواصلات", 0xFF1E88E5, "transport", listOf(
            "uber", "اوبر", "careem", "كريم", "jeeny", "جيني", "bolt", "taxi", "تاكسي", "saptco", "سابتكو", "قطار", "train", "metro", "مترو", "parking", "مواقف", "salik", "سالك", "عبدالله هاشم", "مواصلات", "دراجه", "scooter", "سكوتر", "قطار الحرمين", "haramain"
        )),
        Def("الفواتير", 0xFF00897B, "bill", listOf(
            "stc", "mobily", "موبايلي", "zain", "زين", "الكهرباء", "electricity", "saudi electricity", "المياه", "national water", "nwc", "sadad", "سداد", "فاتوره", "فاتورة",
            "اتصالات", "internet", "انترنت", "fiber", "فايبر", "virgin mobile", "فيرجن", "lebara", "ليبارا", "jawwy", "جوي", "visa recharge", "recharge", "تامين", "insurance", "التامين", "tawuniya", "التعاونيه", "bupa", "بوبا", "medgulf", "ميدغلف", "gosi", "التامينات", "ابشر", "absher", "وزاره الداخليه", "المرور", "مخالفه", "traffic"
        )),
        Def("الصحة", 0xFFE53935, "health", listOf(
            "صيدليه", "pharmacy", "nahdi", "النهدي", "dawaa", "الدواء", "مستشفى", "hospital", "clinic", "عياده", "مختبر", "dental", "اسنان", "medical", "طبي",
            "سليمان الحبيب", "habib", "مجمع طبي", "المواساه", "mouwasat", "دله", "dallah", "الحمادي", "hammadi", "al hammadi", "kingdom hospital", "ورعاية", "رعايه", "optical", "نظارات", "بصريات", "gym", "جيم", "fitness", "لياقه", "leejam", "فتنس تايم", "fitness time", "نيو لوك"
        )),
        Def("العناية الشخصية", 0xFFD81B60, "care", listOf("صالون", "salon", "حلاق", "barber", "spa", "سبا", "عطور", "perfume", "oud", "عود", "دخون", "arabian oud", "العربيه للعود", "ajmal", "اجمل", "rasasi", "رصاصي", "swiss arabian", "مغسله", "laundry", "نادي صحي")),
        Def("التعليم", 0xFF3949AB, "school", listOf(
            "مدرسه", "school", "university", "جامعه", "udemy", "coursera", "academy", "اكاديميه", "tuition", "كليه", "college", "kindergarten", "حضانه",
            "مكتبه", "library", "قرطاسيه", "stationery", "ادوات مكتبيه", "duolingo", "madrasti", "مدرستي", "معهد", "institute"
        )),
        Def("الترفيه", 0xFFEC407A, "entertainment", listOf(
            "cinema", "سينما", "vox", "muvi", "موفي", "playstation", "steam", "xbox", "boulevard", "بوليفارد", "الملاهي", "العاب", "amc", "تذكره", "موسم", "ticketmaster",
            "webook", "ويبوك", "الترفيه", "gea", "الهيئه العامه للترفيه", "trampoline", "فنتازيا", "fun city", "مدينه الملاهي", "اوتوبيا", "nintendo", "epic games", "roblox", "pubg", "ملعب", "padel", "بادل", "bowling", "بولينج", "كارتنج", "مسبح", "منتجع", "resort", "شاليه", "chalet", "استراحه"
        )),
        Def("السفر", 0xFF00ACC1, "flight", listOf(
            "airline", "saudia", "السعوديه", "flynas", "طيران", "flyadeal", "فلاي اديل", "booking", "hotel", "فندق", "airbnb", "agoda", "expedia", "tashira", "تاشيره",
            "airport", "مطار", "rentacar", "rent a car", "تاجير سيارات", "yelo", "يلو", "budget car", "شركه الطيران", "almosafer", "المسافر", "wego", "ويجو", "tajawal", "تجوال", "emirates", "الاماراتيه", "qatar airways", "القطريه", "etihad", "الاتحاد", "turkish airlines", "التركيه", "hertz", "avis"
        )),
        Def("الاشتراكات", 0xFF6D4C41, "subscriptions", listOf(
            "netflix", "نتفلكس", "spotify", "سبوتيفاي", "shahid", "شاهد", "itunes", "apple.com/bill", "apple com bill", "youtube", "يوتيوب", "subscription", "اشتراك", "icloud", "google one",
            "anghami", "انغامي", "disney", "prime video", "openai", "chatgpt", "anthropic", "claude", "microsoft", "office 365", "adobe", "canva", "notion", "dropbox", "github", "linkedin", "zoom", "osn", "اوسن", "starzplay", "ستارز", "tod", "تود", "jawwy tv", "storytel", "audible", "snapchat", "سناب", "google play", "app store"
        )),
        Def("الملابس", 0xFFAB47BC, "clothes", listOf(
            "zara", "h&m", "nike", "adidas", "نمشي", "namshi", "ملابس", "clothing", "fashion", "ازياء", "shoes", "احذيه", "mango", "american eagle", "lc waikiki", "max fashion", "ماكس فاشن",
            "pull&bear", "pull and bear", "bershka", "stradivarius", "massimo dutti", "puma", "بوما", "skechers", "سكيتشرز", "sun and sand", "صن اند ساند", "ssense", "farfetch", "فارفتش", "ستايل", "عبايه", "abaya", "ثوب", "اقمشه", "خياط", "tailor", "مشغل"
        )),
        Def("المنزل", 0xFF7CB342, "home", listOf(
            "ikea", "ايكيا", "home centre", "هوم سنتر", "اثاث", "furniture", "مفروشات", "ace hardware", "تنظيف", "cleaning", "صيانه", "maintenance", "اجهزه منزليه",
            "home box", "هوم بوكس", "pan home", "بان هوم", "danube home", "الدانوب هوم", "ديكور", "decor", "مكيف", "سباكه", "كهربائي", "ورشه", "garden", "حديقه", "مشتل", "نباتات", "تكييف", "ايجار"
        )),
        Def("رسوم بنكية", 0xFF8E7C5A, "fee", emptyList()),
        Def("سحب نقدي", 0xFF5D6D7E, "cash", emptyList()),
        Def("أخرى", 0xFF78909C, "category", emptyList())
    )
    const val OTHER = "أخرى"
    const val BILLS = "الفواتير"
    const val FEES = "رسوم بنكية"
    const val CASH = "سحب نقدي"
}

/**
 * Categorisation: an operation is checked up to **three times**, each time more thoroughly, and only when all three fail does it
 * go to the «أخرى» category (which doubles as the "not recognised" list the person can clear with one tap):
 *  1. the merchant as printed: the user's own learned rule → the built-in Saudi merchant dictionary → what the bank said it was
 *     (bill payment, fee, cash withdrawal);
 *  2. the whole notification text (not just the extracted merchant): learned merchants and dictionary words found anywhere in the
 *     message, after removing payment-method noise ("mada", "Apple Pay", card brands…); only an unambiguous hit counts;
 *  3. forgiving matching: a one-letter typo / spelling variant of a dictionary word, or a learned merchant that is a prefix/variant
 *     of this merchant (branch names, city suffixes); again only an unambiguous hit counts.
 * Income is never given an expense category. «أخرى» is re-checked later too ([recheckOther]) whenever the person teaches the app
 * a merchant and on every start, so operations leave it as soon as the app can place them.
 */
class CategoryClassifier(private val db: AppDatabase) {
    private val dao get() = db.categories()

    data class Result(val categoryId: Long?, val attempt: Int, val fallbackToOther: Boolean)

    private val normalizedKeywords: List<Pair<String, List<String>>> by lazy {
        DefaultCategories.list.map { d -> d.name to d.keywords.map { ArabicText.normalizeMerchant(it) }.filter { it.isNotEmpty() }.distinct() }
    }
    /** single-word dictionary entries (>=5 letters) for typo-tolerant matching */
    private val singleWords: List<Pair<String, String>> by lazy {
        normalizedKeywords.flatMap { (cat, kws) -> kws.filter { ' ' !in it && it.length >= 5 }.map { it to cat } }
    }
    private val noise = Regex("\\b(stc pay|apple pay|google pay|samsung pay|mada|visa|mastercard|master card|بطاقه|مدي|مدى|فيزا|ماستر كارد|ماستركارد|ماستر|شراء|مشتريات|عبر|نقاط البيع|pos|sar|ريال|رصيد|مبلغ|لدي|لدى|من|الي|بطاقة|رقم|المرجع|الرصيد|عملية|تمت|تم|بنك|مصرف)\\b")

    /** Inserts every default category that is missing (safe to call on every start). */
    suspend fun seedDefaults() {
        val have = dao.all().map { it.name }.toSet()
        DefaultCategories.list.forEachIndexed { i, d ->
            if (d.name !in have) dao.insert(CategoryEntity(name = d.name, colorArgb = d.color, iconKey = d.icon, isDefault = true, sortOrder = i))
        }
    }

    suspend fun otherId(): Long? = dao.all().firstOrNull { it.name == DefaultCategories.OTHER }?.id

    /** Pure dictionary lookup (no database): the default category name for a merchant, or null. */
    fun dictionaryCategory(merchant: String?): String? {
        val key = ArabicText.normalizeMerchant(merchant)
        if (key.isEmpty()) return null
        val padded = " $key "
        for ((name, kws) in normalizedKeywords) {
            if (kws.any { k -> padded.contains(" $k ") || (k.length >= 4 && key.contains(k)) }) return name
        }
        return null
    }

    /** Every dictionary category that appears in [text]; one element = unambiguous. */
    private fun dictionaryHits(text: String): Set<String> {
        val key = ArabicText.normalizeMerchant(text)
        if (key.isEmpty()) return emptySet()
        val padded = " $key "
        return normalizedKeywords.filter { (_, kws) -> kws.any { k -> padded.contains(" $k ") || (k.length >= 5 && key.contains(k)) } }.map { it.first }.toSet()
    }

    private fun levenshteinAtMost1(a: String, b: String): Boolean {
        if (a == b) return true
        if (kotlin.math.abs(a.length - b.length) > 1) return false
        var i = 0
        while (i < a.length && i < b.length && a[i] == b[i]) i++
        return when {
            a.length == b.length -> a.substring(i + 1) == b.substring(i + 1)
            a.length > b.length -> a.substring(i + 1) == b.substring(i)
            else -> a.substring(i) == b.substring(i + 1)
        }
    }

    suspend fun classify(merchant: String?, kind: TxKind, context: String? = null): Long? = classifyDetailed(merchant, kind, context).categoryId

    /**
     * Runs the (up to) three checks and reports which one decided. [context] is the whole notification text when available.
     * Returns a null category only for operations that are not expenses; an expense nobody could place gets «أخرى».
     */
    suspend fun classifyDetailed(merchant: String?, kind: TxKind, context: String? = null): Result {
        val isExpenseLike = kind.direction == TxDirection.DEBIT || kind == TxKind.REFUND || kind == TxKind.PURCHASE_CANCEL
        if (!isExpenseLike) return Result(null, 0, false)
        val cats = dao.all().filter { !it.deleted }
        fun id(name: String) = cats.firstOrNull { it.name == name }?.id
        val key = ArabicText.normalizeMerchant(merchant)

        // ---- check 1: the merchant as printed
        if (key.isNotEmpty()) {
            dao.rule(key)?.let { r -> if (cats.any { it.id == r.categoryId }) return Result(r.categoryId, 1, false) }
            dictionaryCategory(merchant)?.let { name -> id(name)?.let { return Result(it, 1, false) } }
        }
        when (kind) {
            TxKind.BILL_PAYMENT -> id(DefaultCategories.BILLS)
            TxKind.FEE -> id(DefaultCategories.FEES)
            TxKind.CASH_WITHDRAWAL -> id(DefaultCategories.CASH)
            else -> null
        }?.let { return Result(it, 1, false) }

        // ---- check 2: the whole message
        val rules = dao.allRules().filter { r -> cats.any { it.id == r.categoryId } }
        val ctx = ArabicText.normalizeMerchant(listOfNotNull(merchant, context).joinToString(" ")).let { noise.replace(it, " ").replace(Regex("\\s+"), " ").trim() }
        if (ctx.isNotEmpty()) {
            val padded = " $ctx "
            val learned = rules.filter { it.merchantKey.length >= 3 && padded.contains(" ${it.merchantKey} ") }.map { it.categoryId }.toSet()
            if (learned.size == 1) return Result(learned.first(), 2, false)
            if (learned.isEmpty()) dictionaryHits(ctx).singleOrNull()?.let { name -> id(name)?.let { return Result(it, 2, false) } }
        }

        // ---- check 3: forgiving match on the merchant (typos, branch / city suffixes)
        val tokens = (if (key.isNotEmpty()) key else ctx).split(' ').filter { it.length >= 4 }
        if (tokens.isNotEmpty()) {
            val viaRules = rules.filter { r -> r.merchantKey.length >= 4 && (key.startsWith(r.merchantKey + " ") || r.merchantKey.startsWith("$key ") || tokens.any { t -> t == r.merchantKey }) }.map { it.categoryId }.toSet()
            if (viaRules.size == 1) return Result(viaRules.first(), 3, false)
            val fuzzy = tokens.filter { it.length >= 5 }.flatMap { t -> singleWords.filter { (w, _) -> levenshteinAtMost1(t, w) }.map { it.second } }.toSet()
            if (viaRules.isEmpty() && fuzzy.size == 1) id(fuzzy.first())?.let { return Result(it, 3, false) }
        }

        // ---- nothing could place it: «أخرى»
        return Result(id(DefaultCategories.OTHER), 3, true)
    }

    /**
     * Gives every operation still waiting in «أخرى» (or never filed) another round of the three checks.
     * Called after the person teaches the app a merchant and on every start. Returns how many left «أخرى».
     */
    suspend fun recheckOther(): Int {
        val other = otherId() ?: return 0
        var moved = 0
        for (t in db.transactions().unfiledExpenses()) {
            val r = classifyDetailed(t.merchant ?: t.title, t.kind, listOfNotNull(t.title, t.note).joinToString(" "))
            val target = r.categoryId ?: continue
            if (target != t.categoryId && target != other) { db.transactions().setCategory(t.id, target); moved++ }
            else if (t.categoryId == null) db.transactions().setCategory(t.id, other)       // never leave an expense without a category
        }
        return moved
    }

    /** Remember the user's choice for next time, apply it to every operation waiting from the same merchant, then re-check the rest. */
    suspend fun learn(merchant: String?, categoryId: Long): Int {
        val key = ArabicText.normalizeMerchant(merchant)
        if (key.isEmpty() || categoryId == otherId()) return 0
        val old = dao.rule(key)
        dao.upsertRule(MerchantRuleEntity(id = old?.id ?: 0, merchantKey = key, categoryId = categoryId, hits = (old?.hits ?: 0) + 1))
        var n = 0
        for (t in db.transactions().uncategorizedExpenses()) {
            if (ArabicText.normalizeMerchant(t.merchant) == key) { db.transactions().setCategory(t.id, categoryId); n++ }
        }
        return n + recheckOther()
    }
}

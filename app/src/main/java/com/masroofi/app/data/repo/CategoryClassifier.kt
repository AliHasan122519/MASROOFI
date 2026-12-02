package com.masroofi.app.data.repo

import com.masroofi.app.core.ArabicText
import com.masroofi.app.data.db.AppDatabase
import com.masroofi.app.data.db.CategoryEntity
import com.masroofi.app.data.db.MerchantRuleEntity
import com.masroofi.app.domain.model.TxKind

object DefaultCategories {
    data class Def(val name: String, val color: Long, val icon: String, val keywords: List<String>)

    val list = listOf(
        Def("المطاعم", 0xFFE76F51, "restaurant", listOf("مطعم", "restaurant", "kfc", "mcdonald", "ماكدونالدز", "burger", "برجر", "البيك", "albaik", "هرفي", "herfy", "كودو", "kudu", "pizza", "بيتزا", "domino", "شاورما", "shawarma", "مندي", "mandi", "kitchen", "مطبخ", "hardee", "popeyes", "subway", "نانديز", "nandos", "maestro")),
        Def("القهوة والمشروبات", 0xFF8D6E63, "coffee", listOf("starbucks", "ستاربكس", "dunkin", "دانكن", "cafe", "كافيه", "كافي", "coffee", "قهوه", "tim hortons", "barn", "بارنز", "half million", "دكتور كيف", "dr cafe", "كوفي", "عصير", "juice", "tea", "شاي", "costa")),
        Def("التسوق", 0xFF7E57C2, "shopping", listOf("amazon", "امازون", "noon", "نون", "jarir", "جرير", "extra", "اكسترا", "shein", "شي ان", "mall", "مول", "centrepoint", "سنتربوينت", "electronics", "الكترونيات", "ebay", "aliexpress")),
        Def("البقالة", 0xFF43A047, "grocery", listOf("panda", "بنده", "tamimi", "التميمي", "danube", "الدانوب", "carrefour", "كارفور", "lulu", "لولو", "othaim", "العثيم", "بقاله", "grocery", "supermarket", "سوبرماركت", "nesto", "نستو", "farm", "المزرعه", "bin dawood", "بن داود", "سلة", "mrsool")),
        Def("الوقود", 0xFFF9A825, "fuel", listOf("aramco", "ارامكو", "sasco", "ساسكو", "petrol", "بنزين", "adnoc", "naft", "نفط", "محطه وقود", "الدريس", "aldrees", "fuel", "وقود", "station", "محطة")),
        Def("المواصلات", 0xFF1E88E5, "transport", listOf("uber", "اوبر", "careem", "كريم", "jeeny", "bolt", "taxi", "تاكسي", "saptco", "سابتكو", "قطار", "train", "metro", "مترو", "parking", "مواقف", "salik")),
        Def("الفواتير", 0xFF00897B, "bill", listOf("stc", "mobily", "موبايلي", "zain", "زين", "الكهرباء", "electricity", "saudi electricity", "المياه", "national water", "nwc", "sadad", "سداد", "فاتوره", "bill", "اتصالات", "internet", "انترنت", "fiber", "فايبر")),
        Def("الصحة", 0xFFE53935, "health", listOf("صيدليه", "pharmacy", "nahdi", "النهدي", "dawaa", "الدواء", "مستشفى", "hospital", "clinic", "عياده", "مختبر", "lab", "dental", "اسنان", "medical", "طبي", "سليمان الحبيب", "habib")),
        Def("التعليم", 0xFF3949AB, "school", listOf("مدرسه", "school", "university", "جامعه", "udemy", "coursera", "academy", "اكاديميه", "tuition", "كلية", "college", "kindergarten", "حضانه")),
        Def("الترفيه", 0xFFEC407A, "entertainment", listOf("cinema", "سينما", "vox", "muvi", "playstation", "steam", "xbox", "boulevard", "بوليفارد", "الملاهي", "game", "العاب", "amc", "ticket", "تذكره", "موسم")),
        Def("السفر", 0xFF00ACC1, "flight", listOf("airline", "saudia", "السعوديه", "flynas", "طيران", "flyadeal", "booking", "hotel", "فندق", "airbnb", "agoda", "expedia", "visa fee", "تاشيره", "airport", "مطار", "rentacar", "تاجير سيارات")),
        Def("الاشتراكات", 0xFF6D4C41, "subscriptions", listOf("netflix", "spotify", "shahid", "شاهد", "itunes", "apple.com/bill", "youtube", "subscription", "اشتراك", "icloud", "google one", "anghami", "انغامي", "disney", "prime video", "openai", "chatgpt")),
        Def("الملابس", 0xFFAB47BC, "clothes", listOf("zara", "h&m", "nike", "adidas", "max", "ماكس", "نمشي", "namshi", "ملابس", "clothing", "fashion", "ازياء", "shoes", "احذيه", "mango", "american eagle", "lc waikiki")),
        Def("المنزل", 0xFF7CB342, "home", listOf("ikea", "ايكيا", "home centre", "هوم سنتر", "اثاث", "furniture", "مفروشات", "acehardware", "ace", "حديد", "تنظيف", "cleaning", "صيانه", "maintenance", "اجهزه منزليه")),
        Def("أخرى", 0xFF78909C, "category", emptyList())
    )
    const val OTHER = "أخرى"
    const val BILLS = "الفواتير"
}

class CategoryClassifier(private val db: AppDatabase) {
    private val dao get() = db.categories()

    suspend fun seedDefaults() {
        if (dao.count() > 0) return
        DefaultCategories.list.forEachIndexed { i, d ->
            dao.insert(CategoryEntity(name = d.name, colorArgb = d.color, iconKey = d.icon, isDefault = true, sortOrder = i))
        }
    }

    suspend fun otherId(): Long? = dao.all().firstOrNull { it.name == DefaultCategories.OTHER }?.id

    /** User rule for this merchant -> default keyword map -> bill/other fallback. Returns null for non-expense kinds. */
    suspend fun classify(merchant: String?, kind: TxKind): Long? {
        if (kind.direction != com.masroofi.app.domain.model.TxDirection.DEBIT && kind != TxKind.REFUND && kind != TxKind.PURCHASE_CANCEL) return null
        val cats = dao.all().filter { !it.deleted }
        val key = ArabicText.normalizeMerchant(merchant)
        if (key.isNotEmpty()) {
            dao.rule(key)?.let { r -> if (cats.any { it.id == r.categoryId }) return r.categoryId }
            val padded = " $key "
            for (d in DefaultCategories.list) {
                if (d.keywords.any { kw -> val k = ArabicText.normalizeMerchant(kw); k.isNotEmpty() && (padded.contains(" $k ") || (k.length >= 4 && key.contains(k))) }) {
                    cats.firstOrNull { it.name == d.name }?.let { return it.id }
                }
            }
        }
        if (kind == TxKind.BILL_PAYMENT) cats.firstOrNull { it.name == DefaultCategories.BILLS }?.let { return it.id }
        if (kind == TxKind.CASH_WITHDRAWAL || kind == TxKind.OUTGOING_TRANSFER || kind == TxKind.FEE) return cats.firstOrNull { it.name == DefaultCategories.OTHER }?.id
        return cats.firstOrNull { it.name == DefaultCategories.OTHER }?.id
    }

    /** Remember the user's choice for next time (auto-categorization stays editable). */
    suspend fun learn(merchant: String?, categoryId: Long) {
        val key = ArabicText.normalizeMerchant(merchant)
        if (key.isEmpty()) return
        val old = dao.rule(key)
        dao.upsertRule(MerchantRuleEntity(id = old?.id ?: 0, merchantKey = key, categoryId = categoryId, hits = (old?.hits ?: 0) + 1))
    }
}

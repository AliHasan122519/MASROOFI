package com.masroofi.app.data.repo

import android.content.Context
import com.masroofi.app.data.db.AppDatabase
import com.masroofi.app.data.db.BankTemplateEntity
import com.masroofi.app.domain.parser.BankTemplateDef
import com.masroofi.app.domain.parser.NotificationParser
import kotlinx.serialization.json.Json

/** Bank parsing templates: built-ins ship in assets, can be upgraded/replaced/added from JSON without rebuilding the app. */
class TemplateRepository(private val db: AppDatabase) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }

    suspend fun seedFromAssets(context: Context) {
        val names = context.assets.list("bank_templates")?.filter { it.endsWith(".json") } ?: return
        for (n in names) {
            val text = context.assets.open("bank_templates/$n").bufferedReader().use { it.readText() }
            seed(text)
        }
    }

    /** Insert built-in only if missing or older than the shipped version; never overwrites user-customised templates. */
    suspend fun seed(jsonText: String) {
        val def = json.decodeFromString<BankTemplateDef>(jsonText)
        val existing = db.misc().template(def.bankCode)
        if (existing == null || (existing.builtIn && existing.version < def.version)) {
            db.misc().upsertTemplate(
                BankTemplateEntity(id = existing?.id ?: 0, bankCode = def.bankCode, bankName = def.bankName, version = def.version,
                    json = jsonText, builtIn = true, enabled = existing?.enabled ?: true, updatedAt = System.currentTimeMillis())
            )
        }
    }

    /** Validates (decode + compile every regex) and stores a user/remote template; it replaces the same bankCode. */
    suspend fun import(jsonText: String): Result<BankTemplateDef> = runCatching {
        require(jsonText.length <= 60_000) { "القالب كبير جداً" }
        val def = json.decodeFromString<BankTemplateDef>(jsonText)
        require(def.bankCode.matches(Regex("[a-z0-9_]{2,24}"))) { "bankCode غير صالح" }
        require(def.kindRules.size <= 60) { "عدد القواعد كبير جداً" }
        require(def.packages.size <= 20) { "عدد التطبيقات كبير جداً" }
        def.kindRules.forEach { r ->
            RegexGuard.check(r.pattern)
            com.masroofi.app.domain.model.TxKind.valueOf(r.kind)
            r.status?.let { com.masroofi.app.domain.parser.ParsedStatus.valueOf(it) }
        }
        listOf(def.fields.amount, def.fields.merchant, def.fields.card, def.fields.account, def.fields.reference, def.fields.balance, def.fields.date)
            .flatten().forEach { RegexGuard.check(it) }
        val existing = db.misc().template(def.bankCode)
        db.misc().upsertTemplate(
            BankTemplateEntity(id = existing?.id ?: 0, bankCode = def.bankCode, bankName = def.bankName, version = def.version,
                json = jsonText, builtIn = false, enabled = true, updatedAt = System.currentTimeMillis())
        )
        def
    }

    suspend fun setEnabled(bankCode: String, enabled: Boolean) {
        db.misc().template(bankCode)?.let { db.misc().upsertTemplate(it.copy(enabled = enabled, updatedAt = System.currentTimeMillis())) }
    }

    suspend fun definitions(): List<BankTemplateDef> =
        db.misc().enabledTemplates().mapNotNull { runCatching { json.decodeFromString<BankTemplateDef>(it.json) }.getOrNull() }

    suspend fun parser(): NotificationParser = NotificationParser(definitions())
}

/** A pasted pattern must be short, valid and fast on hostile text, otherwise it could freeze the app on every incoming message. */
object RegexGuard {
    private class Deadline(private val inner: CharSequence, private val limitNanos: Long) : CharSequence {
        override val length get() = inner.length
        override fun get(index: Int): Char { if (System.nanoTime() > limitNanos) throw IllegalStateException("slow"); return inner[index] }
        override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = Deadline(inner.subSequence(startIndex, endIndex), limitNanos)
        override fun toString() = inner.toString()
    }
    private val hostile = listOf(" ".repeat(3000) + "!", "a1".repeat(1500) + "!", "*".repeat(3000) + "x", "ref ".repeat(600) + "?", "1,".repeat(1500) + "x", "المنتهية ".repeat(300) + "x", "a".repeat(5000) + "!", "1".repeat(3000) + "x")

    fun check(pattern: String) {
        require(pattern.length <= 400) { "النمط طويل جداً" }
        val re = Regex(pattern, RegexOption.IGNORE_CASE)
        for (h in hostile) {
            val text = com.masroofi.app.core.ArabicText.squeeze(h)
            try { re.containsMatchIn(Deadline(text, System.nanoTime() + 150_000_000L)) }
            catch (e: IllegalStateException) { if (e.message == "slow") throw IllegalArgumentException("النمط بطيء وقد يجمّد التطبيق: بسّطه") else throw e }
            catch (e: StackOverflowError) { throw IllegalArgumentException("النمط معقّد جداً وقد يُسقط التطبيق: بسّطه") }
        }
    }
}

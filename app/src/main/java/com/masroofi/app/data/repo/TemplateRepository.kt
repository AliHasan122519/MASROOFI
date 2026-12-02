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
        val def = json.decodeFromString<BankTemplateDef>(jsonText)
        require(def.bankCode.matches(Regex("[a-z0-9_]{2,24}"))) { "bankCode غير صالح" }
        def.kindRules.forEach { r ->
            Regex(r.pattern)
            com.masroofi.app.domain.model.TxKind.valueOf(r.kind)
            r.status?.let { com.masroofi.app.domain.parser.ParsedStatus.valueOf(it) }
        }
        listOf(def.fields.amount, def.fields.merchant, def.fields.card, def.fields.account, def.fields.reference, def.fields.balance, def.fields.date)
            .flatten().forEach { Regex(it) }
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

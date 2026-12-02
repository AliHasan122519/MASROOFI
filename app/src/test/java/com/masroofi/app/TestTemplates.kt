package com.masroofi.app

import com.masroofi.app.domain.parser.BankTemplateDef
import com.masroofi.app.domain.parser.NotificationParser
import com.masroofi.app.domain.parser.RawMessage
import kotlinx.serialization.json.Json
import java.io.File

object TestTemplates {
    val json = Json { ignoreUnknownKeys = true }
    fun load(): List<BankTemplateDef> =
        File("src/main/assets/bank_templates").listFiles { f -> f.extension == "json" }!!
            .sortedBy { it.name }.map { json.decodeFromString<BankTemplateDef>(it.readText()) }
    fun parser() = NotificationParser(load())
    fun msg(title: String, body: String, pkg: String = "com.google.android.apps.messaging", at: Long = 1_750_000_000_000L) =
        RawMessage(pkg, title, body, at)
}

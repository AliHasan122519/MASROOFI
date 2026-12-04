package com.masroofi.app.data.repo

import com.masroofi.app.data.db.AppDatabase
import com.masroofi.app.data.db.AppSettingEntity
import com.masroofi.app.domain.model.NotificationType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

object SettingKeys {
    const val LISTENING_ENABLED = "listening_enabled"
    const val MONITORED_PACKAGES = "monitored_packages"
    const val AUTO_POST = "auto_post_enabled"
    const val HIDE_BALANCES = "hide_balances"
    /** hides only the card balance on the home page (spending lists stay visible) */
    const val HIDE_CARD_BALANCE = "hide_card_balance"
    const val THEME = "theme"                       // system | light | dark
    const val ONBOARDING_DONE = "onboarding_done"
    const val LOW_BALANCE_THRESHOLD = "low_balance_threshold"
    const val SYSTEM_NOTIFICATIONS = "system_notifications"
    const val CLOUD_SYNC_CONSENT = "cloud_sync_consent"
    const val TELEGRAM_CONSENT = "telegram_consent"
    const val AI_REMOTE_CONSENT = "ai_remote_consent"
    const val TEMPLATE_UPDATE_URL = "template_update_url"
    /** share of the monthly money kept as savings (0..60, default 20) */
    const val SAVING_PCT = "saving_pct"
    /** money (halalas) the person puts on this card each month (salary / allowance); 0 = not set */
    fun monthlyAmount(accountId: Long) = "monthly_amount_$accountId"
    /** Card network recognised when the card was linked (mada / visa / ...); the card number itself is never stored. */
    fun cardNetwork(accountId: Long) = "card_network_$accountId"
    fun alert(t: NotificationType) = "alert_${t.name}"
    /** "1" while the user has not entered a starting balance for this account; the first bank-reported balance fills it in. */
    fun baselinePending(accountId: Long) = "baseline_pending_$accountId"
}

class SettingsRepository(private val db: AppDatabase) {
    private val dao get() = db.misc()
    val all: Flow<Map<String, String>> = dao.observeSettings().map { l -> l.associate { it.key to it.value } }

    suspend fun get(key: String): String? = dao.setting(key)
    suspend fun put(key: String, value: String) = dao.putSetting(AppSettingEntity(key, value))
    suspend fun getBool(key: String, default: Boolean): Boolean = get(key)?.let { it == "1" } ?: default
    suspend fun putBool(key: String, v: Boolean) = put(key, if (v) "1" else "0")
    suspend fun getLong(key: String, default: Long): Long = get(key)?.toLongOrNull() ?: default

    suspend fun monitoredPackages(): Set<String> = get(SettingKeys.MONITORED_PACKAGES)?.split(",")?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
    suspend fun setMonitoredPackages(p: Set<String>) = put(SettingKeys.MONITORED_PACKAGES, p.joinToString(","))
    suspend fun alertEnabled(t: NotificationType): Boolean = getBool(SettingKeys.alert(t), true)
}

fun Map<String, String>.bool(key: String, default: Boolean) = this[key]?.let { it == "1" } ?: default

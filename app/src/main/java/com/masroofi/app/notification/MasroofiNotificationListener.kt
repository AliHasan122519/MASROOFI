package com.masroofi.app.notification

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.masroofi.app.container
import com.masroofi.app.data.repo.SettingKeys
import com.masroofi.app.domain.parser.RawMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Receives system notifications after the user grants "Notification access" in Android settings. It works with the app closed
 * and costs essentially no battery: Android calls [onNotificationPosted] only when a notification arrives (no polling, no wake
 * locks, no foreground service, no periodic job). Each call does a few in-memory checks first; a notification is only read into
 * storage when it comes from a known bank app, an app the user added, or an SMS app AND the text is recognised as a bank message.
 * Nothing leaves the device.
 */
class MasroofiNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** In-memory copy of the (tiny) filter configuration so that unrelated notifications cost no database access. */
    @Volatile private var cfg: Config? = null
    private class Config(val enabled: Boolean, val monitored: Set<String>, val known: Set<String>, val loadedAt: Long)

    companion object {
        private const val CONFIG_TTL_MS = 60_000L
        val SMS_PACKAGES = setOf(
            "com.google.android.apps.messaging", "com.samsung.android.messaging", "com.android.mms", "com.android.messaging",
            "com.miui.mms", "com.oneplus.mms", "com.oppo.mms", "com.coloros.mms", "com.oplus.mms"
        )
    }

    private suspend fun config(): Config {
        val now = System.currentTimeMillis()
        cfg?.takeIf { now - it.loadedAt < CONFIG_TTL_MS }?.let { return it }
        val c = applicationContext.container
        val fresh = Config(
            enabled = c.settings.getBool(SettingKeys.LISTENING_ENABLED, true),
            monitored = c.settings.monitoredPackages(),
            known = runCatching { c.templates.definitions().flatMap { it.packages }.toSet() }.getOrDefault(emptySet()),
            loadedAt = now
        )
        cfg = fresh
        return fresh
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val n = sbn.notification ?: return
        if (n.flags and (Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE) != 0) return
        val extras = n.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val big = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.joinToString("\n") { it.toString() }
        val body = (listOfNotNull(big, text, lines).firstOrNull { it.isNotBlank() } ?: return).take(4000)
        // every bank operation carries an amount, so a message without any digit can never be one
        if (body.none { it.isDigit() }) return
        val pkg = sbn.packageName
        val key = sbn.key
        val postTime = sbn.postTime
        scope.launch {
            val cfg = config()
            val diag = applicationContext
            if (!cfg.enabled) { NotificationDiag.record(diag, pkg, NotificationDiag.Verdict.LISTENING_OFF); return@launch }
            val isSms = pkg in SMS_PACKAGES
            val trusted = pkg in cfg.monitored || pkg in cfg.known
            if (!trusted && !isSms) { NotificationDiag.record(diag, pkg, NotificationDiag.Verdict.UNKNOWN_APP); return@launch }
            val c = applicationContext.container
            val msg = RawMessage(pkg, title, body, postTime, key)
            if (!trusted) {
                // SMS apps carry private messages: only continue when the sender/text is recognised as a known bank.
                if (c.templates.parser().detectBySender(msg) == null) { NotificationDiag.record(diag, pkg, NotificationDiag.Verdict.SMS_NOT_BANK); return@launch }   // the sender id must be a bank; text alone can be forged
            }
            val r = runCatching { c.ingestor.ingest(msg) }.getOrNull()
            val read = r?.capturedId != null
            NotificationDiag.record(diag, pkg, if (read) NotificationDiag.Verdict.RECORDED else NotificationDiag.Verdict.NOT_FINANCIAL)
        }
    }

    override fun onListenerConnected() {
        cfg = null
        NotificationDiag.connected(applicationContext)
        scope.launch { runCatching { applicationContext.container.ingestor.processUnprocessed() } }
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}

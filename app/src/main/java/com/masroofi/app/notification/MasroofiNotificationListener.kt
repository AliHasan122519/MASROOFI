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
 * Receives system notifications after the user grants "Notification access" in Android settings AND turns the feature on
 * inside the app. Only apps the user selected (plus recognised SMS apps for bank senders) are considered; everything else
 * is ignored without being read into storage. Nothing leaves the device.
 */
class MasroofiNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    companion object {
        val SMS_PACKAGES = setOf(
            "com.google.android.apps.messaging", "com.samsung.android.messaging", "com.android.mms", "com.android.messaging",
            "com.miui.mms", "com.oneplus.mms", "com.oppo.mms", "com.coloros.mms"
        )
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val extras = n.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val big = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.joinToString("\n") { it.toString() }
        val body = listOfNotNull(big, text, lines).firstOrNull { it.isNotBlank() } ?: return
        val pkg = sbn.packageName
        val key = sbn.key
        val postTime = sbn.postTime
        scope.launch {
            val c = applicationContext.container
            if (!c.settings.getBool(SettingKeys.LISTENING_ENABLED, false)) return@launch
            val monitored = c.settings.monitoredPackages()
            val isSms = pkg in SMS_PACKAGES
            if (pkg !in monitored && !isSms) return@launch
            val msg = RawMessage(pkg, title, body, postTime, key)
            if (isSms && pkg !in monitored) {
                // SMS apps carry private messages: only continue when the sender/text is recognised as a known bank.
                if (c.templates.parser().detectTemplate(msg) == null) return@launch
            }
            runCatching { c.ingestor.ingest(msg) }
        }
    }

    override fun onListenerConnected() {
        scope.launch { runCatching { applicationContext.container.ingestor.processUnprocessed() } }
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}

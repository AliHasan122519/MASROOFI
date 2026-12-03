package com.masroofi.app.work

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.service.notification.NotificationListenerService
import androidx.work.*
import com.masroofi.app.container
import com.masroofi.app.notification.MasroofiNotificationListener

/**
 * Battery policy: the app never polls. Bank notifications are delivered by Android to [MasroofiNotificationListener] only when
 * they arrive (no wake locks, no foreground service, no periodic jobs). The only background work is a single one-off job after
 * reboot/start that finishes anything captured but not yet processed.
 */
object Scheduler {
    fun cancelLegacyPeriodic(context: Context) {
        // never let housekeeping crash app start-up (e.g. WorkManager not ready)
        runCatching {
            val wm = WorkManager.getInstance(context)
            listOf("bill_reminders", "process_pending", "budget_check").forEach { wm.cancelUniqueWork(it) }
        }
    }
    fun runPendingNow(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork("process_pending_now", ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<ProcessPendingWorker>().build())
    }
}

/** Re-processes captured notifications that were saved but not finished (crash / reboot safety net). Runs once, then stops. */
class ProcessPendingWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result = runCatching { applicationContext.container.ingestor.processUnprocessed(); Result.success() }.getOrElse { Result.retry() }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        Scheduler.runPendingNow(context)
        runCatching { NotificationListenerService.requestRebind(ComponentName(context, MasroofiNotificationListener::class.java)) }
    }
}

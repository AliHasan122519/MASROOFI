package com.masroofi.app.work

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.service.notification.NotificationListenerService
import androidx.work.*
import com.masroofi.app.container
import com.masroofi.app.core.Money
import com.masroofi.app.core.Periods
import com.masroofi.app.domain.model.NotificationType
import com.masroofi.app.notification.MasroofiNotificationListener
import java.util.concurrent.TimeUnit

object Scheduler {
    fun scheduleAll(context: Context) {
        val wm = WorkManager.getInstance(context)
        wm.enqueueUniquePeriodicWork("bill_reminders", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<BillReminderWorker>(12, TimeUnit.HOURS).build())
        wm.enqueueUniquePeriodicWork("process_pending", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<ProcessPendingWorker>(30, TimeUnit.MINUTES).build())
        wm.enqueueUniquePeriodicWork(
            "budget_check", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<BudgetCheckWorker>(6, TimeUnit.HOURS).build()
        )
    }
    fun runPendingNow(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork("process_pending_now", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<ProcessPendingWorker>().build())
    }
}

/** Re-processes captured notifications that were saved but not finished (crash / reboot safety net). */
class ProcessPendingWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result = runCatching { applicationContext.container.ingestor.processUnprocessed(); Result.success() }.getOrElse { Result.retry() }
}

class BudgetCheckWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result = runCatching { applicationContext.container.alerts.checkBudgets(null); Result.success() }.getOrElse { Result.retry() }
}

class BillReminderWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val c = applicationContext.container
        val now = System.currentTimeMillis()
        val today = Periods.startOfDay(Periods.today(now))
        for (b in c.db.planning().activeBills()) {
            val dueDay = Periods.startOfDay(Periods.today(b.dueDate))
            val daysLeft = ((dueDay - today) / 86_400_000L).toInt()
            when {
                daysLeft < 0 -> c.alerts.alert(NotificationType.BILL_DUE, "فاتورة متأخرة: ${b.name}", "استحقت منذ ${-daysLeft} يوم • ${Money.formatSar(b.amount)}", "bill-${b.id}-${b.dueDate}-overdue")
                daysLeft <= b.reminderDays -> c.alerts.alert(
                    NotificationType.BILL_DUE, "موعد فاتورة: ${b.name}",
                    (if (daysLeft == 0) "تستحق اليوم" else "تستحق بعد $daysLeft يوم") + " • ${Money.formatSar(b.amount)}", "bill-${b.id}-${b.dueDate}"
                )
            }
        }
        return Result.success()
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        Scheduler.scheduleAll(context)
        Scheduler.runPendingNow(context)
        runCatching { NotificationListenerService.requestRebind(ComponentName(context, MasroofiNotificationListener::class.java)) }
    }
}

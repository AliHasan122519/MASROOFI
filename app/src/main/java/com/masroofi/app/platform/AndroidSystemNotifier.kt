package com.masroofi.app.platform

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.masroofi.app.MainActivity
import com.masroofi.app.R
import com.masroofi.app.data.repo.SystemNotifier
import com.masroofi.app.domain.model.NotificationType

class AndroidSystemNotifier(private val context: Context) : SystemNotifier {
    companion object {
        const val CH_TX = "transactions"
        const val CH_ALERTS = "alerts"
        const val CH_BILLS = "bills"
    }

    init {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CH_TX, context.getString(R.string.channel_transactions), NotificationManager.IMPORTANCE_DEFAULT))
            nm.createNotificationChannel(NotificationChannel(CH_ALERTS, context.getString(R.string.channel_alerts), NotificationManager.IMPORTANCE_HIGH))
            nm.createNotificationChannel(NotificationChannel(CH_BILLS, context.getString(R.string.channel_bills), NotificationManager.IMPORTANCE_DEFAULT))
        }
    }

    override fun show(type: NotificationType, title: String, body: String, id: Int) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val channel = when (type) {
            NotificationType.NEW_TRANSACTION, NotificationType.INCOMING, NotificationType.DEBIT -> CH_TX
            NotificationType.BILL_DUE -> CH_BILLS
            else -> CH_ALERTS
        }
        val pi = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        // Amounts are hidden on the lock screen: the public version carries no financial details.
        val public = NotificationCompat.Builder(context, channel).setSmallIcon(R.drawable.ic_stat_masroofi).setContentTitle(context.getString(R.string.app_name)).setContentText("لديك تنبيه مالي جديد").build()
        val n = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_masroofi).setContentTitle(title).setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(public)
            .setContentIntent(pi).setAutoCancel(true).build()
        runCatching { NotificationManagerCompat.from(context).notify(id, n) }
    }
}

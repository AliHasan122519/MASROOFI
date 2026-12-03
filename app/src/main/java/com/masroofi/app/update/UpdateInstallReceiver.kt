package com.masroofi.app.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import com.masroofi.app.MasroofiApp

/** Receives Android's installer result. When the system needs the person's confirmation it shows its own dialog from here. */
class UpdateInstallReceiver : BroadcastReceiver() {
    companion object { const val ACTION = "com.masroofi.app.UPDATE_RESULT" }

    @Suppress("DEPRECATION")
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val updates = (context.applicationContext as? MasroofiApp)?.container?.updates ?: return
        if (!updates.isCurrentSession(intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1))) return   // not our install session
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
            (context.applicationContext as? MasroofiApp)?.container?.updates?.onConfirmNeeded(confirm)
            return
        }
        (context.applicationContext as? MasroofiApp)?.container?.updates?.onInstallResult(status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
    }
}

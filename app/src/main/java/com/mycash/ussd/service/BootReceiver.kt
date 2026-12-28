package com.mycash.ussd.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.mycash.ussd.MyCashApp

/** Restarts offline monitoring and resumes persisted QUEUED transfers after boot or app update. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != "android.intent.action.QUICKBOOT_POWERON" &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }

        try {
            MyCashForegroundService.start(context.applicationContext)
            (context.applicationContext as? MyCashApp)?.queue?.recoverQueued()
        } catch (t: Throwable) {
            Log.e(TAG, "Boot recovery failed", t)
        }
    }

    companion object {
        private const val TAG = "BootReceiver"
    }
}

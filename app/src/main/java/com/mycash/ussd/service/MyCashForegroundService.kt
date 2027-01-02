package com.mycash.ussd.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.mycash.ussd.MainActivity
import com.mycash.ussd.MyCashApp
import android.app.KeyguardManager

/** Keeps mycash ussd alive in the background with a quiet ongoing notification. */
class MyCashForegroundService : Service() {

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action
            val app = context?.applicationContext as? MyCashApp
            if (action == Intent.ACTION_USER_PRESENT) {
                app?.queue?.recoverQueued()
                return
            }
            if (action == Intent.ACTION_SCREEN_ON) {
                val km = context?.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                val locked = km != null && (
                    km.isKeyguardLocked ||
                        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && km.isDeviceLocked)
                    )
                if (!locked) app?.queue?.recoverQueued()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("mycash ussd: active")
            .setContentText("Watching offline for matching payment SMS.")
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setSilent(true)
            .build()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Unable to enter foreground state", t)
            stopSelf()
            return START_NOT_STICKY
        }
        runCatching {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_SCREEN_ON)
            }
            registerReceiver(unlockReceiver, filter)
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        runCatching { unregisterReceiver(unlockReceiver) }
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "mycash ussd service",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps offline SMS detection active."
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        private const val TAG = "MyCashForegroundService"
        private const val CHANNEL_ID = "mycash_service"
        private const val NOTIFICATION_ID = 1

        /**
         * Safe to call from Application, SMS receiver, or BootReceiver. Android 12+ can reject
         * background FGS starts; catch so an incoming SMS never crashes the receiver.
         */
        fun start(context: Context) {
            runCatching {
                val intent = Intent(context.applicationContext, MyCashForegroundService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.applicationContext.startForegroundService(intent)
                } else {
                    context.applicationContext.startService(intent)
                }
            }.onFailure {
                Log.w(TAG, "Foreground service start deferred (system background restriction): ${it.message}")
            }
        }
    }
}

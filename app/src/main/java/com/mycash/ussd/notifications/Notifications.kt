package com.mycash.ussd.notifications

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
import com.mycash.ussd.MainActivity
import com.mycash.ussd.data.SettingsStore
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

enum class NotificationCategory {
    SENT,
    RECEIVED,
    REVIEW,
    FAILED
}

object Notifications {
    private const val CHANNEL_TRANSFERS = "mycash_transfers"
    private const val CHANNEL_LOW_BALANCE = "mycash_low_balance"
    private val nextId = AtomicInteger(100)

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val transfers = NotificationChannel(
            CHANNEL_TRANSFERS,
            "MyCash transfers",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Alerts when payments are matched, sent, or fail."
        }

        val lowBalance = NotificationChannel(
            CHANNEL_LOW_BALANCE,
            "Low balance alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Warns when your balance drops below your threshold."
        }

        manager.createNotificationChannel(transfers)
        manager.createNotificationChannel(lowBalance)
    }

    fun notifyTransfer(
        context: Context,
        category: NotificationCategory,
        title: String,
        message: String,
        settings: SettingsStore? = null
    ) {
        val store = settings ?: SettingsStore(context)
        val shouldNotify = when (category) {
            NotificationCategory.SENT -> store.isNotifyCustomerSent()
            NotificationCategory.RECEIVED -> store.isNotifyPaymentReceived()
            NotificationCategory.REVIEW -> store.isNotifyUnknownPayment()
            NotificationCategory.FAILED -> store.isNotifyFailed()
        }
        if (!shouldNotify) return
        if (!canPost(context)) return
        ensureChannels(context)
        val id = nextId.incrementAndGet()
        val notification = NotificationCompat.Builder(context, CHANNEL_TRANSFERS)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(openAppIntent(context, id))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(id, notification)
    }

    fun notifyLowBalance(
        context: Context,
        provider: String,
        balance: Double,
        threshold: Double,
        settings: SettingsStore? = null
    ) {
        val store = settings ?: SettingsStore(context)
        if (!store.isNotifyLowBalance()) return
        if (!canPost(context)) return
        ensureChannels(context)
        val msg = String.format(
            Locale.US,
            "%s balance is $%.2f (below your $%.2f alert threshold).",
            provider,
            balance,
            threshold
        )
        val id = nextId.incrementAndGet()
        val notification = NotificationCompat.Builder(context, CHANNEL_LOW_BALANCE)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("Low balance: $provider")
            .setContentText(msg)
            .setStyle(NotificationCompat.BigTextStyle().bigText(msg))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openAppIntent(context, id))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(id, notification)
    }

    private fun openAppIntent(context: Context, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun canPost(context: Context): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }
}

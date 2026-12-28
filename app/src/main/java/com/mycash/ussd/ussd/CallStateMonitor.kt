package com.mycash.ussd.ussd

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay

/** Offline call-state guard so USSD does not dial during an active phone call on any SIM. */
class CallStateMonitor(private val context: Context) {
    fun isCallActive(): Boolean {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager ?: return false
        val subManager = runCatching { context.getSystemService(SubscriptionManager::class.java) }.getOrNull()
        val subIds = runCatching {
            subManager?.activeSubscriptionInfoList?.map { it.subscriptionId }
        }.getOrNull().orEmpty()

        if (subIds.isNotEmpty()) {
            return subIds.any { subId ->
                runCatching {
                    @Suppress("DEPRECATION")
                    tm.createForSubscriptionId(subId).callState != TelephonyManager.CALL_STATE_IDLE
                }.getOrDefault(false)
            }
        }
        @Suppress("DEPRECATION")
        return runCatching { tm.callState != TelephonyManager.CALL_STATE_IDLE }.getOrDefault(false)
    }

    /** Waits until all calls end or [timeoutMs] elapses; returns true only if calls have ended. */
    suspend fun awaitCallEnded(timeoutMs: Long = DEFAULT_CALL_TIMEOUT_MS, pollMs: Long = 1000L): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (isCallActive()) {
            if (System.currentTimeMillis() >= deadline) return false
            delay(pollMs)
        }
        return true
    }

    companion object {
        const val DEFAULT_CALL_TIMEOUT_MS = 180_000L
    }
}

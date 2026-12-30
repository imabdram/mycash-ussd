package com.mycash.ussd.ussd

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay

enum class CallStatus {
    ACTIVE,
    IDLE,
    UNKNOWN
}

/** Offline call-state guard so USSD does not dial during an active phone call on any SIM. */
class CallStateMonitor(private val context: Context) {
    fun callStatus(): CallStatus {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return CallStatus.UNKNOWN
        }
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            ?: return CallStatus.UNKNOWN
        val subManager = runCatching { context.getSystemService(SubscriptionManager::class.java) }.getOrNull()
        val subIds = runCatching {
            subManager?.activeSubscriptionInfoList?.map { it.subscriptionId }
        }.getOrNull().orEmpty()

        if (subIds.isNotEmpty()) {
            var readAny = false
            for (subId in subIds) {
                val state = runCatching {
                    @Suppress("DEPRECATION")
                    tm.createForSubscriptionId(subId).callState
                }.getOrNull() ?: continue
                readAny = true
                if (state != TelephonyManager.CALL_STATE_IDLE) return CallStatus.ACTIVE
            }
            return if (readAny) CallStatus.IDLE else CallStatus.UNKNOWN
        }
        val state = runCatching {
            @Suppress("DEPRECATION")
            tm.callState
        }.getOrNull() ?: return CallStatus.UNKNOWN
        return if (state != TelephonyManager.CALL_STATE_IDLE) CallStatus.ACTIVE else CallStatus.IDLE
    }

    /** Kept for compatibility; UNKNOWN is not "idle". Use [callStatus] to distinguish it. */
    fun isCallActive(): Boolean = callStatus() == CallStatus.ACTIVE

    /** Waits until all calls end or [timeoutMs] elapses; returns true only if calls have ended. */
    suspend fun awaitCallEnded(timeoutMs: Long = DEFAULT_CALL_TIMEOUT_MS, pollMs: Long = 1000L): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (true) {
            when (callStatus()) {
                CallStatus.IDLE -> return true
                CallStatus.UNKNOWN -> return false
                CallStatus.ACTIVE -> {
                    if (System.currentTimeMillis() >= deadline) return false
                    delay(pollMs)
                }
            }
        }
    }

    companion object {
        const val DEFAULT_CALL_TIMEOUT_MS = 180_000L
    }
}

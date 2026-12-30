package com.mycash.ussd.ussd

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.SubscriptionManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.mycash.ussd.data.SettingsStore
import com.mycash.ussd.data.TransactionDao
import com.mycash.ussd.notifications.NotificationCategory
import com.mycash.ussd.notifications.Notifications
import com.mycash.ussd.sms.PhoneNormalizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Collections
import java.util.Locale
import kotlin.math.roundToLong

data class ActiveUssdSession(
    val transactionId: Long,
    val pin: String,
    val expectedCode: String,
    val createdAt: Long = System.currentTimeMillis(),
    val completed: CompletableDeferred<Boolean> = CompletableDeferred(),
    @Volatile var pinTextEntered: Boolean = false,
    @Volatile var pinEntered: Boolean = false,
    @Volatile var pinClickAttempts: Int = 0,
    @Volatile var confirmSent: Boolean = false,
    @Volatile var lastPinAttemptAt: Long = 0L,
    @Volatile var resultMessage: String? = null
) {
    companion object {
        const val SESSION_MAX_AGE_MS = UssdTimeouts.SESSION_MAX_AGE_MS
    }
}

/** Single timeout budget so the accessibility session always outlives the queue waits. */
object UssdTimeouts {
    const val PIN_WAIT_MS = 35_000L
    const val RESULT_WAIT_MS = 45_000L
    const val SESSION_MAX_AGE_MS = PIN_WAIT_MS + RESULT_WAIT_MS + 15_000L
}

object UssdSessionHolder {
    @Volatile
    var active: ActiveUssdSession? = null
}

/** Single-file offline queue so two USSD PIN dialogs never collide. */
class UssdQueue(
    private val context: Context,
    private val transactionDao: TransactionDao,
    private val settings: SettingsStore
) {
    private val callMonitor = CallStateMonitor(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val channel = Channel<Long>(Channel.UNLIMITED)
    private val inFlight: MutableSet<Long> = Collections.synchronizedSet(mutableSetOf<Long>())

    init {
        scope.launch {
            // Orphaned SENDING rows from a crashed/killed process are never auto-resend (money may have moved);
            // mark them FAILED with a clear note so the user can review and tap Retry in Activity.
            runCatching { transactionDao.failInterruptedSending() }
            enqueuePersistedQueued()
            delay(STARTUP_SETTLE_MS)

            for (txId in channel) {
                try {
                    process(txId)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    Log.e(TAG, "Unexpected queue error for transaction $txId", t)
                    runCatching {
                        transactionDao.updateStatus(txId, "FAILED", "Queue error: ${t.message ?: "unexpected error"}")
                    }
                } finally {
                    inFlight.remove(txId)
                }
                // Let the modem close the previous USSD session before dialing the next code.
                delay(INTER_SEND_SETTLE_MS)
            }
        }
    }

    fun enqueue(transactionId: Long) {
        if (!inFlight.add(transactionId)) return
        val sent = channel.trySend(transactionId)
        if (!sent.isSuccess) inFlight.remove(transactionId)
    }

    fun isInFlight(transactionId: Long): Boolean = inFlight.contains(transactionId)

    /** Idempotently re-enqueues QUEUED rows from Room (safe to call on app foreground / boot / SMS). */
    fun recoverQueued() {
        scope.launch { enqueuePersistedQueued() }
    }

    private suspend fun enqueuePersistedQueued() {
        runCatching {
            transactionDao.getQueuedIds().forEach { enqueue(it) }
        }
    }

    private suspend fun process(txId: Long) {
        val tx = transactionDao.getById(txId) ?: return
        if (tx.status != "QUEUED") return
        val isSahalSend = tx.channel == "SAHAL"
        val label = if (isSahalSend) "Sahal" else "MyCash"

        if (!tx.amount.isFinite() || tx.amount <= 0.0) {
            markFailed(txId, label, "Invalid amount", code = null)
            return
        }
        // Only SMS/auto rows obey the auto-send switch; manual sends stay allowed.
        if (tx.provider != "MANUAL" && !settings.autoSendEnabled.value) {
            transactionDao.updateStatus(txId, "PAUSED", "Auto-send is turned off")
            return
        }
        val target = tx.targetNumber?.let { PhoneNormalizer.normalize(it) }?.takeIf { it.length >= 6 }
        if (target == null) {
            markFailed(txId, label, "Missing or invalid target number", code = null)
            return
        }

        // Sahal sends use ONLY the Sahal PIN (never fall back to MyCash PIN, which locks wallets on retries).
        val pin = (if (isSahalSend) settings.getSahalPin() else settings.getPin())
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        if (pin == null) {
            val msg = if (isSahalSend) {
                "Sahal PIN is not set. Save it in Settings before sending via Sahal."
            } else {
                "MyCash PIN is not set. Save it in Settings before sending via MyCash."
            }
            markFailed(txId, label, msg, code = null)
            return
        }
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_PHONE_STATE)
            != PackageManager.PERMISSION_GRANTED
        ) {
            markFailed(txId, label, "Phone permission missing (READ_PHONE_STATE)", code = null)
            return
        }
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.CALL_PHONE)
            != PackageManager.PERMISSION_GRANTED
        ) {
            markFailed(txId, label, "CALL_PHONE permission missing", code = null)
            return
        }

        val code = buildUssdCode(tx.channel, target, tx.amount)
        val simSlot = if (isSahalSend) settings.getGolisSimSlot() else settings.getSelectedSimSlot()

        var attempt = 1
        while (attempt <= MAX_ATTEMPTS) {
            when (callMonitor.callStatus()) {
                CallStatus.ACTIVE -> {
                    transactionDao.updateStatus(txId, "QUEUED", "Waiting for active call to end")
                    val ended = callMonitor.awaitCallEnded(CALL_WAIT_TIMEOUT_MS)
                    if (!ended) {
                        val note = when (callMonitor.callStatus()) {
                            CallStatus.UNKNOWN -> "Cannot read phone call state (READ_PHONE_STATE missing or telephony unavailable)"
                            else -> "Phone call still in progress after 3 minutes. Tap Retry when free."
                        }
                        markFailed(txId, label, note, code)
                        return
                    }
                }
                CallStatus.UNKNOWN -> {
                    markFailed(txId, label, "Cannot read phone call state (READ_PHONE_STATE missing or telephony unavailable)", code)
                    return
                }
                CallStatus.IDLE -> Unit
            }

            // Atomic transition: only one worker/retry can move this row from QUEUED to SENDING.
            val dialingNote = "Dialing $code on SIM ${if (simSlot >= 0) (simSlot + 1).toString() else "Default"}"
            if (transactionDao.markSendingIfQueued(txId, dialingNote) == 0) return

            when (val result = runAttempt(txId, code, target, pin, simSlot)) {
                is AttemptResult.Submitted -> {
                    val note = buildString {
                        append("Carrier confirmed")
                        result.message?.takeIf { it.isNotBlank() }?.let { append(": $it") }
                    }
                    transactionDao.updateStatus(txId, "SENT", note)
                    runCatching {
                        Notifications.notifyTransfer(
                            context,
                            NotificationCategory.SENT,
                            "$label sent",
                            result.message?.takeIf { it.isNotBlank() }?.let { "$code — $it" } ?: "$code confirmed by carrier",
                            settings
                        )
                    }
                    return
                }

                is AttemptResult.Unconfirmed -> {
                    // PIN was submitted but no final carrier result was read: money may or may not have moved.
                    // Never mark SENT and never auto-retry; save UNCONFIRMED so Retry is available after checking balance.
                    transactionDao.updateStatus(txId, "UNCONFIRMED", result.message)
                    runCatching {
                        Notifications.notifyTransfer(
                            context,
                            NotificationCategory.REVIEW,
                            "$label unconfirmed — check balance",
                            "$code: ${result.message}",
                            settings
                        )
                    }
                    return
                }

                is AttemptResult.Failed -> {
                    val currentStatus = transactionDao.getById(txId)?.status ?: return
                    if (currentStatus != "SENDING") return
                    if (result.canAutoRetry && attempt < MAX_ATTEMPTS) {
                        transactionDao.updateStatus(
                            txId,
                            "QUEUED",
                            "Auto-retry in ${AUTO_RETRY_DELAY_MS / 1000}s: ${result.message}"
                        )
                        delay(AUTO_RETRY_DELAY_MS)
                        attempt++
                        continue
                    }
                    val finalMessage = if (attempt > 1) "After auto-retry: ${result.message}" else result.message
                    markFailed(txId, label, finalMessage, code)
                    return
                }
            }
        }
    }

    private suspend fun markFailed(txId: Long, label: String, message: String, code: String?) {
        transactionDao.updateStatus(txId, "FAILED", message)
        runCatching {
            Notifications.notifyTransfer(
                context,
                NotificationCategory.FAILED,
                "$label failed",
                if (code.isNullOrEmpty()) message else "$code: $message",
                settings
            )
        }
    }

    private suspend fun runAttempt(
        txId: Long,
        code: String,
        target: String,
        pin: String,
        simSlot: Int
    ): AttemptResult {
        // Never dial on the wrong SIM: require a resolved PhoneAccountHandle before any ACTION_CALL.
        val handle = findPhoneAccountHandle(simSlot)
            ?: return AttemptResult.Failed(
                message = if (simSlot >= 0) {
                    "SIM ${simSlot + 1} is not available for calls (check SIM slot in Settings, SIM insertion, and Phone permission)"
                } else {
                    "System default SIM is unavailable for USSD (select SIM 1 or SIM 2 in Settings)"
                },
                canAutoRetry = true
            )

        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        var partialLock: PowerManager.WakeLock? = null
        var screenLock: PowerManager.WakeLock? = null
        val session = ActiveUssdSession(
            transactionId = txId,
            pin = pin,
            expectedCode = code
        )

        try {
            runCatching {
                partialLock = powerManager?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKELOCK_TAG)
                    ?.apply {
                        setReferenceCounted(false)
                        acquire(UssdTimeouts.PIN_WAIT_MS + UssdTimeouts.RESULT_WAIT_MS + 20_000L)
                    }
            }
            if (powerManager?.isInteractive == false) {
                runCatching {
                    @Suppress("DEPRECATION")
                    screenLock = powerManager.newWakeLock(
                        PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
                        "$WAKELOCK_TAG:screen"
                    ).apply {
                        setReferenceCounted(false)
                        acquire(20_000L)
                    }
                }
                delay(800)
            }

            UssdSessionHolder.active = session

            try {
                startDialIntent(code, handle)
            } catch (t: Throwable) {
                return AttemptResult.Failed(
                    "Dialer launch failed: ${t.message ?: t.javaClass.simpleName}",
                    canAutoRetry = true
                )
            }

            val pinPhaseDone = withTimeoutOrNull(UssdTimeouts.PIN_WAIT_MS) {
                while (!session.pinEntered && !session.completed.isCompleted) {
                    delay(200)
                }
                true
            }
            if (pinPhaseDone == null) {
                val msg = if (session.pinTextEntered) {
                    "PIN entered but Send could not be tapped before timeout"
                } else {
                    "Timed out waiting for USSD PIN dialog (check screen lock or SIM prompt)"
                }
                return AttemptResult.Failed(msg, canAutoRetry = true)
            }
            if (session.completed.isCompleted && !session.pinEntered) {
                return AttemptResult.Failed(
                    session.resultMessage ?: "USSD session ended before PIN submission",
                    canAutoRetry = false
                )
            }

            // PIN was submitted via Send: stay in session and watch carrier reply instead of marking SENT instantly.
            val confirmed = withTimeoutOrNull(UssdTimeouts.RESULT_WAIT_MS) {
                while (!session.completed.isCompleted) {
                    delay(200)
                }
                session.completed.await()
            }
            return when (confirmed) {
                true -> AttemptResult.Submitted(message = session.resultMessage)
                false -> AttemptResult.Failed(
                    message = session.resultMessage ?: "Carrier rejected or cancelled the USSD request",
                    canAutoRetry = false
                )
                null -> {
                    // Last-chance read: some carriers show the final result briefly or in a window we sampled late.
                    val late = scanFinalResultNow(session)
                    when (late) {
                        true -> AttemptResult.Submitted(message = session.resultMessage)
                        false -> AttemptResult.Failed(
                            message = session.resultMessage ?: "Carrier rejected or cancelled the USSD request",
                            canAutoRetry = false
                        )
                        null -> AttemptResult.Unconfirmed(
                            "PIN submitted for $code but carrier reply was not read in time. Check wallet balance/SMS before retrying."
                        )
                    }
                }
            }
        } finally {
            // Close lingering USSD dialogs so they don't block the retry or next queued payment.
            MyCashAccessibilityService.instance?.let { service ->
                runCatching { service.dismissDialogSafely(session) }
            }
            if (UssdSessionHolder.active === session) {
                UssdSessionHolder.active = null
            }
            runCatching { partialLock?.let { if (it.isHeld) it.release() } }
            runCatching { screenLock?.let { if (it.isHeld) it.release() } }
        }
    }

    private fun startDialIntent(code: String, handle: PhoneAccountHandle) {
        val intent = Intent(Intent.ACTION_CALL, Uri.parse("tel:${Uri.encode(code)}")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, handle)
        }
        // AccessibilityService context has elevated background-activity privileges on most Android builds;
        // fall back to application context if unavailable or rejected.
        val service = MyCashAccessibilityService.instance
        if (service != null) {
            try {
                service.startActivity(intent)
                return
            } catch (t: Throwable) {
                Log.w(TAG, "Accessibility-context dial failed, falling back to app context", t)
            }
        }
        context.startActivity(intent)
    }

    /** One last synchronous scan before giving up as UNCONFIRMED (handles missed/late accessibility events). */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun scanFinalResultNow(session: ActiveUssdSession): Boolean? {
        if (session.completed.isCompleted) return runCatching { session.completed.getCompleted() }.getOrNull()
        val service = MyCashAccessibilityService.instance ?: return null
        for (root in service.currentUssdRoots()) {
            val pkg = runCatching { root.packageName?.toString() }.getOrNull()
            val text = runCatching { service.collectVisibleText(root) }.getOrNull().orEmpty().trim()
            if (text.isEmpty()) continue
            val trustedWindow = service.isTrustedPackage(pkg)
            if (!trustedWindow) continue
            if (!MyCashAccessibilityService.belongsToSession(session.expectedCode, text, trustedWindow)) continue
            if (MyCashAccessibilityService.isPinPromptText(text) || MyCashAccessibilityService.isConfirmPromptText(text)) continue

            val looksUssd = MyCashAccessibilityService.looksLikeUssd(text)
            if (!looksUssd) continue

            if (MyCashAccessibilityService.isCarrierFailureText(text)) {
                session.resultMessage = MyCashAccessibilityService.summarize(text)
                session.completed.complete(false)
                runCatching { service.dismissDialogSafely(session) }
                return false
            }
            if (MyCashAccessibilityService.isCarrierSuccessText(text)) {
                session.resultMessage = MyCashAccessibilityService.summarize(text)
                session.completed.complete(true)
                runCatching { service.dismissDialogSafely(session) }
                return true
            }
        }
        return null
    }

    @SuppressLint("MissingPermission")
    private fun findPhoneAccountHandle(simSlot: Int): PhoneAccountHandle? {
        if (simSlot < -1) return null
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_PHONE_STATE)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return null
        }
        val telecom = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager ?: return null
        val subManager = runCatching { context.getSystemService(SubscriptionManager::class.java) }.getOrNull()
            ?: return null
        val activeSubs = runCatching { subManager.activeSubscriptionInfoList }.getOrNull()

        val targetSubId: Int = (if (simSlot >= 0) {
            activeSubs?.firstOrNull { it.simSlotIndex == simSlot }?.subscriptionId
                ?: runCatching {
                    subManager.getActiveSubscriptionInfoForSimSlotIndex(simSlot)?.subscriptionId
                }.getOrNull()
        } else {
            val defaultSubId = runCatching { SubscriptionManager.getDefaultVoiceSubscriptionId() }.getOrNull()
            when {
                defaultSubId != null && defaultSubId != SubscriptionManager.INVALID_SUBSCRIPTION_ID &&
                    (activeSubs == null || activeSubs.any { it.subscriptionId == defaultSubId }) -> defaultSubId
                activeSubs?.size == 1 -> activeSubs.first().subscriptionId
                else -> null
            }
        }) ?: return null

        val accounts = runCatching { telecom.callCapablePhoneAccounts }.getOrNull().orEmpty()
        return accounts.firstOrNull { accountMatchesSubId(it.id, targetSubId) }
    }

    private sealed class AttemptResult {
        data class Submitted(val message: String?) : AttemptResult()
        data class Unconfirmed(val message: String) : AttemptResult()
        data class Failed(val message: String, val canAutoRetry: Boolean) : AttemptResult()
    }

    companion object {
        private const val TAG = "UssdQueue"
        private const val WAKELOCK_TAG = "mycash:ussd"
        private const val AUTO_RETRY_DELAY_MS = 10_000L
        private const val MAX_ATTEMPTS = 2
        private const val INTER_SEND_SETTLE_MS = 4_000L
        private const val STARTUP_SETTLE_MS = 2_000L
        private const val CALL_WAIT_TIMEOUT_MS = CallStateMonitor.DEFAULT_CALL_TIMEOUT_MS

        /** Matches Telecom PhoneAccountHandle IDs to SubscriptionManager subscription IDs. */
        fun accountMatchesSubId(accountId: String, subId: Int): Boolean =
            accountId == subId.toString() || accountId.substringAfterLast(':') == subId.toString()

        /** Builds the exact USSD string used for a transaction (also shown in activity details). */
        fun buildUssdCode(channel: String, target: String, amount: Double): String {
            val amountStr = formatAmountForUssd(amount)
            return if (channel == "SAHAL") {
                if (PhoneNormalizer.isGolisMerchantNumber(target)) "*884*$target*$amountStr#"
                else "*883*$target*$amountStr#"
            } else {
                if (PhoneNormalizer.isMerchantNumber(target)) "*926*$target*$amountStr#"
                else "*928*$target*$amountStr#"
            }
        }

        /**
         * Formats USD for carrier USSD (no "." key):
         * - Below $1: 3 digits with cents padded, e.g. 0.1 -> "010", 0.25 -> "025", 0.5 -> "050"
         * - $1 and above: "*" replaces the decimal point, e.g. 2.5 -> "2*5", 3.65 -> "3*65"
         * - Whole amounts stay plain, e.g. 5 -> "5"
         */
        fun formatAmountForUssd(amount: Double): String {
            val cents = (amount * 100).roundToLong().coerceAtLeast(0L)
            if (cents < 100L) {
                return String.format(Locale.US, "%03d", cents)
            }
            val whole = cents / 100L
            val frac = cents % 100L
            if (frac == 0L) return whole.toString()
            val fracText = String.format(Locale.US, "%02d", frac).trimEnd('0')
            return "$whole*$fracText"
        }
    }
}

package com.mycash.ussd.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import com.mycash.ussd.MyCashApp
import com.mycash.ussd.ussd.MyCashAccessibilityService
import com.mycash.ussd.data.CustomerEntity
import com.mycash.ussd.data.TransactionEntity
import com.mycash.ussd.notifications.NotificationCategory
import com.mycash.ussd.notifications.Notifications
import com.mycash.ussd.service.MyCashForegroundService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) return

        val sender = messages.first().displayOriginatingAddress.orEmpty()
        val body = messages.joinToString("") { it.displayMessageBody.orEmpty() }
        if (body.isBlank()) return

        val app = context.applicationContext as MyCashApp
        val allowedSenders = app.settings.getAllowedSendersSet()

        // Strict sender verification: body text can never bypass the sender allow-list.
        if (!PaymentSmsParser.isSenderAllowed(sender, allowedSenders)) return

        val parsed = runCatching {
            PaymentSmsParser.parse(sender, body, app.settings.getMyCashSender())
        }.getOrNull()

        // An outgoing transfer receipt (carrier confirms money was sent) is not an incoming payment.
        // Use it to resolve a transaction whose USSD reply window was missed.
        if (parsed == null && isOutgoingReceipt(body)) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    resolveOutgoingReceipt(app, body)
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to resolve outgoing receipt", t)
                } finally {
                    pendingResult.finish()
                }
            }
            return
        }
        if (parsed == null) return
        val pendingResult = goAsync()

        // Keep the offline background service alive when payments arrive with the UI closed.
        MyCashForegroundService.start(context)
        app.queue.recoverQueued()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val txDao = app.database.transactionDao()
                if (txDao.existsByFingerprint(parsed.fingerprint)) return@launch

                // payMode = which wallet channel we SEND OUT to the customer on:
                // MyCash only -> send MyCash to customer.mycashNumber when they pay via Sahal/EVC/Zaad.
                // Sahal only  -> send Sahal to customer.sahalNumber when they pay via MyCash.
                // Both        -> auto-swap to the opposite wallet (MyCash in -> Sahal out, non-MyCash in -> MyCash out).
                // Customer matching still uses the incoming network's wallet column (item 13 rule).
                val incomingMyCash = parsed.provider == "MYCASH"
                val matches = findMatchingCustomers(app, parsed.senderPhone, incomingMyCash)
                val customer = matches.singleOrNull()
                val autoSend = app.settings.autoSendEnabled.value

                val routing = resolveRouting(
                    payMode = customer?.payMode ?: "BOTH",
                    incomingMyCash = incomingMyCash,
                    mycashNumber = customer?.mycashNumber,
                    sahalNumber = customer?.sahalNumber
                )
                val outgoingChannel = routing.channel
                val outgoingTarget = routing.targetNumber
                val modeAllowed = routing.modeAllowed

                val globalLimit = app.settings.getGlobalMaxSendLimit()
                val effectiveLimit = if (customer != null && customer.maxSendLimit > 0.0) customer.maxSendLimit else globalLimit
                val limitExceeded = customer != null && effectiveLimit > 0.0 && parsed.amount > effectiveLimit

                val status = when {
                    matches.size > 1 -> "UNMATCHED"
                    customer == null -> "UNMATCHED"
                    limitExceeded -> "PAUSED"
                    !customer.isEnabled || !autoSend -> "PAUSED"
                    !modeAllowed -> "PAUSED"
                    outgoingTarget.isNullOrBlank() -> "FAILED"
                    else -> "QUEUED"
                }
                val note = when {
                    matches.size > 1 -> "Multiple customers share this number"
                    customer == null -> "No matching customer for this ${if (incomingMyCash) "MyCash" else "Sahal/EVC"} number"
                    limitExceeded -> "Amount $${"%.2f".format(parsed.amount)} exceeds send limit of $${"%.2f".format(effectiveLimit)}"
                    !customer.isEnabled -> "Customer is paused"
                    !autoSend -> "Auto-send is turned off"
                    !modeAllowed -> "Send to customer via ${when (customer.payMode) { "MYCASH" -> "MyCash"; "SAHAL" -> "Sahal"; else -> "Both" }} only (same-wallet payment not sent)"
                    outgoingTarget.isNullOrBlank() -> "Missing ${if (outgoingChannel == "SAHAL") "Sahal" else "MyCash"} number"
                    else -> null
                }

                val txId = txDao.insert(
                    TransactionEntity(
                        fingerprint = parsed.fingerprint,
                        customerId = customer?.id,
                        customerName = customer?.name,
                        provider = parsed.provider,
                        receivingNumber = parsed.senderPhone,
                        targetNumber = outgoingTarget,
                        amount = parsed.amount,
                        status = status,
                        note = note,
                        channel = outgoingChannel
                    )
                )

                if (txId > 0L) {
                    val threshold = app.settings.getLowBalanceThreshold()
                    val balanceValue = parsed.balance?.toDoubleOrNull()
                    if (threshold > 0.0 && balanceValue != null && balanceValue < threshold) {
                        runCatching { Notifications.notifyLowBalance(app, parsed.provider, balanceValue, threshold, app.settings) }
                    }
                    if (status == "QUEUED") {
                        runCatching {
                            Notifications.notifyTransfer(
                                app,
                                NotificationCategory.RECEIVED,
                                "Payment received",
                                "${parsed.provider} $${"%.2f".format(parsed.amount)} from ${customer?.name ?: parsed.senderPhone} queued.",
                                app.settings
                            )
                        }
                        app.queue.enqueue(txId)
                    } else if (status == "UNMATCHED" || status == "PAUSED") {
                        runCatching {
                            Notifications.notifyTransfer(
                                app,
                                NotificationCategory.REVIEW,
                                "Payment needs review",
                                "${parsed.provider} $${"%.2f".format(parsed.amount)} from ${parsed.senderPhone}: ${note.orEmpty()}",
                                app.settings
                            )
                        }
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to process incoming SMS", t)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "SmsReceiver"

        private val RECEIPT_AMOUNT_REGEX = Regex("""(?:USD|\$)\s*([0-9]+(?:\.[0-9]+)?)""", RegexOption.IGNORE_CASE)
        private val RECEIPT_PHONE_REGEX = Regex("""(?<!\d)((?:\+?252|0)?[679]\d{7,8})(?!\d)""")

        fun isOutgoingReceipt(body: String): Boolean =
            PaymentSmsParser.outgoingPatternPublic().containsMatchIn(body)

        suspend fun resolveOutgoingReceipt(app: MyCashApp, body: String) {
            val amount = RECEIPT_AMOUNT_REGEX.find(body)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            val phone = RECEIPT_PHONE_REGEX.find(body)?.groupValues?.getOrNull(1)?.let { PhoneNormalizer.normalize(it) }
            val success = !MyCashAccessibilityService.isCarrierFailureText(body)
            val failure = MyCashAccessibilityService.isCarrierFailureText(body)

            val since = System.currentTimeMillis() - 5 * 60 * 1000L
            val candidates = app.database.transactionDao().getRecentPending(since)
            val amountMatches = if (amount != null) candidates.filter { Math.abs(it.amount - amount) < 0.01 } else candidates
            val phoneMatches = if (phone != null && phone.length >= 6) {
                amountMatches.filter { tx ->
                    val t = tx.targetNumber
                    t == null || t.isBlank() || t == phone || t.contains(phone) || phone.contains(t)
                }
            } else amountMatches
            // Pick a single candidate: prefer phone match, then amount-only match.
            val chosen: TransactionEntity? = if (phoneMatches.isNotEmpty()) {
                if (phoneMatches.size == 1) phoneMatches.first()
                else null
            } else if (amountMatches.size == 1) amountMatches.first() else null
            if (chosen == null) return

            // If more than one candidate remains after filtering, do not auto-update (ambiguous).
            if (phoneMatches.size > 1 && amountMatches.size > 1) return

            val newStatus = when {
                failure -> "FAILED"
                success -> "SENT"
                else -> return
            }
            val note = body.replace(Regex("\\s+"), " ").trim().take(160)
            app.database.transactionDao().updateStatus(chosen.id, newStatus, note)
            runCatching {
                Notifications.notifyTransfer(
                    app,
                    if (newStatus == "SENT") NotificationCategory.SENT else NotificationCategory.FAILED,
                    if (newStatus == "SENT") "Transfer confirmed via SMS" else "Transfer failed via SMS",
                    "${chosen.channel} ${"%.2f".format(chosen.amount)}: $note",
                    app.settings
                )
            }
        }

        data class PayoutRouting(
            val channel: String,
            val targetNumber: String?,
            val modeAllowed: Boolean
        )

        /**
         * Pure payout routing rule ([payMode] controls the OUTGOING channel to the customer):
         * - "MYCASH": always pay out on MYCASH to [mycashNumber]; only allowed when incoming was NOT MyCash
         *   (same-wallet MyCash-in is held PAUSED).
         * - "SAHAL": always pay out on SAHAL to [sahalNumber]; only allowed when incoming WAS MyCash
         *   (same-wallet Sahal/EVC/Zaad-in is held PAUSED).
         * - anything else ("BOTH"): auto-swap to the opposite wallet (MyCash-in -> SAHAL out,
         *   Sahal/EVC/Zaad-in -> MYCASH out); always modeAllowed.
         */
        fun resolveRouting(
            payMode: String,
            incomingMyCash: Boolean,
            mycashNumber: String?,
            sahalNumber: String?
        ): PayoutRouting {
            val channel = when (payMode) {
                "MYCASH" -> "MYCASH"
                "SAHAL" -> "SAHAL"
                else -> if (incomingMyCash) "SAHAL" else "MYCASH"
            }
            val rawTarget = if (channel == "SAHAL") sahalNumber else mycashNumber
            val target = rawTarget
                ?.let { PhoneNormalizer.normalize(it) }
                ?.takeIf { it.isNotBlank() }
            val modeAllowed = when (payMode) {
                "MYCASH" -> !incomingMyCash
                "SAHAL" -> incomingMyCash
                else -> true
            }
            return PayoutRouting(channel = channel, targetNumber = target, modeAllowed = modeAllowed)
        }

        /**
         * Matches the incoming sender number ONLY against the wallet column of the network that paid:
         * - MyCash SMS -> customer.mycashNumber only
         * - Sahal/EVCPlus/Zaad SMS -> customer.sahalNumber only
         * Never falls back to the other wallet column: a shared/6-digit merchant number stored in the
         * other field must not auto-send money to a customer on the wrong wallet. Returns UNMATCHED instead.
         */
        suspend fun findMatchingCustomers(
            app: MyCashApp,
            normalizedSender: String,
            incomingMyCash: Boolean
        ): List<CustomerEntity> =
            findMatchingCustomers(app.database.customerDao(), normalizedSender, incomingMyCash)

        suspend fun findMatchingCustomers(
            dao: com.mycash.ussd.data.CustomerDao,
            normalizedSender: String,
            incomingMyCash: Boolean
        ): List<CustomerEntity> {
            val matched = if (incomingMyCash) {
                dao.findByMycashNumber(normalizedSender)
            } else {
                dao.findBySahalNumber(normalizedSender)
            }
            return matched.distinctBy { it.id }
        }
    }
}

package com.mycash.ussd.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import com.mycash.ussd.MyCashApp
import com.mycash.ussd.data.CustomerEntity
import com.mycash.ussd.data.TransactionEntity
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
        val allowedSenders = buildSet {
            app.settings.getAllowedSenders()
                .split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .forEach { add(it) }
            add(app.settings.getSahalSender())
            add(app.settings.getEvcPlusSender())
            add(app.settings.getZaadSender())
            add(app.settings.getMyCashSender())
            add("EVCPlus")
        }

        // Strict sender verification: body text can never bypass the sender allow-list.
        if (!PaymentSmsParser.isSenderAllowed(sender, allowedSenders)) return

        val parsed = runCatching {
            PaymentSmsParser.parse(sender, body, app.settings.getMyCashSender())
        }.getOrNull() ?: return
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
                        runCatching { Notifications.notifyLowBalance(app, parsed.provider, balanceValue, threshold) }
                    }
                    if (status == "QUEUED") {
                        runCatching {
                            Notifications.notifyTransfer(
                                app,
                                "Payment received",
                                "${parsed.provider} $${"%.2f".format(parsed.amount)} from ${customer?.name ?: parsed.senderPhone} queued."
                            )
                        }
                        app.queue.enqueue(txId)
                    } else if (status == "UNMATCHED" || status == "PAUSED") {
                        runCatching {
                            Notifications.notifyTransfer(
                                app,
                                "Payment needs review",
                                "${parsed.provider} $${"%.2f".format(parsed.amount)} from ${parsed.senderPhone}: ${note.orEmpty()}"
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

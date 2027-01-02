package com.mycash.ussd.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Local-only settings store; MyCash PIN is encrypted with Android Keystore. */
class SettingsStore(context: Context) {
    private val prefs: SharedPreferences
    var usingFallback: Boolean = false
        private set
    // Plain (non-encrypted) prefs for non-sensitive flags that must be readable by all
    // components (including the accessibility service) even if encrypted prefs fail.
    private val plainPrefs: SharedPreferences = context.applicationContext
        .getSharedPreferences("mycash_ussd_plain_prefs", Context.MODE_PRIVATE)

    init {
        val appContext = context.applicationContext
        prefs = try {
            EncryptedSharedPreferences.create(
                appContext,
                "mycash_ussd_secure_prefs",
                MasterKey.Builder(appContext)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build(),
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (t: Throwable) {
            Log.e("SettingsStore", "Encrypted prefs failed; using standard prefs", t)
            usingFallback = true
            appContext.getSharedPreferences("mycash_ussd_fallback_prefs", Context.MODE_PRIVATE)
        }
    }

    private val _autoSendEnabled = MutableStateFlow(prefs.getBoolean(KEY_AUTO_SEND, true))
    val autoSendEnabled: StateFlow<Boolean> = _autoSendEnabled

    private val _onboardingDone = MutableStateFlow(prefs.getBoolean(KEY_ONBOARDING_DONE, false))
    val onboardingDone: StateFlow<Boolean> = _onboardingDone

    private val _hasPin = MutableStateFlow(!getPin().isNullOrEmpty())
    val hasPin: StateFlow<Boolean> = _hasPin

    private val _hasSahalPin = MutableStateFlow(!getSahalPin().isNullOrEmpty())
    val hasSahalPin: StateFlow<Boolean> = _hasSahalPin

    private val _globalMaxSendLimit = MutableStateFlow(getGlobalMaxSendLimit())
    val globalMaxSendLimit: StateFlow<Double> = _globalMaxSendLimit

    fun setAutoSendEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_SEND, enabled).apply()
        _autoSendEnabled.value = enabled
    }

    fun setOnboardingDone(done: Boolean) {
        prefs.edit().putBoolean(KEY_ONBOARDING_DONE, done).apply()
        _onboardingDone.value = done
    }

    fun getPin(): String? = runCatching { prefs.getString(KEY_PIN, null) }.getOrNull()

    fun setPin(pin: String) {
        prefs.edit().putString(KEY_PIN, pin.trim()).apply()
        _hasPin.value = pin.trim().isNotEmpty()
    }

    /** Separate Golis/Sahal PIN; required for *883* / *884* sends (never falls back to MyCash PIN). */
    fun getSahalPin(): String? = runCatching { prefs.getString(KEY_SAHAL_PIN, null) }.getOrNull()

    fun setSahalPin(pin: String) {
        prefs.edit().putString(KEY_SAHAL_PIN, pin.trim()).apply()
        _hasSahalPin.value = pin.trim().isNotEmpty()
    }

    fun getAllowedSenders(): String =
        prefs.getString(KEY_SENDERS, DEFAULT_SENDERS) ?: DEFAULT_SENDERS

    fun setAllowedSenders(senders: String) {
        prefs.edit().putString(KEY_SENDERS, senders.trim()).apply()
    }

    fun getSahalSender(): String = prefs.getString(KEY_SAHAL_SENDER, "898") ?: "898"
    fun getEvcPlusSender(): String = prefs.getString(KEY_EVCPLUS_SENDER, "192") ?: "192"
    fun getZaadSender(): String = prefs.getString(KEY_ZAAD_SENDER, "") ?: ""
    fun getMyCashSender(): String = prefs.getString(KEY_MYCASH_SENDER, "MYCASH") ?: "MYCASH"

    fun setProviderSenders(sahal: String, evcPlus: String, zaad: String, mycash: String = getMyCashSender()) {
        val s = sahal.trim()
        val e = evcPlus.trim()
        val z = zaad.trim()
        val m = mycash.trim()
        val combined = buildSet {
            addAll(DEFAULT_SENDERS.split(",").map { it.trim() }.filter { it.isNotEmpty() })
            getAllowedSenders().split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach { add(it) }
            listOf(s, e, z, m).filter { it.isNotEmpty() }.forEach { add(it) }
        }.joinToString(",")
        prefs.edit()
            .putString(KEY_SAHAL_SENDER, s)
            .putString(KEY_EVCPLUS_SENDER, e)
            .putString(KEY_ZAAD_SENDER, z)
            .putString(KEY_MYCASH_SENDER, m)
            .putString(KEY_SENDERS, combined)
            .apply()
    }

    /** One merged allow-list used by SMS filtering: defaults, saved list, and provider fields. */
    fun getAllowedSendersSet(): Set<String> = buildSet {
        addAll(DEFAULT_SENDERS.split(",").map { it.trim() }.filter { it.isNotEmpty() })
        getAllowedSenders().split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach { add(it) }
        listOf(getSahalSender(), getEvcPlusSender(), getZaadSender(), getMyCashSender())
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEach { add(it) }
        add("EVCPlus")
    }

    fun isNotifyCustomerSent(): Boolean = prefs.getBoolean(KEY_NOTIFY_SENT, true)
    fun setNotifyCustomerSent(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NOTIFY_SENT, enabled).apply()
    }

    fun isNotifyPaymentReceived(): Boolean = prefs.getBoolean(KEY_NOTIFY_RECEIVED, true)
    fun setNotifyPaymentReceived(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NOTIFY_RECEIVED, enabled).apply()
    }

    fun isNotifyUnknownPayment(): Boolean = prefs.getBoolean(KEY_NOTIFY_UNKNOWN, true)
    fun setNotifyUnknownPayment(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NOTIFY_UNKNOWN, enabled).apply()
    }

    fun isNotifyFailed(): Boolean = prefs.getBoolean(KEY_NOTIFY_FAILED, true)
    fun setNotifyFailed(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NOTIFY_FAILED, enabled).apply()
    }

    fun isNotifyLowBalance(): Boolean = prefs.getBoolean(KEY_NOTIFY_LOW_BALANCE, true)
    fun setNotifyLowBalance(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NOTIFY_LOW_BALANCE, enabled).apply()
    }

    fun getLowBalanceThreshold(): Double =
        prefs.getFloat(KEY_LOW_BALANCE, DEFAULT_LOW_BALANCE).toDouble()

    fun setLowBalanceThreshold(amount: Double) {
        if (amount.isFinite() && amount >= 0.0) {
            prefs.edit().putFloat(KEY_LOW_BALANCE, amount.toFloat()).apply()
        }
    }

    fun isAppLockEnabled(): Boolean = prefs.getBoolean(KEY_APP_LOCK_ENABLED, false)

    fun setAppLockEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_APP_LOCK_ENABLED, enabled).apply()
    }

    fun isBiometricEnabled(): Boolean = prefs.getBoolean(KEY_BIOMETRIC_ENABLED, false)

    fun setBiometricEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BIOMETRIC_ENABLED, enabled).apply()
    }

    /** Allow sending while the phone screen is locked (uses the USSD dialog if it shows over the lock; otherwise waits for the carrier SMS receipt). */
    fun isAllowSendWhileLocked(): Boolean {
        if (plainPrefs.contains(KEY_ALLOW_SEND_WHILE_LOCKED)) {
            return plainPrefs.getBoolean(KEY_ALLOW_SEND_WHILE_LOCKED, false)
        }
        // Migrate a value previously stored in (possibly encrypted) prefs.
        val legacy = prefs.getBoolean(KEY_ALLOW_SEND_WHILE_LOCKED, false)
        plainPrefs.edit().putBoolean(KEY_ALLOW_SEND_WHILE_LOCKED, legacy).apply()
        return legacy
    }

    fun setAllowSendWhileLocked(enabled: Boolean) {
        plainPrefs.edit().putBoolean(KEY_ALLOW_SEND_WHILE_LOCKED, enabled).apply()
        prefs.edit().putBoolean(KEY_ALLOW_SEND_WHILE_LOCKED, enabled).apply()
    }

    /** 0 = SIM 1 (default), 1 = SIM 2, -1 = explicit system default voice SIM. */
    fun getSelectedSimSlot(): Int = prefs.getInt(KEY_SIM_SLOT, 0)

    fun setSelectedSimSlot(slot: Int) {
        prefs.edit().putInt(KEY_SIM_SLOT, slot).apply()
    }

    /** 0 = SIM 1 (default), 1 = SIM 2, -1 = explicit system default voice SIM (for Golis / Sahal). */
    fun getGolisSimSlot(): Int = prefs.getInt(KEY_GOLIS_SIM_SLOT, 0)

    fun setGolisSimSlot(slot: Int) {
        prefs.edit().putInt(KEY_GOLIS_SIM_SLOT, slot).apply()
    }

    fun getGlobalMaxSendLimit(): Double =
        prefs.getFloat(KEY_GLOBAL_MAX_SEND_LIMIT, 0.0f).toDouble()

    fun setGlobalMaxSendLimit(amount: Double) {
        if (amount.isFinite() && amount >= 0.0) {
            prefs.edit().putFloat(KEY_GLOBAL_MAX_SEND_LIMIT, amount.toFloat()).apply()
            _globalMaxSendLimit.value = amount
        }
    }

    private companion object {
        const val KEY_AUTO_SEND = "auto_send_enabled"
        const val KEY_ONBOARDING_DONE = "onboarding_done"
        const val KEY_PIN = "mycash_pin"
        const val KEY_SAHAL_PIN = "sahal_pin"
        const val KEY_SENDERS = "allowed_senders"
        const val KEY_SAHAL_SENDER = "sender_sahal"
        const val KEY_EVCPLUS_SENDER = "sender_evcplus"
        const val KEY_ZAAD_SENDER = "sender_zaad"
        const val KEY_MYCASH_SENDER = "sender_mycash"
        const val KEY_NOTIFY_SENT = "notify_customer_sent"
        const val KEY_NOTIFY_RECEIVED = "notify_payment_received"
        const val KEY_NOTIFY_UNKNOWN = "notify_unknown_payment"
        const val KEY_NOTIFY_FAILED = "notify_failed"
        const val KEY_NOTIFY_LOW_BALANCE = "notify_low_balance"
        const val KEY_LOW_BALANCE = "low_balance_threshold"
        const val KEY_APP_LOCK_ENABLED = "app_lock_enabled"
        const val KEY_BIOMETRIC_ENABLED = "biometric_enabled"
        const val KEY_ALLOW_SEND_WHILE_LOCKED = "allow_send_while_locked"
        const val KEY_SIM_SLOT = "amtel_sim_slot"
        const val KEY_GOLIS_SIM_SLOT = "golis_sim_slot"
        const val KEY_GLOBAL_MAX_SEND_LIMIT = "global_max_send_limit"
        const val DEFAULT_SENDERS = "898,192,EVCPlus,MYCASH,AMTEL"
        const val DEFAULT_LOW_BALANCE = 5.0f
    }
}

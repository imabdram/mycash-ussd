package com.mycash.ussd.sms

object PhoneNormalizer {
    fun normalize(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        return when {
            digits.startsWith("00252") && digits.length > 11 -> digits.removePrefix("00252")
            digits.startsWith("252") && digits.length > 9 -> digits.removePrefix("252")
            digits.startsWith("0") && digits.length > 8 -> digits.removePrefix("0")
            else -> digits
        }
    }

    /** Amtel/MyCash merchant numbers are exactly 6 digits and start with 9 (e.g. 909690). */
    fun isMerchantNumber(raw: String): Boolean {
        val digits = raw.filter { it.isDigit() }
        return digits.length == 6 && digits.startsWith("9")
    }

    /** Golis/Sahal merchant numbers are any 6 digits. */
    fun isGolisMerchantNumber(raw: String): Boolean {
        val digits = raw.filter { it.isDigit() }
        return digits.length == 6
    }
}

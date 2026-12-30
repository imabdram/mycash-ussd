package com.mycash.ussd.data

import com.mycash.ussd.sms.PhoneNormalizer
import org.json.JSONArray
import org.json.JSONObject

data class CustomerImportPlan(
    val toInsert: List<CustomerEntity>,
    val skippedCount: Int
)

/** Simple offline JSON backup/restore for customers (no external deps). */
object LocalBackup {
    fun exportCustomers(customers: List<CustomerEntity>): String {
        val arr = JSONArray()
        customers.forEach { c ->
            arr.put(
                JSONObject().apply {
                    put("name", c.name)
                    put("mycashNumber", c.mycashNumber)
                    put("sahalNumber", c.sahalNumber)
                    put("payMode", c.payMode)
                    put("maxSendLimit", c.maxSendLimit)
                    put("isEnabled", c.isEnabled)
                }
            )
        }
        return JSONObject().apply {
            put("version", 4)
            put("customers", arr)
        }.toString(2)
    }

    fun importCustomers(json: String): List<CustomerEntity> {
        val root = JSONObject(json)
        val arr = root.getJSONArray("customers")
        val result = mutableListOf<CustomerEntity>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val name = obj.optString("name").trim()
            val receiving = obj.optString("receivingNumber").trim()
            // Accept v3 keys and fall back to older backup keys.
            val mycashRaw = obj.optString("mycashNumber").trim()
                .ifEmpty { obj.optString("amtelNumber").trim() }
                .ifEmpty { receiving }
            val sahalRaw = obj.optString("sahalNumber").trim()
                .ifEmpty { receiving }
            // Normalize before storing so +252/06 formats match incoming SMS and dial cleanly.
            val mycash = PhoneNormalizer.normalize(mycashRaw).takeIf { it.length >= 6 }.orEmpty()
            val sahal = PhoneNormalizer.normalize(sahalRaw).takeIf { it.length >= 6 }.orEmpty()
            if (name.isEmpty() || (mycash.isEmpty() && sahal.isEmpty())) continue
            val rawMode = obj.optString("payMode", "BOTH").trim().uppercase()
            val payMode = when (rawMode) {
                "MYCASH", "SAHAL", "BOTH" -> rawMode
                else -> "BOTH"
            }
            val rawLimit = obj.optDouble("maxSendLimit", 0.0)
            val maxSendLimit = if (rawLimit.isFinite() && rawLimit >= 0.0) rawLimit else 0.0
            result.add(
                CustomerEntity(
                    name = name,
                    mycashNumber = mycash,
                    sahalNumber = sahal,
                    payMode = payMode,
                    maxSendLimit = maxSendLimit,
                    isEnabled = obj.optBoolean("isEnabled", true)
                )
            )
        }
        return result
    }

    /**
     * Selects which imported customers are safe to insert without creating duplicate wallet numbers.
     * Two customer rows sharing a non-blank mycashNumber (or sahalNumber) make SmsReceiver see >1 match and
     * mark every payment from that number UNMATCHED. Existing DB rows win; duplicates inside the backup
     * file itself are also skipped. Numbers are compared in normalized form; blank numbers never collide.
     * Pure function — caller runs it inside a Room transaction with the resulting inserts.
     */
    fun planCustomerImport(
        existing: List<CustomerEntity>,
        imported: List<CustomerEntity>
    ): CustomerImportPlan {
        val usedMyCash = mutableSetOf<String>()
        val usedSahal = mutableSetOf<String>()

        fun claimNumbers(customer: CustomerEntity): Boolean {
            val m = PhoneNormalizer.normalize(customer.mycashNumber).takeIf { it.length >= 6 }.orEmpty()
            val s = PhoneNormalizer.normalize(customer.sahalNumber).takeIf { it.length >= 6 }.orEmpty()
            if ((m.isNotEmpty() && m in usedMyCash) || (s.isNotEmpty() && s in usedSahal)) return false
            if (m.isNotEmpty()) usedMyCash.add(m)
            if (s.isNotEmpty()) usedSahal.add(s)
            return true
        }

        existing.forEach { claimNumbers(it) }

        val toInsert = mutableListOf<CustomerEntity>()
        var skipped = 0
        imported.forEach { candidate ->
            if (claimNumbers(candidate)) {
                toInsert.add(candidate)
            } else {
                skipped++
            }
        }
        return CustomerImportPlan(toInsert = toInsert, skippedCount = skipped)
    }
}

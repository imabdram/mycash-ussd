package com.mycash.ussd.sms

import java.security.MessageDigest

data class ParsedPayment(
    val provider: String,
    val senderPhone: String,
    val amount: Double,
    val balance: String?,
    val fingerprint: String
)

/**
 * Parses incoming Sahal, EVCPlus, Zaad, and MyCash received-money SMS messages offline.
 * MyCash parsing mirrors casri-data-amtel's proven patterns so real MyCash formats are recognized.
 */
object PaymentSmsParser {
    // Somali amount always comes before ka heshay / kaheshay: "waxaad $0.49 ka heshay", "$0.5 ayaad kaheshay".
    // Never read digits after "heshay" as the amount (in bare EVC SMS those digits are the payer's phone number).
    private val somaliAmountRegex = Regex(
        pattern = """(?:USD|\$)\s*([0-9]+(?:\.[0-9]+)?)\s+(?:ayaad\s+)?ka\s*heshay""",
        option = RegexOption.IGNORE_CASE
    )
    private val englishAmountRegex = Regex(
        pattern = """(?:USD|\$)\s*([0-9]+(?:\.[0-9]+)?)\s+Received\s+from|\bReceived\s+(?:USD|\$)\s*([0-9]+(?:\.[0-9]+)?)""",
        option = RegexOption.IGNORE_CASE
    )
    private val incomingMarkerRegex = Regex(
        pattern = """\bka\s*heshay\b|\breceived\s+from\b""",
        option = RegexOption.IGNORE_CASE
    )
    private val outgoingPattern = Regex(
        pattern = """\bu\s*dirtay\b|\bu\s*wareejisay\b|\byou\s+sent\b|\bwaa\s+loo\s+diray\b|\bloo\s+diray\b|\bdiray\b|\bayaad\s+u\s+dirtay\b""",
        option = RegexOption.IGNORE_CASE
    )
    private val noisePattern = Regex(
        pattern = """you\s+received\s+airtime\s+from|you\s+top-?up|ayaa\s+dhigatay|ayaa\s+kala\s+baxday|\breversal\b|reversed|\botp\b|verification\s+code|\bcode\s+is\s+\d|do\s+not\s+share""",
        option = RegexOption.IGNORE_CASE
    )
    private val phoneInParensRegex = Regex("""\(([+]?[0-9]{6,15})\)""")
    private val fallbackPhoneRegex = Regex("""(?<!\d)((?:\+?252|0)?[679]\d{7,8})(?!\d)""")
    private val segmentStopRegex = Regex(
        pattern = """\b(?:Tar|Tariikhda|via|Haraaga\w*)\b|[\n;]""",
        option = RegexOption.IGNORE_CASE
    )
    private val balanceRegex = Regex(
        pattern = """(?:haraaga\w*|balance)\s*:?\s*(?:waa|is)?\s*:?\s*(?:USD|\$)\s*\+?\s*(\d+(?:\.\d+)?)""",
        option = RegexOption.IGNORE_CASE
    )

    // MyCash-specific patterns (ported from casri-data-amtel MyCashSmsParser)
    private val myCashIncomingPattern = Regex("""\bka\s*heshay\b|\breceived\s+from\b""", RegexOption.IGNORE_CASE)
    private val myCashOutgoingPattern = Regex("""\bu\s*wareejisay\b""", RegexOption.IGNORE_CASE)
    private val myCashReceivedFromPattern = Regex("""(?:USD|\$)\s*([0-9]+(?:\.[0-9]+)?)\s+Received\s+from""", RegexOption.IGNORE_CASE)
    private val myCashAmountPattern = Regex("""(?:USD|\$)\s*([0-9]+(?:\.[0-9]+)?)\s+(?:ayaad\s+)?ka\s*heshay""", RegexOption.IGNORE_CASE)
    private val myCashIdLabelRegex = Regex(
        """\b(?:tix|txn|transaction(?:\s*id)?|order(?:\s*id)?|id)\s*[:#-]?\s*[a-z0-9-]+""",
        RegexOption.IGNORE_CASE
    )
    private val myCashLocalPhoneRegex = Regex("""(?<!\d)([679]\d{8})(?!\d)""")
    private val myCashBalancePattern = balanceRegex
    // Carrier auto top-up confirmations appended to a real incoming payment SMS start at B1RTOP... / "You top-uped...".
    private val myCashTopUpStartPattern = Regex("""\bB1RTOP\d|\byou\s+top-?up\w*""", RegexOption.IGNORE_CASE)

    /** Exposes the outgoing-transfer phrase matcher so receipt SMS can be detected. */
    fun outgoingPatternPublic(): Regex = outgoingPattern

    /**
     * Strict sender allow-list check: sender ID/number must match one of [allowedSenders] exactly
     * (case-insensitive, ignoring surrounding whitespace). Never bypassed by SMS body text.
     */
    fun isSenderAllowed(sender: String, allowedSenders: Collection<String>): Boolean {
        val normalizedSender = sender.trim()
        if (normalizedSender.isEmpty()) return false
        return allowedSenders.any { entry ->
            val allowed = entry.trim()
            allowed.isNotEmpty() && normalizedSender.equals(allowed, ignoreCase = true)
        }
    }

    fun parse(sender: String, body: String, myCashSender: String = "MYCASH"): ParsedPayment? {
        if (body.isBlank()) return null
        val trimmedBody = body.trim()
        val upperBody = trimmedBody.uppercase()
        val upperSender = sender.trim().uppercase()
        val configuredMyCash = myCashSender.trim().uppercase()
        // Provider is determined by an explicit bracketed tag (e.g. [SAHAL], [EVCPlus]) or sender
        // identity first, so a delivery rail mentioned in "via ..." text never overrides the real
        // provider. Body keywords are only a fallback and are checked in a safe order.
        val bracketTag = Regex("""\[\s*([A-Za-z]+)\s*]""").find(trimmedBody)?.groupValues?.getOrNull(1)?.uppercase()
        val providerFromBracket = when (bracketTag) {
            "MYCASH", "AMTEL" -> "MYCASH"
            "EVC", "EVCPLUS" -> "EVCPLUS"
            "ZAAD" -> "ZAAD"
            "SAHAL" -> "SAHAL"
            else -> null
        }
        val provider = when {
            providerFromBracket != null -> providerFromBracket
            (configuredMyCash.length >= 3 && upperSender.contains(configuredMyCash)) ||
                upperSender.contains("MYCASH") || upperSender.contains("AMTEL") ||
                trimmedBody.startsWith("-MYCASH", ignoreCase = true) ||
                trimmedBody.startsWith("MYCASH-", ignoreCase = true) ||
                trimmedBody.startsWith("MYCASH ", ignoreCase = true) -> "MYCASH"
            upperSender.contains("EVC") || upperBody.contains("EVCPLUS") ||
                upperBody.contains("EVC PLUS") ||
                trimmedBody.startsWith("-EVCPLUS", ignoreCase = true) ||
                trimmedBody.startsWith("EVCPLUS-", ignoreCase = true) ||
                trimmedBody.startsWith("EVCPLUS ", ignoreCase = true) -> "EVCPLUS"
            upperSender.contains("ZAAD") -> "ZAAD"
            upperBody.contains("SAHAL") || upperSender.contains("SAHAL") -> "SAHAL"
            upperBody.contains("ZAAD") -> "ZAAD"
            else -> return null
        }

        if (provider == "MYCASH") return parseMyCash(trimmedBody)

        // Reject outgoing transfers, airtime/top-up confirmations, OTPs, deposits/withdrawals and promos.
        if (outgoingPattern.containsMatchIn(trimmedBody)) return null
        if (noisePattern.containsMatchIn(trimmedBody)) return null
        if (!incomingMarkerRegex.containsMatchIn(trimmedBody)) return null

        val amount = extractIncomingAmount(trimmedBody) ?: return null
        if (amount <= 0.0 || !amount.isFinite()) return null

        val rawPhone = extractPayerPhone(trimmedBody) ?: return null
        val normalizedPhone = PhoneNormalizer.normalize(rawPhone)
        if (normalizedPhone.length < 7) return null

        val balance = balanceRegex.find(trimmedBody)?.groupValues?.getOrNull(1)
        val fingerprint = sha256("$provider|$normalizedPhone|$amount|${balance.orEmpty()}|${trimmedBody}")

        return ParsedPayment(
            provider = provider,
            senderPhone = normalizedPhone,
            amount = amount,
            balance = balance,
            fingerprint = fingerprint
        )
    }

    private fun extractIncomingAmount(body: String): Double? {
        somaliAmountRegex.find(body)?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.let { return it }
        englishAmountRegex.find(body)?.let { m ->
            val raw = m.groupValues[1].ifEmpty { m.groupValues[2] }
            raw.toDoubleOrNull()?.let { return it }
        }
        return null
    }

    private fun extractPayerPhone(body: String): String? {
        phoneInParensRegex.findAll(body)
            .map { it.groupValues[1] }
            .firstOrNull { PhoneNormalizer.normalize(it).length >= 7 }
            ?.let { return it }

        val marker = incomingMarkerRegex.find(body) ?: return null
        val tail = body.substring(marker.range.last + 1).let { segment ->
            val stopIdx = segmentStopRegex.find(segment)?.range?.first ?: segment.length
            segment.substring(0, stopIdx)
        }
        return fallbackPhoneRegex.find(tail)?.groupValues?.getOrNull(1)
    }

    private fun parseMyCash(body: String): ParsedPayment? {
        // Ignore airtime notifications and outgoing transfers (checked on full body, never concatenation-safe).
        if (body.contains("You received Airtime from", ignoreCase = true)) return null
        if (myCashOutgoingPattern.containsMatchIn(body)) return null

        // Carriers sometimes concatenate an automatic top-up receipt ("B1RTOP... You top-uped USD 5.00...")
        // onto a genuine incoming payment. Inspect only the payment segment so the appended top-up text
        // neither trips noisePattern ("you top-up") nor supplies the amount/phone/balance.
        // Standalone top-up receipts still fail below because paymentPart has no "ka heshay"/"Received from".
        val topUpStart = myCashTopUpStartPattern.find(body)?.range?.first ?: body.length
        val paymentPart = body.substring(0, topUpStart).trim()
        if (noisePattern.containsMatchIn(paymentPart)) return null

        val isIncoming = myCashIncomingPattern.containsMatchIn(paymentPart)
        if (!isIncoming) return null

        val amount = myCashAmountPattern.find(paymentPart)?.groupValues?.get(1)?.toDoubleOrNull()
            ?: myCashReceivedFromPattern.find(paymentPart)?.groupValues?.get(1)?.toDoubleOrNull()
            ?: return null
        if (amount <= 0.0 || !amount.isFinite()) return null

        val rawPhone = extractMyCashPayerPhone(paymentPart) ?: return null
        val normalizedPhone = PhoneNormalizer.normalize(rawPhone)
        if (normalizedPhone.length < 7) return null

        val balance = myCashBalancePattern.find(paymentPart)?.groupValues?.get(1)
            ?: balanceRegex.find(paymentPart)?.groupValues?.getOrNull(1)
        // Hash only the payment segment, not volatile appended top-up text.
        val fingerprint = sha256("MYCASH|$normalizedPhone|$amount|${balance.orEmpty()}|$paymentPart")

        return ParsedPayment(
            provider = "MYCASH",
            senderPhone = normalizedPhone,
            amount = amount,
            balance = balance,
            fingerprint = fingerprint
        )
    }

    private fun extractMyCashPayerPhone(paymentPart: String): String? {
        val marker = myCashIncomingPattern.find(paymentPart)
        val searchArea = if (marker != null) {
            paymentPart.substring(marker.range.last + 1)
        } else {
            paymentPart
        }
        val beforeStop = segmentStopRegex.find(searchArea)?.let {
            searchArea.substring(0, it.range.first)
        } ?: searchArea
        val cleaned = myCashIdLabelRegex.replace(beforeStop, " ")

        phoneInParensRegex.find(cleaned)?.groupValues?.getOrNull(1)
            ?.takeIf { PhoneNormalizer.normalize(it).length >= 7 }
            ?.let { return it }
        fallbackPhoneRegex.find(cleaned)?.groupValues?.getOrNull(1)
            ?.takeIf { PhoneNormalizer.normalize(it).length >= 7 }
            ?.let { return it }
        myCashLocalPhoneRegex.find(cleaned)?.groupValues?.getOrNull(1)
            ?.takeIf { PhoneNormalizer.normalize(it).length >= 7 }
            ?.let { return it }

        val cleanedFull = myCashIdLabelRegex.replace(paymentPart, " ")
        return fallbackPhoneRegex.find(cleanedFull)?.groupValues?.getOrNull(1)
            ?: myCashLocalPhoneRegex.find(cleanedFull)?.groupValues?.getOrNull(1)
    }

    private fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }
}

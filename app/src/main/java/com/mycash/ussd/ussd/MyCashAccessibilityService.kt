package com.mycash.ussd.ussd

import android.accessibilityservice.AccessibilityService
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Watches carrier USSD windows during an active [UssdSessionHolder.active] session.
 * - Only touches phone/dialer/telecom/system-UI windows (never another app's dialog).
 * - Types the session PIN only into genuine PIN/password prompts, once per session.
 * - Clicks a verified clickable Send/OK button (or its clickable parent).
 * - Stays active after PIN entry to handle "reply 1 to confirm" steps and read carrier success/error replies.
 */
class MyCashAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val session = UssdSessionHolder.active ?: return
        if (session.completed.isCompleted) return
        if (System.currentTimeMillis() - session.createdAt > ActiveUssdSession.SESSION_MAX_AGE_MS) return

        for (root in candidateRoots()) {
            if (session.completed.isCompleted) break
            runCatching { handleRoot(session, root) }
        }
    }

    override fun onInterrupt() {
        // Keep UssdSessionHolder.active intact; UssdQueue owns timeouts and cleanup.
    }

    private fun handleRoot(session: ActiveUssdSession, root: AccessibilityNodeInfo) {
        if (!isPhonePackageName(root.packageName?.toString())) return
        val dialogText = collectText(root).trim()
        if (dialogText.isEmpty()) return
        if (!belongsToSession(session.expectedCode, dialogText)) return

        val hasDialogControls = findEditableNode(root) != null ||
            findSendButton(root) != null ||
            findButtonByLabels(root, ABORT_LABEL_SETS) != null

        // 1. Carrier rejection / failure: never type a PIN into error text, never auto-retry a rejected PIN.
        if (isCarrierFailureText(dialogText) && (session.pinEntered || hasDialogControls)) {
            session.resultMessage = summarizeDialog(dialogText)
            session.completed.complete(false)
            closeDialogWithButtons(root, RESULT_CLOSE_LABEL_SETS)
            return
        }

        // 2. Follow-up confirmation step ("Reply 1 to confirm" / "Dir 1 si aad u xaqiijiso") after PIN.
        // Must run BEFORE carrier success: Somali prompts often end with "Mahadsanid" or mention "confirmed",
        // and must never be closed with Cancel as if the money was already sent.
        if (session.pinEntered && isConfirmPromptText(dialogText)) {
            if (!session.confirmSent) {
                val inputNode = findEditableNode(root)
                if (inputNode != null && setNodeText(inputNode, "1")) {
                    val sendNode = findSendButton(root)
                    if (sendNode != null && clickNodeOrParent(sendNode)) {
                        session.confirmSent = true
                    }
                }
            }
            // Stay in session and wait for the carrier's final result dialog after sending "1".
            return
        }

        // 3. Carrier success confirmation (after PIN submission, not a PIN prompt, not a confirm prompt).
        if (session.pinEntered &&
            !isPinPromptText(dialogText) &&
            !isConfirmPromptText(dialogText) &&
            isCarrierSuccessText(dialogText)
        ) {
            session.resultMessage = summarizeDialog(dialogText)
            session.completed.complete(true)
            closeDialogWithButtons(root, RESULT_CLOSE_LABEL_SETS)
            return
        }

        // 4. Initial PIN entry: only into verified PIN/password prompts, with rate limiting and attempt cap.
        if (!session.pinEntered && isPinPromptText(dialogText)) {
            if (session.pinClickAttempts >= MAX_PIN_CLICK_ATTEMPTS) return
            val now = System.currentTimeMillis()
            if (now - session.lastPinAttemptAt < PIN_ATTEMPT_INTERVAL_MS) return

            val inputNode = findEditableNode(root) ?: return
            session.lastPinAttemptAt = now
            if (!setNodeText(inputNode, session.pin)) return
            session.pinTextEntered = true

            val sendNode = findSendButton(root)
            if (sendNode != null) {
                session.pinClickAttempts++
                if (clickNodeOrParent(sendNode)) {
                    session.pinEntered = true
                    return
                }
            }
            if (session.pinClickAttempts >= MAX_PIN_CLICK_ATTEMPTS) {
                session.resultMessage = "Could not tap Send/OK on the USSD PIN dialog"
                session.completed.complete(false)
            }
        }
    }

    /** Closes any remaining USSD PIN/result dialog after timeout or failure so it cannot block the next send. */
    fun dismissDialogSafely() {
        val expectedCode = UssdSessionHolder.active?.expectedCode
        for (root in candidateRoots()) {
            runCatching {
                if (!isPhonePackageName(root.packageName?.toString())) return@runCatching
                val text = collectText(root).trim()
                if (text.isEmpty()) return@runCatching
                if (expectedCode != null && !belongsToSession(expectedCode, text)) return@runCatching
                val looksUssd = findEditableNode(root) != null ||
                    isPinPromptText(text) ||
                    isCarrierFailureText(text) ||
                    isCarrierSuccessText(text) ||
                    text.contains("ussd", ignoreCase = true) ||
                    text.contains("*9") ||
                    text.contains("*8")
                if (looksUssd) {
                    closeDialogWithButtons(root, ABORT_LABEL_SETS)
                }
            }
        }
    }

    private fun candidateRoots(): List<AccessibilityNodeInfo> {
        val result = mutableListOf<AccessibilityNodeInfo>()
        rootInActiveWindow?.let { result.add(it) }
        runCatching {
            windows?.forEach { window ->
                val root = window.root ?: return@forEach
                if (result.none { it == root }) result.add(root)
            }
        }
        return result
    }

    private fun closeDialogWithButtons(root: AccessibilityNodeInfo, labelSets: List<Set<String>>) {
        val button = findButtonByLabels(root, labelSets) ?: return
        clickNodeOrParent(button)
    }

    private fun setNodeText(node: AccessibilityNodeInfo, value: String): Boolean {
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
        }
        if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return true
        runCatching { node.performAction(AccessibilityNodeInfo.ACTION_FOCUS) }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun clickNodeOrParent(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        repeat(4) {
            val candidate = current ?: return false
            if (candidate.isClickable && candidate.isEnabled) {
                if (candidate.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            }
            current = candidate.parent
        }
        return false
    }

    private fun collectText(node: AccessibilityNodeInfo): String {
        val sb = StringBuilder()
        node.text?.let { sb.append(it).append(' ') }
        node.contentDescription?.let { sb.append(it).append(' ') }
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { child ->
                sb.append(collectText(child))
                child.recycle()
            }
        }
        return sb.toString()
    }

    private fun findEditableNode(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isEditable && node.isEnabled) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findEditableNode(child)
            if (found != null) {
                if (found != child) child.recycle()
                return found
            }
            child.recycle()
        }
        return null
    }

    private fun findSendButton(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        for (labels in SEND_LABEL_SETS) {
            val found = findButtonByLabels(root, listOf(labels))
            if (found != null) return found
        }
        return null
    }

    private fun findButtonByLabels(root: AccessibilityNodeInfo, labelSets: List<Set<String>>): AccessibilityNodeInfo? {
        for (labels in labelSets) {
            val found = findNodeMatchingLabels(root, labels)
            if (found != null) return found
        }
        return null
    }

    private fun findNodeMatchingLabels(node: AccessibilityNodeInfo, labels: Set<String>): AccessibilityNodeInfo? {
        if (matchesLabel(node.text, labels) || matchesLabel(node.contentDescription, labels)) {
            clickableSelfOrParent(node)?.let { return it }
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findNodeMatchingLabels(child, labels)
            if (found != null) {
                if (found != child) child.recycle()
                return found
            }
            child.recycle()
        }
        return null
    }

    private fun matchesLabel(value: CharSequence?, labels: Set<String>): Boolean {
        val normalized = normalizeLabel(value) ?: return false
        return normalized in labels
    }

    private fun clickableSelfOrParent(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = node
        repeat(5) {
            val candidate = current ?: return null
            if (candidate.isClickable && candidate.isEnabled) return candidate
            current = candidate.parent
        }
        return null
    }

    private fun summarizeDialog(text: String): String {
        return text.replace(Regex("\\s+"), " ").trim().take(MAX_SUMMARY_CHARS)
    }

    companion object {
        @Volatile
        var instance: MyCashAccessibilityService? = null
            private set

        private const val MAX_PIN_CLICK_ATTEMPTS = 4
        private const val PIN_ATTEMPT_INTERVAL_MS = 1_000L
        private const val MAX_SUMMARY_CHARS = 160

        private val SEND_LABEL_SETS = listOf(
            setOf("send", "dir", "submit", "reply"),
            setOf("ok", "confirm", "continue", "yes", "haa")
        )
        private val RESULT_CLOSE_LABEL_SETS = listOf(
            setOf("ok", "done", "close", "dismiss", "waa yahay", "haa", "accept"),
            setOf("cancel")
        )
        private val ABORT_LABEL_SETS = listOf(
            setOf("cancel", "close", "dismiss", "close window"),
            setOf("ok", "done")
        )

        // Word-boundary PIN/password match — never matches "Enter amount", "Enter mobile", etc.
        private val PIN_PROMPT_REGEX = Regex(
            pattern = """\bpin\b|\bpassword\b|\blambarka\w*\s+sirta\b|\bgeli\s+sirta\b""",
            option = RegexOption.IGNORE_CASE
        )
        private val CARRIER_FAILURE_REGEX = Regex(
            pattern = """wrong\s+pin|invalid\s+pin|incorrect\s+pin|pin\s+(?:is\s+)?(?:incorrect|wrong|invalid)|invalid\s+password|wrong\s+password|insufficient|not\s+enough|low\s+balance|balance\s+is\s+low|\bfailed\b|\bfailure\b|unsuccessful|not\s+successful|\brejected\b|\bdeclined\b|\berror\b|\binvalid\b|\bkhalad\w*\b|guul\s*darro|\bblocked\b|\blocked\b|limit\s+exceeded|exceed\w*\s+(?:your\s+)?limit|service\s+unavailable|try\s+again\s+later|unable\s+to\s+(?:complete|process|send)|timed\s+out|\bcancelled\b|\bcanceled\b""",
            option = RegexOption.IGNORE_CASE
        )
        private val CARRIER_SUCCESS_REGEX = Regex(
            pattern = """\bsuccess(?:ful|fully)?\b|\bcompleted\b|\b(?:payment|transfer|transaction)\s+confirmed\b|has\s+been\s+sent|you\s+(?:have\s+)?sent|\bsent\s+to\b|\b(?:la|waa\s+la|waad|u)\s+diray\b|\bguul\s+ayaa\b|\bguul\b|\bloo\s+wareejiyay\b|\bloo\s+diray\b|\bwaa\s+loo\b|\bu\s+dirtay\b|\bu\s+wareejisay\b""",
            option = RegexOption.IGNORE_CASE
        )
        private val CONFIRM_PROMPT_REGEX = Regex(
            pattern = """(?:reply|enter|press|geli|dir)\s+1\b|\b1\s*[.):\-]\s*(?:yes|haa|confirm|xaqiiji)\b|\bconfirm\w*\b[^\n]{0,40}\b1\b|\bxaqiij\w*\b[^\n]{0,40}\b1\b|\b1\b[^\n]{0,25}\bxaqiij\w*\b""",
            option = RegexOption.IGNORE_CASE
        )

        fun isPinPromptText(text: String): Boolean = PIN_PROMPT_REGEX.containsMatchIn(text)

        fun isCarrierFailureText(text: String): Boolean = CARRIER_FAILURE_REGEX.containsMatchIn(text)

        fun isCarrierSuccessText(text: String): Boolean = CARRIER_SUCCESS_REGEX.containsMatchIn(text)

        fun isConfirmPromptText(text: String): Boolean = CONFIRM_PROMPT_REGEX.containsMatchIn(text)

        fun isPhonePackageName(pkg: String?): Boolean {
            val p = pkg?.trim()?.lowercase() ?: return false
            if (p.isEmpty()) return false
            if (p == "android") return true
            return p.contains("phone") ||
                p.contains("telecom") ||
                p.contains("telephony") ||
                p.contains("dialer") ||
                p.contains("incallui") ||
                p.contains("incall") ||
                p.contains("systemui")
        }

        private val USSD_CODE_REGEX = Regex("""\*\d[\d*]*#""")
        private val USSD_SERVICE_PREFIX_REGEX = Regex("""^\*\d+\*""")

        /**
         * If the USSD window prints a full code, make sure it belongs to our money-send service
         * (e.g. *883* / *926*), not an unrelated user-dialed menu like *121#.
         */
        fun belongsToSession(expectedCode: String, dialogText: String): Boolean {
            val foundCodes = USSD_CODE_REGEX.findAll(dialogText).map { it.value }.toList()
            if (foundCodes.isEmpty()) return true
            val prefix = USSD_SERVICE_PREFIX_REGEX.find(expectedCode)?.value ?: return true
            return foundCodes.any { it.startsWith(prefix) }
        }

        fun normalizeLabel(value: CharSequence?): String? {
            return value?.toString()?.trim()?.lowercase()?.trimEnd('.', ':')?.takeIf { it.isNotEmpty() }
        }
    }
}

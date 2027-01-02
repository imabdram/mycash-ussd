package com.mycash.ussd.ussd

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.util.Log
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import android.os.Bundle
import android.telecom.TelecomManager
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

    private val deviceDialerPackages: Set<String> by lazy {

        val found = mutableSetOf<String>()
        runCatching {
            val telecom = getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            telecom?.defaultDialerPackage?.let { found.add(it.lowercase()) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                telecom?.systemDialerPackage?.let { found.add(it.lowercase()) }
            }
        }
        found
    }

    private val homePackages: Set<String> by lazy {
        val found = mutableSetOf<String>()
        runCatching {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(intent, 0).forEach {
                it.activityInfo?.packageName?.lowercase()?.let(found::add)
            }
            packageManager.resolveActivity(intent, 0)?.activityInfo?.packageName?.lowercase()?.let(found::add)
        }
        found
    }

    /** Package of an app in front that can hide the USSD dialog (e.g. Camera), or null when phone/dialer/home/this app is in front. */
    fun blockingForegroundPackage(): String? {
        if (isActuallyScreenLocked()) return null
        val pkg = rootInActiveWindow?.packageName?.toString()?.lowercase() ?: return null
        // Our own app is never a blocker. During a manual send the app is in front, and
        // pressing Home here would push the user out of the app (looks like a crash).
        if (pkg == packageName.lowercase()) return null
        if (isTrustedPackage(pkg) || pkg in homePackages) return null
        return pkg
    }

    /** Leaves the blocking app without touching any of its controls. */
    fun goHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)

    fun isTrustedPackage(pkg: String?): Boolean {
        val normalized = pkg?.trim()?.lowercase() ?: return false
        return isPhonePackageName(normalized) || normalized in deviceDialerPackages
    }

    /** USSD code of a failed session whose dialog could not be closed because the phone was locked. */
    @Volatile
    private var pendingDismissCode: String? = null

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            runCatching { dismissPendingStaleDialog() }
            // Send any transactions that were queued while the screen was locked.
            runCatching { (context?.applicationContext as? com.mycash.ussd.MyCashApp)?.queue?.recoverQueued() }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        runCatching {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_SCREEN_ON)
            }
            registerReceiver(unlockReceiver, filter)
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(unlockReceiver) }
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val session = UssdSessionHolder.active
        if (session == null) {
            if (pendingDismissCode != null) runCatching { dismissPendingStaleDialog() }
            return
        }
        pendingDismissCode = null
        if (session.completed.isCompleted) return
        if (System.currentTimeMillis() - session.createdAt > ActiveUssdSession.SESSION_MAX_AGE_MS) return
        // Never read the lock screen. Its notifications can contain words like "failed" and would be mistaken for a carrier reply.
        if (isScreenLocked()) return

        val roots = candidateRoots()
        Log.d("MyCashAccessibility", "event: roots=${roots.size} locked=${isActuallyScreenLocked()} allow=${settings.isAllowSendWhileLocked()}")
        for (root in roots) {
            if (session.completed.isCompleted) break
            runCatching { handleRoot(session, root) }
        }
    }

    override fun onInterrupt() {
        // Keep UssdSessionHolder.active intact; UssdQueue owns timeouts and cleanup.
    }

    private fun handleRoot(session: ActiveUssdSession, root: AccessibilityNodeInfo) {
        if (isScreenLocked()) return
        val pkg = root.packageName?.toString()
        val dialogText = collectText(root).trim()
        if (dialogText.isEmpty()) return
        Log.d("MyCashAccessibility", "handleRoot pkg=$pkg trusted=${isTrustedPackage(pkg)} pinPrompt=${isPinPromptText(dialogText)} text=${dialogText.take(80)}")

        val hasDialogControls = findEditableNode(root) != null ||
            findSendButton(root) != null ||
            findButtonByLabels(root, ABORT_LABEL_SETS) != null
        val looksUssd = isPinPromptText(dialogText) ||
            isCarrierFailureText(dialogText) ||
            isCarrierSuccessText(dialogText) ||
            isConfirmPromptText(dialogText) ||
            dialogText.contains("ussd", ignoreCase = true) ||
            dialogText.contains("*883", ignoreCase = true) ||
            dialogText.contains("*884", ignoreCase = true) ||
            dialogText.contains("*926", ignoreCase = true) ||
            dialogText.contains("*928", ignoreCase = true)

        // When the screen is physically locked, never read arbitrary text from the lock screen.
        // Only process genuine USSD dialogs; the lock screen can contain words like "failed"
        // that would be mistaken for a carrier reply.
        if (isActuallyScreenLocked() && !looksUssd) return

        // Accept only trusted dialer/telecom/SystemUI packages. Arbitrary apps that print
        // "USSD" or "Enter PIN" must never receive the saved wallet PIN.
        var trustedWindow = isTrustedPackage(pkg)
        // When the user opted in to send while locked, the USSD dialog may be hosted by a
        // package that is not on the trusted list on the lock screen. Accept it only when the
        // window clearly is a USSD PIN prompt, so a random app still cannot receive the PIN.
        if (!trustedWindow && settings.isAllowSendWhileLocked() && isActuallyScreenLocked() &&
            isPinPromptText(dialogText)
        ) {
            trustedWindow = true
            Log.d("MyCashAccessibility", "Locked send: accepting non-trusted host package $pkg for PIN prompt")
        }
        if (!trustedWindow) return
        if (!belongsToSession(session.expectedCode, dialogText, trustedWindow)) return
        val editableNode = findEditableNode(root)
        val isPinPrompt = isPinPromptText(dialogText)
        val isExplicitReject = isExplicitRejectionText(dialogText)

        // 1. PIN prompt comes BEFORE failure checks. Warning text such as
        // "Wrong PIN will block your account" is part of a valid PIN prompt.
        if (!session.pinEntered && editableNode != null && isPinPrompt && !isExplicitReject) {
            // Wake the screen if it is physically locked and the user opted in to send while locked.
            if (isActuallyScreenLocked() && settings.isAllowSendWhileLocked()) {
                runCatching {
                    val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                    if (pm?.isInteractive == false) {
                        val wl = pm.newWakeLock(
                            PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
                            "MyCashAccessibility::screen"
                        )
                        wl.setReferenceCounted(false)
                        wl.acquire(10_000L)
                    }
                }
            }
            if (session.pinClickAttempts >= MAX_PIN_CLICK_ATTEMPTS) return
            val now = System.currentTimeMillis()
            if (now - session.lastPinAttemptAt < PIN_ATTEMPT_INTERVAL_MS) return

            session.lastPinAttemptAt = now
            if (!setNodeText(editableNode, session.pin)) return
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
            return
        }

        // 2. Carrier rejection / failure: never type a PIN into error text, never auto-retry a rejected PIN.
        if (isCarrierFailureText(dialogText) &&
            (session.pinEntered || session.pinTextEntered || editableNode == null || isExplicitReject)
        ) {
            session.resultMessage = summarizeDialog(dialogText)
            session.completed.complete(false)
            closeDialogWithButtons(root, RESULT_CLOSE_LABEL_SETS)
            return
        }

        // 3. Follow-up confirmation step ("Reply 1 to confirm" / "Dir 1 si aad u xaqiijiso") after PIN.
        // Must run BEFORE carrier success: Somali prompts often end with "Mahadsanid" or mention "confirmed",
        // and must never be closed with Cancel as if the money was already sent.
        if (session.pinEntered && isConfirmPromptText(dialogText)) {
            if (!session.confirmSent) {
                val inputNode = findEditableNode(root)
                if (inputNode != null && setNodeText(inputNode, "1")) {
                    val sendNode = findSendButton(root)
                    if (sendNode != null && clickNodeOrParent(sendNode)) {
                        session.confirmSent = true
                        return
                    }
                }
                // Some carriers show a confirm prompt with Yes/Haa/OK buttons (no text input).
                val confirmButton = findButtonByLabels(root, SEND_LABEL_SETS)
                if (confirmButton != null && clickNodeOrParent(confirmButton)) {
                    session.confirmSent = true
                    return
                }
            }
            // Stay in session and wait for the carrier's final result dialog after sending "1".
            return
        }

        // 4. Carrier success confirmation (after PIN submission, not a PIN prompt, not a confirm prompt).
        if (session.pinEntered &&
            !isPinPrompt &&
            !isConfirmPromptText(dialogText) &&
            isCarrierSuccessText(dialogText)
        ) {
            session.resultMessage = summarizeDialog(dialogText)
            session.completed.complete(true)
            closeDialogWithButtons(root, RESULT_CLOSE_LABEL_SETS)
            return
        }
    }

    /**
     * Closes any remaining USSD dialog after timeout or failure.
     * For an active (not completed) session, clear typed PIN text and close only with
     * Cancel/Close or Back. Never click OK/Done, because that can submit the PIN.
     */
    fun dismissDialogSafely(session: ActiveUssdSession? = UssdSessionHolder.active) {
        val activeSession = session ?: return
        if (isActuallyScreenLocked()) {
            pendingDismissCode = activeSession.expectedCode
            return
        }
        val expectedCode = activeSession.expectedCode
        val completed = activeSession.completed.isCompleted
        for (root in candidateRoots()) {
            runCatching {
                val text = collectText(root).trim()
                if (text.isEmpty()) return@runCatching
                val trusted = isTrustedPackage(root.packageName?.toString())
                if (!trusted) return@runCatching
                if (!belongsToSession(expectedCode, text, trusted)) return@runCatching
                val looksUssd = findEditableNode(root) != null ||
                    isPinPromptText(text) ||
                    isCarrierFailureText(text) ||
                    isCarrierSuccessText(text) ||
                    isConfirmPromptText(text) ||
                    text.contains("ussd", ignoreCase = true) ||
                    text.contains("*883", ignoreCase = true) ||
                    text.contains("*884", ignoreCase = true) ||
                    text.contains("*926", ignoreCase = true) ||
                    text.contains("*928", ignoreCase = true)
                if (!looksUssd) return@runCatching
                when {
                    completed -> closeDialogWithButtons(root, RESULT_CLOSE_LABEL_SETS)
                    else -> {
                        if (activeSession.pinTextEntered) {
                            findEditableNode(root)?.let { setNodeText(it, "") }
                        }
                        val cancel = findButtonByLabels(root, CANCEL_ONLY_LABEL_SETS)
                        if (cancel == null || !clickNodeOrParent(cancel)) {
                            performGlobalAction(GLOBAL_ACTION_BACK)
                        }
                    }
                }
            }
        }
    }

    /**
     * After unlock, close a stale USSD dialog left by a session that failed while the phone was locked.
     * Runs only when no payment is active. Clears typed text and closes only with Cancel or Back;
     * never clicks OK/Done, because that can submit a PIN.
     */
    private fun dismissPendingStaleDialog() {
        val code = pendingDismissCode ?: return
        if (isActuallyScreenLocked()) return
        if (UssdSessionHolder.active != null) return
        for (root in candidateRoots()) {
            runCatching {
                val pkg = root.packageName?.toString()
                if (!isTrustedPackage(pkg)) return@runCatching
                val text = collectText(root).trim()
                if (text.isEmpty()) return@runCatching
                if (!belongsToSession(code, text, true)) return@runCatching
                if (!looksLikeUssd(text) && findEditableNode(root) == null) return@runCatching
                findEditableNode(root)?.let { setNodeText(it, "") }
                val cancel = findButtonByLabels(root, CANCEL_ONLY_LABEL_SETS)
                if (cancel == null || !clickNodeOrParent(cancel)) {
                    performGlobalAction(GLOBAL_ACTION_BACK)
                }
            }
        }
        pendingDismissCode = null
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

    private val settings by lazy { com.mycash.ussd.data.SettingsStore(applicationContext) }

    /** True when the lock screen (keyguard) is showing, ignoring the "send while locked" setting. */
    fun isActuallyScreenLocked(): Boolean {
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return false
        return km.isKeyguardLocked ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && km.isDeviceLocked)
    }

    /** True when the lock screen (keyguard) is showing. The service ignores all windows while locked, unless the user enabled "send while locked". */
    fun isScreenLocked(): Boolean {
        if (settings.isAllowSendWhileLocked()) return false
        return isActuallyScreenLocked()
    }

    /** Read-only snapshot for UssdQueue timeout recovery (no side effects). */
    fun currentUssdRoots(): List<AccessibilityNodeInfo> = candidateRoots()

    fun collectVisibleText(node: AccessibilityNodeInfo): String = collectText(node)

    fun hasDialogControls(root: AccessibilityNodeInfo): Boolean {
        return findEditableNode(root) != null ||
            findSendButton(root) != null ||
            findButtonByLabels(root, ABORT_LABEL_SETS) != null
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

    private fun summarizeDialog(text: String): String = summarize(text)

    companion object {
        @Volatile
        var instance: MyCashAccessibilityService? = null
            private set

        fun summarize(text: String): String {
            return text.replace(Regex("\\s+"), " ").trim().take(MAX_SUMMARY_CHARS)
        }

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
        // Abort/cleanup labels never include OK/Done: OK may submit a typed PIN.
        private val CANCEL_ONLY_LABEL_SETS = listOf(
            setOf("cancel", "close", "dismiss", "close window")
        )
        private val ABORT_LABEL_SETS = CANCEL_ONLY_LABEL_SETS

        // Word-boundary PIN/password match — never matches "Enter amount", "Enter mobile", etc.
        private val PIN_PROMPT_REGEX = Regex(
            pattern = """\bpin\b|\bpassword\b|\blambarka\w*\s+sirta\b|\bgeli\s+sirta\b""",
            option = RegexOption.IGNORE_CASE
        )
        private val CARRIER_FAILURE_REGEX = Regex(
            pattern = """wrong\s+pin|invalid\s+pin|incorrect\s+pin|pin\s+(?:is\s+)?(?:incorrect|wrong|invalid)|invalid\s+password|wrong\s+password|insufficient|not\s+enough|low\s+balance|balance\s+is\s+low|\bfailed\b|\bfailure\b|unsuccessful|not\s+successful|\brejected\b|\bdeclined\b|\berror\b|\binvalid\b|\bkhalad\w*\b|guul\s*darro|\bblocked\b|\blocked\b|limit\s+exceeded|exceed\w*\s+(?:your\s+)?limit|service\s+unavailable|try\s+again\s+later|unable\s+to\s+(?:complete|process|send)|timed\s+out|\bcancelled\b|\bcanceled\b|lama\s+fulin|laguma\s+guuleysan|aan\s+ku\s+filnayn|khaldan|qalad|diidnay|waa\s+la\s+diiday""",
            option = RegexOption.IGNORE_CASE
        )
        private val CARRIER_SUCCESS_REGEX = Regex(
            pattern = """\bsuccess(?:ful|fully)?\b|\bcompleted\b|\b(?:payment|transfer|transaction)\s+confirmed\b|has\s+been\s+sent|you\s+(?:have\s+)?sent|\bsent\s+to\b|\b(?:la|waa\s+la|waad|u)\s+diray\b|\bguul\s+ayaa\b|\bguul\b|\bloo\s+wareejiyay\b|\bloo\s+diray\b|\bwaa\s+loo\b|\bu\s+dirtay\b|\bu\s+wareejisay\b|waad\s+u\s+dirtay|waad\s+u\s+wareejisay|lacagta\s+waa\s+la\s+diray|dhaqdhaqaaqa\s+waa\s+la\s+fuliyay""",
            option = RegexOption.IGNORE_CASE
        )
        // Explicit carrier rejection only. Warning text like "Wrong PIN will block your account"
        // does not match this, so the PIN prompt is handled first.
        private val EXPLICIT_REJECTION_REGEX = Regex(
            pattern = """\b(?:wrong|invalid|incorrect)\s+pin\s*(?:[.!]|$|(?:please\s+)?try\s+again|(?:is\s+)?(?:wrong|invalid|incorrect|failed|rejected))|\bpin\s+(?:is\s+)?(?:wrong|incorrect|invalid|blocked)\b|\b(?:wrong|invalid)\s+password\b|\binsufficient\s+(?:balance|funds)\b|\bnot\s+enough\b|\b(?:transaction|payment|transfer)\s+(?:failed|unsuccessful|rejected|declined)\b|\bservice\s+unavailable\b""",
            option = RegexOption.IGNORE_CASE
        )
        private val CONFIRM_PROMPT_REGEX = Regex(
            pattern = """(?:reply|enter|press|geli|dir)\s+1\b|\b1\s*[.):\-]\s*(?:yes|haa|confirm|xaqiiji)\b|\bconfirm\w*\b[^\n]{0,40}\b1\b|\bxaqiij\w*\b[^\n]{0,40}\b1\b|\b1\b[^\n]{0,25}\bxaqiij\w*\b""",
            option = RegexOption.IGNORE_CASE
        )

        fun isPinPromptText(text: String): Boolean = PIN_PROMPT_REGEX.containsMatchIn(text)

        fun isCarrierFailureText(text: String): Boolean = CARRIER_FAILURE_REGEX.containsMatchIn(text)

        fun isExplicitRejectionText(text: String): Boolean = EXPLICIT_REJECTION_REGEX.containsMatchIn(text)

        fun isCarrierSuccessText(text: String): Boolean = CARRIER_SUCCESS_REGEX.containsMatchIn(text)

        fun isConfirmPromptText(text: String): Boolean = CONFIRM_PROMPT_REGEX.containsMatchIn(text)

        fun looksLikeUssd(text: String): Boolean {
            return isPinPromptText(text) ||
                isCarrierFailureText(text) ||
                isCarrierSuccessText(text) ||
                isConfirmPromptText(text) ||
                text.contains("ussd", ignoreCase = true) ||
                text.contains("*883", ignoreCase = true) ||
                text.contains("*884", ignoreCase = true) ||
                text.contains("*926", ignoreCase = true) ||
                text.contains("*928", ignoreCase = true)
        }

        // Exact allow-list only. Substring matching lets a package like com.evil.phone pass.
        private val TRUSTED_DIALER_PACKAGES = setOf(
            "android",
            "com.android.phone",
            "com.android.server.telecom",
            "com.android.systemui",
            "com.android.dialer",
            "com.android.incallui",
            "com.google.android.dialer",
            "com.samsung.android.dialer",
            "com.samsung.android.incallui",
            "com.samsung.android.telephony",
            "com.transsion.telephony",
            "com.transsion.dialer",
            "com.mediatek.telephony",
            "com.mediatek.dialer",
            "com.huawei.android.dialer",
            "com.huawei.phone",
            "com.oneplus.dialer",
            "com.oplus.dialer",
            "com.coloros.dialer",
            "com.miui.securitycenter"
        )

        fun isPhonePackageName(pkg: String?): Boolean {
            val p = pkg?.trim()?.lowercase() ?: return false
            return p in TRUSTED_DIALER_PACKAGES
        }

        private val USSD_CODE_REGEX = Regex("""\*\d[\d*]*#""")
        private val USSD_SERVICE_PREFIX_REGEX = Regex("""^\*\d+\*""")

        /**
         * If the USSD window prints a full code, make sure it belongs to our money-send service
         * (e.g. *883* / *926*), not an unrelated user-dialed menu like *121#.
         */
        fun belongsToSession(
            expectedCode: String,
            dialogText: String,
            trustedDialer: Boolean = true
        ): Boolean {
            val foundCodes = USSD_CODE_REGEX.findAll(dialogText).map { it.value }.toList()
            val prefix = USSD_SERVICE_PREFIX_REGEX.find(expectedCode)?.value ?: return true
            if (foundCodes.isEmpty()) return trustedDialer
            return foundCodes.any { it.startsWith(prefix) }
        }

        fun normalizeLabel(value: CharSequence?): String? {
            return value?.toString()?.trim()?.lowercase()?.trimEnd('.', ':')?.takeIf { it.isNotEmpty() }
        }
    }
}

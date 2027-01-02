# MyCash USSD — Bug, Error and Fix Report

Scope: all app source (`app/src/main`), manifest, resources, Gradle files, unit tests, and `README.md`.
Date: 2026-12-30.

Verification done while writing this report:
- Read all code files in the project.
- Ran `./gradlew testDebugUnitTest --offline` → **BUILD SUCCESSFUL**.
- Existing tests pass, but they do not cover the bugs below.
- No device or emulator test was run. USSD, SMS, Accessibility, keystore, and Android 13/14 behavior need a real phone test.

Status: **Fixed.** App code was changed to address all 34 items. Build and unit tests pass (`./gradlew testDebugUnitTest assembleDebug --offline`). Device testing is still needed for USSD, SMS, Accessibility, keystore, and Android 13/14 behavior.

Severity legend:
- **Critical** — can lose data, lose money, or leak the wallet PIN.
- **High** — breaks a core feature or causes wrong transfers.
- **Medium** — causes wrong results, bad UX, or fails on common real cases.
- **Low** — minor UX, cleanup, or documentation mismatch.

---

## Summary table

| ID | Sev | Area | Bug |
| --- | --- | --- | --- |
| B-01 | Critical | Database | `fallbackToDestructiveMigration()` can wipe all customers and history |
| B-02 | Critical | Accessibility | Any app with "phone", "USSD", and "Enter PIN" can receive your saved PIN |
| B-03 | Critical | Accessibility | Timeout cleanup can tap `OK` on a PIN dialog and submit the PIN after failure |
| B-04 | High | Retry | Retry of `UNMATCHED` matches the wrong wallet column (cross-wallet match) |
| B-05 | High | Retry / limits | Retry bypasses max send limit, disabled customer, `payMode`, and auto-send off |
| B-06 | High | App lock | App lock can be enabled with no PIN, and it never re-locks after background |
| B-07 | High | SMS senders | Saving SMS senders erases `AMTEL` and can drop `MYCASH`, so valid SMS get ignored |
| B-08 | High | Customers | Manual add/edit allows duplicate wallet numbers, so payments become `UNMATCHED` |
| B-09 | High | Storage | Encrypted prefs creation is unguarded and can crash app startup |
| B-10 | High | USSD timing | Session age (75 s) is shorter than the queue timeout (80 s), so late replies are lost |
| B-11 | High | Accessibility | Carrier failure check runs before PIN prompt check and can abort a valid PIN dialog |
| B-12 | Medium | Backup | Customer `maxSendLimit` is not exported or imported |
| B-13 | Medium | Backup | Export reports success even when the output stream is `null` |
| B-14 | Medium | Phone parsing | `00252...` numbers are not normalized |
| B-15 | Medium | SMS parsing | EVCPlus/Zaad sent via Sahal are always labelled `SAHAL` |
| B-16 | Medium | SMS parsing | MyCash payer phone regex can capture a transaction ID instead of the phone |
| B-17 | Medium | SMS parsing | MyCash fingerprint includes appended top-up text, so duplicates can be sent twice |
| B-18 | Medium | Activity | Only the newest 200 transactions load; Today totals, search, and filters miss older rows |
| B-19 | Medium | Limits | New customer dialog stores the current global limit as a fixed per-customer limit |
| B-20 | Medium | Customer input | Phone field truncates `+252`/`252` pastes and accepts invalid numbers |
| B-21 | Medium | Diagnostics | Error explanation uses fragile substring checks and shows wrong causes |
| B-22 | Medium | Manual send | Manual Send ignores disabled customer, max limit, and `payMode` |
| B-23 | Medium | Queue | Turning auto-send off does not pause rows already in `QUEUED` |
| B-24 | Medium | Permissions | Missing `READ_PHONE_STATE` silently disables call check and SIM lookup |
| B-25 | Medium | Notifications | Notification toggles are chosen by matching words in the title; IDs are not thread-safe |
| B-26 | Low | Settings | Saved limit/threshold messages can show a rejected or raw value |
| B-27 | Low | Main UI | Global limit value is not state, so the Add Customer dialog can show a stale default |
| B-28 | Low | Main UI | Foreground service starts on every recomposition |
| B-29 | Low | Onboarding | `onFinish = {}` is dead and onboarding can be finished without permissions/PIN |
| B-30 | Low | App lock | "Use PIN" on the biometric prompt shows a red error banner |
| B-31 | Low | Settings | Unused `KEY_APP_LOCK_PIN` constant and unused DataStore dependency |
| B-32 | Low | Docs | `README.md` timeout, notification, and build path are stale or machine-specific |
| B-33 | Low | Validation | `UssdQueue` does not reject zero, negative, or non-finite amounts |
| B-34 | Low | Migration | `MIGRATION_4_5` copies old numbers without normalization |

---

## Critical bugs

### B-01 — Destructive database fallback can wipe all data
**Where:** `app/src/main/java/com/mycash/ussd/data/AppDatabase.kt:77-78`

**Problem:** `Room.databaseBuilder(...).addMigrations(3→4, 4→5, 5→6, 6→7, 7→8).fallbackToDestructiveMigration()`.
Only migrations from version 3 exist. If a device still has database version 1 or 2, or if any migration fails validation, Room deletes the database. All customers and transaction history are lost without a message.

**Fix:**
1. Remove `.fallbackToDestructiveMigration()`.
2. Add migrations for every version that exists in the wild (for example `1→2`, `2→3`) or raise the minimum installed DB version and provide a safe migration path.
3. Set `exportSchema = true` and keep schemas in `app/schemas` so Room can verify migrations in tests.
4. Add a `MigrationTestHelper` test for every version path.
5. If you must handle downgrade, use `.fallbackToDestructiveMigrationOnDowngrade()` only, not normal upgrades.

---

### B-02 — PIN can be typed into a malicious app window
**Where:** `app/src/main/java/com/mycash/ussd/ussd/MyCashAccessibilityService.kt:62, 139-157, 352-365`

**Problem:** The service accepts a window when `isPhonePackageName(pkg)` is true **or** when `looksUssd(text) && hasDialogControls`. `isPhonePackageName` uses substring matching (`pkg.contains("phone")`, `contains("telecom")`, etc.). Any app with a package name like `com.evil.phone` and an editable field labelled "Enter PIN" plus text "USSD" passes the check. The service then types the saved MyCash/Sahal PIN into that app's field. `belongsToSession` returns `true` when the dialog contains no USSD code, so it does not stop this.

**Fix:**
1. Replace substring matching with an exact allow-list of trusted dialer/telecom packages. Build it from `TelecomManager.defaultDialerPackage`, `TelecomManager.getSystemDialerPackage()` (API where available), and known OEM packages, or restrict `accessibility_service_config.xml` with `android:packageNames`.
2. Do not trust arbitrary packages that "look like USSD".
3. Make `belongsToSession` stricter: when a session has an expected USSD service prefix and the window is not a known dialer, require the window text to contain a matching USSD code. Do not return `true` just because no code is found.
4. Add a security test: a non-phone package with "Enter PIN" and "USSD" text must never receive PIN input.

---

### B-03 — Timeout cleanup can submit the PIN by clicking `OK`
**Where:** `app/src/main/java/com/mycash/ussd/ussd/MyCashAccessibilityService.kt:136-159, 309-313`

**Problem:** `dismissDialogSafely()` runs in `UssdQueue.runAttempt`'s `finally` block, even after a failed/timed-out attempt. It calls `closeDialogWithButtons(root, ABORT_LABEL_SETS)`. `ABORT_LABEL_SETS` tries `cancel/close/dismiss/close window` first, then `ok/done`. If a dialer's PIN dialog uses `OK` as the submit button and has no Cancel button, and PIN text was already typed (`pinTextEntered = true`) but Send click failed, cleanup can click `OK`, submit the PIN, and complete a transfer after the queue already marked the attempt failed. Auto-retry can then send a second time.

**Fix:**
1. Never click `ok/done` while `session.pinTextEntered` is true and `session.completed` is false.
2. In `dismissDialogSafely`, clear the editable field first, then close with Cancel/Close only, or use `performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)`.
3. Remove `ok/done` from `ABORT_LABEL_SETS` for active PIN dialogs; use those labels only for result dialogs after `session.completed` is true.
4. Add a test or manual test: timeout with PIN typed must not submit the transfer.

---

## High bugs

### B-04 — Retry of `UNMATCHED` can cross-match the wrong wallet
**Where:** `app/src/main/java/com/mycash/ussd/MainActivity.kt:330-339`

**Problem:** When an `UNMATCHED` transaction has no target, retry looks up the customer like this:
```kotlin
app.database.customerDao().findByMycashNumber(fresh.receivingNumber).firstOrNull()
    ?: app.database.customerDao().findBySahalNumber(fresh.receivingNumber).firstOrNull()
```
It ignores the incoming provider. An incoming Sahal payment from a number that later appears in a customer's MyCash field can be linked to that wrong customer and paid to the wrong wallet. This breaks the documented rule that matching uses only the incoming network column.

**Fix:**
1. Choose the lookup by the original payment network, not the outgoing channel:
```kotlin
val lookup = if (fresh.provider == "MYCASH") dao.findByMycashNumber(fresh.receivingNumber)
             else dao.findBySahalNumber(fresh.receivingNumber)
val matches = lookup.distinctBy { it.id }
val customer = matches.singleOrNull()
```
2. If `matches.size > 1`, stop with a message: "Multiple customers share this number."
3. Do not fall back to the other wallet column. Add a unit test for this retry path.

---

### B-05 — Retry bypasses safety rules
**Where:** `app/src/main/java/com/mycash/ussd/MainActivity.kt:300-370`; `app/src/main/java/com/mycash/ussd/data/Daos.kt:57-70`

**Problem:** `requeueForRetry` moves any `FAILED`, `UNMATCHED`, `PAUSED`, or `UNCONFIRMED` row to `QUEUED` after a confirm dialog. A row held `PAUSED` because of max send limit, disabled customer, auto-send off, or `payMode` mismatch can be retried and sent anyway. `UssdQueue.process` also does not re-check those rules.

**Fix:**
1. Re-run routing and limit checks in `onRetry` before requeueing:
   - customer disabled
   - amount above effective limit
   - `payMode` mismatch
   - auto-send off (unless you intentionally allow manual retry; then label it clearly)
2. If a rule fails, keep the row `PAUSED` with the new reason and show the reason. Do not silently queue it.
3. For an explicit override, show a second warning that names the bypassed rule, and record it in the note.
4. Add tests around `resolveRouting` plus limit checks on retry.

---

### B-06 — App lock can be enabled without a PIN and does not re-lock
**Where:** `app/src/main/java/com/mycash/ussd/MainActivity.kt:139-150, 1365-1380`

**Problem:**
1. The unlock check is `!isAppLockEnabled() || getPin().isNullOrEmpty()`. If the user enables App lock before saving a MyCash PIN, the lock does nothing.
2. `unlocked` is `remember` state. If the app goes to background and returns without process death, it stays unlocked. "Require PIN to open app" only works on cold start.
3. PIN is compared with `==` and there is no attempt limit.

**Fix:**
1. Disable the App lock switch when `hasPin` is false, or prompt the user to set a PIN first.
2. Re-lock when the app goes to background. Use `LifecycleEventObserver` or `onStop()` and set `unlocked = false` when App lock is enabled. Optionally allow a short grace period.
3. Compare PIN with `MessageDigest.isEqual` (constant time), and add a small delay or attempt limit after wrong PINs.
4. Add a manual test: enable lock, press Home, return to app, lock screen must show.

---

### B-07 — Saving SMS senders can remove `MYCASH` and `AMTEL`
**Where:** `app/src/main/java/com/mycash/ussd/data/SettingsStore.kt:58-80, 170`; `app/src/main/java/com/mycash/ussd/sms/SmsReceiver.kt:24-42`

**Problem:** The default allowed-sender list is `898,192,EVCPlus,MYCASH,AMTEL`. `setProviderSenders` overwrites `allowed_senders` with only the four field values. If the MyCash sender field is left blank, `MYCASH` is dropped. `AMTEL` is always dropped unless the user typed it into a field. `SmsReceiver` adds `EVCPlus` again but does not add `MYCASH` or `AMTEL` again. Result: real MyCash/Amtel SMS are ignored by the strict allow-list until the user re-enters those names.

**Fix:**
1. Keep provider fields and the allow-list separate. Never overwrite the allow-list with a partial list.
2. Build the allow-list as a set of defaults plus all non-blank provider fields:
```kotlin
val combined = buildSet {
    addAll(listOf("898", "192", "EVCPlus", "MYCASH", "AMTEL"))
    listOf(s, e, z, m).filter { it.isNotBlank() }.forEach { add(it) }
}.joinToString(",")
```
3. In `SmsReceiver`, use one helper `settings.getAllowedSendersSet()` that does this merge, instead of duplicating logic.
4. Add tests: save blank MyCash sender → `MYCASH` and `AMTEL` still allowed.

---

### B-08 — Manual customer save allows duplicate wallet numbers
**Where:** `app/src/main/java/com/mycash/ussd/MainActivity.kt:405-445, 2070-2260`

**Problem:** Import checks duplicates with `LocalBackup.planCustomerImport`, but manual Add/Edit does not. Two customers can share a MyCash or Sahal number. Then every payment from that number matches two customers and becomes `UNMATCHED`.

**Fix:**
1. In the `onSave` coroutine, run a Room transaction:
   - normalize both numbers
   - query `findByMycashNumber(mycash)` and `findBySahalNumber(sahal)`
   - filter out the current customer id when editing
   - if any match exists, show a snackbar ("Number already used by X") and do not save
2. Keep both queries inside `withTransaction` to avoid a race between two saves.
3. Add a test for this check if you move it into a pure helper.

---

### B-09 — Encrypted prefs setup can crash the app
**Where:** `app/src/main/java/com/mycash/ussd/data/SettingsStore.kt:11-19`; `app/src/main/java/com/mycash/ussd/MyCashApp.kt:17-23`; `app/src/main/java/com/mycash/ussd/notifications/Notifications.kt:45, 71`

**Problem:** `EncryptedSharedPreferences.create(...)` is called without `try/catch`. If the Android Keystore key is invalidated, the file is corrupted, or encryption fails, the app crashes in `Application.onCreate`. The same call also creates a new instance for every notification, which is slow and repeats the risk.

**Fix:**
1. Make `SettingsStore` construction safe:
```kotlin
private val prefs: SharedPreferences = try {
    EncryptedSharedPreferences.create(...)
} catch (t: Throwable) {
    Log.e("SettingsStore", "Encrypted prefs failed", t)
    context.getSharedPreferences("mycash_ussd_fallback_prefs", Context.MODE_PRIVATE)
}
```
   Show a warning in Settings if the fallback is active. Better: delete/recreate the encrypted file only after a user-visible error.
2. Create one `SettingsStore` in `MyCashApp` and pass it to `Notifications`, or pass `app.settings` into notification helpers. Do not construct it inside `notifyTransfer`/`notifyLowBalance`.

---

### B-10 — Accessibility session expires before the queue timeout
**Where:** `app/src/main/java/com/mycash/ussd/ussd/UssdQueue.kt:46, 440-441`; `app/src/main/java/com/mycash/ussd/ussd/MyCashAccessibilityService.kt:30`

**Problem:**
- `SESSION_MAX_AGE_MS = 75_000L`
- Queue waits `TIMEOUT_MS = 35_000L` for PIN, then `POST_PIN_RESULT_TIMEOUT_MS = 45_000L` for the carrier reply.
- Total wait is 80 s. For the last 5 s, `onAccessibilityEvent` ignores events because the session is too old. A late carrier reply in that window is missed, and the transfer becomes `UNCONFIRMED`.

**Fix:**
1. Define one timeout budget and derive the max age:
```kotlin
const val SESSION_MAX_AGE_MS = TIMEOUT_MS + POST_PIN_RESULT_TIMEOUT_MS + 15_000L
```
2. Move these constants to one place (for example `UssdTimeouts`) so they cannot drift.
3. Keep `scanFinalResultNow` as a last-resort read, but do not rely on it for normal events.

---

### B-11 — Failure check can abort a valid PIN prompt
**Where:** `app/src/main/java/com/mycash/ussd/ussd/MyCashAccessibilityService.kt:64-71`

**Problem:** Step 1 checks `isCarrierFailureText(dialogText) && (session.pinEntered || hasDialogControls)` before the PIN prompt step. A PIN dialog that includes warning text such as "Wrong PIN will block your account" or "Do not enter an invalid PIN" matches the failure regex and has dialog controls, so the service marks the transfer failed before typing the PIN.

**Fix:**
1. Before PIN entry, treat a window as a PIN prompt first when there is an editable field and the text matches `isPinPromptText` and not an explicit rejection phrase.
2. Only treat carrier failure before PIN entry when there is no editable field (or after `pinTextEntered`).
3. Narrow the failure regex or add a separate `CARRIER_REJECTION_REGEX` for explicit results like "Wrong PIN. Please try again", "Insufficient balance", "Transaction failed".
4. Add a test prompt: "Enter PIN. Wrong PIN will block the account" must be classified as a PIN prompt, not a failure.

---

## Medium bugs

### B-12 — Backup loses per-customer max send limit
**Where:** `app/src/main/java/com/mycash/ussd/data/LocalBackup.kt:16-32, 36-70`

**Problem:** `exportCustomers` writes `name`, `mycashNumber`, `sahalNumber`, `payMode`, and `isEnabled`. It does not write `maxSendLimit`. `importCustomers` does not read it. After restore, all per-customer limits become 0 (use global limit).

**Fix:**
1. Export: `put("maxSendLimit", c.maxSendLimit)`.
2. Import: `val maxSendLimit = obj.optDouble("maxSendLimit", 0.0).let { if (it.isFinite() && it >= 0.0) it else 0.0 }`, then set it on `CustomerEntity`.
3. Keep backup version at 4 if old files are still readable; new field is optional.
4. Add a round-trip test.

---

### B-13 — Export reports success when nothing was written
**Where:** `app/src/main/java/com/mycash/ussd/MainActivity.kt:1007-1022`

**Problem:** `openOutputStream(uri)?.use { ... }` returns without error if the stream is `null`, then `runCatching` returns `customers.size`, and the snackbar says "Exported N customers". No file was written.

**Fix:**
```kotlin
val out = context.contentResolver.openOutputStream(uri)
    ?: error("Could not open the selected file")
out.use { it.write(json.toByteArray(Charsets.UTF_8)) }
```

---

### B-14 — `00252` prefix is not normalized
**Where:** `app/src/main/java/com/mycash/ussd/sms/PhoneNormalizer.kt:4-12`

**Problem:** `normalize` handles `252...` and `0...`, but an international number written as `00252618803822` starts with `0`, so it only loses one zero and becomes `0252618803822`. It will not match a stored customer number.

**Fix:**
```kotlin
return when {
    digits.startsWith("00252") && digits.length > 11 -> digits.removePrefix("00252")
    digits.startsWith("252") && digits.length > 9 -> digits.removePrefix("252")
    digits.startsWith("0") && digits.length > 8 -> digits.removePrefix("0")
    else -> digits
}
```
Add tests for `00252...`, `+252...`, `252...`, `0...`, and plain local numbers.

---

### B-15 — EVCPlus and Zaad messages sent via Sahal are labelled `SAHAL`
**Where:** `app/src/main/java/com/mycash/ussd/sms/PaymentSmsParser.kt:80-88`

**Problem:** Provider detection checks `upperBody.contains("SAHAL") || upperSender.contains("SAHAL")` before EVCPLUS and ZAAD. Real messages like `[EVCPlus] ... via Sahal mfs` or `[SAHAL] ... via Telesom ZAAD` match `SAHAL` first. They are stored and shown as `SAHAL` instead of `EVCPLUS`/`ZAAD`. Routing is the same for all non-MyCash providers, but reports, low-balance alerts, and Activity labels are wrong.

**Fix:**
1. Check sender identity and explicit bracketed prefixes first:
   - sender contains `MYCASH`/`AMTEL` or configured MyCash sender → `MYCASH`
   - sender contains `EVC` or body has `EVCPLUS`/`EVC PLUS` prefix → `EVCPLUS`
   - sender contains `ZAAD` or body starts with/contains `ZAAD` prefix → `ZAAD`
   - otherwise if body/sender contains `SAHAL` → `SAHAL`
2. Do not let "via Sahal" override an explicit sender/provider label.
3. Add tests that assert `provider` for the existing EVCPlus and Zaad sample bodies.

---

### B-16 — MyCash phone extraction can pick a transaction ID
**Where:** `app/src/main/java/com/mycash/ussd/sms/PaymentSmsParser.kt:56, 161`

**Problem:** `myCashPhonePattern = Regex("([+]?[0-9]{9,15})")` takes the first 9–15 digit run in the payment segment. If a MyCash SMS includes a long transaction ID or order number before the payer's phone, that ID is stored and normalized as the payer's number, so customer matching fails or matches the wrong person.

**Fix:**
1. Prefer numbers in the known phone position: after the incoming marker and name, or matching `+252...`, `252...`, or `0...`.
2. Exclude numbers immediately after `Tix`, `Txn`, `Transaction`, `Order`, or `ID`.
3. Fall back to a standalone 9-digit `6/7/9...` pattern, not any 9–15 digits.
4. Add tests with a long transaction ID before the payer number.

---

### B-17 — Duplicate MyCash payment can bypass the fingerprint
**Where:** `app/src/main/java/com/mycash/ussd/sms/PaymentSmsParser.kt:168-170, 100-105`

**Problem:** The MyCash fingerprint hashes `body.trim()`, including any appended automatic top-up receipt (`B1RTOP... You top-uped...`). If the same payment SMS is delivered again with a different appended top-up text, the fingerprint changes. The duplicate check then fails and the transfer can be queued twice. Non-MyCash messages also include the full body, which is usually stable, but MyCash top-up concatenation is the real risk.

**Fix:**
1. Compute the MyCash fingerprint from the payment part and stable fields only:
```kotlin
val fingerprint = sha256("MYCASH|$normalizedPhone|$amount|${balance.orEmpty()}|$paymentPart")
```
   Exclude the `B1RTOP`/top-up suffix.
2. If the payment part includes a unique transaction ID, include it; otherwise do not include volatile suffix text.
3. Add a test: same payment with two different top-up suffixes must have the same fingerprint.

---

### B-18 — Activity only loads the newest 200 rows
**Where:** `app/src/main/java/com/mycash/ussd/data/Daos.kt:40-41`; `app/src/main/java/com/mycash/ussd/MainActivity.kt:655-675`

**Problem:** `observeRecent()` uses `LIMIT 200`. The UI builds Today totals, search, and filters from that list. If there are more than 200 transactions in a day or in history, older rows are invisible and daily totals/counts are wrong. Also `startOfToday` is computed once with `remember`; if the app stays open past midnight, the "Today" cards and filter do not roll over.

**Fix:**
1. Add DAO queries for Activity paging and for today's totals instead of loading 200 rows:
   - `observePage(limit, offset)` or Paging 3
   - `observeTodaySince(startOfToday)`
2. Or raise the limit only as a temporary measure, and compute totals with SQL `SUM`/`COUNT` queries.
3. Recompute `startOfToday` on lifecycle resume and when the date changes (for example, a timer at midnight or a check on each resume).
4. Add DAO tests if you use Room in tests.

---

### B-19 — New customer stores the current global limit as a fixed override
**Where:** `app/src/main/java/com/mycash/ussd/MainActivity.kt:2101-2108, 2245-2248`

**Problem:** For a new customer, `maxSendLimitText` is prefilled with the current global limit when `globalLimit > 0`. On save, that prefilled value is stored in `customer.maxSendLimit`. Later the user changes the global limit, but this customer keeps the old value as a per-customer override. The field is supposed to mean "per-customer override; 0 = use global".

**Fix:**
1. Start the new-customer field blank (or "0"), with helper text: "Leave blank to use the global limit."
2. Show the global limit as a hint/placeholder, not as an editable default value:
   `placeholder = { Text(if (globalLimit > 0) "Global: $globalLimit" else "No limit") }`.
3. Save `0.0` when blank.
4. When editing an existing customer, show only their actual override; show the global limit as hint.
5. Change the keyboard to `KeyboardType.Decimal`, not `Number`, so decimal limits can be typed.

---

### B-20 — Phone input truncates `+252`/`252` and validation is too loose
**Where:** `app/src/main/java/com/mycash/ussd/MainActivity.kt:2081-2113, 2215-2230`

**Problem:**
1. The fields do `it.filter { ch -> ch.isDigit() }.take(10)`. Pasting `+252717111222` (12 digits) becomes `2527171112`, which is a wrong number. Pasting `00252...` also truncates.
2. `isValidPhone` accepts any 6-digit number for the MyCash field and any 9-digit number not starting with 0, such as `123456789`.
3. `displayPhone` has a redundant branch: any 9-digit number gets a leading `0`, even a legacy 9-digit value starting with `0`.

**Fix:**
1. Normalize before applying a length limit:
```kotlin
onValueChange = { raw ->
    val digits = raw.filter { it.isDigit() }
    // allow typing local 0xxxxxxxxx (10) or 6-digit merchant, and normalize full numbers
    mycash = if (digits.length > 10 && (digits.startsWith("252") || digits.startsWith("00252"))) {
        PhoneNormalizer.normalize(digits)
    } else digits.take(10)
}
```
   Or keep the raw text and normalize only on save.
2. Validate per wallet:
   - MyCash: 6-digit starting with `9` (merchant) or 10 digits starting with `0` (local mobile) or 9 digits starting with `6/7/9` if you want to accept local without 0.
   - Sahal/Golis: 6-digit merchant or local mobile in the same format.
3. Show a short inline error text under invalid fields instead of silently disabling Save.
4. Simplify `displayPhone` to handle only the stored normalized format.

---

### B-21 — Diagnostics show wrong error causes
**Where:** `app/src/main/java/com/mycash/ussd/MainActivity.kt:1885-1905` (Diagnostics card inside `TransactionDetailDialog`)

**Problem:** Error explanations use substring checks:
- `tx.status == "FAILED" && tx.note.contains("balance")` → "Insufficient balance. Carrier rejected..."
  The crash-recovery note is "Interrupted while sending (app restarted). Check wallet balance before retrying." It contains "balance", so a crash is shown as insufficient balance.
- `tx.status == "FAILED" && tx.note.contains("PIN")` → "Incorrect PIN. Carrier rejected..."
  The timeout note is "PIN entered but Send could not be tapped before timeout". It contains "PIN", so a timeout is shown as wrong PIN.

**Fix:**
1. Store a structured failure code on `TransactionEntity` (for example `failReason: String?`: `WRONG_PIN`, `LOW_BALANCE`, `TIMEOUT`, `NO_SIM`, `PERMISSION`, `CRASH_RECOVERY`, `VALIDATION`).
2. Set the code at each failure site and map it in Diagnostics. Keep `note` for the human text.
3. If you cannot add a column, match much narrower phrases (for example `"Insufficient balance"` or `"Wrong PIN"`), not generic "balance"/"PIN".
4. Add unit tests for the mapping function after you extract it.

---

### B-22 — Manual Send ignores customer and limit rules
**Where:** `app/src/main/java/com/mycash/ussd/MainActivity.kt:260-295, 620-665`

**Problem:** Manual Send checks only target length and amount. It queues transfers for disabled customers, amounts above the customer or global max send limit, and any `payMode`. It also bypasses auto-send off. Manual send may be intended to override auto-send, but silently bypassing disabled/limit is risky.

**Fix:**
1. Decide the rule and show it in the UI:
   - Block when customer is disabled.
   - Block or warn when amount > effective limit.
   - Allow `payMode` override only after a clear warning.
2. If manual send should override auto-send, add a `source = "MANUAL"` flag so queue can distinguish manual rows from SMS rows (also needed for B-23).
3. Validate target with `length >= 6` and finite amount before insert.

---

### B-23 — Auto-send off does not pause queued rows
**Where:** `app/src/main/java/com/mycash/ussd/ussd/UssdQueue.kt:112-170`; `app/src/main/java/com/mycash/ussd/sms/SmsReceiver.kt:60-78`

**Problem:** Auto-send is checked only when the SMS arrives. If a payment is `QUEUED` and the user turns auto-send off before the queue processes it (or while it waits for a call/retry delay), `UssdQueue.process` still dials. Manual sends should probably still go out, but auto rows should pause.

**Fix:**
1. Add a `source` column (`AUTO`/`MANUAL`) or infer from `provider != "MANUAL"`.
2. In `process`, before dialing an `AUTO` row, check `settings.autoSendEnabled.value`. If false, set `PAUSED` with note "Auto-send is turned off" and return.
3. Keep manual sends unaffected.
4. On enabling auto-send, leave paused rows for manual Retry or requeue them with a clear prompt.

---

### B-24 — Missing `READ_PHONE_STATE` gives misleading behavior
**Where:** `app/src/main/java/com/mycash/ussd/ussd/CallStateMonitor.kt:13-18`; `app/src/main/java/com/mycash/ussd/ussd/UssdQueue.kt:130-142, 400-406`

**Problem:**
1. `CallStateMonitor.isCallActive()` returns `false` when `READ_PHONE_STATE` is missing. The queue treats that as "no call" and can dial USSD during a real call.
2. `findPhoneAccountHandle` returns `null` when `READ_PHONE_STATE` is missing. The error says "SIM 1 is not available for calls (check SIM slot...)" instead of "Phone permission missing".

**Fix:**
1. Check `READ_PHONE_STATE` explicitly in `UssdQueue.process` and fail with "Phone permission missing (READ_PHONE_STATE)" before dialing.
2. Make `CallStateMonitor` return a tri-state (`ACTIVE`, `IDLE`, `UNKNOWN`). Treat `UNKNOWN` as "wait/fail", not "no call".
3. Update the validation notes and tests.

---

### B-25 — Notification toggles depend on title text; notification IDs are not safe
**Where:** `app/src/main/java/com/mycash/ussd/notifications/Notifications.kt:18, 44-86`

**Problem:**
1. `notifyTransfer` decides which user toggle to respect by `title.lowercase()` matching `"failed"`, `"unconfirmed"`, `"needs review"`, else "customer sent". If someone changes a title string, the toggle assignment changes silently. "Payment received" (queued) is grouped under "Customer sent", which is confusing.
2. `nextId++` is not thread-safe. SMS, USSD queue, and low-balance calls can run on different threads and get the same ID, replacing each other's notification.
3. Notifications have no `contentIntent`; tapping them does nothing.

**Fix:**
1. Change `notifyTransfer` to take an explicit category enum or boolean settings flag:
   `notifyTransfer(context, category = NotificationCategory.SENT, title, message)`.
2. Use `AtomicInteger` for IDs or stable IDs per transaction/category.
3. Add a `PendingIntent` to open `MainActivity`.
4. Add separate handling if "Payment received" should use its own toggle.

---

## Low bugs and cleanup

### B-26 — Saved limit messages can show a rejected value
**Where:** `app/src/main/java/com/mycash/ussd/MainActivity.kt:1105-1110, 1580-1590`

**Problem:** The global limit saves `limit.coerceAtLeast(0.0)` but shows `limit` in the snackbar. `toDoubleOrNull` can parse `NaN`/`Infinity`? `SettingsStore.setGlobalMaxSendLimit` rejects non-finite values silently, yet the UI still says "saved". The low-balance threshold shows the raw input even when the setter rejects it.

**Fix:**
1. Parse and validate first; reject non-finite and negative values with an inline error/snackbar.
2. Only show "saved" with the value returned from settings after saving.
3. Use `KeyboardType.Decimal` and a shared `parseAmount` helper.

---

### B-27 — Global limit in Add Customer can be stale
**Where:** `app/src/main/java/com/mycash/ussd/MainActivity.kt:398`

**Problem:** `val globalLimit = app.settings.getGlobalMaxSendLimit()` is a plain read during composition. Saving the global limit in Settings does not update a state value, so the next `CustomerDialog` can receive the old limit until some unrelated recomposition occurs.

**Fix:** Expose `globalMaxSendLimit` as a `StateFlow` in `SettingsStore` (like `autoSendEnabled`) and collect it in `MainScaffold`, or read the value fresh when the dialog opens. Also see B-19.

---

### B-28 — Foreground service starts on every recomposition
**Where:** `app/src/main/java/com/mycash/ussd/MainActivity.kt:150-153`

**Problem:** `MyCashForegroundService.start(this@MainActivity)` is called directly in the composable body. Every recomposition sends a new `startForegroundService` intent (and `onStartCommand` rebuilds the notification). `onResume` also calls it, so it is called often.

**Fix:** Wrap it in `LaunchedEffect(Unit) { MyCashForegroundService.start(context) }`, or rely on `onResume` and `MyCashApp.onCreate`. Keep the safe `runCatching` inside `start`.

---

### B-29 — Onboarding callback is dead and setup can be skipped
**Where:** `app/src/main/java/com/mycash/ussd/MainActivity.kt:143-146`; `app/src/main/java/com/mycash/ussd/ui/OnboardingScreen.kt:214-222`

**Problem:**
1. `onFinish = {}` is an empty callback. It works only because `settings.setOnboardingDone(true)` updates a `StateFlow` in `MainActivity`. The callback parameter is misleading.
2. The "Continue to app" button is always enabled, even when permissions, accessibility, or PIN are missing. Users can finish setup and only later discover auto-send fails.

**Fix:**
1. Remove `onFinish` or use it to finish the activity/do navigation.
2. On "Continue", show a clear confirmation if required steps are missing: "SMS/Phone permission missing, auto-send will not work. Continue anyway?".
3. Make `Finish setup` disabled until the required steps are done, or clearly mark optional steps.

---

### B-30 — Biometric "Use PIN" shows a red error banner
**Where:** `app/src/main/java/com/mycash/ussd/MainActivity.kt:2420-2445`

**Problem:** Tapping "Use PIN" on the system biometric prompt sets `error = "Enter your MyCash PIN"`, and the UI renders it in the red error banner like a failed login.

**Fix:** Add a separate `info` state or just clear the error and focus the PIN field. Show "Enter your MyCash PIN" as normal helper text, not an error banner.

---

### B-31 — Dead settings key and unused dependency
**Where:** `app/src/main/java/com/mycash/ussd/data/SettingsStore.kt:167`; `app/build.gradle.kts:58`

**Problem:** `KEY_APP_LOCK_PIN` is never used. `androidx.datastore:datastore-preferences:1.1.1` is in dependencies but no DataStore code exists.

**Fix:** Remove the unused constant and dependency to keep the APK smaller and the code clear. (If you plan to migrate settings to DataStore later, do it as a real change, not as an unused dependency.)

---

### B-32 — README is stale or machine-specific
**Where:** `README.md`

**Problem:**
1. README says "watches up to 20s for the final carrier reply"; code uses `POST_PIN_RESULT_TIMEOUT_MS = 45_000L`.
2. README says "The notification on/off switches in Settings are stored but not yet enforced." They are enforced now (partly by title matching).
3. README's build command uses a personal path `C:\Users\dhom\...`, while the project has Gradle wrapper files.
4. README says `SmsReceiver`/activity behavior in places that differ from code (for example "All" filter excludes `UNMATCHED` in `ActivityTab`, which is intentional in code but not documented).

**Fix:** Update the README to match the code after fixing the items above. Use `./gradlew testDebugUnitTest assembleDebug --offline` for build instructions. Document that `All` hides `UNMATCHED` if that is still intended.

---

### B-33 — Queue does not validate amount before building USSD
**Where:** `app/src/main/java/com/mycash/ussd/ussd/UssdQueue.kt:112-142, 426-435`

**Problem:** `process` checks target, PIN, and permission, but not `tx.amount`. `formatAmountForUssd` coerces negative cents to 0, so a bad row can dial `...*000#` or a NaN-derived value.

**Fix:**
1. At the start of `process`, check `tx.amount.isFinite() && tx.amount > 0.0`; otherwise mark `FAILED` with "Invalid amount".
2. Also require normalized target length >= 6, matching the parser/manual send rule.

---

### B-34 — Migration 4→5 copies numbers without normalization
**Where:** `app/src/main/java/com/mycash/ussd/data/AppDatabase.kt:26-52`

**Problem:** The migration copies `amtelNumber`/`sahalNumber`/`receivingNumber` into the new columns without normalizing them. Old rows with `+252...` or `0...` formats will not match incoming normalized sender numbers.

**Fix:** Normalize after migration in app code (background one-time pass) or write a migration that strips `252`/`0` prefixes in SQL. Add a migration test with old formatted numbers.

---

---

## Post-report fixes (v1.0.6)

Found after the 34 items above, from transaction report ID 74 and lock-screen behavior.

| ID | Sev | Area | Bug |
| --- | --- | --- | --- |
| B-35 | High | USSD lock | Phone locks before or during the send; the PIN dialog stays hidden until timeout |
| B-36 | High | Accessibility | Lock-screen text (for example a notification with "failed") is read as a carrier reply and saved as the note |
| B-37 | Medium | USSD app front | Another app (for example Camera) in front hides the USSD dialog until timeout |
| B-38 | Medium | Cleanup | Stale USSD dialog from a lock-aborted attempt stays on screen after unlock |
| B-39 | Low | Versioning | Version must be raised by hand on every change |

### B-35 — Locked phone fails the USSD send
**Where:** `ussd/UssdQueue.kt` (`runAttempt`), `ussd/MyCashAccessibilityService.kt` (`isScreenLocked`)

**Problem:** The queue woke the screen and dialed even when the keyguard was locked. A wake lock lights the screen but does not remove a secure lock screen. The USSD PIN dialog stayed hidden, the PIN wait timed out after 35 s, and the auto-retry dialed again.

**Fix:** Check the keyguard (`KeyguardManager.isKeyguardLocked`; API 28+ also `isDeviceLocked`) before waking the screen, again after waking it, and every 200 ms during the PIN wait. When locked, keep the transaction `QUEUED` (status reverted from `SENDING` if needed) with note `Phone is locked — queued, will send when unlocked`, with no auto-retry; unlock receivers in `MyCashForegroundService` and `MyCashAccessibilityService` call `recoverQueued()` to send it automatically. `MainActivity.diagnosticsExplanation` notes older failed rows. If the phone locks after the PIN is submitted, the reply cannot be read and the transfer is saved as `UNCONFIRMED` (no auto-retry).

### B-36 — Lock-screen text read as a carrier reply
**Where:** `ussd/MyCashAccessibilityService.kt` (`onAccessibilityEvent`, `handleRoot`, `dismissDialogSafely`), `UssdQueue.scanFinalResultNow`

**Problem:** `com.android.systemui` is on the trusted list. While the phone was locked, the service read the lock screen. A notification with a word like "failed" matched the carrier failure regex (when no editable field was present), completed the session, and saved the lock-screen text cut to 160 characters as the note (report ID 74: `*928*717102026*1#`, note started with lock-screen text).

**Fix:** The service ignores all windows while the screen is locked (`isScreenLocked` guard in `onAccessibilityEvent`, `handleRoot`, `dismissDialogSafely`). The queue also skips `scanFinalResultNow` while locked.

### B-37 — Another app in front hides the USSD dialog
**Where:** `ussd/MyCashAccessibilityService.kt` (`blockingForegroundPackage`, `goHome`), `ussd/UssdQueue.kt` (`runAttempt`)

**Problem:** If a non-phone app (for example Camera from the lock-screen shortcut) was in front on an unlocked screen, the dialer's USSD PIN dialog was hidden. The app correctly ignored that app's window, but the attempt timed out after 35 s.

**Fix:** Before dialing, the queue asks the service for the package in front. Phone/dialer/telecom/SystemUI and home packages are accepted. For any other package, the service presses Home once, waits 1 s, and checks again. If an app is still in front, the attempt fails with `Another app is open (<package>) — close it and tap Retry`, with `canAutoRetry = false`. The app never touches controls in the other app. `diagnosticsExplanation` explains this note.

### B-38 — Stale USSD dialog stays after unlock
**Where:** `ussd/MyCashAccessibilityService.kt` (`dismissDialogSafely`, `dismissPendingStaleDialog`, `unlockReceiver`)

**Problem:** When an attempt failed while the phone was locked, timeout cleanup could not close the dialog because the service ignores locked windows. After unlock, the old PIN prompt stayed on screen. Typing a PIN there could send a new transfer.

**Fix:** `dismissDialogSafely` stores the USSD code of the locked session (`pendingDismissCode`). On `ACTION_USER_PRESENT` (or the next accessibility event), if no payment is active, the service finds the trusted dialer/SystemUI window for the same USSD code, clears typed text, and closes it with Cancel or Back only. It never clicks OK/Done. A new active session clears the pending code.

### B-39 — Manual version bump
**Where:** `bump-version.sh`, `app/build.gradle.kts`, `README.md`

**Fix:** Added `bump-version.sh`. `./bump-version.sh` raises the patch version and `versionCode` by 1 and updates the version lines in `README.md`. `./bump-version.sh 1.1.0` sets a version name. It rejects a bad format or the same version. v1.0.6 was bumped with this script.

---

## Test gaps

The current unit tests cover parser samples, payout routing, matching column rules, USSD formatting, USSD dialog text, and import duplicate planning. They do **not** cover:
- Retry lookup and retry rule enforcement (B-04, B-05)
- Duplicate manual customers (B-08)
- Phone normalization for `00252` (B-14)
- Provider label for EVC via Sahal and Zaad via Sahal (B-15)
- MyCash phone extraction with long transaction IDs (B-16)
- MyCash fingerprint with different top-up suffixes (B-17)
- Backup export/import of `maxSendLimit` (B-12)
- Accessibility security: arbitrary package with "Enter PIN" (B-02)
- Accessibility cleanup: no `OK` click after typed PIN timeout (B-03)
- Settings sender allow-list after save (B-07)
- Diagnostics failure mapping (B-21)
- Non-finite amount in queue (B-33)

Recommended order to fix:
1. **B-02, B-03** (PIN security and double-send risk)
2. **B-01, B-09** (data loss / startup crash)
3. **B-04, B-05, B-07, B-08, B-10, B-11** (wrong transfer / ignored SMS / missed result)
4. **B-12 through B-25** (data accuracy, UX, parser robustness)
5. **B-26 through B-34** (cleanup and docs)

After fixing, run:
```bash
./gradlew testDebugUnitTest assembleDebug --offline
```
Then test on a real phone: MyCash SMS, Sahal SMS, EVCPlus SMS, outgoing SMS ignored, duplicate SMS, wrong customer, retry, auto-retry, app lock background/foreground, SIM selection, accessibility PIN prompt, confirm prompt, wrong PIN reply, timeout, and backup restore.
For B-35 to B-38, also test: lock the phone before sending (fails fast, no dialog note), lock during the PIN wait (fails fast; unlock closes the stale dialog with Cancel/Back), lock and unlock while a notification shows "failed" (not saved as the note), and open Camera then send (goes Home and sends, or fails with the clear note).

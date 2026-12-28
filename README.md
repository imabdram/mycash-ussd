# mycash ussd

Simple, **100% offline** Android app (no `INTERNET` permission) that watches incoming payment SMS and automatically sends money back on the other wallet using carrier USSD codes.

Each customer has **two numbers only**:

| Number | Receives | Sends via |
| --- | --- | --- |
| **MyCash (Amtel)** | MyCash money | `*928*number*amount#`, or `*926*number*amount#` for 6-digit merchants starting with `9` |
| **Sahal (Golis)** | Sahal / EVCPlus / Zaad money | `*883*number*amount#`, or `*884*number*amount#` for any 6-digit Golis merchant |

Both numbers are normalized (leading `252` / `0` stripped) and double as the incoming-match number and the outgoing send target.

## Version
- `v1.0.5` (`versionCode = 5`, `minSdk = 26`, `targetSdk = 34`)
- Debug APK: `app/build/outputs/apk/debug/app-debug.apk` / `mycash-ussd-1.0.5.apk`

## Auto-swap & payout rules
- **Customer lookup** matches the payer's number against the wallet column of the network they paid from: `mycashNumber` for MyCash SMS, `sahalNumber` for Sahal/EVCPlus/Zaad SMS (never cross-matched).
- **`Send to customer via:`** setting in Add/Edit Customer (`payMode`) chooses which wallet **you send out to the customer on** (the payout channel):
  - `MyCash only` — **you send MyCash** to the customer's `mycashNumber` (`*928*` / `*926*`), triggered by their payments from Sahal/EVCPlus/Zaad. If they pay in **MyCash**, it is **not** auto-sent (held `PAUSED`) because payout is MyCash-only.
  - `Sahal only` — **you send Sahal** to the customer's `sahalNumber` (`*883*` / `*884*`), triggered by their payments from **MyCash**. If they pay from Sahal/EVCPlus/Zaad, it is **not** auto-sent (held `PAUSED`).
  - `Both` (default) — auto-swap to the opposite wallet: MyCash received → send Sahal (`*883*`/`*884*`); Sahal/EVCPlus/Zaad received → send MyCash (`*928*`/`*926*`). Always allowed by `payMode`.
  Held/disallowed incoming payments are saved as `PAUSED` with a clear note and a `Payment needs review` notification (manual **Retry** is still available after review).
- **Strict sender allow-list** — SMS is only processed when its sender matches your allowed senders or configured provider sender IDs (`898`, `192`/`EVCPlus`, MyCash sender). SMS body text alone can never bypass this, even with a `-MYCASH-` header.
- Duplicate SMS are blocked by a SHA-256 fingerprint.
- **MyCash top-up concatenation** — when MyCash appends an automatic top-up receipt (`B1RTOP… You top-uped…`) to an incoming payment SMS, only the payment segment is noise-checked and used for amount/phone/balance, so the real payment is accepted while standalone top-up receipts are still ignored.

### USSD amount formatting
Carrier USSD has no `.` key, so `UssdQueue.formatAmountForUssd` encodes amounts as:

| Amount | Encoded | Example code |
| --- | --- | --- |
| `$0.10` | `010` | `*926*909690*010#` |
| `$0.25` | `025` | `*883*712345678*025#` |
| `$0.50` | `050` | `*928*712345678*050#` |
| `$2.50` | `2*5` | `*883*712345678*2*5#` |
| `$3.65` | `3*65` | `*928*712345678*3*65#` |
| `$5` | `5` | `*883*712345678*5#` |

Below `$1`: 3 digits with cents padded. `$1` and above: `*` replaces the decimal point, trailing zero trimmed. Whole amounts stay plain.

## Features
- **Onboarding & permissions** — Guides you through SMS (`RECEIVE_SMS`, `READ_SMS`), Phone (`CALL_PHONE`, `READ_PHONE_STATE`), Notifications (`POST_NOTIFICATIONS`), battery optimization exemption, the **Accessibility Service** (`mycash ussd auto-PIN`), and saving your MyCash PIN. Also lets you pick the **Golis/Sahal SIM slot** for onboarding.
- **Full-auto USSD queue** (`UssdQueue`) — Single-file queue so two PIN dialogs never collide; dials on the configured Amtel SIM for MyCash sends and Golis SIM for Sahal sends (resolved by subscription ID, never by list position — if that SIM is unavailable the transfer fails safely instead of using another SIM). `MyCashAccessibilityService` only acts in phone/dialer/telecom windows for the active session, types the PIN only into PIN/password prompts matching the session's USSD service prefix, checks that Send/OK (by text or content description, or its clickable parent) was actually clicked, then watches the carrier reply. `CallStateMonitor` waits up to 3 minutes for active calls to end.
- **Separate PINs** — MyCash PIN (also used for App lock) and **Sahal PIN** for `*883*` / `*884*` sends. Sahal sends **never** fall back to the MyCash PIN; if Sahal PIN is unset the transfer fails cleanly. Both PINs are encrypted offline via `EncryptedSharedPreferences` (Android Keystore).
- **Customers** — Add, edit, enable/disable, delete, and search by name or number. The compact Add/Edit dialog validates 10-digit phone numbers starting with `0` (or 6-digit merchant numbers) and includes per-customer **Max Send Limit per Transaction ($ USD)** overrides. Numbers are normalized on manual save and on JSON backup import. Customer matching checks **only** the wallet column for the incoming network (`mycashNumber` for MyCash SMS, `sahalNumber` for Sahal/EVCPlus/Zaad SMS) and never falls back to the other wallet column — non-matching payments stay `UNMATCHED` for review/Retry. One-tap **Send** dialog lets you choose MyCash or Sahal manually.
- **Activity** — Two compact daily summary cards (**MyCash Today** and **Sahal Today**: confirmed `SENT` total, confirmed send count, pending count including `UNCONFIRMED`, and failed count); search; status filter chips (`All`, `Sent`, `Unconfirmed`, `Queued`, `Sending`, `Failed`, `Unmatched`, `Paused`, `Dismissed`); tap any transaction to see live-updating details including the **exact USSD string**, status, source, target, date, and note. **Retry** and **Dismiss** buttons appear directly on `FAILED`, `UNCONFIRMED`, `UNMATCHED`, and `PAUSED` rows (and inside the detail dialog as **Retry** and **Dismiss (do not send)**). Retry asks for double-transfer confirmation. **Dismiss** atomically sets the row to `DISMISSED` (gray badge, note `"Dismissed by user — kept in history, will not be sent"`): it never sends money, hides Retry, is excluded from Pending counts, and stays visible in Activity under `All` and the `Dismissed` filter.
- **Notifications & low balance alerts** — Two channels (`mycash_transfers`, high-priority `mycash_low_balance`). Alerts when a parsed SMS balance drops below your threshold (default `$5.00`, `0` disables).
- **Settings** — Auto-send toggle, MyCash PIN, Sahal PIN, App lock (PIN + biometric unlock on Android 9+), provider SMS sender prefixes (`898`, `192`, MyCash sender), notification toggles, low-balance threshold, Amtel and Golis SIM slots, and local backup export/import.
- **Foreground service** — `MyCashForegroundService` (`specialUse` type) keeps offline SMS detection active with a quiet `mycash ussd: active` notification. It is started safely (catching Android 12+ background-start restrictions) from app startup, allowed payment SMS, `BootReceiver` (boot / quick-boot / app update), and UI resume.
- **Local backup** — `LocalBackup.kt` exports/imports customers as offline JSON (v4 format; older v1–v3 backups are still importable). Import runs inside one Room transaction and skips rows whose normalized MyCash or Sahal number already exists in the DB or duplicates an earlier row in the same file, reporting `"Imported X customers (Y duplicates skipped)"`.

## Error handling
Transaction statuses: `QUEUED`, `SENDING`, `SENT`, `UNCONFIRMED`, `FAILED`, `UNMATCHED`, `PAUSED`, `DISMISSED`. Every status carries a human-readable `note` shown in Activity details.

- **Validation**: missing/invalid target number, missing channel PIN (Sahal PIN required for Sahal), missing `CALL_PHONE` permission, or an unavailable selected SIM fail cleanly before dialing with a clear note and notification.
- **Auto-retry**: 35s timeout waiting for the PIN dialog or Send tap, a dialer launch error, or a temporarily unavailable SIM handle triggers **one automatic retry after 10 seconds**. Carrier rejections (wrong PIN, insufficient balance, invalid number) and failed manual submissions are **not** auto-retried, protecting the wallet from PIN lockouts and double sends.
- **Carrier reply check**: after PIN submission the service handles confirmation prompts (`Reply 1`, `Dir 1`, `Geli 1`, `xaqiiji…1`) **before** checking success text, types `1` once, and then watches up to 20s for the final carrier reply. Confirm prompts are never treated as success or closed as results; bare `mahadsanid` ("thank you") or bare `confirmed` are not success patterns. Explicit success marks `SENT` ("Carrier confirmed…"); explicit failure marks `FAILED` with the carrier message; if the reply times out unread it is saved as **`UNCONFIRMED`** (never auto-retried, excluded from Today Sent totals, Retry available). Leftover dialogs are dismissed after every attempt.
- **Queue recovery & atomic claims**: `QUEUED` rows are recovered from Room on startup, SMS, boot, and UI resume. Rows stuck in `SENDING` after a crash/restart are marked `FAILED` with a review note (never blindly auto-resent). `QUEUED → SENDING` and manual Retry claims are atomic SQL updates, and the queue loop survives per-item exceptions with a settle delay between sends.
- **User recovery**: `Retry` on `FAILED`, `UNCONFIRMED`, `UNMATCHED`, or `PAUSED` transfers shows a double-transfer warning and only re-queues once; missing targets are re-resolved from the current customer record.
- **Known limitations**: if the screen keyguard blocks the USSD prompt on some OEM builds, the attempt times out and retries once (keep battery optimization exemption enabled). The notification on/off switches in Settings are stored but not yet enforced.

## Project layout
- `data/` — `Entities.kt` (`CustomerEntity`, `TransactionEntity`), `Daos.kt`, `AppDatabase.kt` (Room v8: `3→4` adds `transactions.channel`, `4→5` rebuilds `customers` to two numbers, `5→6` adds `customers.payMode`, `6→7` drops `ignored_numbers`, `7→8` adds `customers.maxSendLimit`), `SettingsStore.kt`, `LocalBackup.kt`
- `sms/` — `PhoneNormalizer.kt`, `PaymentSmsParser.kt` (MyCash/Sahal/EVCPlus/Zaad + SHA-256 fingerprint), `SmsReceiver.kt`
- `ussd/` — `CallStateMonitor.kt`, `UssdQueue.kt` (USSD code builder, amount formatting, retry), `MyCashAccessibilityService.kt`
- `notifications/` — `Notifications.kt`
- `service/` — `MyCashForegroundService.kt`, `BootReceiver.kt`
- `ui/` — `PermissionHelpers.kt`, `OnboardingScreen.kt`, `theme/Theme.kt`, `components/CommonComponents.kt`
- `MainActivity.kt` — `CustomersTab`, `ActivityTab`, `SettingsTab`, `AppLockScreen`, `CustomerDialog`, `TransactionDetailDialog`

## Build
Requires Android SDK in `local.properties` (`sdk.dir=C:\\Users\\dhom\\AppData\\Local\\Android\\Sdk`).
Uses Kotlin `2.0.0` and KSP `2.0.0-1.0.22` (matching the local Gradle cache).

```powershell
Set-Location C:\Users\dhom\Documents\projects\mycash-ussd
& "C:\Users\dhom\.gradle-dl\gradle-8.7\bin\gradle.bat" testDebugUnitTest assembleDebug --offline
```
# mycash-ussd

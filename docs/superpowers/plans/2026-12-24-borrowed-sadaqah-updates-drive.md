# Borrowed money, Sadaqah, update notice, Drive auto-backup — Implementation Plan (v0.13.0)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Track money the user borrowed and remind *them* when chosen accounts can pay it back; a private
Sadaqah record with manual export; a GitHub update notice with verified install; auto-backup to a file the
user picks (Google Drive).

**Architecture:** `loans.kind` (`lent`/`borrowed`) reuses the loan screens; every pure rule (who gets SMS,
affordability, sadaqah totals/CSV, version compare, backup timing) lives in Android-free files with JUnit
tests; Android glue (DB, notifications, activities) is verified by build + on the phone.

**Tech Stack:** Kotlin, framework Android only (no AndroidX/libraries), SQLiteOpenHelper, AlarmManager,
HttpURLConnection, PackageInstaller, Storage Access Framework; Node server (zero deps) for the dashboard.

**Spec:** `docs/superpowers/specs/2026-12-24-borrowed-and-sadaqah-design.md` (parts 1 and 2).

## Global Constraints
- No third-party libraries, no AndroidX. minSdk 26. Release APK < ~2 MB.
- Every user-visible string in `res/values/strings.xml` **and** `res/values-bn/strings.xml`.
- Folder theme styles only (`Field`, `Btn.*`, `T.*`, `HeroCard`), motion only through `ui/Motion.kt`.
- DB: `VERSION = 6`, one `if (oldVersion < 6)` block that only adds; never drop data.
- Never log amounts, names, phone numbers, SMS bodies.
- **Borrowed debts never send SMS/email automatically.** Saved with `reminders_on = 0`.
- **Sadaqah is never synced** and never on the web dashboard; leaves the phone only via its Export or the
  user-saved backup file. Excluded from Drive auto-backup.
- Network in Offline mode: only the update check (GitHub), only while `Prefs.updateCheck` is on.
- At most one "can pay back" notice per debt per day; "Later" = 3 days. Sadaqah intention reminder: Fridays,
  at most once a week. Auto-backup at most every 6 hours (+ daily alarm).
- Run `./gradlew test` before every commit touching logic; `npm test` in `server/` after server changes.

## Review Focus
1. **An old phone or old backup** (v0.12 data, no `kind` column) → everything reads as `lent`; nothing
   becomes borrowed. Pinned: migration default + `Backup` columns check (Task 1 device check).
2. **A borrowed debt whose lender also sends you money** → must *not* get "Mark repayment" (that is for
   lent). Pinned: `LoanRules.incomingMatch` test (Task 2).
3. **Hidden account or account switched off** holding the money → not counted. Pinned: `DebtCheck` test
   `ignoresAccountsNotForDebts` (Task 3).
4. **Negative balance or cushion larger than balance** → nothing affordable, no crash. Pinned: `DebtCheck`
   test `cushionAboveBalanceMeansNothing` (Task 3).
5. **Release notes without an "APK SHA-256" line, or a tag like `v0.13.0-beta`** → no install offered /
   not "newer". Pinned: `UpdatesTest` (Task 8).

## Task 0: Build environment (blocker on this PC)
This PC has no JDK, Android SDK or release keystore.
- [ ] Install JDK 17+ and Android command-line tools; `sdkmanager "platforms;android-36" "build-tools;36.0.0" "platform-tools"`.
- [ ] Write `local.properties` with `sdk.dir=...` (git-ignored).
- [ ] Get the user's release keystore + `keystore.properties` onto this PC (without it, updates can't
      install over the phone's app). Never commit either.
- [ ] Run `./gradlew test` on untouched `main`. Expected: BUILD SUCCESSFUL, all existing tests green.

---

### Task 1: DB v6 and models

**Files:** Modify `data/Db.kt`, `data/Backup.kt`

**Interfaces — Produces:**
- `Loan.kind: String` (`Loan.LENT = "lent"`, `Loan.BORROWED = "borrowed"`), `Loan.isBorrowed`,
  `Loan.selfRemind: Boolean`, `Loan.snoozeUntil: Long?`, `Loan.lastNoticeDay: Long?`,
  `Loan.hasDueDate` (`dueDay != Loan.NO_DUE_DAY`, `NO_DUE_DAY = 2_000_000L`).
- `Account.forDebts: Boolean`.
- `data class Sadaqah(id: Long, amount: Double, kind: String, recipient: String, reason: String, status: String, intendedTs: Long, givenTs: Long?, accountId: Long?, txnId: Long?, createdTs: Long)` with kinds `sadaqah|zakat|jariyah|fitrah`, statuses `intended|given`.
- Db: `addLoan(..., kind: String = Loan.LENT)` (borrowed → `reminders_on = 0`), `listLoans(kind: String? = null)`,
  `findOpenLoanByPhone(phone, kind = Loan.LENT)`, `setSnooze(loanId, untilTs)`, `markNoticed(loanId, day)`,
  `setSelfRemind(loanId, on)`, `setAccountForDebts(id, on)`,
  `addSadaqah(...)`: Long, `updateSadaqah(...)`, `markSadaqahGiven(id, ts, accountId: Long?)`,
  `deleteSadaqah(id)`, `listSadaqah(): List<Sadaqah>`.
- Paid-from-account sadaqah inserts a manual txn (`sender = MANUAL_SENDER`, direction −1, category
  `"sadaqah"`, no counterparty, empty note) and stores its id in `txn_id`; delete/edit keeps them in step.
- `Backup`: `sadaqah` table added to the file; `exportJson(ctx, includePrivate: Boolean = true)`,
  `importJson(ctx, text, includePrivate: Boolean = true)` — `false` skips the `sadaqah` table entirely.

- [ ] **Step 1:** Add the v6 block: `ALTER TABLE loans ADD COLUMN kind TEXT NOT NULL DEFAULT 'lent'`,
  `self_remind INTEGER NOT NULL DEFAULT 1`, `snooze_until INTEGER`, `last_notice_day INTEGER`;
  `ALTER TABLE accounts ADD COLUMN for_debts INTEGER NOT NULL DEFAULT 1`; `CREATE TABLE sadaqah(...)`
  per the spec. `VERSION = 6`. Add `Category` label for `sadaqah` in `util/Categories.kt`.
- [ ] **Step 2:** Models, cursor mappers and the Db functions above.
- [ ] **Step 3:** Backup flags; `online/Sync.kt` calls both with `includePrivate = false`.
- [ ] **Step 4:** `./gradlew test assembleDebug` → BUILD SUCCESSFUL.
- [ ] **Step 5:** Commit `v0.13.0: DB v6 (borrowed debts, accounts for debts, sadaqah)`.

### Task 2: Lent-only rules + the "never text the lender" test

**Files:** Create `util/LoanRules.kt`; Modify `reminder/ReminderEngine.kt`, `sms/SmsIngest.kt`,
`ui/MainActivity.kt` (header/badge); Test `test/.../util/LoanRulesTest.kt`

**Interfaces — Produces:** `object LoanRules { fun smsTargets(loans: List<Loan>): List<Loan>; fun incomingMatch(loans: List<Loan>, phone: String): Loan?; fun outgoingMatch(loans: List<Loan>, phone: String): Loan? }`

- [ ] **Step 1: Failing tests**
```kotlin
@Test fun borrowedNeverGetsSms() {
    val lent = loan(1, kind = Loan.LENT, phone = "01711000000", remindersOn = true)
    val borrowed = loan(2, kind = Loan.BORROWED, phone = "01711000001", remindersOn = true)
    assertEquals(listOf(1L), LoanRules.smsTargets(listOf(lent, borrowed)).map { it.id })
}
@Test fun incomingMoneyMatchesOnlyLent() {
    val b = loan(2, kind = Loan.BORROWED, phone = "01711000001")
    assertNull(LoanRules.incomingMatch(listOf(b), "01711000001"))
}
@Test fun outgoingMoneyMatchesOnlyOpenBorrowed() {
    val b = loan(2, kind = Loan.BORROWED, phone = "01711000001")
    val paid = loan(3, kind = Loan.BORROWED, phone = "01711000002", paid = 500.0, amount = 500.0)
    assertEquals(2L, LoanRules.outgoingMatch(listOf(b, paid), "01711000001")?.id)
    assertNull(LoanRules.outgoingMatch(listOf(b, paid), "01711000002"))
}
```
  (`loan(...)` = a test helper building `Loan` with defaults.)
- [ ] **Step 2:** `./gradlew test --tests '*LoanRulesTest'` → FAIL (unresolved `LoanRules`).
- [ ] **Step 3:** Implement. `smsTargets` = lent, reminders on, phone set, not paid. `ReminderEngine.runDue`
  and `activeTimes` iterate `LoanRules.smsTargets(db.listLoans())` only. `SmsIngest` uses
  `incomingMatch` for credits and (Task 4) `outgoingMatch` for debits. Loans header/badge count lent only.
- [ ] **Step 4:** `./gradlew test` → PASS.
- [ ] **Step 5:** Commit `Borrowed debts never send SMS; lent-only reminder and repayment matching`.

### Task 3: Affordability check

**Files:** Create `util/DebtCheck.kt`; Test `test/.../util/DebtCheckTest.kt`

**Interfaces — Produces:**
`data class Fund(val balance: Double, val forDebts: Boolean, val hidden: Boolean)`;
`data class Debt(val id: Long, val remaining: Double, val dueDay: Long, val snoozeUntil: Long?, val lastNoticeDay: Long?, val selfRemind: Boolean)`;
`object DebtCheck { fun available(funds: List<Fund>, cushion: Double): Double; fun affordable(debts: List<Debt>, available: Double, today: Long, now: Long): List<Long> }`
— `affordable` returns debt ids, soonest due first, greedily subtracting each from `available`; skips
`!selfRemind`, `snoozeUntil > now`, `lastNoticeDay == today`, remaining < 0.01.

- [ ] **Step 1: Failing tests** — `countsOnlyChosenAccounts` (funds 3000 for, 9000 not-for, 500 hidden-for →
  available 3000 with cushion 0); `ignoresAccountsNotForDebts`; `cushionAboveBalanceMeansNothing`
  (balance 1000, cushion 2000 → `affordable` empty); `greedySoonestFirst` (available 7000, debts 5000 due
  day 10 and 4000 due day 5 → `[id of 4000]`); `snoozedAndNoticedTodaySkipped`; `noDueDateGoesLast`.
- [ ] **Step 2:** Run → FAIL. **Step 3:** Implement. **Step 4:** Run → PASS.
- [ ] **Step 5:** Commit `DebtCheck: what chosen accounts can pay back`.

### Task 4: Borrowed money UI + reminders to me

**Files:** Modify `ui/MainActivity.kt`, `ui/Forms.kt`, `ui/LoanActivity.kt`, `ui/AccountForms.kt`
(for-debts switch), `ui/SettingsActivity.kt` (cushion), `data/Prefs.kt` (`debtCushion`/`setDebtCushion`),
`ui/Notifier.kt`, `reminder/Receivers.kt`, `reminder/ReminderEngine.kt`, `sms/SmsIngest.kt`,
`AndroidManifest.xml`, layouts `activity_main.xml`, `activity_loan.xml`, `dialog_loan.xml`, `dialog_account.xml`,
`activity_settings.xml`; strings (en + bn).

**Interfaces — Consumes:** Tasks 1–3. **Produces:** `object Debts { fun check(ctx: Context, notify: Boolean): List<Loan> }`
(in `util/Debts.kt`: builds `Fund`/`Debt` from Db, returns affordable loans, and when `notify` posts
`Notifier.canPayBack` + `markNoticed`); `DebtActionReceiver` actions `PAID`, `LATER`, `COUNT_OUTGOING`.

- [ ] **Step 1:** Loans tab: `Segs.fill` with **I lent / I borrowed**; selection kept in saved state; header
  for borrowed = `h_i_owe` total, open count, overdue count; empty state text for borrowed; add button
  presets kind.
- [ ] **Step 2:** `Forms.loan(a, existing, kind = Loan.LENT, onSaved)`: borrowed title "Money I borrowed",
  label "Lender", hides email, adds "No fixed date" (→ `NO_DUE_DAY`).
- [ ] **Step 3:** `LoanActivity` for borrowed: shows **I paid back** (`Forms.amount`, full remaining
  default), **Send money** (launch `com.bKash.customerapp` if installed, else `ACTION_DIAL tel:`),
  **Call**, switch "Remind me" (`self_remind`), "Change reminder plan" (times only; message parts hidden).
  Hides Remind by SMS/email and the auto-SMS switch.
- [ ] **Step 4:** Account form: switch "Use for paying back debts"; Settings: "Keep for myself" amount
  (cushion) under a new "Money I borrowed" section.
- [ ] **Step 5:** Notifier: `canPayBack(ctx, loan)` ("You can pay back {name} {amount} now", actions Paid /
  Later), `debtDue(ctx, loan, daysLeft)` ("Due today / in N days / N days late: {name} {amount}"),
  `countAsPayback(ctx, loan, amount, txnId)`. Receiver registered in the manifest (not exported).
- [ ] **Step 6:** Hooks: `SmsIngest` → on credit `Debts.check(ctx, notify = true)`; on debit to a lender's
  number `countAsPayback`. `MainActivity.onResume` → `Debts.check(notify = false)`; first result not
  noticed today → `AlertDialog` (Paid / Pay part / Later) + `markNoticed`; Money tab banner when the list is
  non-empty ("You can pay back {n} debts ({total})" → opens Loans › I borrowed).
  `ReminderEngine.runDue` → for open borrowed with `selfRemind` and a due date, use `shouldRemind(today,
  dueDay, lastNoticeDay, plan, overdueSent)` → `debtDue` + `markNoticed`; then `Debts.check(notify = true)`.
  `activeTimes` also includes borrowed reminder times.
- [ ] **Step 7:** `./gradlew test assembleDebug` → green. On the phone: add borrowed 500 (lender 01711000000),
  receive money into a for-debts account → notification; Later hides it; Paid records repayment; no SMS
  appears in the phone's Sent box.
- [ ] **Step 8:** Commit `Money I borrowed: list, form, and reminders when chosen accounts can pay`.

### Task 5: Web dashboard: "I owe" separately

**Files:** Modify `server/public/app.js`, `server/public/index.html`, `server/test.mjs` only if it covers rendering.
- [ ] **Step 1:** `renderLoans` splits by `kind` (missing = `lent`): "Owed to me" and "I owe" lists and totals.
- [ ] **Step 2:** `cd server && npm test` → all pass. Commit `Dashboard: show money I owe separately`.

### Task 6: Sadaqah rules

**Files:** Create `util/SadaqahMath.kt`; Test `test/.../util/SadaqahMathTest.kt`
**Interfaces — Produces:** `object SadaqahMath { fun yearTotal(items: List<Sadaqah>, year: Int, zone: ZoneId): Double; fun csv(items: List<Sadaqah>, kindLabel: (String) -> String, zone: ZoneId): String; fun intentionReminderDue(today: LocalDate, lastRemindedDay: Long?, openIntentions: Int): Boolean }`
- [ ] **Step 1: Failing tests** — `yearTotalCountsGivenOnly` (given 500 in 2026, intended 300, given 200 in
  2025 → 500 for 2026); `csvEscapesCommasQuotesAndNewlines` (reason `Mosque, "roof"\nrepair` →
  `"Mosque, ""roof""\nrepair"`; header `Date,Type,To,Reason,Amount,Status`); `anonymousRecipientExported`
  (blank → `Anonymous` label passed in); `remindsOnFridayOnlyOncePerWeek` (Fri with last null → true;
  same Fri → false; next Fri → true; Thu → false; 0 open → false).
- [ ] **Step 2:** FAIL. **Step 3:** Implement. **Step 4:** PASS. **Step 5:** Commit `SadaqahMath: totals, CSV, Friday reminder`.

### Task 7: Sadaqah screen, form, export, Friday reminder

**Files:** Create `ui/SadaqahActivity.kt`, `layout/activity_sadaqah.xml`, `layout/dialog_sadaqah.xml`,
`layout/row_sadaqah.xml`; Modify `ui/MainActivity.kt` (quiet link under accounts), `AndroidManifest.xml`,
`reminder/ReminderEngine.kt`, `data/Prefs.kt` (`sadaqahRemindedDay`), `ui/Notifier.kt`, strings (en + bn).
- [ ] **Step 1:** Screen per spec: hero "This year" showing `••••` until tapped (resets on leave),
  Intended / Given sections, + button, row tap → edit / Mark given / Delete (confirm).
- [ ] **Step 2:** Form: amount, type (4), to whom + Anonymous switch, reason/niyyah, date, Given now / I intend,
  Paid from (Not recorded | accounts).
- [ ] **Step 3:** Export: `ACTION_CREATE_DOCUMENT` `text/csv`, name `Sadaqah-<yyyy-MM-dd>.csv`, written
  with `SadaqahMath.csv` on a background thread; toast on done/fail.
- [ ] **Step 4:** `runDue` → `intentionReminderDue` → `Notifier.sadaqahIntention` (gentle text, opens screen).
- [ ] **Step 5:** `./gradlew test assembleDebug`; on phone: add intended + given (paid from bKash → balance
  drops, money list shows "Sadaqah" only), export CSV opens in Drive/Sheets; Online sync then check
  server data has no `sadaqah` key. Commit `Sadaqah: private record with manual export`.

### Task 8: Update notice and verified install

**Files:** Create `util/Updates.kt` (pure), `online/UpdateCheck.kt` (network/install); Modify
`AndroidManifest.xml` (`REQUEST_INSTALL_PACKAGES`), `data/Prefs.kt` (`updateCheck` default true,
`lastUpdateCheck`, `notifiedVersion`), `ui/SettingsActivity.kt` + layout (About: switch, "Check now",
notes, Download and install), `ui/SetupActivity.kt` + layout (switch row), `ui/SetupActivity.POLICY_VERSION = 2`,
`docs/PRIVACY.md`, policy strings, `CLAUDE.md` privacy rule, `ui/MainActivity.kt`, `reminder/Receivers.kt`;
Test `test/.../util/UpdatesTest.kt`.
**Interfaces — Produces:** `object Updates { fun isNewer(current: String, tag: String): Boolean; fun apkSha256(notes: String): String?; data class Release(val version: String, val notes: String, val apkUrl: String, val sha256: String?); fun parse(json: String): Release? }`
- [ ] **Step 1: Failing tests** — `isNewer("0.12.1","v0.13.0")` true; `("0.13.0","v0.13.0")` false;
  `("0.13.0","v0.12.9")` false; `("0.9.2","v0.10.0")` true; `("0.13.0","v0.14.0-beta")` false;
  `apkSha256` finds the 64-hex after `APK SHA-256:` (backticks allowed), null when absent; `parse` picks
  the asset ending `.apk`, null when none. (`parse` uses `org.json`: keep it out of the JVM test or pass
  pre-extracted fields — test `isNewer` and `apkSha256` only if `org.json` is unavailable in unit tests.)
- [ ] **Step 2:** FAIL. **Step 3:** Implement. **Step 4:** PASS.
- [ ] **Step 5:** `UpdateCheck.maybeCheck(ctx)` (switch on, ≥ 24 h since last; background thread; GET
  `https://api.github.com/repos/minjarul1/money-management/releases/latest`, `User-Agent: MoneyManager`,
  10 s timeouts) → newer and not yet notified → `Notifier.updateAvailable` (opens Settings › About).
  Called from `MainActivity.onResume` and the daily alarm. `install(activity, release)`: download to
  `cacheDir/update.apk`; refuse if `sha256` null or mismatched, or signing certs of the archive ≠ installed
  (`GET_SIGNING_CERTIFICATES`, API 28+; `GET_SIGNATURES` below); then `PackageInstaller` session commit
  with a status `PendingIntent`; if "install unknown apps" is off, open
  `ACTION_MANAGE_UNKNOWN_APP_SOURCES` first. Delete the file on any failure.
- [ ] **Step 6:** Setup + Settings switch "Check for updates (contacts GitHub only)"; policy text and
  CLAUDE.md rule updated; Offline mode makes no other connection.
- [ ] **Step 7:** `./gradlew test assembleDebug`; on phone with 0.12.1 → after the 0.13.0 release the notice
  appears; a tampered file is refused. Commit `Update notice from GitHub with checked install`.

### Task 9: Auto-backup to a chosen file (Google Drive)

**Files:** Create `util/AutoBackupRule.kt` (pure), `data/AutoBackup.kt`; Modify `ui/SettingsActivity.kt` +
layout (Backup section), `data/Prefs.kt` (`autoBackupUri`, `lastAutoBackup`, `autoBackupError`,
`dataChangedTs`), `data/Db.kt` (bump `dataChangedTs` on writes via one helper), `reminder/Receivers.kt`,
`ui/MainActivity.kt`; Test `test/.../util/AutoBackupRuleTest.kt`.
**Interfaces — Produces:** `object AutoBackupRule { fun due(lastBackupTs: Long, changedTs: Long, now: Long, daily: Boolean): Boolean }` — true when (`changedTs > lastBackupTs` and `now − lastBackupTs ≥ 6 h`) or (`daily` and `now − lastBackupTs ≥ 20 h`); `AutoBackup.runIfDue(ctx, daily: Boolean)`.
- [ ] **Step 1: Failing tests** — `notWithinSixHours`, `afterSixHoursIfChanged`, `unchangedWaitsForDaily`, `dailyEvenIfUnchanged`.
- [ ] **Step 2:** FAIL. **Step 3:** Implement. **Step 4:** PASS.
- [ ] **Step 5:** Settings › Backup › "Auto-backup to a file" → `ACTION_CREATE_DOCUMENT`
  (`application/json`, `MoneyManager-backup.json`), `takePersistableUriPermission` (read+write); shows
  "Last backup: …" / error with "Choose again"; "Turn off" releases the permission. `runIfDue` writes
  `Backup.exportJson(ctx, includePrivate = false)` with mode `"wt"`; on `SecurityException`/
  `FileNotFoundException` saves the error and stops until chosen again. Called on app open (background
  thread), after Settings changes, and from the daily alarm (`daily = true`).
- [ ] **Step 6:** On the phone: choose Drive → file appears in Drive with no `sadaqah`; restore via Import.
  Commit `Auto-backup to a file you choose (Google Drive)`.

### Task 10: Release v0.13.0
- [ ] `versionCode = 18`, `versionName = "0.13.0"`; README features; `docs/ROADMAP.md` "Where we left off"
  + new items ticked; `./gradlew test assembleRelease`; APK < 2 MB; signing cert SHA-256 equals
  `5191e3e5…74559`; push `main`; GitHub release `v0.13.0` with the APK and notes containing
  `APK SHA-256: \`<hash>\`` (the update check depends on that line).

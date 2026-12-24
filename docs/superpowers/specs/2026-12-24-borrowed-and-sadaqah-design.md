# Borrowed money + Sadaqah — design (v0.13.0)

Decided with the user on 2026-12-24.

## Why
1. **Borrowed money.** The app tracks only money the user *lent*. The user also borrows, and wants the app
   to remind *them* (notification pop-ups, an in-app pop-up and other ways) when they actually have the
   money to pay the person back, so a debt is never forgotten.
2. **Sadaqah.** Record sadaqah given, or intended (niyyah), with the reason and who it is for, kept private
   in the Islamic way (hidden, not shared), with an export only when the user asks for it.

## Goals
- "I lent / I borrowed" in the Loans tab; borrowed debts use the same form, screen and payment history.
- "Can pay back" is computed from **chosen accounts only** (user's choice B): each account has
  "Use for paying back debts" (on by default; turn off for savings), minus a cushion set in Settings.
- Reminders to *me* only: notification, in-app pop-up, a banner on the Money tab, due-date reminders.
- Sadaqah: given and intended entries, types, recipient (may be anonymous), reason/niyyah, private screen,
  manual export.

## Anti-goals (a failure even if it "works")
- **The app sends any SMS or email to a lender on its own.** Borrowed debts never go through
  `ReminderEngine.runDue`'s SMS path. A unit test guards this.
- Sadaqah leaving the phone without the user doing it: it is **never synced** in Online mode and never
  shown on the web dashboard.
- Nagging: at most one "you can pay back" notice per debt per day; "Later" silences that debt for 3 days.

## Non-goals
- Paying through bKash from the app; suggesting part payments when only part is affordable (later idea).
- Zakat calculator (nisab, 2.5%); only a Zakat *type* for records.

## Approaches (considered)
1. **Chosen: one `loans` table with a `kind` column** (`lent` / `borrowed`). Reuses form, LoanActivity,
   repayments, history, backup and sync. Cost: every place that assumes "loan = lent" must filter by kind
   (reminder SMS, repayment suggestion, "owed to me" header, overdue badge, web dashboard), and a test
   locks the SMS path to lent loans.
2. Separate `debts` table + screen: isolated, but ~2× code, a duplicated form/screen that drifts, and
   extra backup/sync work. Rejected.

## Data (DB v6, migration only adds; no data dropped)
- `loans.kind TEXT NOT NULL DEFAULT 'lent'`; `loans.self_remind INTEGER NOT NULL DEFAULT 1`;
  `loans.snooze_until INTEGER` (epoch ms); `loans.last_notice_day INTEGER`.
  Borrowed debts are saved with `reminders_on = 0`, so an older app version that syncs them still
  never texts the lender (it skips loans with reminders off).
- `accounts.for_debts INTEGER NOT NULL DEFAULT 1`.
- New table `sadaqah(id, amount REAL, kind TEXT ('sadaqah'|'zakat'|'jariyah'|'fitrah'),
  recipient TEXT DEFAULT '', reason TEXT DEFAULT '', status TEXT ('intended'|'given'),
  intended_ts INTEGER, given_ts INTEGER, account_id INTEGER, txn_id INTEGER, created_ts INTEGER)`.
- `Prefs.debtCushion` (taka, default 0).

## Borrowed money: behaviour
- Loans tab: segmented **I lent / I borrowed** at the top (existing `Segs` style). Header for borrowed:
  "I owe ৳X", open count, overdue count. The bottom badge counts overdue *lent* loans as today, plus
  borrowed debts that are affordable now.
- Form (`Forms.loan`) gets a kind (preset from the tab): name, phone (lender, from contacts), amount,
  due date (optional "No fixed date"), note. Borrowed hides the SMS message/plan parts that text the person;
  the plan dialog's *times* (early reminder, due day, every N days late) are reused for self-reminders.
- LoanActivity for borrowed: "I paid back" (records a repayment, full or typed amount), "Send money"
  (opens bKash app if installed, else the dialer with the lender's number), "Call". No "Remind them".
- **Affordability check** — pure function in `util/DebtCheck.kt` (unit-tested):
  `available = Σ balance(accounts where for_debts and not hidden) − cushion`; open borrowed debts sorted by
  due date (no date last); a debt is *affordable* when `available ≥ remaining`, allocating greedily so two
  debts are not both promised the same money. Skips paid, `self_remind = 0`, snoozed or already noticed today.
- When the check runs: after an incoming (credit) transaction is saved (`SmsIngest`), on app open
  (`MainActivity.onResume`), and in the daily reminder run.
- **Notification** "You can pay back Karim ৳5,000 now" — buttons **Paid** (records full remaining) and
  **Later** (snooze 3 days). Tap opens the debt.
- **In-app pop-up** on app open for the first affordable debt not noticed today: Paid / Pay part / Later.
- **Money tab banner** while any debt is affordable: "You can pay back 2 debts (৳7,000)" → opens I borrowed.
- **Due-date reminders** (whether affordable or not): notification on the plan's early day, due day, and every
  N days late — "Due today: Karim ৳5,000". Same at-most-once-a-day rule.
- **Outgoing payment match:** when an outgoing SMS transaction goes to the lender's number, notify
  "Sent ৳X to Karim — count it as paying back?" (mirror of today's repayment suggestion).
- Lent-only places changed: `ReminderEngine.runDue`/`activeTimes` (kind = lent), `findOpenLoanByPhone`
  (lent for incoming, new borrowed variant for outgoing), Loans header and badge, web dashboard
  (separate "I owe" list).

## Sadaqah: behaviour
- Entry: a quiet "Sadaqah" link on the Money tab (below accounts) → `SadaqahActivity`. Not in Money totals
  except as an ordinary spending row when paid from an account.
- Screen: hero card "This year" with the amount hidden as •••• until tapped; sections **Intended** (with
  "Mark given") and **Given**; + button. Each row: type, to whom (or "Anonymous"), reason, date, amount.
- Form: amount, type (Sadaqah / Zakat / Sadaqah Jariyah / Fitrah), to whom (optional, "Anonymous" switch),
  reason / niyyah, date, status (Given now / I intend to give), "Paid from" (Not recorded — an SMS will
  record it or it was cash, or an account → creates a manual outgoing transaction, category `sadaqah`,
  with no name or reason in it, so the balance is right).
- Intentions: a gentle notification on **Friday** at the default reminder time while any are open:
  "You intended sadaqah: ৳500 for …"; at most once a week.
- **Export (manual):** button on the Sadaqah screen → saves a CSV (date, type, to, reason, amount, status)
  through the system file picker. Also included in the full backup file the user saves.
- **Never synced:** `Backup.exportJson` gets a flag; `Sync` calls it without sadaqah; import ignores
  sadaqah from a server.

## Constraints (project rules)
Framework Android only, no libraries; `strings.xml` + Bangla `values-bn`; folder theme styles; Motion via
`ui/Motion.kt`; never log amounts/names; tests run before commit; roadmap updated; release APK < 2 MB.

## Left to the builder
Exact layouts and copy within the theme; notification ids; CSV escaping; Bangla wording.

---

# Part 2 (added 2026-12-24): update notification + Google Drive auto-backup

Built after part 1, in this order. Both decided by the user on 2026-12-24.

## Update notification (user chose: ask on first run, default on)
- **Rule change:** Offline mode may make exactly one kind of connection: the update check to GitHub
  (`api.github.com` + the release asset download), only while the switch is on. CLAUDE.md and the
  privacy policy are updated (raise `POLICY_VERSION`), and the switch is shown on the Setup screen and in
  Settings › About ("Check for updates — contacts GitHub only").
- `online/Updates.kt` (or `util/`): once a day (on app open and in the daily alarm, behind the switch)
  `GET https://api.github.com/repos/minjarul1/money-management/releases/latest`; compare `tag_name`
  (`v0.13.0`) with `BuildConfig`/package `versionName` numerically. Newer → notification
  "Update available: 0.13.0" with the first lines of the notes; one notification per version.
- Tap → Settings › About shows the notes and **Download and install**: download the `.apk` asset into the
  app's cache over HTTPS, check **its SHA-256 against the "APK SHA-256" line of the release notes** and that
  **its signing certificate equals the installed app's** (`getPackageArchiveInfo` + signing info); then hand
  it to the system installer (`PackageInstaller` session, `REQUEST_INSTALL_PACKAGES`). Any mismatch → stop,
  delete the file, explain. The person still confirms the install on Android's screen; data is kept.
- No token, no analytics; nothing about the user is sent (plain GET, generic User-Agent).

## Google Drive auto-backup (user chose: backup file, no library)
- Settings › Backup › **Auto-backup to a file** → system "Create document" picker (choose Google Drive),
  name `MoneyManager-backup.json`; keep a persisted URI permission.
- The app rewrites that file (same JSON as the backup, **without sadaqah**) after changes, at most every
  6 hours, plus once in the daily alarm; shows "Last backup: …" or the error (e.g. Drive signed out, file
  removed → ask to choose again). The Drive app does the upload; the app itself makes no network call.
- Restore = existing Import, pick the file from Drive (merge, never deletes).
- Not live sync between two phones (that stays the Online server). Must be tested on the user's phone
  (Drive's file provider must accept writes to the chosen file).

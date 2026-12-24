# Money Manager — project rules

Read this file and `docs/ROADMAP.md` at the start of every session. The roadmap's
**"Where we left off"** section says what to do next.

## What this is
A lightweight Android app (personal use, sideloaded APK) that:
1. Reads SMS from the SIM and turns bKash / Nagad / Rocket / bank messages into transactions automatically.
2. Tracks money lent to people (loans) and repayments.
3. Sends polite loan reminders by SMS from the SIM (and email via the mail app).
One app, two modes (decided 2026-12-14, see roadmap), chosen on first run and in Settings:
- **Offline** (default choice offered first): no account, and the app makes **no network connections**
  except the **update check** (decided 2026-12-24): while `Prefs.updateCheck` is on (asked in Setup,
  default on; Settings › Updates), `online/UpdateCheck` asks `api.github.com` once a day for the latest
  release and downloads its APK from GitHub only when the person taps Install (SHA-256 from the release
  notes + same signing certificate checked before Android's installer opens). Nothing about the person
  is sent. No other connection is allowed in Offline mode.
- **Online**: sign in with an emailed (or optional SMS) one-time code and sync to a **self-hosted**
  server (`server/`), which also serves the web dashboard.
Online code lives in `online/` (`Online.kt` = mode + gate + sync hooks, `Account`, `Api`, `Sync`,
`LoginActivity`). Every network call must check `Account.isOnline(ctx)` first.
Open source under the MIT license (`LICENSE`); hosting guide in `docs/HOSTING.md`.

## Tech rules (keep it lightweight)
- Kotlin, native Android, **no third-party libraries** and no AndroidX unless there is a clear, written reason in the roadmap.
  - UI: framework `Activity` + XML layouts + framework widgets (`ListView`, `AlertDialog`).
    Design system ("folder" theme, from the InteractiveFolder component: violet `#5227FF`, `#F9F9F9` desk,
    white papers) lives in `res/values/{colors,styles}.xml` (+ `values-night`); use its colours and styles
    (`Field`, `Btn.*`, `T.*`, `HeroCard`) rather than hard-coded values. `ui/FolderView.kt` is the native
    port of that React component (spring physics on a Canvas; React/framer-motion cannot run here). All user-visible text goes in `strings.xml`
    with a Bangla copy in `values-bn/strings.xml`.
  - Motion: framework animators only, through `ui/Motion.kt` (no JS libraries like anime.js: this is not a web view).
    Animations must stay skippable — `Motion` checks the system "Remove animations" setting.
  - Storage: `SQLiteOpenHelper` (`data/Db.kt`). Schema changes = bump the version and add a migration in `onUpgrade`; never drop user data.
  - Scheduling: `AlarmManager` (`reminder/ReminderScheduler.kt`), not WorkManager.
- minSdk 26, target the latest stable SDK. Release APK should stay under ~2 MB.
- Build: Android Gradle Plugin 9.x with built-in Kotlin (do not add the `kotlin-android` plugin), Gradle wrapper, JDK 17+.
- Package: `com.moneymanager.app`. Folders: `data/` (DB, prefs), `sms/` (read, parse, send), `reminder/`, `ui/`, `util/`, `online/`.

## Privacy & safety rules
- Offline mode: all data stays on the phone and nothing is sent anywhere. (The app has the INTERNET
  permission only for Online mode; keep every network call behind `Account.isOnline`.)
- Online mode: talks only to the server address the person chose (no analytics, no third-party
  services). Sync = merge (download → import → upload with a version check); nothing is deleted by sync.
  Tokens and codes are stored hashed on the server; never log tokens or synced money data.
- Server (`server/`): Node.js 22.13+, **zero npm dependencies** (built-in `node:sqlite`, `node:http`, raw SMTP).
  Keep it one file + `public/`; run `npm test` in `server/` after changing it.
- `allowBackup=false` plus `data_extraction_rules.xml` excluding everything (no cloud backup or device transfer);
  the only way data leaves the phone is the backup file the person saves themselves. Never log SMS bodies, balances or phone numbers to Logcat.
- The repository is **public**. **Never commit real SMS, real phone numbers, account numbers or names.** Test samples must be anonymised (use 017XXXXXXXX-style fake numbers like 01711000000).
- Only trust money SMS from known senders (alphanumeric IDs such as `bKash`, `NAGAD`, bank names, or Rocket's `16216`). Messages from ordinary phone numbers are never treated as transactions (anti-spoofing),
  unless the person explicitly tracks that number on *Find bank SMS* (`trusted_senders`, after a warning).
  The built-in bank list is `sms/Banks.kt`.

## SMS parsing rules
- `sms/SmsParser.kt` is pure Kotlin (no Android imports) so it is unit-testable.
- Every new message format needs: a sample in `docs/sms-formats.md` + a test in `app/src/test/.../SmsParserTest.kt`.
- Unrecognised money SMS go to the **Review** tab (`unknown_sms` table), never silently dropped.
- De-duplicate by `(source, TrxID)` and by `sender|body`.

## Borrowed money and sadaqah rules (v0.13)
- `loans.kind` = `lent` or `borrowed`. **A borrowed debt never sends an SMS or email to the lender**:
  SMS reminders go only through `LoanRules.smsTargets` (tested), borrowed rows are saved with
  `reminders_on = 0`, and `ReminderEngine.sendSms` refuses them. Reminders about debts are
  notifications to the person only (`Debts`, `Notifier.canPayBack/debtDue`), at most one per debt per day.
- "Can pay back" counts only accounts with `for_debts = 1` (not hidden) minus `Prefs.debtCushion` (`DebtCheck`).
- **Sadaqah is private:** the `sadaqah` table and the account transactions its entries made are never
  synced, never auto-backed-up, never on the web dashboard (`Backup.exportJson(includePrivate = false)`,
  `PrivateExport`: other transactions tagged "sadaqah" are sent as "other", and "→ sadaqah" rules stay home).
  It leaves the phone only via its CSV Export or the backup file the person saves.
- Every release's notes must contain the line ``APK SHA-256: `<hash>` `` or the in-app update refuses to install.

## Reminder rules
- At most **one reminder per loan per day**. Stop automatically when the loan is paid or reminders are off.
- Each loan has a reminder plan (`ReminderPlan`): time of day, early reminder N days before (default 3),
  the due day, then every N days while late (default 7; daily/3 days/weekly/never) with an optional
  "stop after N late reminders". Defaults reproduce the original schedule.
- Reminder times are always clamped to 08:00–21:00 (no messages at night); default 10:00 in Settings.
  Every send is written to `reminder_log`.
- Two messages, both editable in Settings and both polite: the normal one (before/on the due day) and a
  firmer late one ({days_late}); a loan may have its own custom message instead.

## Workflow rules
- Small, focused commits with clear messages; push to GitHub (`origin`, branch `main`) at the end of each work session.
- Before ending a session, update `docs/ROADMAP.md`: tick finished items and rewrite **"Where we left off"** (what was done, what's next, any blockers).
- Run unit tests (`gradlew test`) before committing parser or reminder changes.
- Android Studio / SDK are not required to read the code, but building needs the Android SDK (see README).

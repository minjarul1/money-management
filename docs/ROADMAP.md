# Roadmap

## Where we left off
- **2026-12-31 (v0.13.1, installed on the phone, released on GitHub with the signed APK):** **picked contact
  was not filled in.** On an OPPO A5s (ColorOS 5.2.1, Android 8.1) the system refused to let the app read the
  contact that was picked (`CheckPermission: Permission Denial: can't read contacts`). Fix in
  `BaseActivity.pickContact`: only when that read fails, ask for READ_CONTACTS and read the same contact again.
  Policy v3. Confirmed working on that phone.
  **Next:** the feature checks listed under v0.13.0 below, if not done yet.
- **2026-12-24 (v0.13.0, built and signed, not yet installed or released):** four features, on branch
  `v0.13-borrowed-sadaqah` (design: `docs/superpowers/specs/2026-12-24-borrowed-and-sadaqah-design.md`,
  plan: `docs/superpowers/plans/2026-12-24-borrowed-sadaqah-updates-drive.md`). DB v6.
  - **Money I borrowed** (`loans.kind`): Loans tab *I lent / I borrowed*; reminders to me only (notification
    Paid / Later 3 days, pop-up on open, Money-tab banner, due-date notices, "count it as paying back?" when
    I send money to the lender's number). "Can pay" = accounts with *Use for paying back debts* minus the
    cushion (Settings › Money I borrowed). Never texts the lender (`LoanRules`, tested; saved reminders_on=0).
  - **Sadaqah** (private screen from the Money tab): given / intended, 4 types, anonymous, reason/niyyah,
    paid-from account, yearly total hidden until tapped, Friday intention reminder, CSV export. Never synced.
  - **Update notice**: GitHub latest release once a day (switch in Setup and Settings › Updates, default
    on); install checks the notes' `APK SHA-256` line and the signing certificate. Policy v2.
  - **Auto-backup** to a chosen file (Google Drive via the file picker), no sadaqah, every 6 h after changes
    and daily.
  - **New signing key** from 0.13.0 (user's decision; the old keystore was not on the build PC), kept
    outside the repo. Certificate SHA-256 `c662b797bc9dd78cda465eb46805932b61c72cb14e52d4b036bda00a09a859e9`.
    Phones on 0.12.x must back up → uninstall → install 0.13.0 → restore. Build PC: JDK 21, Android SDK
    and Gradle cache on a non-system drive (set `sdk.dir` and `GRADLE_USER_HOME`).
  - **Next:** install on the phone and check each feature; merge, push, GitHub release with `APK SHA-256`
    in the notes. Play Protect: register the app + new key in Google's Android developer verification
    (Play Console) and/or submit the APK to Play Protect for review; adb install always works.
- **2026-12-15 (v0.12.1, installed on the phone):** **payment-app notifications were not being read.** On the
  Infinix (XOS) phone notification access was "on" but the reader was not bound (not in dumpsys' *Live
  notification listeners*), so nothing arrived; it drops after every app update and XOS ignores
  `requestRebind`. Fix: `NotificationReader.rebind` (when not connected: switch the component off/on +
  `requestRebind`), called on app open (`MainActivity.onResume`), boot/update (`BootReceiver`) and
  `onListenerDisconnected`. Verified: reconnects ~3 s after opening the app. Real formats seen: CellFin
  `CellFin to Bank Acc` / `Tk … has been debited from your CellFin ****…` (parses: test added); bKash's
  notification is only `Send Money` / a time, **no amount**, so the bKash SMS stays the source for bKash.
  **To check:** the 15 Dec CellFin Tk 55.75 debit (in the shade at fix time) shows up in the list.
  Donations still postponed (see below).
- **2026-12-14 (v0.12.0, installed on the phone, released on GitHub with the signed APK):** **setup screen +
  privacy policy + author**. `ui/SetupActivity` (first in `Online.next`, before the mode choice; also
  Settings › Permissions & privacy policy): every permission with its reason and Allow / ✓ (SMS,
  notifications, SIM list, payment-app notification access, background/battery), "Allow all", the privacy
  policy (dialog + `docs/PRIVACY.md`) and a required "I agree" checkbox (`Prefs.policyVersion`,
  `POLICY_VERSION = 1`; raise it when the policy changes). Author "Minjarul" (first name only, by choice)
  + GitHub link in Setup, policy and Settings › About. Phone is Android 11 (no restricted-settings step).
  **Next:** donations, postponed by the user. Advised: no personal bKash number in the app; a separate
  donation-only bKash number and/or SupportKori (local), Patreon for abroad (pays to BD bank/Payoneer);
  GitHub Sponsors/Ko-fi/Buy Me a Coffee likely do not pay out in Bangladesh. Plan: a "Support the app"
  section in the README, and set `author_donate` to its link. User still to turn on notification access.
- **2026-12-14 (v0.11.0, built, not yet installed):** **payment app notifications**. Some bKash and CellFin
  payments come only as the app's notification, with no SMS. New `sms/NotificationReader`
  (NotificationListenerService, framework only) reads notifications from bKash, CellFin, Nagad and Rocket
  packages only (`sms/AppNotices`, pure + 6 tests); title + longest text are parsed like an SMS and saved
  with sender `bKash app` / `CellFin app`. Same payment by SMS and notification: TrxID index, plus
  `Db.hasTwin` (same source/amount/direction within 10 min from the other channel when one has no TrxID).
  App adverts are not kept; receipt-like unread ones go to Review. Settings › Bank SMS › "Read payment app
  notifications" explains and opens the system page (sideloaded APK on Android 13+: App info › ⋮ ›
  Allow restricted settings first). No DB change.
  **Next:** install, turn on access, make a small CellFin/bKash payment; check it appears once (and not
  twice if an SMS also comes). Package names `com.ibbl.cellfin` / `com.bKash.customerapp` are from memory:
  if CellFin is not read, find its real package (App info) and add it to `AppNotices.APPS`; collect real
  (anonymised) notification wording for `docs/sms-formats.md`.
- **2026-12-14 (v0.10.1, installed on the phone, released on GitHub with the signed APK):** one sender, two accounts. The Islami Bank
  number sends CellFin receipts (`CellFin` header) and ATM/account credits (`... Islami Bank Help`); both
  were filed under the name the number was tracked with. `SmsParser.trustedSource`: wallet header →
  wallet; number tracked as a wallet but message naming the wallet's bank → the bank. `Db.refileTracked`
  (run after every inbox import, so on app open) moves already-saved ones whose account was picked
  automatically; hand-moved ones stay. New test `oneBankNumberTwoAccounts`.
  **Next:** user opens the app and checks CellFin and Islami Bank show as separate accounts. Ideas
  offered, not done: match account last-4 only next to "A/C", flag SMS whose account is a guess.
- **2026-12-14 (v0.10.0, released on GitHub with the signed APK):** sign-in offers **Free server**
  (built in with `-PonlineServer`, nothing to type) or **My own server**; the choice is hidden when the
  build has no free server (`Account.builtIn/usesOwn/ownServer`; older installs that set a server keep
  it). The user's Oracle server is **not set up yet**, so v0.10.0 ships with "My own server" only.
  Published as GitHub release v0.10.0 (APK attached, SHA-256 in the notes).
  **Next (postponed by the user):** free server. Decided: HTTPS via a free **DuckDNS** name; provider
  recommended Oracle Always Free (or Google Cloud e2-micro), not a hosted DB company (third party holds
  money data, sync rewrite). The user signs up and creates the VM, then gives the IP + SSH access; run
  `server/deploy/install.sh --domain <name>.duckdns.org`, set up Gmail SMTP, then build with
  `-PonlineServer=https://<name>.duckdns.org` and publish a new release.
- **2026-12-14 (v0.9.2, installed):** one-tap tracking + background permission.
  A bank SMS from an untracked phone number (bank or wallet named in the text, e.g. CellFin → owner
  Islami Bank) now posts a notification once per sender with a **Track** button
  (`sms/SenderActionReceiver`: trust, re-import, report). `util/Background` (battery optimisation check
  + REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, auto-start pages for Transsion/Xiaomi/Oppo/Vivo/Huawei/Asus,
  app info) and `ui/BackgroundSetup` dialog (Settings › Bank SMS › Background permission, or from the
  notification). `Notifier.maybeAskBackground`: every 3 days until confirmed, at once (daily) when the
  catch-up found SMS the app missed. Phone: Transsion AutoStartActivity exists; app already on the
  battery whitelist. **Next:** user taps Track on the Islami Bank notification and confirms auto-start.
- **2026-12-14 (v0.9.1, installed, not yet opened on the phone):** CellFin credits were not added.
  Cause: the Islami Bank number also sends CellFin messages written `CellFin / Received: 50.00 / From: …
  / To CellFin: … / TrxId: …` with no "Tk", so no amount was found; untracked bank SMS from a number
  were dropped instead of going to Review. Fixed: labelled amounts ("Received: 50.00"), "From:" as the
  counterparty, first-line wallet name → source CellFin, bank-looking SMS from untracked numbers go to
  Review, Review items are removed once their SMS becomes a transaction, and `InboxImporter.catchUp` on
  every app open reads SMS the phone did not deliver (Infinix blocks background apps), with a one-time
  14-day re-read after this update. **Next:** the user opens the app (and tracks the IBBL number if not
  done); check CellFin and Islami Bank credits appear.
- **2026-12-14 (v0.9.0, installed on the phone, opens fine, DB v5 migration OK):** **other banks' SMS**.
  The user's Islami Bank credit SMS were ignored because IBBL sends from an ordinary mobile number
  (anti-spoofing). Added `sms/Banks.kt` (60+ Bangladeshi banks/wallets with sender IDs, bank name found
  in message text, phone-company senders), `trusted_senders` table (DB v5, in backups), and
  `ui/SendersActivity` "Find bank SMS" (from Review tab hint + empty state, and Settings › Bank SMS):
  scans the inbox for money messages from unread senders (bank-like first, telco offers last), shows the
  latest message to check, Track (pick bank from the list or type a name; warning for phone numbers;
  then re-imports past SMS) or "Add this one" as a single transaction; stop tracking; bank list.
  Tracked senders are saved under the chosen name, so a bank with several numbers stays one account.
  Parser: amounts written before the currency ("5,000 BDT"), "Taka", "Bal", remittance/fund transfer,
  bare credit/debit, promotions ignored unless they have a balance/TrxID. Account form: choose bank from
  the list. 19 parser tests + 7 account tests.
  **Next:** the user tracks the Islami Bank number on the phone and checks the credits arrive in an
  "Islami Bank Bangladesh" account; collect real (anonymised) CellFin wording if it is not read.
- **2026-12-14 (v0.8.0, installed on the phone and opened, no crash):** **accounts** (DB v4).
  `accounts` table + `txns.account_id`; migration turns every SMS source into an account. New SMS are
  matched to an account by sender, and by the last 4 digits of the number when one bank has several
  (`util/AccountMath`, 6 tests); an unknown sender gets a new account automatically. Balance = newest
  anchor (typed "Set balance" or SMS balance) + later transactions. Money tab: account folders with total,
  "details" link and an Add tile; `ui/AccountActivity` (balance on a folder card in the account's colour,
  month in/out, spending by category, transactions, add transaction, set balance, edit, delete with
  moving SMS transactions); transaction form picks an account; transaction details can move it to another
  account. Backup/sync carry accounts (ids remapped); web dashboard shows accounts and total.
  Install problem: the phone said "App not installed" because an older copy was signed differently; after
  the user reinstalled, updating 0.7.0 → 0.8.0 with the phone's own installer works (tested).
  **Next:** add the user's bank accounts (name, last 4 digits, SMS sender), check bank SMS land in them.
- **2026-12-14 (v0.7.0):** **one app with two modes** instead of two apps (user's decision).
  First run (after the opening animation) asks *Offline* or *Online* (`ui/ModeActivity`); Settings ›
  *Offline or online* switches any time (going offline signs out, keeps all data). Product flavors removed;
  online code moved to `online/`. Offline mode makes no network calls (INTERNET is in the manifest for Online).
  Project made **open source (MIT)**. Hosting: `server/deploy/install.sh` (Ubuntu/Debian/Oracle Linux:
  Node 24, systemd service under its own user, Caddy HTTPS for `--domain`, VM firewall, daily SQLite
  backup, `--update`) and `docs/HOSTING.md` (Oracle Cloud Always Free step by step, VPS, Docker, Windows,
  Gmail app password, SMS gateway, security checklist, troubleshooting).
  **Next:** user creates the Oracle VM + DuckDNS name and runs the install script; set Gmail SMTP;
  install v0.7.0 on the phone, choose Online, sign in, sync, open the dashboard.
- **2026-12-13 (v0.6.0, built, not installed: phone unplugged):** two versions + self-hosted server.
  **Decision (user, 2026-12-13):** add an *online* version with login and sync; the *offline* version
  stays exactly as before with no INTERNET permission. Server must be easy to self-host by anyone.
  - Gradle flavors `offline` / `online` (`.online` id, own name "Money Manager Online", installs beside the other).
  - Opening animation for both (`ui/IntroActivity`, launcher): folder opens, papers spring out, tap to skip.
  - Online: `flavor/LoginActivity` (email code first; phone tab only when the server can send SMS; server
    address dialog), `Account`, `Api` (HttpURLConnection), `Sync` (merge via `Backup.exportJson/importJson`,
    409 retry), auto-sync on app open every 10 min, Settings ▸ Account and sync (sync now, web dashboard,
    sign out, delete account), http warning outside home networks.
  - `server/`: zero-dependency Node server (SQLite, SMTP for email codes, any HTTP SMS gateway, rate limits,
    hashed codes/tokens), web dashboard (`public/`: intro animation, code login, wallet folders, transactions,
    loans; data inserted as text only), Docker/compose, `start-windows.bat`, README. 6 server tests green.
  - Known limit: sync merges *new* items; edits to an existing loan on a second phone don't overwrite the other.
  **Next:** install both APKs, run the server on the PC, sign in from the online app, sync, open the dashboard.
  Set up Gmail SMTP (app password) for real email codes; then a tunnel/VPS for use outside home.
- **2026-12-13 (v0.5.0, built — not yet installed, phone was unplugged):** whole app moved to the "folder"
  theme from the user's InteractiveFolder React component (violet #5227FF, light desk, white papers,
  modern sans type, light + dark). `ui/FolderView.kt` = native port (Canvas + spring solver with the
  component's stiffness/damping; tap to open, drag a paper to drift). Used for: wallet folders on the Money
  tab (open = last 3 transactions as papers + list filtered to that wallet), empty states; hero cards are
  folder-shaped (`drawable/folder_hero.xml`); new violet folder launcher icon + splash animation.
  **Next:** install with `adb install -r MoneyManager-0.5.0.apk`, screenshot every tab in light/dark and polish.
- **2026-12-13 (v0.4.0):** loan pay-back *time* and a reminder plan per loan (DB v3).
  Loan form: date + time ("Any time" by default; long-press clears). Loan screen: plan summary in plain
  words + "Change reminder plan" (send time, early reminder 0/1/3/7 days, late every day/3 days/week/never,
  stop after 3/5/10 or until paid, Settings message or the person's own). Settings: separate late message.
  Scheduler wakes at the soonest loan time. 27 unit tests green.
  **Next:** set a plan on a real loan and check a late reminder arrives at the chosen time from the chosen SIM.
- **2026-12-13 (v0.3.1, installed):** SIM choice really fixed. Cause: the app never had READ_PHONE_STATE,
  so it could not see the SIMs and always used the default SMS SIM (on the test phone: SIM 1 Teletalk,
  SIM 2 Airtel, default = SIM 2). Now: "SMS SIM" is the first Settings section; SIM 1 / SIM 2 buttons show
  without any permission (slot count from TelephonyManager), the permission is asked on app start and when
  a SIM is tapped; choice is stored by slot (`Prefs.simSlot`), confirmations name the SIM.
  **Next:** on the phone, allow the phone permission, pick SIM 1, send a test SMS and confirm it leaves from Teletalk.
- **2026-12-13 (v0.3.0, installed on the phone over USB):** fixes and polish after the first real use.
  - The app was blocked by Play Protect when installed from the file; installing with `adb install -r` works.
  - SIM choice fixed: big SIM buttons in Settings (saved at once) and on the Send tab (per message).
    The old picker only listed SIMs after tapping small help text and needed a separate Save.
  - Reminder time is adjustable in Settings (clamped 08:00–21:00); scheduler now uses a 15-min `setWindow`
    and re-arms itself daily (and after app updates).
  - Transactions: date *and time*; hand-entered ones can be fully edited (Edit in the detail dialog).
  - Theme switch (phone / light / dark) and language as segmented buttons; Settings autosave.
  - Motion (`ui/Motion.kt`, framework animators; anime.js is web-only): count-up headline numbers,
    staggered list entrance, + button pop/spin, tab icon bounce, progress fills, shake on errors, springy presses,
    animated splash on Android 12+. All respect the system "Remove animations" setting.
  - New dark launcher icon (stroked ledger page, marigold rule) with a themed-icon variant.
  - 23 unit tests green, lint clean. Release APK 174 KB, same signing key (updates keep data).
- **Next:** check the new screens on the phone (Infinix X6817B, Android 11 — no animated splash there, that needs 12+),
  test SIM 2 sending and the new reminder time, collect anonymised SMS samples for the parser.
- **Blockers:** none.

## Phase 1 — Lightweight Android app (v0.1)
- [x] Project rules and structure
- [x] Read incoming SMS (`SmsReceiver`) and import inbox history (`InboxImporter`)
- [x] Parser for bKash, Nagad, Rocket, Upay and bank debit/credit SMS (`SmsParser`) + unit tests
- [x] Transactions list with monthly in/out totals
- [x] Review tab for money SMS the parser could not read
- [x] Loans: add, list, repayments, delete, reminders on/off
- [x] Detect money received from a borrower's number → notification "Mark repayment"
- [x] Automatic SMS reminders (3 days before, due day, weekly when overdue), max 1/day/loan
- [x] Manual reminder by SMS, reminder by email (opens mail app)
- [x] Send any SMS from the app
- [x] Settings: your name, your bKash number, reminder template
- [x] First successful build (tests pass)
- [x] Signed release APK (keystore outside the repo)
- [x] Install on phone (via `adb install -r`; Play Protect blocks installing from the file)
- [ ] Test with real SMS, fix parser rules (add samples to `docs/sms-formats.md`)

## Phase 2 — Smarter
- [x] Dual‑SIM: choose which SIM sends reminders (Settings; needs READ_PHONE_STATE, asked only there)
- [x] Pick borrower from contacts (system picker; contacts permission asked only on phones that block the picked contact)
- [x] SMS sent/delivered status in reminder log (`SmsStatusReceiver`, shown in loan history)
- [x] Auto‑categories (by type/text), learn from edits per counterparty (`category_rules`)
- [x] Balance check: flag where SMS balances don't add up (`util/BalanceCheck.kt`)
- [x] Manual transaction entry + turning a Review SMS into a transaction
- [x] Bangla UI (`values-bn`) + in-app language switch in Settings
- [x] Export / import backup file (JSON, restore merges and never deletes)

## Phase 2.5 — Polish (ideas)
- [ ] Monthly report / month picker on the Money tab
- [ ] Search and filter transactions
- [x] Reminder time choice in Settings (default 10:00, 08:00–21:00)
- [x] Theme choice (light/dark), animations, new icon
- [x] Edit hand-entered transactions, transaction time
- [ ] Partial-day dedupe for bank SMS without TrxID

## Phase 2.6 — v0.13.0
- [x] Money I borrowed, reminders to me when chosen accounts can pay
- [x] Sadaqah record (private, CSV export)
- [x] Update notice + checked install from GitHub
- [x] Auto-backup to a chosen file (Google Drive)

## Phase 3 — Email & web (INTERNET allowed in the *online* version only, decided 2026-12-13)
- [ ] Automatic email reminders (Gmail API or SMTP)
- [x] Self-hosted backend + web dashboard + sync (Online mode; v0.6.0, one app since v0.7.0)
- [ ] Sync edits/deletions (per-row change times) instead of add-only merge
- [ ] bKash payment link in reminders (needs bKash merchant account)

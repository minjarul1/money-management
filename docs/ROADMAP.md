# Roadmap

## Where we left off
- **2026-12-13 (v0.2.0):** Phase 2 finished and the whole UI redesigned.
  - New look ("khata" ledger): deep ink header with the month's figure in a serif ৳ amount, marigold double
    rule, transactions grouped by day, wallet badges, bottom navigation, light + dark mode, edge-to-edge.
    New screens: loan detail (`LoanActivity`, with history + reminder status) and `SettingsActivity`.
  - DB version 2 (migration keeps all data): `txns.category`, `txns.note`, `category_rules`, `reminder_log.status`.
  - Signed release build: keystore at `E:\Android\keys\money-manager-release.jks`, passwords in the
    git-ignored `keystore.properties` (a copy is in `E:\Android\keys\`). `gradlew assembleRelease` → signed
    APK, 158 KB. 20 unit tests green, lint has no errors.
- **Next:** install `app/build/outputs/apk/release/app-release.apk` on the phone, test with real SMS, add
  anonymised samples for every bank/wallet you use and tune the parser. Check the new UI on the real phone
  (no emulator was available, so screens were reviewed in code only). Install SDK platform 37 and bump
  compile/target SDK when convenient (lint reports it as the latest stable).
- **Blockers:** none. Back up the keystore files somewhere safe (USB/drive): updates need the same key.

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
- [ ] Install on phone
- [ ] Test with real SMS, fix parser rules (add samples to `docs/sms-formats.md`)

## Phase 2 — Smarter
- [x] Dual‑SIM: choose which SIM sends reminders (Settings; needs READ_PHONE_STATE, asked only there)
- [x] Pick borrower from contacts (system picker, no contacts permission)
- [x] SMS sent/delivered status in reminder log (`SmsStatusReceiver`, shown in loan history)
- [x] Auto‑categories (by type/text), learn from edits per counterparty (`category_rules`)
- [x] Balance check: flag where SMS balances don't add up (`util/BalanceCheck.kt`)
- [x] Manual transaction entry + turning a Review SMS into a transaction
- [x] Bangla UI (`values-bn`) + in-app language switch in Settings
- [x] Export / import backup file (JSON, restore merges and never deletes)

## Phase 2.5 — Polish (ideas)
- [ ] Monthly report / month picker on the Money tab
- [ ] Search and filter transactions
- [ ] Reminder time choice in Settings (default 10:00)
- [ ] Partial-day dedupe for bank SMS without TrxID

## Phase 3 — Email & web (needs a decision to add INTERNET permission)
- [ ] Automatic email reminders (Gmail API or SMTP)
- [ ] Backend + web dashboard + sync
- [ ] bKash payment link in reminders (needs bKash merchant account)

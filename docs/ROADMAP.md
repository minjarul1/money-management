# Roadmap

## Where we left off
- **2026-12-12:** Project created. Rules (`CLAUDE.md`), roadmap and the first version of the Android app are written:
  SMS reading (live + 6‑month inbox import), bKash/Nagad/Rocket/bank parser, transactions list, loans,
  repayments, automatic daily SMS reminders, manual SMS sending, Review tab, Settings.
- **Next:** install Android SDK + Gradle, build the APK, run the unit tests, install on the phone and test
  with real SMS. Then collect anonymised SMS samples for every bank/wallet used and tune the parser.
- **Blockers:** Android SDK not installed on the dev PC yet.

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
- [ ] First successful build + install on phone
- [ ] Test with real SMS, fix parser rules (add samples to `docs/sms-formats.md`)

## Phase 2 — Smarter
- [ ] Dual‑SIM: choose which SIM sends reminders
- [ ] Pick borrower from contacts
- [ ] SMS sent/delivered status in reminder log
- [ ] Auto‑categories (by counterparty/merchant), learn from edits
- [ ] Balance check: compare SMS balance with expected balance, flag missing SMS
- [ ] Manual transaction entry + turning a Review SMS into a transaction
- [ ] Bangla UI (move all labels to `strings.xml`, add `values-bn`)
- [ ] Export / import backup file (CSV/JSON)

## Phase 3 — Email & web (needs a decision to add INTERNET permission)
- [ ] Automatic email reminders (Gmail API or SMTP)
- [ ] Backend + web dashboard + sync
- [ ] bKash payment link in reminders (needs bKash merchant account)

# Privacy policy: Money Manager

*Version 3, 31 December 2026. The app shows this policy on first run and asks you to agree to it
(Settings › Permissions & privacy policy shows it again).*

Money Manager is a free, open-source app (MIT license) for personal use.

## What it reads
- SMS from bKash, Nagad, Rocket, banks, and any sender you choose to track.
- Notifications from the bKash, CellFin, Nagad and Rocket apps, only if you turn on notification
  access. Other apps' notifications are ignored.
- Your SIM list, only so you can choose which SIM sends reminders.
- A contact, only when you pick one while adding a loan or sending an SMS. Some phones block even that
  without the contacts permission; the app asks for it only then, and reads only the contact you pick.

## What it stores
Transactions, accounts, loans (money you lent and money you borrowed), sadaqah records and reminder
history, in the app's private storage on your phone.
Other SMS and other apps' notifications are not saved.

## What it sends
- Loan reminder SMS from your SIM, only to people you add, at most once a day per loan (your
  operator may charge for SMS).
- **Offline mode:** nothing else leaves your phone. No analytics, ads or tracking. The only internet
  use is the **update check**, if you leave it on (it is on by default and can be turned off in Setup
  and Settings › About): once a day the app asks GitHub (`api.github.com`) whether a newer release
  exists, and downloads the APK from GitHub only when you tap Install. Nothing about you is sent.
- **Money you borrowed:** the app never sends anything to the person you owe; reminders are
  notifications to you only.
- **Online mode:** your data is synced only with the server you choose (see `HOSTING.md`).

## Backups
Only the backup file you save yourself, and the **auto-backup file** you choose (for example in Google
Drive: the Drive app uploads it; the app itself makes no connection for it). **Sadaqah records** are
never synced or auto-backed-up: they leave the phone only when you export them or save a backup file.
Android cloud backup and device transfer are turned off for
this app.

## Your control
Turn off any permission in Android settings, delete transactions and loans in the app, or uninstall
the app to remove all of its data.

## No warranty
The app is provided as is, without warranty. Check important numbers against your bank or wallet app.

## Contact
Source code, questions and problems: https://github.com/minjarul1/money-management

# Money Manager

A small, private money manager for Bangladesh, as an Android app with an optional self-hosted server.

- **Reads your bKash, Nagad, Rocket and bank SMS** and turns them into transactions, by itself.
- **Accounts with balances**: bKash, Nagad, Rocket, Upay, any bank account, card or cash. SMS from each
  sender go into the right account (two accounts at one bank are told apart by the last 4 digits), the
  balance follows the newest SMS or the balance you typed, and each account shows money in, money out and
  spending by category for the month.
- **Any Bangladeshi bank**: a built-in list of 60+ banks and wallets (state, Islamic and private banks,
  CellFin, Upay, Tap…). *Find bank SMS* shows money messages the app isn't reading yet, so you can check
  them and track a sender, including banks that send from a phone number.
- **Tracks money you lent** and who has paid back, with due dates and times.
- **Tracks money you borrowed**, and reminds *you* (never the lender) when the accounts you choose can pay
  it back: a notification with Paid / Later, a pop-up when you open the app, a banner on the Money tab and
  reminders around the due date. Savings accounts can be left out, and you can keep an amount for yourself.
- **Sadaqah, privately**: record sadaqah, zakat, sadaqah jariyah or fitrah you gave or intend to give, with
  the reason and to whom (or anonymous). Never synced; export it as a CSV only when you want.
- **Update notice**: the app checks GitHub once a day for a new version (you can turn this off) and installs
  it after checking its checksum and signature.
- **Auto-backup to Google Drive** (or any file you pick), without any Google library.
- **Sends polite reminders by SMS** from your own SIM: before the due date, on the day, and (firmer but still
  polite) when someone is late, on a schedule you set for each person.
- **Offline or Online, your choice.** Offline keeps everything on the phone with no account. Online lets you
  sign in with a code sent to your email, sync to **your own server**, and see everything in a web dashboard.
- English and Bangla, light and dark theme, about 350 KB, no ads, no trackers, no third-party libraries.

![Web dashboard](docs/screenshots/web-dashboard.png)

## Offline or Online

When the app first opens it asks how you want to use it. You can switch any time in **Settings › Offline or online**.

| | Offline | Online |
|---|---|---|
| Account | None | Email code (phone code if the server has an SMS gateway) |
| Where data lives | Only on the phone | On the phone, plus a synced copy on your server |
| Internet | Only the update check (GitHub), if left on | The server you chose, and the update check |
| Web dashboard | – | Yes, at your server's address |
| Backup | *Settings › Back up to a file* | Automatic sync, plus the file backup |

## Install the app

1. Download the APK from the [Releases](../../releases) page, or build it (below).
2. Open it on the phone. If it says **"App not installed"**, an older copy signed with a different key is
   on the phone: back up first (*Settings › Back up to a file*), uninstall the old app, install, then restore.
   Android may also warn because it is not from the Play Store: allow
   *Install unknown apps* for your file manager. If **Play Protect** blocks it, tap *More details ›
   Install anyway*, or install from a computer with `adb install -r app-release.apk`.
3. Allow **SMS** and **Notifications**. On Android 13+ you may also need *App info › ⋮ › Allow restricted settings*
   before SMS access can be turned on.
4. To pick which SIM sends reminders, open *Settings › SMS SIM* (asks for the phone permission, used only to list SIMs).
5. On Xiaomi, Oppo, Vivo, Realme, Infinix and similar phones allow the app to run in the background so new
   SMS and reminders arrive on time: the app shows a notification for this, or use
   *Settings › Bank SMS › Background permission* (battery: no restrictions + auto-start).
6. Choose **Offline** (nothing to set up) or **Online** (sign in with your email code; use your own
   server, see [docs/HOSTING.md](docs/HOSTING.md), or the free server if your copy has one).

## Host your own server (for Online mode)

The server is one file with no dependencies (Node.js 22.13+, built-in SQLite). It handles sign-in codes,
sync and the web dashboard. On a free **Oracle Cloud** server it is one command:

```sh
curl -fsSL https://raw.githubusercontent.com/minjarul1/money-management/main/server/deploy/install.sh -o install.sh
sudo bash install.sh --domain mymoney.duckdns.org
```

**Full step-by-step guide:** [docs/HOSTING.md](docs/HOSTING.md) covers Oracle Cloud Always Free, any VPS,
Docker, a Windows PC at home, Gmail codes, SMS codes, HTTPS, backups and troubleshooting.

## Build from source

Requirements: JDK 17+ and the Android SDK (platform 36, build-tools). Put the SDK path in
`local.properties` (not committed), e.g. `sdk.dir=/home/you/Android/Sdk`.

```sh
./gradlew test                 # unit tests (SMS parser, reminder rules)
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease -PonlineServer=https://mymoney.duckdns.org   # optional: pre-fill your server
cd server && npm test          # server tests
```

Release builds are signed when a `keystore.properties` file exists in the project root (git-ignored):

```properties
storeFile=/path/to/your-release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

Keep your keystore backed up: Android only installs updates signed with the same key.

## How it is built

- Kotlin, framework Android only (no AndroidX, no libraries), minSdk 26, SQLite, AlarmManager.
- `sms/SmsParser.kt` is pure Kotlin and unit-tested; message formats are in [docs/sms-formats.md](docs/sms-formats.md).
- Only messages from known senders (bKash, NAGAD, 16216, bank names) count as money. A message from an
  ordinary number never does, so a fake "you received money" SMS can't trick the app.
- Messages it can't read go to the *Review* tab, never silently dropped.
- Sync is a merge: download, add what is new, upload with a version check. Nothing is deleted by syncing.

```
app/src/main/java/com/moneymanager/app/
  data/      database, settings, backup file
  sms/       read, parse and send SMS, SIM choice
  reminder/  reminder rules and scheduling
  online/    Online mode: sign-in, server API, sync
  ui/        screens, the animated folder, motion
server/      sync server + web dashboard (server.mjs, public/, deploy/install.sh)
docs/        roadmap, hosting guide, SMS formats
```

## Privacy

- Offline mode sends nothing anywhere. Online mode talks only to the server address you enter: there are no
  analytics or third-party services.
- Cloud backup and device transfer are switched off. Data leaves the phone only through a backup file you save,
  or through sync to your own server in Online mode.
- On the server, sign-in codes and tokens are stored hashed. The synced data itself is not encrypted on disk,
  so run the server somewhere only you control (see the [security checklist](docs/HOSTING.md#security-checklist)).

## Contributing

Issues and pull requests are welcome; see [CONTRIBUTING.md](CONTRIBUTING.md). The most useful contribution is a
new **SMS format** (anonymised!) with a test. Project rules for contributors and AI assistants are in
[CLAUDE.md](CLAUDE.md), and the plan is in [docs/ROADMAP.md](docs/ROADMAP.md).

## License

[MIT](LICENSE). Use it, change it, host it for your family or friends.

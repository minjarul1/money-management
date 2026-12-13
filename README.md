# Money Manager (Android)

A lightweight personal money manager for Bangladesh:

- Reads bKash, Nagad, Rocket and bank SMS from your SIM and records transactions automatically.
- Tracks money you lent to people and reminds them by SMS (from your SIM) when it is due.
- Comes in two versions you can install side by side:
  - **Money Manager** (offline): no account, no internet permission, your data never leaves the phone.
  - **Money Manager Online**: sign in with a code sent to your email (or phone), sync to your own
    server and see everything in a web dashboard. The server is in [`server/`](server/README.md):
    one file, no dependencies, runs anywhere Node.js runs (PC, VPS, Docker).

See `CLAUDE.md` for project rules and `docs/ROADMAP.md` for progress and next steps.

## Build

Requirements: JDK 17+ and the Android SDK (platform 36 + build-tools). Create `local.properties`
with the SDK path (not committed), e.g. `sdk.dir=E\:\\Android\\sdk`. Gradle comes with the wrapper.

```sh
./gradlew test        # unit tests (SMS parser, reminder rules)
./gradlew assembleOfflineDebug assembleOnlineDebug
# APKs: app/build/outputs/apk/{offline,online}/debug/
```

### Signed release APK

Release builds are signed when `keystore.properties` exists in the project root (it is git-ignored):

```properties
storeFile=E:/Android/keys/money-manager-release.jks
storePassword=...
keyAlias=moneymanager
keyPassword=...
```

```sh
./gradlew assembleRelease
# APKs: app/build/outputs/apk/offline/release/app-offline-release.apk
#       app/build/outputs/apk/online/release/app-online-release.apk
# Online app with your server pre-filled:
./gradlew assembleOnlineRelease -PonlineServer=https://money.example.com
```

Keep the `.jks` file and its passwords backed up: Android only installs updates signed with the same key.
A debug build and a release build have different keys, so switching between them means uninstalling
(which deletes the app's data; use *Settings ▸ Back up to a file* first).

Install on the phone: enable *Install unknown apps* for your file manager, copy the APK and open it,
or use `adb install -r MoneyManager-0.6.0-offline.apk` (or the `-online` one).

On first launch allow **SMS** and **Notifications**. To choose which SIM sends reminders, open
*Settings* and allow the phone permission there (it is only used to list your SIM cards). On Xiaomi/Oppo/Vivo/Realme phones also set
the app's battery usage to *No restrictions* so reminders run on time.

# Money Manager (Android)

A lightweight personal money manager for Bangladesh:

- Reads bKash, Nagad, Rocket and bank SMS from your SIM and records transactions automatically.
- Tracks money you lent to people and reminds them by SMS (from your SIM) when it is due.
- No internet permission: your data never leaves the phone.

See `CLAUDE.md` for project rules and `docs/ROADMAP.md` for progress and next steps.

## Build

Requirements: JDK 17+ and the Android SDK (platform 36 + build-tools). Create `local.properties`
with the SDK path (not committed), e.g. `sdk.dir=E\:\\Android\\sdk`. Gradle comes with the wrapper.

```sh
./gradlew test        # unit tests (SMS parser, reminder rules)
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

Install on the phone: enable *Install unknown apps* for your file manager, copy the APK and open it,
or use `adb install app/build/outputs/apk/debug/app-debug.apk`.

On first launch allow **SMS** and **Notifications**. On Xiaomi/Oppo/Vivo/Realme phones also set
the app's battery usage to *No restrictions* so reminders run on time.

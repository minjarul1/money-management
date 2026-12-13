# Contributing

Thanks for helping! A few rules keep the app small and people's money data safe.

## Never share real data

Do **not** paste real SMS, phone numbers, account numbers, balances or names into issues, commits or tests.
Replace them: numbers like `01711000000`, names like `Rahim`, made-up TrxIDs and amounts.

## Adding an SMS format

1. Add an anonymised sample to `docs/sms-formats.md`.
2. Add a test to `app/src/test/java/com/moneymanager/app/sms/SmsParserTest.kt`.
3. Change `sms/SmsParser.kt` (pure Kotlin, no Android imports) until `./gradlew test` passes.

## Code rules (short version, the full list is in CLAUDE.md)

- No third-party libraries and no AndroidX in the app; no npm dependencies in the server.
- All visible text goes in `res/values/strings.xml` with a Bangla copy in `res/values-bn/strings.xml`.
- Database changes: bump the version and add a migration; never drop user data.
- Offline mode must never make a network call: check `Account.isOnline(ctx)` first.
- Run `./gradlew test lintDebug` and `cd server && npm test` before opening a pull request.

# CricFy: where the work stands

**Not finished.** There is no APK yet.

## Done
- `server/`: accounts, friends, venues, matches, votes, bills, proofs, reminders, with tests.
- `android/`: build setup, fonts, icons, sounds.
- `store/icon-512.png`: the store picture (not looked at yet).

## Written, but never compiled or run
All under `android/app/src/main/kotlin/app/cricfy/`:
- `core/Rules.kt`: split, dates, input checks, UPI link
- `data/`: models, API client, saved data, repository
- `notify/`: notifications, backup alarms, background sync, IN/OUT buttons
- `App.kt`, `ui/Theme.kt`, `ui/Icons.kt`, `ui/Feel.kt`, `ui/Kit.kt`

## Next, in this order
1. `AndroidManifest.xml` (still a stub), `res/values/strings.xml`, `MainActivity`, `payPicture()` (QR picture).
2. The field view, the big animations, navigation.
3. Screens: start and sign-up, matches, plan, venues, friends, bill, review, pay, money, activity, profile and settings.
4. First compile, then unit tests with the split examples shared from the server (`WRITE_VECTORS`).
5. Test against the local server; check every screen in light and dark, 320 dp, 200% text, offline.
6. Signing key (outside this repository), release APK, set-up guide, test report.

## Choices to remember
- The app asks for the server address on first start unless `CRICFY_SERVER_URL` is set at build time.
- The public Firebase settings come from the server's `/v1/health`. Without Firebase the phone checks for news every 15 minutes.
- Planned host: Supabase (Mumbai). The owner creates the Supabase and Firebase accounts.

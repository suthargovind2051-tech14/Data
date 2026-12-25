# CricFy

Plan a box cricket match, see who's in, split the cost, and get paid by UPI.

| Folder | What it is |
|---|---|
| `android/` | The app: Kotlin, Jetpack Compose, Room, WorkManager, Firebase Cloud Messaging |
| `server/` | The server: TypeScript, Hono, PostgreSQL. Runs on Supabase or any Node.js host |
| `store/` | The 512 px picture |
| `SETUP.md` | How to put it online |
| `TESTED.md` | What was tested, what wasn't, and the choices made |

## Work on it

**Server** (needs Node.js 22 and PostgreSQL)
```
cd server && npm install
DATABASE_URL=postgres://… APP_SECRET=dev JOB_SECRET=dev npm run dev     # http://localhost:8787/v1/health
npm test
```

**App** (needs JDK 21 and the Android SDK, platform 37.2)
```
cd android
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest          # the rules; the screen tests are skipped without a server
```

**The screen tests** use the app against a real test server with test people:
```
cd server && TEST_CLOCK=1 PORT=8787 DATABASE_URL=… APP_SECRET=t JOB_SECRET=t npm run dev
node android/tools/seed.mjs http://localhost:8787 > /tmp/demo_8787.json
CRICFY_TEST_SERVER=http://localhost CRICFY_TEST_DATA=/tmp/demo CRICFY_SHOTS=/tmp/shots ./gradlew :app:testDebugUnitTest
```
`HostTest` and `PlayerTest` change things, so they use servers of their own on ports 8791 and 8792.

**A release APK**
```
export CRICFY_KEYSTORE=/safe/place/cricfy-release.jks CRICFY_KEYSTORE_PASSWORD=…
export CRICFY_BUILD=2                      # one higher each time
export CRICFY_SERVER_URL=https://…         # optional: the app then doesn't ask for it
./gradlew :app:assembleRelease             # app/build/outputs/apk/release/
```
The key and its password never go in this repository. It is public.

GitHub runs the server tests, the rules, and the release build on Android 8 and Android 14 emulators for every change.

## Third-party parts

The font is Archivo, under the SIL Open Font Licence (`android/tools/Archivo-OFL.txt`). The sounds, icons and drawings were made for this app (`android/tools/make_assets.py`).

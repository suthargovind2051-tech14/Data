# Vidzee

An Android video app (phone, tablet, TV, rear seat screen, Android Auto) in Kotlin and Compose. Package `com.keval.vids`, formerly Play Pro and Unskip.

Read `HANDOFF.md` first. It holds what the app does, how to build, test and publish it, known issues, and how the owner likes to work.

- `core/` is the engine (plain Kotlin), `vids/` is the app.
- Build: `VIDS_BUILD=<n> ./gradlew :vids:assembleRelease`. The next build number is 110.
- Tests: `./gradlew -p core test` and `./gradlew :vids:testDebugUnitTest`.
- Never commit the signing key or its passwords. See "Signing key" in `HANDOFF.md`.
- Keep the current look. The owner turned down a redesign on 24 December 2026.
- Android Auto: the car's own screen shows video only while parked, and Android Auto decides that. Declare the app truthfully as a video app and add no way round the parked check.

Open on 24 December 2026: 1.0.109 has the parked view for the car's own screen. The owner has not yet said whether Android Auto lists it in their car.

This repository is public. Never commit keys, passwords, account names, email addresses or anything private about the owner. Work on the `govind-yt` branch: the other branches belong to other projects.

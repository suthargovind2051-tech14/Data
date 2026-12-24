# Vidzee

An Android video app (phone, tablet, TV, rear seat screen, Android Auto) in Kotlin and Compose. Package `com.keval.vids`, formerly Play Pro and Unskip.

Read `HANDOFF.md` first. It holds what the app does, how to build, test and publish it, known issues, and how the owner likes to work.

- `core/` is the engine (plain Kotlin), `vids/` is the app.
- Build: `VIDS_BUILD=<n> ./gradlew :vids:assembleRelease`. The next build number is 110.
- Tests: `./gradlew -p core test` and `./gradlew :vids:testDebugUnitTest`.
- Never commit the signing key or its passwords. See "Signing key" in `HANDOFF.md`.
- Keep the current look. The owner turned down a redesign on 24 December 2026.
- Android Auto: sound only. The owner decided this on 24 December 2026, after the parked view of 1.0.109. Google lets only partners show video there; add no way round that.

Open on 24 December 2026: a Video / Music switch in one app. Mockups come first; build after the owner says "build".

This repository is public. Never commit keys, passwords, account names, email addresses or anything private about the owner. Work on the `govind-yt` branch: the other branches belong to other projects.

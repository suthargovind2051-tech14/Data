# Vidzy

An Android video app (phone, tablet, TV, rear seat screen, Android Auto) in Kotlin and Compose. Package `com.keval.vids`, formerly Play Pro, Unskip and Vidzee.

Read `HANDOFF.md` first. It holds what the app does, how to build, test and publish it, known issues, and how the owner likes to work.

- `core/` is the engine (plain Kotlin), `vids/` is the app.
- Build: `VIDS_BUILD=<n> ./gradlew :vids:assembleRelease`. The next build number is 114.
- Tests: `./gradlew -p core test` and `./gradlew :vids:testDebugUnitTest`.
- Never commit the signing key or its passwords. See "Signing key" in `HANDOFF.md`.
- The look is "Aura", chosen by the owner on 24 December 2026, on touch screens and on TV (HANDOFF.md, 1.0.111 and 1.0.112). Touch lists end with `DockRoom()`; TV pages take their colours from `TvColors`.
- Android Auto: sound only. The owner decided this on 24 December 2026, after the parked view of 1.0.109. Google lets only partners show video there; add no way round that.

The Video / Music switch, the name Vidzy and the sound bars logo are in 1.0.110.

This repository is public. Never commit keys, passwords, account names, email addresses or anything private about the owner. Work on the `govind-yt` branch: the other branches belong to other projects.
- Songs and videos are told to YouTube as two channels (`data/MusicSide.kt`, HANDOFF.md 1.0.113). A song must never be reported or liked on the main channel; when in doubt, send nothing.

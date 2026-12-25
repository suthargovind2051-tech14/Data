# Duet

An Android video app (phone, tablet, TV, rear seat screen, Android Auto) in Kotlin and Compose. Package `com.keval.vids`, formerly Play Pro, Unskip, Vidzee and Vidzy.

Read `HANDOFF.md` first. It holds what the app does, how to build, test and publish it, known issues, and how the owner likes to work.

- `core/` is the engine (plain Kotlin), `vids/` is the app.
- Build: `VIDS_BUILD=<n> ./gradlew :vids:assembleRelease`. The next build number is 119. Send the owner proper versions only, never test builds. Every finished version also goes into the "Unskip updates" folder without asking again (the owner, 25 December 2026: "Always push so i can get in app update"): parts first, check the public download, then the four json files.
- Tests: `./gradlew -p core test` and `./gradlew :vids:testDebugUnitTest`.
- Never commit the signing key or its passwords. See "Signing key" in `HANDOFF.md`.
- Two apps in one (the owner, 25 December 2026; HANDOFF.md, 1.0.115): the Video side looks "Clean" and follows the newest YouTube app (HANDOFF.md, 1.0.116); the Music side is "Aura". Put pages in `SideTheme`. Each side has its own settings, searches and history. Touch lists end with `DockRoom()`; TV pages take their colours from `TvColors`.
- Android Auto shows the Music side (`CarSongs`).
- Android Auto: sound only. The owner decided this on 24 December 2026, after the parked view of 1.0.109. Google lets only partners show video there; add no way round that.

The name Duet, its logo and the six bars of the Music side (`ui/Docks.kt`) are in 1.0.117. Four logos to choose from are in 1.0.118 (`data/Logo.kt`); never rename the `.MainActivity` alias.

This repository is public. Never commit keys, passwords, account names, email addresses or anything private about the owner. Work on the `govind-yt` branch: the other branches belong to other projects.
- Songs and videos are told to YouTube as two channels (`data/MusicSide.kt`, HANDOFF.md 1.0.113). A song must never be reported or liked on the main channel; when in doubt, send nothing.

# Duet

An Android video app (phone, tablet, TV, rear seat screen, Android Auto) in Kotlin and Compose. Package `com.keval.vids`, formerly Play Pro, Unskip, Vidzee and Vidzy.

Read `HANDOFF.md` first. It holds what the app does, how to build, test and publish it, known issues, and how the owner likes to work.

- `core/` is the engine (plain Kotlin), `vids/` is the app, `wear/` the watch app.
- Build: `VIDS_BUILD=<n> ./gradlew :vids:assembleRelease`. The next build number is 134. Send the owner proper versions only, never test builds. Every finished version also goes into the "Unskip updates" folder without asking again (the owner, 25 December 2026: "Always push so i can get in app update"): parts first, check the public download, then the four json files. Then also the owner's Drive folder AppStore/Duet (the owner, 1 January 2027: "Yes upload it and do it after every version"): the phone APK as `Duet-<version>.apk` and the watch's as `Duet-Watch-<version>.apk`, in parts of 5,000,000 bytes (`.part1`, `.part2`), check the sizes, and only then move the older version's files in that folder to the trash. That folder is private; its sharing is the owner's to change. Its subfolder "Store page" has `listing.json` (versions, sizes, hashes, what's new), the icon and sample pictures: bring `listing.json` up to date with every version. The "Unskip updates" folder keeps its files. No keys, passwords or code in either.
- Tests: `./gradlew -p core test` and `./gradlew :vids:testDebugUnitTest`.
- Never commit the signing key or its passwords. See "Signing key" in `HANDOFF.md`.
- Two apps in one (the owner, 25 December 2026; HANDOFF.md, 1.0.115): the Video side looks "Clean" and follows the newest YouTube app (HANDOFF.md, 1.0.116); the Music side is "Aura". Put pages in `SideTheme`. Each side has its own settings, searches and history. Touch lists end with `DockRoom()`; TV pages take their colours from `TvColors`.
- Android Auto shows the Music side (`CarSongs`).
- Android Auto: sound only. The owner decided this on 24 December 2026, after the parked view of 1.0.109. Google lets only partners show video there; add no way round that.

The name Duet and the six bars of the Music side (`ui/Docks.kt`) are in 1.0.117. One final logo since 1.0.131 (the owner, 30 December 2026: no choice of logos in the app); never rename the `.MainActivity` alias or remove the three beside it (HANDOFF.md, 1.0.131).

This repository is public. Never commit keys, passwords, account names, email addresses or anything private about the owner. Work on the `govind-yt` branch: the other branches belong to other projects.
- Songs go to the owner's own account only as YouTube Music plays (`YtSite.MUSIC`), never as videos on YouTube (`data/MusicSide.kt`, HANDOFF.md 1.0.120; the owner agreed on 26 December 2026). The first song is a test; if it shows in the video history, nothing more is sent until the owner chooses. When in doubt, send nothing.

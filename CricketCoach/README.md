# Cricket Coach for Galaxy Watch 5 and Galaxy S25 FE

A batting and bowling coach for the watch and the phone. The watch reads its motion sensors during a net session, finds every shot and delivery, and tells you early, on time or late within a second. The phone shows what to work on, with the balls that prove it, and replays each ball in 3D.

## What's inside

| Folder | What it is |
|---|---|
| `core/` | The detection engine, in plain Java, with its test benches. |
| `wear/` | The watch app: live verdicts, on-watch corrections, *Teach my shots*, length tagging, offline queue. |
| `mobile/` | The phone app: Today, Balls, Progress and You, in dark and light. |
| `mobile/src/main/assets/replay/` | The 3D nets replay (three.js). The bat follows your measured swing (forearm angle and timing). Body, wrists and the ball's path are drawn to fit. Sources and licences are in `CREDITS.txt`. |

## Get the APKs without Android Studio (GitHub, free)

1. Create a free account at github.com, then make a new **private** repository.
2. On the repository page, choose **Add file › Upload files** and drag in everything inside this `CricketCoach` folder, including the hidden `.github` folder. Then commit.
3. Open the **Actions** tab. The *Build APKs* job starts by itself and takes about 5–10 minutes.
4. When it shows a green tick, open the run and download **CricketCoach-APKs**. It holds `mobile-debug.apk` (phone) and `wear-debug.apk` (watch).
5. Phone: open `mobile-debug.apk` on the S25 FE and allow *Install unknown apps* when asked.
6. Watch: Wear OS can't install an APK by tapping it. Turn on Wireless debugging on the watch (see step 3 below), then from a computer run `adb connect <watch-ip>:<port>` and `adb install wear-debug.apk`. Phone apps such as *Bugjaeger* or *Wear Installer 2* can do the same thing without a computer.

If the job shows a red cross, open it, copy the error and paste it into a chat to get a fix.

## Build and install

You need **Android Studio Ladybug (2024.2) or newer**, which includes JDK 17.

1. Open the `CricketCoach` folder in Android Studio and let Gradle sync. It downloads Gradle 8.9 and the Android libraries.
2. **Phone:** turn on Developer options and USB debugging on the S25 FE, plug it in, choose the `mobile` run configuration and press Run.
3. **Watch:** on the Watch 5, go to Settings › About watch › Software and tap *Software version* 5 times. Then in Developer options turn on *ADB debugging* and *Wireless debugging*. In Android Studio use **Pair devices using Wi-Fi**, choose the `wear` run configuration and press Run.
4. Both apps share the application ID `com.cricketcoach`. Install both from the same machine so they're signed with the same debug key; the watch and phone only talk to each other when the keys match.
5. On the watch, allow **Sensors** (for heart rate), **Notifications**, and **Location** (only for running speed) when asked.

## First ten minutes

1. Both apps ask which wrist the watch is on, how you bat and which arm you bowl with. Change it on one and the other follows.
2. On the watch, tap the three dots, then **Teach my shots**: five of each shot. This is the biggest thing you can do for accuracy.
3. Stand still in your stance until the watch says **Set**, then play.
4. When the watch isn't sure of a shot it asks. Answer on the watch, or later on the phone under **Today**. Each answer teaches it.
5. After a session, open **You** on the phone and share your recordings with whoever tunes the detection.

## What the watch tells you

- One tap: on time. Two quick taps: early. One long buzz: late. Three taps: missed.
- **Batting** works best with the watch on your top hand.
- **Bowling** on your bowling arm gives an estimated pace. On your front arm it gives balls, run-up and rhythm, and no pace.

## If the 3D replay shows a message instead of the nets

- *"WebGL switched off"*: update **Android System WebView** and **Chrome** from the Play Store, then reopen the app.
- Anything else: the message says what failed. With the phone connected to Android Studio, Logcat shows the details under the tag `Replay3D`.

## How far to trust each number

| Number | What it is |
|---|---|
| Balls | Bat-on-ball contact, or a full swing from a still stance. Two balls are at least 2.5 s apart. |
| Early, on time, late | Time between your wrist's peak speed and the jolt of the ball. Within 15 ms counts as on time. Not given when the sensor ran under 80 readings a second or skipped readings around impact. |
| Shot type | From the angle of the swing, compared with your own taught shots. Close calls are asked, and stay out of the shot stats until answered. |
| Bat speed | Estimate: wrist speed times the lever to the bat's sweet spot. |
| Pace | Estimate: arm speed times a factor, matched to a speed gun if you enter a reading. |
| Usual arm speed | Each ball against the middle of your earlier balls, from the fifth ball on. |
| Length | What you tap. |

The coach only speaks when the balls show it: at least five balls of a shot, an average clearly outside what luck gives, and most balls agreeing. Progress is called up or down only when the change is bigger than chance.

## New in 7.2

- **Every ball in one list.** *Balls* now opens with the whole session, newest first: shot, timing and bat speed, with the run you took right under its ball; for bowling the length, arm speed against your usual and run-up steps. Show all, only batting, only bowling or only running, and filter shots by timing. Tap a ball for its 3D replay, video and details; back returns to the same place in the list.
- Bowled balls are numbered in overs everywhere: 2.1 is the first ball of the third over.
- Phone only. The watch app stays at 7.1.

## New in 7.1

- **Two looks: Dark and Light.** Black, white and greys instead of the old green, on the phone, the watch, the 3D view and the share card. Choose under **You › Look**; the watch follows, also on a screen that is already open.
- **Timing colours:** early is blue, on time is gold, late is red. Checked to stay apart for colour-blind eyes, and always written as a word too.

## New in 7.0

- **Your real swing in 3D.** Every shot carries the path of your wrist, 50 readings a second. Balls from earlier versions use their raw recording, if it was kept. *Next to your best* and *Next to your worst* swing a second bat along, with the differences in numbers.
- **Running.** The watch counts strides and turns after a shot: runs, distance, top and average speed. Speed comes from GPS when there is a signal; otherwise from steps and height, and then it is marked as an estimate. Switch GPS off under *You*.
- **Ball video, off by default.** *You > Film every ball*. The phone films all the time but only keeps the last seconds in memory; about three seconds around each ball are saved, usually 2 to 3 MB. Clips stay under the limit you choose (250 MB to 2 GB), the oldest go first, and anything not marked *Keep* is deleted after 30 days. No sound is recorded. While it's off, the camera is never opened.
- **Share card.** A picture of the session, as a post or a story.
- **Backup.** *You > Backup*: choose a password, then a place in Android's file picker, for example Google Drive. The file is encrypted on the phone (AES-256, PBKDF2) and saved again after changes. A forgotten password can't be recovered. Clips and raw recordings aren't included.

## App icon

Three icons: **On time** (the default), **Swing** and **Black and gold**. Switch in **You › App icon**; the watch follows.

## Updates

The app looks for a new version when it's opened (at most every 6 hours) and in **You › Updates**. It reads one small public file, `apk/update.json` in the GitHub repository, and downloads the app it names. The file's size and SHA-256 must match, and Android only accepts an app signed with the same key. Nothing about the player is sent. The code is in `core/.../Updates.java` and `shared/`, the same for phone and watch.

The phone also updates the watch (from watch 6.4). It offers the version (`/cc/offer`), the watch answers `SEND`, and the phone sends the file over the Wearable link (`/cc/app/<code>/<from>`), carrying on from where a dropped link left off. The watch checks and installs it, reporting each step on `/cc/upd`. Android asks for one OK on the watch the first time.

To publish: raise both `versionCode`s, build, put both APKs in `apk/`, commit, run `python3 apk/make_update.py "What's new|Second line"`, commit and push `update.json`. **Always build with the same signing key**, or nobody can update.

## Tests

`./gradlew :core:bench :mobile:testDebugUnitTest :wear:testDebugUnitTest`

- **Core:** 918 checks on simulated swings and deliveries: shots, misses, leaves and fidgets that must not count, both hands and wrists, 100 to 200 readings a second, timing error, shot certainty, tiredness, the swing path and running.
- **Phone and watch:** the real screens, database and messages on simulated devices, including damaged and repeated messages, and checks that the coach doesn't invent habits from random balls.
- **On a real Android** (device or emulator): `tools/on-device.sh` films, cuts, plays and shares clips, and checks the key store and the 3D page.

## Honest limits

- **Simulated, not field-tested.** Every accuracy figure comes from simulated swings. Real ones will differ, which is why the app records raw readings: they are what the thresholds in `SwingAnalyzer` and `DeliveryAnalyzer` should be tuned on next.
- **The watch can't see the ball.** It can't know where the ball went, or how many runs it was worth. *Ran 2* means you ran two lengths, not what the umpire gave.
- **Running without GPS is a rough estimate** (steps times a typical stride). With GPS the watch learns your stride and gets closer.
- **Video marks can be off by about a tenth of a second**, because the watch and phone clocks are matched over Bluetooth.

## Architecture

```
Watch: Sensors (gyro + accel, fastest rate) → CricketEngine (core) → haptics + live verdict
                                        └→ PhoneLink (Data Layer, offline queue) ──┐
Phone: WatchListener → Room database → Analytics → Compose screens + 3D WebView ◄─┘
       Settings (DataStore) ──► pushed to watch: handedness, height, calibration, recording
```

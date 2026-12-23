# Cricket Coach for Galaxy Watch 5 and Galaxy S25 FE

A batting and bowling coach for the watch and the phone. The watch reads its motion sensors during a net session, finds every shot and delivery, and tells you early, on time or late within a second. The phone shows what to work on, with the balls that prove it, and replays each ball in 3D.

## What's inside

| Folder | What it is |
|---|---|
| `core/` | The detection engine, in plain Java, with its test benches. |
| `wear/` | The watch app: live verdicts, on-watch corrections, *Teach my shots*, length tagging, offline queue. |
| `mobile/` | The phone app: Today, Balls, Progress and You, in dark and light. |
| `mobile/src/main/assets/replay/` | The 3D nets replay (three.js). It uses your shot type, hand, verdict and measured swing curve. The body movement and the ball's path are drawn for illustration. Sources and licences are in `CREDITS.txt`. |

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
5. On the watch, allow **Sensors** (for heart rate) and **Notifications** when asked.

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

## App icon

Three icons: **On time** (the default), **Swing** and **Black and gold**. Switch in **You › App icon**; the watch follows.

## Updates

The app looks for a new version when it's opened (at most every 6 hours) and in **You › Updates**. It reads one small public file, `apk/update.json` in the GitHub repository, and downloads the app it names. The file's size and SHA-256 must match, and Android only accepts an app signed with the same key. Nothing about the player is sent. The code is in `core/.../Updates.java` and `shared/`, the same for phone and watch.

The phone also updates the watch (from watch 6.4). It offers the version (`/cc/offer`), the watch answers `SEND`, and the phone sends the file over the Wearable link (`/cc/app/<code>/<from>`), carrying on from where a dropped link left off. The watch checks and installs it, reporting each step on `/cc/upd`. Android asks for one OK on the watch the first time.

To publish: raise both `versionCode`s, build, put both APKs in `apk/`, commit, run `python3 apk/make_update.py "What's new|Second line"`, commit and push `update.json`. **Always build with the same signing key**, or nobody can update.

## Tests

`./gradlew :core:bench :mobile:testDebugUnitTest :wear:testDebugUnitTest`

- **Core:** 476 checks on simulated swings and deliveries: shots, misses, leaves and fidgets that must not count, both hands and wrists, 100 to 200 readings a second, timing error, shot certainty and tiredness.
- **Phone and watch:** the real screens, database and messages on simulated devices, including damaged and repeated messages, and checks that the coach doesn't invent habits from random balls.

## Honest limits

- **Simulated, not field-tested.** Every accuracy figure comes from simulated swings. Real ones will differ, which is why the app records raw readings: they are what the thresholds in `SwingAnalyzer` and `DeliveryAnalyzer` should be tuned on next.
- **The watch can't see the ball.** It can't know where the ball went, or how many runs it was worth, so the app doesn't say.

## Architecture

```
Watch: Sensors (gyro + accel, fastest rate) → CricketEngine (core) → haptics + live verdict
                                        └→ PhoneLink (Data Layer, offline queue) ──┐
Phone: WatchListener → Room database → Analytics → Compose screens + 3D WebView ◄─┘
       Settings (DataStore) ──► pushed to watch: handedness, height, calibration, recording
```

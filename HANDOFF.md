# Duet (was Vidzy, Vidzee, Unskip, and Play Pro before): handoff

Read this first in the new chat. It says what the app is, how to build it, where things are, and what is known to be unfinished.
Prepared 25 December 2026, for version 1.0.119.

## 1. What to attach to the new chat

1. `Vidzee-1.0.109-source.zip` (the full project, with this file inside)
2. This file, `HANDOFF.md`

First message you can paste:

> This is my Android app Duet. Unzip the source, read HANDOFF.md first, set up the Android SDK, and confirm you can build it before changing anything. Then wait for my instructions.

**Keep the zip private.** It holds the app's signing key and its password (section 5).

## 2. What the app is

Duet plays YouTube videos without ads, on phones, tablets, rear seat screens that run Android, and Android TV / Google TV. In Android Auto it plays sound, with search and voice; no video on the car's own screen (see section 7). One APK covers all of them; it picks the layout by itself.

| | |
|---|---|
| App name | Duet, set once in `gradle.properties` (`appName`). It was Vidzy from 1.0.110 to 1.0.116, Vidzee in 1.0.108 and 1.0.109, Unskip from 1.0.101 to 1.0.107 and Play Pro up to 1.0.100; the code calls it "Vids" and the folder is still PlayPro |
| Package | `com.keval.vids` (do not change it, or updates stop installing over the old app) |
| This version | 1.0.132, versionCode 132 |
| Android | 8.0 and up (minSdk 26, targetSdk 35) |
| Built with | Kotlin 2.2.0, Jetpack Compose, Media3/ExoPlayer 1.5.1, NewPipeExtractor v0.26.5, Coil 3 |
| Server | None. No API key. Everything is stored on the device. New versions are read from a public Google Drive folder (section 4a) |

It started inside the Vibe Music project and shares that project's `core` engine. This zip is standalone and no longer needs Vibe Music.

## 3. What it does today

**The owner's list (nothing here is built yet, 26 December 2026)**

**Confirmed:** nothing left; all of it is in 1.0.124.

**Checked 26 December 2026, what of YouTube and YouTube Music could be added :** answers from YouTube, signed out: the most replayed graph (`next`, MARKER_TYPE_HEATMAP, 100 points), live chat (`live_chat/get_live_chat`), a channel's posts (backstagePostRenderer), Music's podcasts (FEmusic_non_music_audio) and taste page (FEmusic_tastebuilder) all come. `get_transcript` answered 400 (captions can serve instead); FEmusic_immersive for Samples 400. Not tried, as they need an account: Not interested, the bell, liking comments, renaming and ordering playlists. Left out: downloads (YouTube's terms), casting to YouTube's receiver, AI features, humming, 1080p Premium and 256 kbps without Premium.
**Search again, same day, signed out, India:** "cigarette" has Mr. Doss & Farhan Khan's video in the card and the song next; "tum hi ho" has an "Episode" in the card and the song after three uploads; "kal ho na ho" has the album in the card and `didYouMeanRenderer`. So the website's answer does differ from the phone app's card, and the owner's Duet got yet another one (signed in).

**Others**
1. **For later, on the owner's word ("Video put for later not now"):** the Video side's new design "Good evening": square pictures from edge to edge, no gaps, no rounded corners; Continue watching with red lines, big videos, Shorts, topics as words with a red line, a flat bar along the bottom. Picture: `docs/design/video-evening-edge.jpg`. No yes to the last preview yet.
2. **Offered, not chosen:** the features that need a test with the account or real playback (Not interested, liking comments, chat writing, playlist editing, dubbed sound, translated captions, 360, the bell, skipping silence).

**Confirmed list: chosen by the owner, not built yet. Build it only when they say so.**
1. **Watch: the volume from the edge has to go smoothly** (1 January 2027, after trying watch 1.0.4 on their wrist: "does not work smoothly, its bit hard"). Likely causes in 1.0.4: the strip is narrow (outer 28 dp), the finger must pass the touch slop and go round before anything happens (`Turn.goes`), the volume only moves in whole steps of 14 degrees, and the ring on the screen jumps with it. To do: a wider strip, a start that's sooner and more forgiving, a ring that follows the finger continuously while the volume follows in its steps, and a finger that may drift inwards once it has begun. Swiping right must still go back.
2. **Lyrics: Hindi first, and a switch between Hindi and English letters** (1 January 2027; the owner sees some songs' words in Urdu and Punjabi letters, and mostly wants Hindi and English). `LyricsApi.fetch` takes the first good match whatever its letters; LRCLIB mostly has several (up to 20 for the three songs looked at). To do: look at all matches that fit the song's name, singer and length, and prefer Hindi letters, then English, then the rest, timed ones before untimed. Keep the others for the switch. `core/Transliterate.kt` already turns Punjabi (Gurmukhi) into Hindi letters and any Indian script into English ones, and isn't used by the app yet. Urdu letters leave vowels out, so turning them into Hindi would often be wrong: there another version is looked for, and the original shown when there's none. The choice is kept. On the phone, the full screen words, shared words, TV and the watch alike.
   Also then: the `User-Agent` in `core/Lyrics.kt` names a repository of the owner's; make it a plain "Duet".
3. **Sharing lyrics doesn't work** (1 January 2027, the owner's phone). Likely cause, found by reading: `WordsPicture.make` (`ui/MusicExtras.kt`) asks Coil for the cover without `allowHardware(false)` and draws it on an ordinary canvas. A real phone gives a hardware bitmap, Android throws, `runCatching` hides it, `picture` stays null and "Share picture" does nothing. Robolectric has no hardware bitmaps, so `NewThingsTest` passes. To do: ask for an ordinary bitmap, go on without a cover when it can't be had, say so when a picture can't be made, and offer sharing the lines as text too. Also check the sheet when it's opened from Lyrics and from the full screen words, and choosing lines.
4. **The Radio button does nothing** (1 January 2027). Cause: it calls `nav.openSong(v, radio = true)` without a list, and `UpNext.open` then keeps the list that's playing when the song is in it. With more than five songs left `growMix` stops at once, and as the song already plays nothing changes. "Start radio" in a song's menu does the same for a song in the list, and the TV's button too. `VidsPlayer.openRadio`, used by the car and the watch, makes a new list and plays on, which is right. To do: use that way everywhere, keep the song playing where it is, say "Similar songs are next", and a clearer name (Similar songs or Start mix; not chosen yet). YouTube Music answers with 50 songs, looked at on 1 January 2027.

**1.0.132 and watch 1.0.4 (1 January 2027)**
- **The song page: poster and ring** (`Poster`, `RingKeys` in `ui/Song.kt`; `ringTo`, `songRing` in `ui/DockSeek.kt`). Chosen by the owner out of six designs, then three ways to mix two of them: the cover from edge to edge melting into the ground, and the song's place as a ring round pause. The ambient ground is as it was. The ring is pulled round right away, or from the button after a long press; one whole turn is the whole song. Music settings, "Song page", has the old cover and wave (`songLook`). Screens on their side, tablets and nearly square ones keep the old page.
- **Record widget, 4x2** (`widget/RecordWidget.kt`, drawing in `docs/designs/widget-4x2.html`): the ground and the record are one drawn picture, words and buttons are views on it. The line moves every 5 seconds while it plays and the screen is on. Small ones leave out Previous, low ones the line. The 4x1 widget stays; they share its cover and `shownNow`.
- **Watch, any place in a song or video:** on the song page a finger goes round the ring, one whole turn is the whole song; under a video the line is pulled or tapped. Nothing moves until the finger lifts (`Touch.kt`, `Deck.seekTo`).
- **Watch, volume from the edge:** a finger that goes round the outer 28 dp of the player is the volume, clockwise louder. It's only taken once it clearly goes round, so taps and the swipe back from the left stay as they were. Not in lists, and not while the TV plays.
- **Watch, each side its own last one:** `Store.film` beside `Store.last`. The Video page shows the last video after a song, the Music page the last song after a video (`Deck.goOnWith`).
- The watch's code is merged into this branch from `claude/duet-watch-app` (watch 1.0.3) and is ahead of it now.
- Not tried on a real watch or home screen.

**1.0.131: one final logo (30 December 2026)**
- The owner looked at MoneyWise's and Vibe Music's logos, asked for one that says as much, and chose "Sunset": a D whose back is a music note and whose belly is half a record with play in its label, gold edged, on a violet to orange ground. **It's the only logo, with nothing to choose in the app** (`data/Logo.kt` and its setting are gone). The watch app has it too, from 1.0.2.
- The three entries of the older logos (`.LogoLayers`, `.LogoTwins`, `.LogoDawn`) **stay in the manifest** with the new logo: whoever had chosen one has only that entry on, and would lose the icon without it.
- `tools/logo/duet`: `render.py sunset` and `render.py sunset_cut` (Blender's `bpy` 5.x), then `icons.py <folder>` makes every picture for phone and watch, and the one-colour icons.

**1.0.130: a video in three requests, and YouTube's own player as the backup (29 December 2026)**
- YouTube refused the owner's connection again on 1.0.128, on Wi-Fi too. The owner asked why Vibe Music isn't refused: both ask in the same way (seven requests each), Duet far more often. The owner then agreed to the four changes here.
- **`VideoCatalog.watch` takes three requests**: visitor id and the VisionOS player (`Links.read`), and the page (`Extras.about`, one request shared with the replayed graph). `longWay`, the extractor's seven, is only for what that can't open, and never after a refusal. By 29 December the Android reel answer, asked first until then, had no links in it any more, so every preview cost four.
- `related` asks only for the page: signed-out Home and the watch app used the whole of `watch` for that. The TV's Shorts now go through `Details` as well, so they rest too.
- **Less ahead of time:** the next video when 45 seconds are left (`AHEAD_MS`), the next Short halfway through this one. Previews are off until switched on.
- **Refused:** `ui/Official.kt` shows YouTube's embedded player (`youtube-nocookie.com`, no sign-in) in the picture's place, with "Open in YouTube" under it; a song has it as a button. It needs the `Referer` with the app's package, or YouTube shows an error. Lay nothing over it, take nothing out of it, and never play it in the background. What's watched there isn't in Duet's history.
- Tried against the real YouTube from a server it refuses now and then: three requests with every size, sound, captions, likes and suggestions; and the embedded player played there. Not tried on a real phone.
- **Press and hold the song on Music's bar to go to another place in it** (`ui/DockSeek.kt`, `DockPull`; the owner chose the ring dial out of three and asked for something fitting on the other bars). Cover in the middle, and the round cover of One line: the cover grows into a dial, one whole turn is the whole song. Everywhere else you hold and slide: the island fills, the glass line swells, the wave rises, the quiet edge's line lifts. It seeks when you let go. Taps and swipes are as before: the hold listens first (`PointerEventPass.Initial`) and only takes over after the system's long press.

**1.0.129: the phone's side of the watch app (29 December 2026)**
- Built from `claude/duet-watch-app` at `b9f71cf`, merged into this branch for 1.0.130. The watch app is 1.0.1 (`WEAR_BUILD=1`), handed over as a file, not in the updates folder.
- Tests on that commit: core, `wear` 22, `vids` 262, all with stand-ins. Not tried on a real watch.

**1.0.128: far fewer requests to YouTube (27 December 2026)**
- The owner's screenshot: "Sign in to confirm you're not a bot". YouTube had refused videos to their connection. Previews since 1.0.125 sent about 15 requests for every stop in the list (links for four videos, and the whole of `watch` for the one playing).
- Now: nothing while scrolling or within 0.3 s of stopping, then two requests, and two more for the next one once the preview is being looked at. At most 30 of these look-ups in half an hour (`Details.links`). `watch` runs only for videos somebody opens, and for the one that plays next.
- **When YouTube refuses** (`RefusedException`): for an hour nothing is fetched that nobody tapped (`Details.resting`), lists don't run on to the next video, and the message says what it is. Don't try to get round the check; fewer requests is the answer. Whether playing with the owner's sign-in would help isn't known, and it could put their account at risk: only with their yes.

**1.0.127: Music's search is the phone app's own (26 December 2026)**
- The owner's screenshots: "tum hi ho" had a cover on top, "kal ho na ho" a song with 237 plays. 1.0.123 built on the account's answer from the website, and took the song spelt exactly as typed.
- `MusicCatalog.searchPhone` asks as YouTube Music's Android app (`ANDROID_MUSIC`, no account); `MusicParse.phone` reads its answer (`musicTopResultCardShelfModel`, `musicListItemWrapperModel`). That's the list. When a video, episode or album stands in its card, `found` puts the song there: of those with that name (typed or as "Did you mean" has it) the one by the same singer, else the most played. Plays come from the website's answer and from Songs. If the phone's answer fails, the website's is used by the same rules. The account's search still runs beside it, for its history.
- The app on the owner's phone is signed in, so lines further down may still stand in another order there.

**1.0.126: the page's colours melt into each other (26 December 2026)**
- The owner's recording of Music's Home: half a second after each swipe the whole backdrop jumped in one frame. The new light was laid over the old one at two thirds, so the old still showed through, and was then taken away at once.
- `Melt` in `ui/Aura.kt` now mixes the colours themselves (576 points), from whatever is on the screen, so it can also be interrupted. On Music's Home the light goes along with the cards under the finger (`HeroLight`, `Nav.heroLight`). Bars keep their colour until the next one is known (`rememberSteadyTint`). `MeltTest` looks at every frame.

**1.0.125: previews at once, captions that work, sharp pictures (26 December 2026)**
- The owner's recording: the first preview after about 5 seconds, the next three never. Two causes: the seven requests of `VideoCatalog.watch` began only after stopping, and **captions stopped playback everywhere** (Media3 1.5 refuses a raw VTT file: "Legacy decoding is disabled"); the videos that never started had captions.
- **Quick links** (`VideoCatalog.links`, `Links.read`, `Details.links`): two requests, asked for while a video is in sight and for the next three; the long way when that fails. A second small player (`SilentStage.spare`) holds the next preview ready. Previews open only the picture's file; the sound's when it's switched on. A preview that doesn't show is tried once the long way.
- **Captions**: fetched first and handed to the player whole (`setCaption`, `SubtitleExtractor`), so refused ones leave the video alone and say so. Previews draw theirs themselves (`saidAt`). Tested with the real player against a local server (`RoadTest.captionsNeverStopTheVideo`).
- **Sharp pictures** (`SharpPictures`, `Covers.sharp`): anything shown wider than 480 pixels loads YouTube's 1280 by 720 WebP instead of the 720 or 480 one the lists name; old videos without one keep theirs.

**1.0.124: Video Play Preview, as on YouTube's Home (26 December 2026)**
- `ui/Silent.kt`: on Home and Subs the uppermost video wholly in sight plays by itself 0.7 s after the list stands still, and plays on while it's in sight. Speaker and CC buttons, captions in the spoken language while it's silent, the time left, a red line to drag (`PreviewOver`). Sound loads only once it's switched on. A tap opens the video at the same second (`SilentStage.placeOf` in `Nav.openVideo`). Nothing counts as watched.
- Settings: "Video Play Preview" (`preview`, on at first; off stays off from 1.0.123) and "Only on Wi-Fi" (`previewWifi`, off at first). Not in battery saver, in the car, while a TV is connected, or while something else plays; something paused in the small player doesn't stop it. Without sound it ends after three minutes.
- Not testable here: the moving picture itself on a real phone.

**1.0.123: everything on the list in one version ("Put all points in 1 build 123", 26 December 2026)**
- **Private mode is only for videos.** `Library.quiet` holds back videos and video searches, never songs; Music's record, searches, months and widget don't look at it. `privateButton` (off at first) shows the ghost (`GhostButton`) in `VideoHeader`; the sign at the bottom shows only where the ghost doesn't. Under 396 dp the buttons are smaller, under 356 dp the mark goes.
- **Search on the Music side** (`MusicParse.found(mine, query, meant, plain, songs)`, `Songs.search`): signed in, everybody's answer is asked for beside the account's; if the card isn't the song that was typed, the list under Songs decides. "Episode" rows are kept, songs beside a singer have their name, the card has length and plays, "Did you mean" can be tapped. Checked against YouTube Music with the owner's three searches: the right song is on top each time.
- **Live** (`TallLive`, `ChatCard`, `rememberChat`, `Extras.chatPage`): upright streams fill the screen without turning the phone; the chat runs over them, or under a wide one. Reading only. The chat's starting token is the plain one in `continuations`; those in its menu are refused (400). `VidsPlayer.shape` is the picture's shape; upright videos get a taller box, and full screen stays upright (`Host.setFullscreen(on, upright)`).
- **Video:** hold for 2x (`hurry`), lock screen (`LockCover`), sleep timer (`sleepIn`, both sides and TV), silent play in lists (`Silent.kt`; Wi-Fi only at first, one small player, no sound loaded, nothing counted as watched), stable volume (`videoEven`), ambient mode (`Ambient`, from the small preview pictures, dark pages only), time watched and breaks (`Clock`, `TimeScreen`), most replayed (`HeatHill` while dragging) and "Jump ahead" after skipping forward (`Replayed.next`), posts (`PostCard`, a tab on channels), transcript (from captions, in the description).
- **Music:** lyrics on the whole screen and as a picture (`BigWords`, `WordsPicture`), drive mode (`DriveMode`), songs on the device (`LocalSongs`, ids start with "local:", never asked for or told anywhere), your year (`Month.year`), podcasts (`PodcastsScreen`).
- Not on TV: live chat, transcript, posts, silent play, lyrics as a picture, drive mode, songs on the device.
- Not testable here: real streams and their shape, silent play and 2x on a real phone, the sound of stable volume, real music files.

**1.0.122: songs that fade together, an equaliser, your month, and Play on TV (26 December 2026)**
- **Mix songs together** (`player/Mixer.kt`, off at first; 4, 8 or 12 seconds): the end of a song is handed to a second player with the same audio session, the main one opens the next song and comes up under it. With a slow connection the old song goes on meanwhile. Not for videos, repeat, other speeds, or songs of one album (same cover, one list). Tested with simulated players against the clock (`MixerTest`), as this machine's sound runs faster than time.
- **Equaliser** (`Tuner.kt`, `SoundShape`, `ui/SoundAndMonth.kt`): Android's own effects on songs only; ready-made sounds, five sliders, more bass, "Songs equally loud" (a compressor, Android 9 and up; YouTube's own loudness number isn't available). Some phones have no equaliser: the page says so.
- **Your month in music** (`Months.kt`, `months.json`): counts from half a minute of a song on, on the device only, from this version on. Not in private mode.
- **Play on TV** (`core/.../tv/Link.kt`, `tv/Tvs.kt`, `ui/PlayOnTv.kt`): Duet on a TV, open on the screen, announces itself on the Wi-Fi (`_duettv._tcp`). The TV button in both players lists it. The first time the TV shows six digits; both sides prove digit by digit that they know them, over keys made for that line, so nobody in between can listen in, and five wrong codes in ten minutes are the end of it. After that the kept key is enough and everything is encrypted. The TV only takes videos by id, with pictures from YouTube, and plays them with its own sign-in. While connected, whatever is picked on the phone plays there; not in the car. No Chromecast.
- Not testable here: real sound of the fade and the equaliser, and finding a TV on a real Wi-Fi (some routers keep devices apart).

**1.0.121: search and play as YouTube Music does, and five more (26 December 2026)**
- **Search on the Music side is YouTube Music's** ("I want same as youtube music i shared screenshot the search and play all should be like youtube music"): its order, a card for the best match with Play and Save, "More from YouTube" in it with Remix, Live and Cover, wide pictures for videos, "Song" or "Video" before the singers. `MusicItem.Song` knows what it is (`Made`), where it stands (`Place`) and its label. YouTube Music often puts the music video on top on the web where its app has the song: `MusicParse.found` lets the song take the card. Checked against the real YouTube Music (signed out) with six searches.
- **By voice, also in Android Auto, the real song plays** (`CarSongs.best`): the card's song, else the first of YouTube Music's songs that fits the words, else the official video's sound. Somebody's upload only when asked for ("slowed", "live", "cover") or when there's nothing else.
- **No channel for songs any more** ("Remove that channel dependancy or option"): the setting, `MusicChannelActivity`, `MusicTo` and `LIKED_MAIN` are gone. The old channel's likes come over once by themselves (`MusicSide.bringLikes`), then it's forgotten. If a song ever turns up in the video history, sending stops and a row in the settings asks.
- **Skip sponsor parts** (`Sponsors.kt`, on by default, videos only): SponsorBlock's list, asked with the first four signs of the id's hash. Yellow on the red line, "Sponsor part skipped" with Undo; on TV left goes back. Going into a part yourself plays it.
- **Previews while seeking** (`Glances`, `ui/Glance.kt`): YouTube's own sheets of small pictures; on TV above the red line while you skip.
- **Private mode** (both settings): nothing goes into the lists here (`Library.quiet`) or to YouTube (`YtAccount.quiet`), searches are asked as nobody. What was waiting from before still goes. A sign stays on the pages while it's on.
- **Home screen widget** (`widget/PlayerWidget.kt`): plain RemoteViews, follows the player while the app runs; with the app closed Play goes on with the last song.
- Not testable here: the widget on a real home screen, and whether the last song goes on from it on phones that hold back background starts.

**1.0.120: music on your own account, and sharp covers (26 December 2026)**
- **No channel any more.** The owner: "I dont want to add channel also i dont want it to affect my video history or feed and i want it to be completely in sync with yotube music", then confirmed the plan and said "Build". `MusicSide` has three places for songs (`MusicTo`): MAIN (the standard, also for everyone coming from 1.0.119 or older), CHANNEL and NOWHERE; "Where your songs go" in Music settings.
- **How it isn't a video:** up to 1.0.112 songs were told to YouTube as `WEB`, as videos. Now `YtSite.MUSIC` says `c=WEB_REMIX` with each play, signs the call, gives the player version (`signatureTimestamp`) as ytmusicapi does, and never falls back to the TV or mobile player. These may also be why songs didn't show in YouTube Music before.
- **The test song:** only one song goes until it's seen in YouTube Music's history. If it's in the video history as well, sending stops (`stopped`), and the settings offer "Send them anyway", a channel, or nowhere. YouTube may well keep one history for both: then this will happen, and the owner has to choose.
- **Coming from a channel:** what was waiting for it is dropped, its likes can be brought along ("Bring my likes from ..."), nothing is copied unasked.
- **Video side:** `SongsApart.offHome` also keeps singers' channels off Home ("Only videos on Home", on), and Liked videos leaves out songs (`likedVideos`), as YouTube has one list of likes.
- **Sharp covers:** YouTube Music's lists of what you played and liked give tiny covers. `Video.image` asks for at least 544 px (`Covers.kt`), and the player's big cover lays the largest one over it.
- The owner on 26 December 2026, after updating: "syncing works". Their screenshot at 16:28 says "To your YouTube Music, as from its own app": **the test song arrived in YouTube Music and wasn't in the video history**, so plays sent as `WEB_REMIX` stay apart from videos on a real account. "5 of the last 7 songs are in YouTube Music" at that time. The owner asked what the choice is still for: it's on the list to be taken out. Likes already go both ways with the main account (`MusicSide.liked`, `sync`); the owner wants that too.

**1.0.119: ten things from the owner's list (26 December 2026)**
- `data/News.kt`: with the app closed Android runs `NewsJob` about every 3 hours (it decides when; there's no server that could send word). One notification for each version, with its notes; a tap opens the update page (`EXTRA_OPEN_UPDATE`). With the app open it's looked for every hour and `UpdateSheet` tells. "Tell me about new versions" in both settings (`updateNews`, on). When Android blocks notifications the settings say so. TVs often don't show an app's notifications: there the message in the app does it.
- `VidsPlayer.follows()`: a video that ended counts down 5 seconds to a suggestion (`coming`, `playComing`, `dropComing`), with Play now and Cancel, on touch and TV. A song, a list you started, and anything out of sight or in a car goes straight on. When YouTube names nothing it's asked once more, then a message says so. "Autoplay next video" is near the top of the Video settings, on by default.
- The cover in the middle of the Music bar: a swipe to the right is the next song and to the left the one before, as the owner described it; before, a swipe back only started the song again.
- **The app closed by itself** when you tapped a mood on Music's Home ("Feel good", "Relax"), seen in the owner's recording of 26 December 2026; it could happen in every version with the big cards. A mood has no cards while it loads, and `getOffsetDistanceInPages` throws for a card that's gone. `Hero` now works out the distance itself; `MusicScreensTest.fromMoodToMood` crashed before and passes now.
- **Music opened as video** (the owner's second recording that day): a playlist on YouTube Music mixes songs and music videos, and a music video opened with its picture. Now what you pick on the Music side always opens as a song; Video on the player shows the picture, for that list. The setting is "Always open as a song" (`songsOnly`, stored as `musicStaysMusic`, on by default). Behind a cover only the sound is loaded, so a picture that won't load can't stop a song.
- **"Couldn't play this video" and standing still:** YouTube sometimes turns down links it has only just given (403). New ones were asked for twice, without a sign that anything went on, and then it gave up. `VidsPlayer.fresh()` now shows it's loading and tries three more times, after 0.7, 1.8 and 4 seconds. An answer that came late could also put the old video back over the one just picked; it can't any more. On a song's page the whole line "Tap to try again" can be tapped, not only its button.
- **Music history both ways** (the owner: "I want my duet music history and youtube music history to be in sync can do auto?"): `MusicSide.sync` also reads the music channel's history (200 songs) with each sync, when the app opens and every 3 minutes while it's open, and `Library.songsFromYouTube` puts it together with the songs played here. Cleared and removed songs stay away (`songsHidden`). Only the music channel's history, so YouTube Music's own app must be on that channel too. **Open:** the owner said songs from Duet don't show in YouTube Music, and was asked for a picture of "Your songs on YouTube Music"; whether YouTube counts plays sent this way on a real account isn't known.
- **Slim wings** (`Wings` in `ui/Docks.kt`, picture `docs/design/music-slim-wings.jpg`): with the cover in the middle the song's name lies left of it and the singer right, on two thin strips that grow out of the cover. Long names slide by three times.
- **The jump on the red line** (`JumpPill` in `ui/Watch.kt`), as in the newest YouTube app: "+10", "+20" and on, on a pill that slides along; the half circle over the picture is gone. On TV the red line comes up with it while the controls are hidden.
- **Sharing from a moment** (`ui/Share.kt`, `LinkTime` in core): Share on a video opens the app's own sheet with "Start at 3:31" and a switch (off at first, kept in `shareMoment`), a row of apps, Copy link and More. Links are `youtu.be/ID?t=211`. A link with a time opened with Duet starts there. YouTube's Remix is left out. Songs and Shorts still use Android's own sheet.
- Not testable here: when real phones let the job run, and real playback, which includes the switch between Song and Video loading its picture.

**1.0.118: four logos to choose from (25 December 2026).** The owner wanted logos 2 to 5 of the 3D set as options, and no white tile round the mark inside the app.
- `data/Logo.kt`: Two as one, Layers, Glass twins, Dawn; the setting is `logo`, in both sides' settings and on TV. Each logo is an `activity-alias` in the manifest and exactly one is on. The activity itself is now `AppActivity`; the first alias keeps the old name `.MainActivity`, so icons already on a home screen stay. Never rename it.
- The home screen's entry changes only once the app is left and nothing plays (or when it's swiped away), because Android may drop the task when its entry is switched off. Some launchers take the icon off the home screen then; the settings say so.
- `VidsMark` is the logo cut out, with its own shadow. `tools/logo/duet`: `render.py` draws each as `<name>`, `<name>_cut` and `<name>_mask` (two, layers, twins, dawn); `icons.py <folder>` makes every picture from them. The renders themselves aren't kept.
- Android's own app list and Android Auto always show Two as one: that picture is fixed in the app.
- Not testable here: how real launchers take the change.

**1.0.117: Duet, and six bars for Music (25 December 2026).** The owner chose the name Duet and the logo "Two as one" (black glass and champagne gold), and liked all six bars offered, so all are in the app.
- Name: `appName` in `gradle.properties`. Installed versions look for `Vidzy-`, `Vidzee-` and `Unskip-<version>.json`, so `tools/release.py` writes those beside `Duet-`; upload all four. `CarVoice` knows "Duet" and what recognisers make of it ("do it" only after "on" or before "par"), and the old names.
- Logo: `tools/logo/duet` (see 1.0.118). The one-colour and notification icons are vectors. The owner turned down flat drawings; only real 3D counted as premium.
- Bars: `ui/Docks.kt`, `DockLook` (Clear glass, Two islands, One line, Cover in the middle, Sound wave, Quiet edge). Chosen in Music settings, "Bar at the bottom", kept in `musicDock`; Two islands is the first. Clear glass blurs the page on Android 12 and up and is solid below that. The wave is drawn, not measured. All are solid enough that no words of the page come through, which the owner's screenshot showed.
- Not testable here: the blur's smoothness, the moving wave and the ring with real playback, on a real phone.

**Newest published:** 1.0.132, on 1 January 2027; the public download matches the APK. The owner wants every finished version put there from now on.

**Also published on 25 December 2026:** 1.0.115, with the owner's yes; its parts were downloaded from outside and match the APK. 1.0.113 and 1.0.114 were never published.

**Published on 25 December 2026:** 1.0.112, signed with the owner's key, is in "Unskip updates". The owner agreed to open that folder to anyone with the link. The public list and the download were checked from outside: the parts put together have the SHA-256 in the json. Open: the owner's phone said "App not installed" for the APK opened by hand; the file's package, version, certificate and alignment are right, cause not known yet.

**New in 1.0.116: YouTube's newest layout, no more standing still, a richer switch**
The owner (25 December 2026): "For video follow this latest UI of Youtube Official app", "sometimes it gets stuck as well fix that", and the switch between Video and Music should be "more premium and ultra rich".
1. **Layout of the Video side** (`ui/Bars.kt`, `VideoCard` in `ui/Parts.kt`, `YouScreen` in `ui/You.kt`): Home, Subs and YouTube's topics are words in a row in the head; the bar below has pictures only, and your own picture for You. Head and bar go away as you scroll down and come back as you scroll up (`Nav.bars`, drawing only; lists under the head start with `videoHeader` as padding). Cards have a panel with like, comments, save and more. Two Shorts side by side from edge to edge. You has the colour of your picture and Library as a list. Left out on purpose: ads, the create button, YouTube's name and mark. The third tab stays Subscriptions.
2. **Standing still** (`player/Stuck.kt`): a line can go quiet without failing, and after a jump nothing watched for that. Now, when no more of a video arrives for 4.5 seconds, it's asked for again on a new line; after that with new links and, in Auto, a smaller picture. Long files are asked for in pieces of 10 MB (`InPieces`), as YouTube's player does. Tested against a local server that goes quiet (`RoadTest`), not yet on a real phone.
3. **The switch** (`ofSide`, `SideLight` in `ui/Sides.kt`): the new side opens out of its own half in a drop of its colours (Music purple and pink, Video red and orange), with a bright edge, a wave and sparks, while the old one steps back. Turned round halfway it closes again. `SwapLight` does the same for Song and Video in the player. All of it is drawing.

**New in 1.0.115: two apps in one**
The owner (25 December 2026): Aura doesn't look good on the Video side; the switch must feel premium; "basically two different apps inside one both can have different UI as well"; removing the app from recents should end it; "android auto should use music version and also music should show all the musics of youtube music". They also asked for **no more test APKs, only proper versions.** 1.0.114's music channel works on their phone.
1. **Two looks.** Video is "Clean" (flat, black or white, pictures edge to edge, a plain tab bar), Music stays Aura with the floating glass dock. `SideTheme(music) { }` in `ui/Theme.kt` picks it, `V.clean` tells a part which one it is in; on TV `TvColors.clean`. Everything a page draws must sit in its side's theme.
2. **The switch** (`ui/Sides.kt`): glass with a lit thumb, and the other side opens in a circle out of it (`BothSides`, `ofSide`, `SIDE_MS`). Only drawing moves; pages aren't measured again.
3. **Song / Video.** The song's own music video takes its place at the same second and on YouTube's watch page, then back (`VidsPlayer.showPicture`, `Video.clip`, `MusicCatalog.clip`). It still counts as music, never as a video. A song without a music video says so.
4. **Each side has its own** You page, settings (`Page.Settings`, `Page.MusicSettings`), searches, history, autoplay and background play. Music also has sound quality for Wi-Fi and mobile, "Don't play music videos" and lyrics in the player. Clearing one side's history leaves the other's.
5. **Android Auto is the Music side** (`core/vids/CarSongs.kt`, `car/SongsSource.kt`): Home, Recent, Library, Explore, search and voice all on YouTube Music, "Start radio" next to Like. A song goes on into its radio, albums and playlists play through. `VidsApp.car` is this one. The old video menus (`CarTree`, `VidsApp.videoMenus`) only serve the phone's own microphone on the Video side.
6. **All of YouTube Music:** "More" beside a row opens the whole list (`MusicShelf.more`), Library has songs, albums, artists and playlists, and search suggests what YouTube Music suggests.
7. **A song's like never goes to the main channel**, also without a music channel: it stays in the app (`LibraryData.likedSongs`, shown first in Liked songs) and goes along when a channel is chosen (`MusicSide.choose`).
8. **Swiped away from recents**, the app stops playing and its process ends (`PlaybackService.onTaskRemoved`, `VidsApp.endSoon`). While a car is connected it plays on, or clearing the phone's recents would cut the sound while driving.

9. **Signing in again** while an old request is still failing no longer marks the new sign-in as ended (`YtAccount.failed`).

Checked: core tests and 180 app tests pass, and pictures of phone, tablet, rear screen and TV were looked at. Not tried on a real account, phone, TV or car.

**New in 1.0.113: songs on a channel of their own**
YouTube and YouTube Music share one history per channel, so songs filled the owner's video suggestions with still pictures. They want YouTube's and YouTube Music's real suggestions, not something learned on the device, and agreed to a second channel in the same Google account (25 December 2026).
1. **How:** `YtWeb(page = ...)` acts as another channel (`X-Goog-PageId` and `onBehalfOfUser`, as yt-dlp, ytmusicapi and youtubei.js do). `data/MusicSide.kt` holds that channel, its own outbox (`music.json`), its likes and its checks. `YtAccount.musicWeb` is that channel, so YouTube Music's Home, radio and autoplay are too; `mainMusic` is the main one, for its playlists and "Liked on your main channel".
2. **A song is never told to the main channel.** Without a music channel it is told to nobody. YouTube's hidden watch page (`WatchMarker`) is never used for songs. `MusicSide.choose` asks YouTube who it is acting as before it accepts a channel. The first song is a trial: the video history is read before and after, and if the song turns up there, sending stops (`MusicState.stopped`).
3. **Setting up:** Settings, "Music channel" (`ui/MusicChannelActivity.kt`). YouTube's own page makes the channel and the app notices it. That page may switch the browser to the new channel, so the app opens the main channel's sign-in link afterwards (`YtAccount.MAIN_CHANNEL`, `away`). On TV you only pick; the channel is made on the phone.
4. **Video side:** `LibraryData.videos` is the history without songs, and Home leaves out "- Topic" still pictures (`SongsApart` in `core/.../WatchHistory.kt`). `history` stays a full copy of YouTube's.
5. Copying liked songs to the music channel only happens when picked in Settings.

**1.0.114:** on the owner's phone YouTube made the channel, but the app didn't find it: its list came back without it. `YtWeb.channels` now reads both forms (`accountItem`, `accountItemRenderer`), asks YouTube's other lists too, and the screen has "I made it", "Check again" and "Copy details" (field names only).

**Not known yet:** whether YouTube counts plays for the second channel this way, and how its channel page behaves in the app's browser. If it refuses, the agreed way back is learning on the device.

**New in 1.0.112: Aura on the TV, and larger pictures in Android Auto**
The owner saw drawings of the TV and said "Yes do aura for mobile tv and tablet and a android auto and build the app" (25 December 2026).
1. **TV:** the first row of both Homes is made of big cards (`TvBigRow` in `ui/TvKit.kt`); the card under the remote is large, the ones after it smaller. Only drawing moves. The screen takes the light of the picture under the remote (`LocalTvGlow`). The menu is a glass strip. The song page has the wave and the live words. `TvHero` is gone.
2. **TV, light:** Settings, "Appearance". Only when picked, since many boxes report a light theme nobody chose; videos always play on dark. Colours come from `TvColors`; don't write white or black into a TV page.
3. **Android Auto:** Google draws the car's screens, so the design itself can't go there. Home, Subscriptions, topics and channels ask for large pictures (grid), History and playlists stay lists. Wide pictures are put whole on a square of their own softened colours (`ArtProvider.square`), because cars cut them to squares. Sound only, as before. Not seen in a real car.

**New in 1.0.111: the Aura look on touch screens, and the update in one card**
The owner chose Aura from three designs they could try: "Aura is good build that and make in app update functionality like moneywise vibemusic etc" (24 December 2026). This replaces "keep the current look" for phones, tablets and rear seat screens.
1. **Colours from the picture** (`ui/Aura.kt`). `Modifier.aura(url)` lays a softened 24 px copy of the picture behind the page: the big card you're on, otherwise what plays. It is a small still picture, not a live blur, so it costs little on weak devices. The glass is nearly solid for the same reason.
2. **Big cards to swipe** at the top of both Homes (`Hero`). Video: the first six of YouTube's own list, the rest in the same order below. Music: the first row of covers.
3. **The dock** (`Root.kt`): the small player and the tabs float in one glass panel. Pages go on underneath, so every list must end with `DockRoom()`.
4. **The song page** (`Song.kt`): sound wave instead of the line (`WaveBar`; its shape is made from the song's id, not measured from the sound), and the line being sung when timed lyrics are found and the screen is tall enough. Closing sends the cover back into the small player.
5. **"Continue watching"** on Home, from what was watched on this device.
6. **Updates** (`UpdateSheet`): what's new, the download with its progress, and Install, all in the card that comes up. "Hide" lets the download go on.
7. **Font:** Instrument Sans, `res/font/instrument_sans.ttf`, under the licence in `docs/licences`.

**New in 1.0.110: sound only in the car, and answers out loud**
The owner: "leave video playing in android auto remove from the settings of app music is fine for me make sure voice command works properly" (24 December 2026).
1. **The parked view of 1.0.109 is gone** (`CarActivity`, its keyboard, its setting). Android Auto offers video only to Google's partners. The code is in commit `6afd567` if that ever opens to all. The fix for low, wide screens stays.
2. **Voice hears the name in more ways:** "vizzy", "with z", "the Vidzee app", and "ask Vidzee to play ...", "open Vidzee and play ...", "Vidzee, play ...". "play kal ho na ho in Vidzee" has its own tests, in the car, on the phone and in Hindi.
3. **"Okay, playing ... on Vidzee"** is spoken after a request through the app's own microphone (`player/Speaker.kt`), with the device's voice, while the sound playing gets quieter. Settings, "Spoken replies" switches it off. Requests through Google's assistant are answered by the assistant, in its own words, so the app stays silent there.
4. **Pinch to zoom** in full screen and in the page player, with dragging while zoomed (`ui/Zoom.kt`).
5. **New transitions on touch screens:** a tapped picture grows into the player, the player follows the finger down, pages slide, buttons give under the finger (`ui/Fly.kt`, `ui/Motion.kt`), and the screen's fastest refresh rate is asked for.
6. **A Music side** (the owner agreed to the drawings on 24 December 2026). "Video | Music" at the top of Home turns the whole app into a YouTube Music: Home with moods, Explore, Library, search, albums, artists, playlists, and a song player with Up next, Lyrics and Related. A song can switch to its video and back. On TV the switch is at the top right of Home, and music plays on while you browse. Engine: `core/vids/Music.kt`; app: `data/Songs.kt`, `ui/Music.kt`, `ui/Song.kt`, `ui/TvMusic.kt`. A song is a `Video`; it is a song while the queue's mix starts with `RDAMVM` (its radio).
7. **Lyrics** are looked up at lrclib.net by title and singer (for timed lines), then on YouTube Music.
8. **Name and logo (24 December 2026):** the owner chose the name Vidzy and logo 6, a play button made of four sound bars. (Replaced by Duet in 1.0.117.) `node tools/logo/draw.js` drew the launcher icons, `brand_mark.png` and the TV banner; the one-colour icon and the notification icon are vectors in `res/drawable`. Voice still answers to Vidzee and Unskip (`CarVoice.VIDZY`). Older parts of this file say Vidzee.
9. **Updates under the new name:** 1.0.108 and 1.0.109 look only for `Vidzee-<version>.json` and `Unskip-<version>.json`, so `tools/release.py` now writes the description three times. Upload all three.

**New in 1.0.108: the name Vidzee and a red icon**
The owner: "Change the Name to Vidzee and use the cureent icon with red color instead of yellow and build" (24 December 2026). The app was Unskip from 1.0.101 to 1.0.107, and Play Pro before; older parts of this file use those names. Package and signing key are the same, so it installs over them and keeps everything.
1. **Name:** `appName` in `gradle.properties`; every screen, message, the notification and Android Auto follow. Voice knows Vidzee the way recognisers spell it (`CarVoice.VIDZEE`), and still answers to Unskip.
2. **Icon:** the same TV in red, from `play-pro/vidzee-assets`. The app's own accent was already red; there was no yellow in the screens.
3. **Updates under the new name:** 1.0.102 to 1.0.107 look only for `Unskip-<version>.json`. `tools/release.py` therefore writes the description twice, as `Vidzee-...json` and `Unskip-...json`, both naming the same `Vidzee-...apk.part` files. Upload both for as long as someone may still have an old version. Vidzee itself reads either name.

**New in 1.0.107: tablets, voice and the road**
The owner asked whether the app works "100% smoothly and perfectly on tv and tablet and phones and android auto while car is driving" with voice. Everything was gone through as if it didn't, and what was found is fixed. The look stays: two redesigns were drawn as pictures and turned down (their words, 24 December 2026: "I dont need this much change in ui"). Don't bring them up again. (Later the same day they asked for new designs and chose Aura, see 1.0.111.)
1. **Tablets, unfolded phones and split screens.** `wideScreen` now goes by width alone (600dp), so an upright tablet has two or more columns with the tabs below; `sideTabs` is the old meaning, on its side with the tabs on the left. A video fills the screen by itself only on screens as wide as a film (`filmShaped`); on an unfolded phone or a squarish tablet it opens with its page. Full screen turns a tablet held upright. Changing the text size, or docking, no longer starts the screen anew.
2. **Voice understands Hindi** in Hindi letters and in English ones, mixed as people speak ("Unskip par Kesariya chalao", "केसरिया चलाओ", "koi accha sa gaana laga do"), and the app's name the way recognisers spell it. `core/vids/CarVoice.kt`, with its own tests.
3. **The app's own microphone does things**, not only search: "next", "agla gaana", "ruko", "go back 10 seconds", "das second peeche", "play ...", "open my history". Words it doesn't know as a command are searched for. Settings has a voice search language (the device's, English (India), Hindi). The search or microphone button of a remote starts it, on boxes that hand the button to apps; Google TV keeps it for its own assistant.
4. **Assistant:** "search ... on Unskip" opens the results. A request shows at once in the car ("Looking for ..."), and one that fails doesn't stop what's playing. An old request isn't played again when Android rebuilds the screen.
5. **Weak signal** (`player/Loading.kt`, `VidsPlayer` "On the road"): with only the sound playing, up to ten minutes are loaded ahead; a broken line is picked up where it broke; with no signal it tries again by itself for 20 minutes, also when Android doesn't report the connection as back, and it stays awake and in the foreground meanwhile. Pressing pause ends that.
6. **Links that stop working** are replaced every time. YouTube makes them for the phone's address, which changes on the road; before, the second one on the same video ended it.
7. **Calls:** transient ones already worked. An app that takes the sound for good during a call, or a video that starts during one, now goes on after the call. Navigation voices only lower the sound.
8. **In the car** a video that can't be played is passed over when it only came up next, a live stream is joined again where it is now, and switching background play off no longer stops the car's sound when the phone locks. A phone about to overheat shows a smaller picture on Auto.

Which spoken requests reach the app is partly Google's decision: see section 7.

**New in 1.0.106: full sync with YouTube, faster, smoother**
The owner asked for the app "completely in sync with youtube", "flawless in tv and android auto", "absolute smooth and fast". A video watched in 1.0.105 on their phone showed in their real YouTube history (their word, 24 December 2026), so that path was kept and the effort went into the cases around it.
1. **Nothing watched gets lost.** Every video, and every part really watched, goes through an outbox on the disk (`core/vids/Outbox.kt`, `filesDir/outbox.json`) before it's sent. Offline, with the app closed in the middle, or when YouTube doesn't answer, it waits and goes out when the connection is back: from the running app (`Network.onBack`) or from a job Android starts (`HistoryJob`). Likes, subscriptions and Watch later wait the same way, and what you did last isn't undone by a sync in between. Signing out, or signing in as someone else, empties it.
2. **Settings says whether YouTube has them:** "Your videos on YouTube", with the last 20. The app looks them up in the account's own history page, so "in your YouTube history" means it was seen there. It also says so when history is paused on YouTube itself.
3. **Where you stopped, both ways.** YouTube's red bar from another device shows on videos here, and a video starts from there when this device has no place of its own. The account syncs every 3 minutes while the app is open (5 before).
4. **A smaller, compiled app.** Release shrinking (R8) is on: the APK went from 18.9 MB to about 7.7 MB and its code from 56 MB to about 13 MB. The app's own code, the extractor and the JavaScript engine are kept whole (`vids/proguard-rules.pro`). `vids/src/main/baseline-prof.txt` has Android compile the app's code when it installs, instead of while you scroll.
5. **Home shows at once.** The last first page (`data/LastHome.kt`) shows while YouTube makes a new one, on phone, TV and in the car. The new one takes its place only if you haven't started scrolling; on TV it goes on below, so nothing moves under the remote. It belongs to one account and goes when you sign out.
6. **Videos start and change faster.** The details of what plays next are fetched after 10 seconds of the video before it (`player/Details.kt`), a video you go back to starts from what's known, playback starts with half a second loaded instead of 0.9, and Shorts are two ahead.
7. **Auto quality follows the connection** (`player/Pace.kt`): it measures the speed while a video loads, picks a size that fits, and goes one size down when a video stops to load twice in a minute or once for 6 seconds. A decoder that fails steps aside for H.264 at the same size. If the connection is lost, the video goes on by itself when it's back.
8. **Motion** (`ui/Motion.kt`): the player rises and goes back down in one move, pages slide in and out by how deep they are, tabs fade through, lists close gaps, a like hops, buttons on TV fade between states, panels slide in, and loading blocks have a light running over them. All of it follows Android's "remove animations", and only moves what's already drawn, for slow TV boxes. Pages keep their place and what they loaded when you come back to them.
9. **Android Auto:** Home and Subscriptions are read when the car connects; a screenful comes at once and the rest follows; a list from before shows while a new one loads, and stays when offline; the first pictures are fetched before the car asks. Still sound only.

Measured on the build machine: APK and code size; the car's Home needs 1 answer from YouTube instead of 2 for its first screenful; the player's move frame by frame (no frame moves more than a fifth of the way). Not measured: start time, frame rate or loading time on a real phone, TV or car, because this machine can't run Android.

**New in 1.0.105: signed in, the lists are YouTube's own**
The owner asked for "same content" as YouTube in suggestions, what plays next and autoplay. Signing in with 1.0.104 worked on the owner's phone (their word, 24 December 2026), so the sign-in was left as it is.
1. **Search** asks YouTube as the account (`YtWeb.search`), in YouTube's order, with its Mixes, playlists and Shorts, on phone, TV, rear screen and in the car. YouTube keeps the words in the account's search history, as on its own site. With "Add to YouTube history" off, search uses the general catalog and says so. The TV search waits 1.5 seconds and three letters, so half words don't go into the account's search history.
2. **Mixes and playlists** keep their place in Home, beside a video and in search (`Hit.P`; a Mix is a list whose id starts with RD). A Mix plays at once and goes on without end (`VidsPlayer.openMix`, `growMix`); its songs show above the suggestions. In the car a Mix is a folder.
3. **What plays next** is YouTube's own pick, whatever it is (a live stream, a Short, one that isn't in the list beside the video). It's asked for while the video loads, so everyone's suggestions no longer show first; pressing Next too early waits for the pick (at most 12 seconds). Only playlists, Mixes, Liked and Watch later play through as lists. A video picked from Home, search, history, subscriptions or a channel is followed by YouTube's pick, on TV and in the car too.
4. **A list that isn't YouTube's own says so**, with Try again (`Feed.note`, `Side.note`). Before, the app's own mix took its place without a word.
5. **What was really watched** goes to YouTube: the start, then the stretches seen (`WatchTime`, `YtWeb.viewingWatched`). Up to 1.0.104 every opened video was reported as watched to the end, which taught YouTube the wrong things.
6. **Country** comes from the mobile network, then the time zone, then the language setting (`data/Country.kt`). It was always India. The language asked for stays English, because dates and view counts are read from English text.

What can't be the same: YouTube reshuffles Home each time it's opened, and its phone app, TV app and website each arrange their own. Unskip matches the website for the same account. Premieres that haven't started are left out, and so are adverts.

**New in 1.0.104**
1. **More than one way from Google to YouTube.** On the owner's phone 1.0.103 ended on YouTube's error page (`youtube.com/oops`, "There was an issue while signing you in to YouTube") after Google's page. The same page shows in a clean browser when YouTube's own step (`/signin?action_handle_signin=true`) opens before YouTube has any session, whatever `app=` says. So Google had passed the phone on without giving YouTube the session; why is not known. The app now starts with the way most free YouTube apps use (back to music.youtube.com, without that step), and goes on by itself to youtube.com's own link, a sign-in started by YouTube, and YouTube's home. "Try again" starts with another one.
2. **It follows the session, not the page.** Whether the person is signed in is read from the cookies every 0.4 seconds, since a page doesn't always say it finished. The error page, a page that goes nowhere, and links to Google Play count as failed ways.
3. **Blockers are named.** If the device can't reach accounts.google.com, accounts.youtube.com or www.youtube.com while it can reach another, the app says so.
4. **Copy details is on the sign-in page the whole time** (on a TV: Back).
5. While the sign-in page is open, the hidden history page (`WatchMarker`) waits, so old cookies can't come back in the middle.

**New in 1.0.103**
1. **Sign in with an account that's on the device.** Android's own account list, then Android is asked to sign that account in on Google's page (`weblogin`, the way browsers do it, asked for openly as Unskip). Google may refuse this for apps other than its own; then Google's page opens with the email filled in and the person confirms there. On the owner's phone the second way was used. Signing in with a code, as YouTube on TVs does, was left out: it needs the YouTube TV app's own Google credentials, and what it gives only works for TV requests.
2. **The error after signing in.** The page used to close as soon as Google's cookies were there, which could be before YouTube set its own (`LOGIN_INFO`), so the first sync was answered as a visitor. The page also stayed alive behind the app and could renew the session just kept. Now it waits for YouTube's part, asks YouTube who it is before keeping anything, and closes the page first. This is the likely cause, read from the code; the owner hasn't said what the error was.
3. **Errors that say what failed**, with Try again, Copy details and Send details (a TV shows them). A wrong clock is worked round for YouTube's own requests. One list that fails no longer stops the others. "Sign in again" shows when YouTube ends a sign-in.

**New in 1.0.102**
1. **Updates from inside the app**, on phone, TV and touch screens: a check when the app opens (at most every 6 hours) and in Settings > App update, with what's new, progress, resume and retry. "Later" keeps that version quiet for 3 days. The question never shows over a video. Section 4a has the details.
2. **A new TV view** for a big screen and a remote. Everything is laid out on 960 x 540 whatever density the box reports, with margins for TVs that cut the edges. Home shows the video under the remote large at the top; rows keep the remote at their left edge; search has its own keyboard with suggestions and results as you type; holding OK on a video opens its menu; the player names its buttons, and holding left or right skips faster; the remote comes back to the same card after a video. Signing in uses Google's page with a pointer moved by the arrows.
3. **Knowing a TV:** Android's TV mode, TV features (Android TV, Google TV, Fire TV), and plain Android boxes with no touch panel, phone or battery. A real touch panel always means the touch view, so rear seat screens that call themselves TVs keep it. If someone steers the touch view with a remote (or touches the TV view), the app asks once whether to change. Settings > Screen layout: Automatic, Phone and touch screen, TV.

**New in 1.0.101**
1. **Name and icon:** Unskip, with the TV icon, everywhere people see them. Package and signing key are the same, so it installs over Play Pro and keeps its data.
2. **Cleared history stays cleared.** When signed in, clearing asks: only in Unskip, or here and on YouTube. Removing one video asks the same. Cleared videos are remembered (`hidden` in library.json), so a sync can't bring them back; watching one again shows it again. If YouTube can't be cleared, nothing is cleared here and the app says so.
3. **YouTube's own lists when signed in:** Home and its topics, Shorts, Subscriptions, History, Liked, Watch later, playlists and Up next come from the account and load more as you scroll. Signed out, or if YouTube doesn't answer, the older lists are used.
4. **Android Auto (sound):** Home, Subscriptions, Library and Search with pictures; search and voice; queue, next and previous; carry on where you stopped; messages when signed out or offline.
5. **Rear seat screens:** a wide touch layout with side tabs, cards side by side, and the video beside its list. The screen stays on while a video plays. Nothing looks at whether the car is parked. No Google Play services needed. If a weak chip drops many frames, the app goes one size lower on Auto; picking a quality yourself resets that.
6. **Phone and car together:** a video picked from the car's lists opens with its picture on the phone when the app is open there, and the phone and the car's buttons control the same player.

**Phone**
- Tabs: Home, Shorts, Subscriptions, You. Search with suggestions, past searches, filters and voice. Channel and playlist pages. A mini player above the tabs.
- Home topics: All, Music, Gaming, Live, Movies, Podcasts, Cricket, Cooking, Comedy, Tech, News, Travel.
- Player: quality (Auto, Higher picture quality, Data saver, or an exact size, with HDR on HDR screens), speed, captions, chapters, loop, double-tap to seek, autoplay, fullscreen, live streams, comments and replies.
- Background play with a media notification, and picture-in-picture.
- Remembers where you stopped. Liked, Watch later and History lists.
- Opens YouTube links from other apps and from Share.
- Light, dark or device theme.

**TV**
- Its own screens for a remote: left menu, rows of cards, player controls, Shorts, Search, You, Settings. Leaving the app stops the video.

**YouTube account (optional)**
- Sign-in happens on Google's own page inside the app. The session cookies are encrypted with an Android Keystore key, stay on the device and go only to YouTube.
- While the app is open it syncs every 5 minutes: history, subscriptions, Liked, Watch later, playlists.
- Like, dislike, subscribe, save, new playlist and comments go to YouTube at once.
- Watched videos can be added to YouTube history (on by default, switch in Settings).
- More detail: `docs/youtube-sign-in.md`. It also covers Vibe Music; ignore those parts.

**Not in the app:** video downloads, casting, sponsor skipping.

## 4. Build it

Needs JDK 17 or newer (built here with 21) and the Android SDK (platform 35, build-tools 35.0.0; Gradle also fetches build-tools 34.0.0 itself).

```bash
# Android SDK on a fresh Linux machine
mkdir -p /opt/android-sdk/cmdline-tools && cd /opt/android-sdk/cmdline-tools
curl -O https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip
unzip -q commandlinetools-linux-*.zip && mv cmdline-tools latest
yes | latest/bin/sdkmanager --licenses
latest/bin/sdkmanager "platforms;android-35" "build-tools;35.0.0" "platform-tools"

# From the project folder
export ANDROID_HOME=/opt/android-sdk
VIDS_BUILD=101 ./gradlew :vids:assembleRelease
# APK: vids/build/outputs/apk/release/vids-release.apk
```

**Version:** `VIDS_BUILD` sets both versionCode and versionName (`1.0.<n>`). Raise it for every release. Without it the build is 1.0.1, which will not install over a newer one.
1.0.100 was picked because the number of the last APK given to users could not be found. If a phone refuses this APK as a downgrade, look at You > Settings > App version and build with a higher number.

**Name:** change `appName` in `gradle.properties` and `APP_NAME` follows; the word in the TV banner and the logo is a picture in `res/`.

**Tests**

```bash
./gradlew -p core test                      # engine
LIVE_TESTS=1 ./gradlew -p core test --tests '*VidsLiveTest*'   # against the real YouTube
LIVE_TESTS=1 ./gradlew -p core test --tests '*MusicLiveTest*'  # against the real YouTube Music
ROBOLECTRIC_REPO=https://maven-central.storage-download.googleapis.com/maven2 \
  ./gradlew :vids:testDebugUnitTest         # screens, account and Android Auto; pictures in vids/build/tv-screens and touch-screens
```

These use a stand-in for YouTube (`FakeApp.kt`), so no real account or video is touched. Keep it that way: never test clearing on a real account.

## 4b. The watch app (module `wear`, first made 29 December 2026)

A Wear OS app for a round watch, in the phone app's look. It plays songs and videos on the watch by itself, plays your own copied files offline, and steers Duet on the phone.

```bash
WEAR_BUILD=4 ./gradlew :wear:assembleRelease      # wear/build/outputs/apk/release/wear-release.apk
ROBOLECTRIC_REPO=https://maven-central.storage-download.googleapis.com/maven2 ./gradlew :wear:testDebugUnitTest   # pictures in wear/build/watch-screens
```

- **Same package and same key as the phone app.** Google's link between watch and phone only joins apps with the same package name and signing certificate. Never change either on one side only. The two APKs go on different devices, so their version numbers don't meet.
- **What the two say** is in `core/.../watch/WatchLink.kt`. New fields need a default, so an older app on the other side still understands.
- **Phone side:** `vids/.../watch/WatchSide.kt` (what plays, commands, lists, copying files) and `WatchService` in the manifest. The capability `duet_phone` is in `res/values/wear.xml`; the watch has `duet_watch`.
- **Watch side:** `Deck.kt` decides whether the watch or the phone plays and what's in the way, `WatchPlayer.kt` plays, `Store.kt` keeps the lists, `Screens.kt` draws everything for a width of 225 and scales it.
- **Videos (watch 1.0.3):** one picked on the watch always plays on the watch, also without earbuds; in 1.0.1 it went to the phone whenever that was near. The picture showed on a real watch in 1.0.1, once the watch was chosen under Play on. If only the sound comes, a smaller picture is tried, then the way the phone app gets its videos, and after three tries the watch says why. Open connections are dropped when the watch changes network, because YouTube's links only work from the address that asked.
- **Where it plays:** the player has an icon for each of the two other places: watch, phone, TV. What is started on the watch plays on the watch, songs and videos, unless the TV is on already; it moves only when an icon is tapped. A song without earbuds on the watch asks first: connect them, use the speaker, or the phone.
- **Play on TV** (`Tv.kt`): the watch talks to Duet on the TV itself over Wi-Fi, with the phone app's own link (`core/.../tv/Link.kt`), so neither the phone app nor the TV app changed. The first time it asks for the six digits on the TV. The TV lets go when the watch sleeps; the watch connects again when the app is opened.
- **Tile and watch face** (`Face.kt`): play, pause or go on with the last song, Liked and Your mix; and the song as a small button for watch faces. Play opens the app, because Android lets only an app you can see start the sound. What the phone plays shows there only after the watch has asked the phone.
- **Music opens on the last song**, ready to go on; nothing is asked of YouTube until play is pressed.
- **Few requests to YouTube:** the watch asks for links only when something is tapped or its turn has come, two requests each. No previews. No saving of YouTube songs or videos.
- **Not signed in:** likes and what was played on the watch wait there and go through the phone's account when it's near.
- **Not tried on a real watch yet:** smoothness of videos, the link over Bluetooth, starting Duet on the phone while it is closed (Android may refuse; the watch then says to open it once), the touch bezel, voice typing, switching earbuds.
- The updater in the phone app updates only the phone app.

## 4a. Publish a version

The app reads the public Drive folder set as `updatesFolder` in `gradle.properties` ("Unskip updates"). Anyone with the link must be able to view it.

1. Raise `VIDS_BUILD`, build the release APK, and test it.
2. Make the files:
   ```bash
   python3 tools/release.py vids/build/outputs/apk/release/vids-release.apk out \
     --code 103 --date 2026-12-31 --note "First thing that is new" --note "Second thing"
   ```
   It writes `Duet-1.0.103.apk.part1`, `.part2` and so on (5 MB at most each), `Duet-1.0.103.json`, and the same json as `Unskip-`, `Vidzee-` and `Vidzy-1.0.103.json` for the versions with those names.
3. Upload all the parts to the folder first, and the four json files last. Keep the file names exactly as they are.

**Drive ids are not needed.** The json lists the parts by file name, and the app finds their ids in the folder's own list. (A part may also carry an `id`, which then wins.) A version whose parts are not all there yet is skipped, so a half finished upload does no harm. Old versions can stay or go.

The app takes only an APK that has the same package, a higher versionCode, the sizes and SHA-256 in the json, and this app's own signing certificate. Then Android's installer asks the person. The first time, Android wants "Install unknown apps" switched on for Vidzee; the app explains it and opens that page. Versions 1.0.101 and older have no updater, so 1.0.102 has to be installed by hand once.

Code: `core/.../vids/Updates.kt` (reading the folder, checks), `data/Updater.kt` (download, install), `ui/Update.kt` and `ui/TvSettings.kt` (screens).

## 5. Signing key

The key and its passwords are not in this repo. They are in the source zips of 1.0.109 and older, which the owner keeps private: `PlayPro/keystore/keval.jks`, and the passwords in `PlayPro/vids/build.gradle.kts`.

To sign a release, put the key at `keystore/keval.jks` (or set `SIGNING_KEY_FILE`) and give `SIGNING_STORE_PASSWORD` and `SIGNING_KEY_PASSWORD` as environment variables or in `secrets.properties` in the project's root. Git ignores both files. Without the key, builds are signed with a debug key: they compile and can be tested, but won't install over the owner's app.

- Every update must be signed with this same key, or Android refuses to install it over the old app. If the key is lost, users have to uninstall first.
- Vibe Music uses the same key. Anyone who has it can make a fake update for both apps, so never commit it, even to a private repository, and never publish a source zip that holds it.

Certificate SHA-256: `BC:AA:DC:86:3B:A7:81:69:73:1A:F7:2D:D9:22:24:A7:15:34:3A:62:40:06:09:A9:66:7D:3B:51:EA:92:7D:1F`

## 6. Where things are

```
vids/src/main/java/com/keval/vids/
  VidsApp.kt            creates the catalog, library, settings, account and the one player
  MainActivity.kt       phone or TV choice, incoming links, picture-in-picture, voice search
  player/VidsPlayer.kt  opening videos, picking quality, expired links, decoder fallback, next video
  player/Speaker.kt     says what plays after a request through the app's microphone
  player/Details.kt     details of videos, fetched ahead for what plays next
  player/Pace.kt        the connection's speed, and what size fits it
  player/WatchTime.kt   which parts were really watched, for YouTube's suggestions
  player/Codecs.kt      what the device can decode
  player/PlaybackService.kt   background play, notification, and the Android Auto service (lists, search, voice)
  player/SessionPlayer.kt     what the car and the notification see of the player (queue, next, previous)
  car/LibrarySource, CarItems the car's lists; ArtProvider hands pictures to the car; Callers checks who may connect
  data/Store.kt         library.json (history, likes, later, subscriptions, searches) and Settings
  data/Account.kt       YouTube account: sync, actions, its own lists, clearing history
  data/Feeds.kt         what fills Home, Shorts, Subscriptions and search, signed in or out
  data/LastHome.kt      the last Home page, shown while a new one loads
  data/Network.kt       connection back, and the job that sends what waits for YouTube
  data/Country.kt       the country YouTube is asked as
  data/SignInReport.kt  the details behind Copy details: no email, password, link or key in them
  data/WebSession.kt    encrypted cookies; the hidden page that records history
  ui/Root.kt            navigation, tabs, mini player, and AppModel (what fills Home, Shorts, Subscriptions)
  ui/Watch.kt           phone watch page and its sheets
  ui/Home, Shorts, Search, Channel, You (also Settings), SignInActivity
  Screen.kt             what kind of device this is (the rule is Screens in core Updates.kt)
  ui/Tv*.kt             the TV app: Tv (menu, home, lists), TvKit (cards, rows, focus, panels), TvSearch, TvSettings, TvWatch (player, Shorts)
  ui/Update.kt          the update page and question, and the question about the layout
  ui/Motion.kt          every animation in one place
  ui/Parts.kt, Theme.kt shared pieces, colours and text sizes
core/src/main/kotlin/com/keval/music/core/
  vids/VideoCatalog.kt  search, watch, channels, playlists, comments (through NewPipeExtractor)
  vids/WatchHistory.kt  merging and clearing history; UpNext, CarTree, CarVoice: queue, car lists, voice words
  vids/YtAccount.kt     channel and playlist id helpers, plus an older Google API client that is not used
  vids/Outbox.kt        what was watched or changed and still has to reach YouTube
  yt/YtWeb.kt           signed-in YouTube calls
  yt/GoogleSignIn.kt    addresses and rules of the sign-in: which page is which, when YouTube has finished
  everything else       Vibe Music's engine, not used by Unskip except small shared helpers
```

## 7. State of 1.0.113

| Check | Result |
|---|---|
| Release APK | Builds, versionCode 113, about 6.8 MB. Signed with the owner's key; the key is not in this repo |
| Engine tests (`core`) | 343 passed, and the live ones are skipped unless asked for. `MusicLiveTest` passed against the real YouTube Music, signed out. `LibraryStoreTest.loadsAndSavesInTheBackground` (Vibe Music's) can fail on a very busy machine; it passes alone |
| App tests | All 172 passed on the code of 1.0.113, not repeated on the code after R8 (both sign-in ways, sync, the car and every screen), with stand-ins for Android's accounts, Google, YouTube and Google Drive: signing in and every way it can fail, account and history, search, Mixes and what plays next, Android Auto, updates (cut downloads, wrong key, wrong app, damaged or missing parts), every TV screen with the remote, phone, four rear seat sizes, tablets and an unfolded phone both ways, and halves of a split screen. `RoadTest` loads real sound over a line that breaks, refuses links and comes back, and simulates calls and navigation voices |
| Smoothness of the Aura look | Not measured on any device. Pictures of every touch screen size were looked at, dark and light |
| Music channel on a real account | Not tested; only with a stand-in for YouTube. 1.0.113 was sent to the owner to try |
| Updates folder | Open to anyone with the link since 25 December 2026, with 1.0.112 in it |
| Spoken replies | What is said and when is tested; the voice itself has never been heard on a device |
| Live Google Drive | Not tested: the build machine can't open Google Drive. The folder page is read the way the owner's MoneyWise app reads it |
| Google's sign-in page | Opens with an email in its address, checked with a made-up one. No real account was used |
| Live YouTube | Not tested from the build machine, which can't open YouTube. On the owner's phone signing in (1.0.104) and the YouTube history (1.0.105) work |
| Android's installer, a real TV, TV box, phone, car or rear seat screen | Not tested |

**Android Auto and video (checked 24 December 2026).** Google's developer pages name games as the only parked type Android Auto supports for all apps; video is "coming in beta", with an early access form for partners. Parked apps need Android 15 or newer. News reports say YouTube's own video in Android Auto needs Android 17 and is switched on by Google for some accounts and cars. So Vidzee plays only sound there. On a rear seat screen that runs Android the app is installed on that screen itself, with video, and Android Auto plays no part.

**Voice, and what Google decides (checked 24 December 2026).** Pause, next, back and seek reach whatever app is playing. "Play ... on Unskip" goes through Google's assistant, and makers of other music apps report that it often picks YouTube Music instead, or that Gemini on the phone refuses apps it has no partnership with; Google's own pages don't say. Unskip offers everything Google's documentation asks for. The microphone inside Unskip, and voice search on its screen in Android Auto, don't depend on that.

**Installed from a file, not from Google Play:** Android Auto hides such apps until "Unknown sources" is on in Android Auto's developer settings.

Design and wording choices in these versions were left to the builder ("Do whatever you want to do").

## 8. Known issues and risks

1. **YouTube's pages can change.** The signed-in lists and "clear all watch history" read YouTube's own web answers. If YouTube renames things, the lists fall back to general ones (with a note on the screen) and clearing says it could not reach YouTube.
2. **Two trending lists came back empty** in the check of 1.0.100 (`trending_music`, `trending_movies_and_shows`). This matters only signed out.
3. **The extractor is behind.** The app uses NewPipeExtractor v0.26.5; v0.27.2 is out. When videos stop opening, updating it is the first thing to try. v0.27.2 brings in Kotlin 2.5.0 and does not compile with this project's 2.2.0, so Kotlin has to go up with it.
4. **"Confirm you're not a bot" on cloud machines** is YouTube blocking the machine's address. Check on a phone.
5. **Release shrinking is on since 1.0.106.** A library that finds its classes by name can break in the release build only. After changing a library, test the release APK itself; add what's missing to `vids/proguard-rules.pro`.
6. **Sign-in needs the system WebView.** A rear seat screen without one shows a message; videos still play signed out. Google may also refuse sign-in on a very old WebView.
7. **A wrong clock stops everything.** Car screens can lose the date, and then no secure site opens. The app says to check the date and time.
8. **Terms.** The app uses YouTube without its official API, so YouTube can break it at any time, and it would not be accepted on Google Play.

9. **Not tried in 1.0.110:** the Music side signed in, real playback of a song, pinch and smoothness on a real phone, and a real TV, tablet or rear screen. The TV did not get the new touch transitions, only fades and slides on its Music screens.

## 9. How the owner likes to work

These were set for Vibe Music. Follow them here unless told otherwise.

- For new designs, show mockups first (dark and light) and build only after a clear "build". Bug fixes asked for directly can be built straight away.
- Professional interface text: no emoji and no dashes in the interface.
- Never ask for tokens, keys or passwords in the chat.
- Every release: send the APK and the matching source zip, and back both up to Google Drive. On 24 December 2026 the owner asked to move the project to Claude Code with a git repo, so the code now goes to GitHub, without the signing key.
- **Never strip pictures from inside `res/` when making a source zip.** That is how the icons went missing.
- Say plainly what was tested and what was not.

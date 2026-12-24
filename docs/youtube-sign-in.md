# Signing in to YouTube (Unskip) and YouTube Music (Vibe Music)

Both apps now sign in the way free apps like Metrolist, InnerTune and SimpMusic do: on **Google's
own sign-in page, inside the app**. There is no Google Cloud setup, no test-user list and no
"unverified app" screen any more.

## How to sign in

- **Unskip:** You → Settings → **Sign in to YouTube** (or tap Sign in on any page that asks).
- **Vibe Music:** Settings → **YouTube Music** → **Connect YouTube Music**
  (also on the Import page, under "Your YouTube Music library").

### Unskip: pick an account that's already on the device (from 1.0.103)

1. **Pick an account** opens Android's own list of the Google accounts on the device. Unskip learns
   only the one you pick.
2. Android is asked to sign that account in to YouTube, the way it does for browsers. If Google
   agrees, nothing more is needed.
3. Google may refuse this for apps other than its own. Unskip then opens Google's page with your
   email filled in, and you confirm there (a prompt on your phone, a saved password, or the
   password). Which of these you get is Google's choice, and an app can't skip it.
4. Google then passes you on to YouTube. There is more than one way for that, and in 1.0.103 the
   only one used ended on YouTube's page "There was an issue signing you in to YouTube". From
   1.0.104 Unskip knows that page, and takes the next way by itself (four in all, `GoogleSignIn.Route`).
   Google already knows you by then, so you aren't asked again.
5. When YouTube has finished its part, Unskip asks YouTube who you are and only then keeps the
   sign-in and closes the page.

**Type an email instead** opens Google's page empty. A device with no Google on it (some TV boxes
and rear seat screens) goes straight there.

### Vibe Music

Google's page opens inside the app. Sign in as usual (password, 2-step verification). When it
reaches YouTube signed in, the page closes by itself and the first sync starts.

### When it fails

Unskip says which step failed and offers **Try again**, **Copy details** and **Send details** (a TV
shows the details, to take a picture of). **Copy details** is also at the top of Google's page the
whole time; on a TV, press Back there. If the device can't reach one of the addresses Google needs
(an ad blocker, VPN or private DNS can stop accounts.youtube.com), Unskip says which one. The details hold the app and Android versions, the device's
make and model, the pages passed (without what follows the address), which parts of the session were there (by name only) and the
error. They never hold an email, a password or a sign-in key.

If Google says **"This browser or app may not be secure"**, that's Google's own check of the
account and device. Try again, or use another account.

## Where the sign-in is kept

What you type goes to Google, not to the apps. (Unskip can put the email you picked into Google's
box; it reads nothing on that page.) Afterwards the app keeps YouTube's sign-in
(the same cookies the website uses) **on the phone only**, locked with a key from Android's
keystore, and only ever sends it to YouTube. Sign out (Unskip) or Disconnect (Vibe Music)
deletes it.

## What syncs

**Unskip (YouTube)**
- Watch history, subscriptions, Liked videos, Watch later and your playlists come in when the app
  opens and every 3 minutes while it is open.
- Like, dislike, subscribe, Watch later, save to playlist, new playlist, comments and replies
  happen on YouTube straight away. A like, a subscription or a Watch later made offline waits and
  goes out when there's a connection again, also after the app was closed.
- Videos you watch in Unskip are added to your YouTube history, with the parts you really watched,
  and your searches go into your YouTube search history. YouTube's suggestions learn from both, as
  they do on its own site. Settings → Add to YouTube history turns this off; search results are
  then general ones. What can't be sent waits on the device. Settings → Your videos on YouTube says
  whether the last ones are in your YouTube history.
- Where you stopped on another device shows as YouTube's red bar, and the video starts there.
- Home, Shorts, Subscriptions, search, the list beside a video, Mixes and what plays next are
  YouTube's own for your account. When YouTube doesn't answer, general ones stand in and say so.

**Vibe Music (YouTube Music)**
- Liked songs stay the same on both sides: a like or unlike in Vibe Music reaches YouTube Music at
  once; ones made in YouTube Music come in at the next sync (on open and every 15 minutes).
- Your YouTube Music library playlists (private ones too) can be brought in from the Import page.
  They stay up to date by themselves, and songs you add to them in Vibe Music are added on YouTube
  Music too.
- Songs you play are added to your YouTube Music history (Settings → YouTube Music → Add to
  YouTube Music history turns this off). Your YouTube Music history and its picks for you also
  shape Vibe Music's suggestions.

## Notes

- Adding to history: YouTube sometimes keeps the "watched" record for its own pages. When it does,
  the app opens YouTube's page out of sight, muted, for a few seconds, and only while nothing is
  playing, so it never interrupts you.
- If a sync says the sign-in ended (you signed out elsewhere or changed your password), sign in
  again from the same place.

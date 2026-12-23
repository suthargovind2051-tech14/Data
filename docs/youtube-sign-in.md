# Signing in to YouTube (Unskip) and YouTube Music (Vibe Music)

Both apps now sign in the way free apps like Metrolist, InnerTune and SimpMusic do: on **Google's
own sign-in page, inside the app**. There is no Google Cloud setup, no test-user list and no
"unverified app" screen any more.

## How to sign in

- **Unskip:** You → Settings → **Sign in to YouTube** (or tap Sign in on any page that asks).
- **Vibe Music:** Settings → **YouTube Music** → **Connect YouTube Music**
  (also on the Import page, under "Your YouTube Music library").

Google's page opens inside the app. Sign in as usual (password, 2-step verification). When it
reaches YouTube signed in, the page closes by itself and the first sync starts.

If Google shows **"This browser or app may not be secure"**, close the page and try again once;
if it keeps showing, sign in with a different method on that page (for example "Try another way"
or a passkey). This message comes from Google and depends on the account.

## Where the sign-in is kept

What you type goes to Google, not to the apps. Afterwards the app keeps YouTube's sign-in
(the same cookies the website uses) **on the phone only**, locked with a key from Android's
keystore, and only ever sends it to YouTube. Sign out (Unskip) or Disconnect (Vibe Music)
deletes it.

## What syncs

**Unskip (YouTube)**
- Watch history, subscriptions, Liked videos, Watch later and your playlists come in when the app
  opens and every 5 minutes while it is open.
- Like, dislike, subscribe, Watch later, save to playlist, new playlist, comments and replies
  happen on YouTube straight away.
- Videos you watch in Unskip are added to your YouTube history (Settings → Add to YouTube
  history turns this off).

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

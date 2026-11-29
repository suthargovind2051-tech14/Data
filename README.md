# IPO Pulse — Android app

An Android app that tracks Indian IPOs (mainboard + SME): ongoing, upcoming and past issues,
with live GMP, subscription, key dates, valuation and financials. It also keeps a PAN vault
and alerts you when allotment is out, then helps you check every saved PAN on the
official registrar site.

## What's inside

| Screen | What it shows |
|---|---|
| **IPOs** | Ongoing / Upcoming / Past tabs, Mainboard/SME filter, search, today's counters (open now, allotment today, listing today). Each card: GMP ₹ and %, price band, lot, subscription, next key date, "Mark applied". |
| **IPO detail** | GMP + estimated listing price, full timeline (open → close → allotment → refund → demat → listing), category-wise subscription (QIB/NII/Retail…), GMP trend chart, valuation KPIs (P/E, ROE, EPS…), issue details, company info, financials, peers, anchors, reservation and lot tables. |
| **Allotment** | IPOs whose allotment is due/out, with the result for every saved PAN. "Check" opens the official registrar page inside the app, auto-selects PAN mode, fills each PAN, reads the result and saves it per PAN. |
| **Account** | Google Drive backup (PAN cards, applied IPOs, allotment results, settings saved to a file in your Drive and restored on a new phone), PAN cards (encrypted on the phone), alerts, auto-update and light/dark theme. |

**Auto-updating:** refreshes every 5 minutes while open, and in the background every
30 min / 1 h / 3 h / 6 h (your choice), even when the app is closed. Pull down to refresh any time.

**Notifications:** IPO opens today, last day to apply, listing today, and **allotment out**
(with a next-day reminder for IPOs you marked "Applied" until every PAN is checked).

**Automatic allotment checks:** for IPOs handled by Skyline Financial or Maashitla (no captcha on
their pages), the app checks every saved PAN in the background once allotment is out and notifies
the result ("Me: allotted 1,200 shares. Mom: not allotted"). KFin, MUFG Intime, Bigshare and Cameo
put a captcha on their pages; for those the app opens the page with the IPO selected and the PAN
filled, you type the captcha, and the result is read and saved by itself.

**Summary and insights:** each IPO page starts with a rule-based summary (listing outlook,
fundamentals, and the key good and bad points: GMP, subscription by investor type, profit and
revenue growth, debt, return on equity, valuation against peers, offer-for-sale share, promoter
holding). It is worked out from public data and is not investment advice.

**About allotment checks (older note):** KFintech, MUFG Intime (Link Intime) and other registrars put a
captcha on their allotment pages, so no app can legally check them silently in the background.
IPO Pulse does everything else: it alerts you, opens the right page, fills each PAN, and reads
"Allotted / Not allotted" from the page. You choose the IPO, type the captcha and tap Submit.

## Build the APK for free on GitHub (no Android Studio needed)

1. Create a free account at github.com and make a **new private repository** (e.g. `ipo-pulse`).
2. On a computer, unzip this project and upload **everything inside the `IPOPulse` folder**
   (including the hidden `.github` folder) to the repository: *Add file → Upload files*, drag the
   folder contents in, then *Commit changes*.
   - If the `.github` folder doesn't upload: *Add file → Create new file*, name it
     `.github/workflows/build-apk.yml`, paste the contents of that file, and commit.
3. Open the **Actions** tab. The "Build IPO Pulse APK" job starts automatically and takes ~5–8 minutes.
4. When it's green, open the **Releases** section on the repo's main page (on your phone works too)
   and download `IPO-Pulse-1.0.N.apk`.
5. On the phone, open the APK and allow "Install unknown apps" for your browser/files app when asked.

Every later commit builds a new version that installs **over** the old one, keeping your PANs.
Keep the repository **private**: it contains the app's signing key (`app/ipopulse-release.jks`).

Fonts (IBM Plex Sans and Plex Sans Condensed) are downloaded from Google Fonts during the build by
`scripts/fetch_fonts.py`. Commits with `[screens]` in the message also run the app on an Android
emulator and save screenshots to the `screens` branch; `[release]` publishes a Release.

### Or build with Android Studio
Run `python3 scripts/fetch_fonts.py` once first, then:
Open the `IPOPulse` folder in Android Studio (Ladybug or newer), let Gradle sync, then
*Build → Build App Bundle(s)/APK(s) → Build APK(s)*, or run `./gradlew assembleRelease`.

## After installing

1. Allow notifications when asked.
2. Add your PAN cards in the **PANs** tab.
3. On phones that kill background apps (Xiaomi, Oppo, Vivo, Realme, OnePlus, Samsung), go to
   *PANs → Battery settings* and set IPO Pulse to **Unrestricted**, otherwise alerts may be late.
4. Tap **Send a test alert** to confirm notifications work.

## Data sources

- IPO list, GMP, subscription, dates, financials, valuation: public pages on ipowatch.in
  (`app/src/main/java/com/ipopulse/app/data/Scraper.kt`, URLs in `Sources`). Parsing is based on
  column/row labels, so small layout changes don't break it. If the site changes heavily,
  update `Scraper.kt`.
- Allotment: the registrar's official site (KFintech, MUFG Intime, Bigshare, Cameo, Skyline,
  Maashitla, Purva) or BSE/NSE (`Registrars.kt`).

GMP is an unofficial grey-market indicator, not a guarantee of listing price. Not investment advice.

## Tech

Kotlin, Jetpack Compose (Material 3), WorkManager, Jsoup, kotlinx.serialization,
EncryptedSharedPreferences. minSdk 26 (Android 8.0+), targetSdk 35.

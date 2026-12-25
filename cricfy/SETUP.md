# Put CricFy online

The app needs one server that your whole group shares. This takes about 30 minutes, once. Both services below have a free plan. **You create both accounts yourself.**

The easy way: create the two accounts, then ask Claude to do the rest. The full steps are below if you want to do them by hand on a computer.

## 1. The server: Supabase

1. Create an account at supabase.com, then a **new project**. Region: **Mumbai**. Save the database password somewhere safe.
2. **SQL Editor:** run `server/migrations/001_init.sql`, then `server/migrations/002_lock.sql`.
3. **Storage:** make a bucket called `private`. Leave "Public" **off**.
4. On a computer with Node.js 22, in the `server` folder:
   ```
   npm install
   npm run build
   npx supabase login
   npx supabase secrets set APP_SECRET=<long random text> JOB_SECRET=<another one> --project-ref <PROJECT_REF>
   npx supabase functions deploy api --no-verify-jwt --project-ref <PROJECT_REF>
   ```
   `<PROJECT_REF>` is the short code in your project's web address.
5. **SQL Editor** again: open `server/supabase/schedule.sql`, fill in `<JOB_SECRET>` and `<PROJECT_REF>`, and run it. This sends the reminders every minute.
6. Check it: open `https://<PROJECT_REF>.supabase.co/functions/v1/api/v1/health`. You should see `"ok":true`.

The server address for the app is `https://<PROJECT_REF>.supabase.co/functions/v1/api`.

Good to know about the free plan:
- A project is **paused after a week without activity**. The every-minute job should count as activity, but check after the first week.
- There are **no automatic backups**. Once a week, save a copy: `npx supabase db dump --data-only -f backup.sql --db-url <database address>`.

## 2. Instant notifications: Firebase

Without this, CricFy still works: match reminders come from each phone, and other news is checked every 15 minutes. With it, everything arrives at once.

1. Create a project at console.firebase.google.com. Analytics can stay off.
2. **Add app → Android.** Package name: `app.cricfy`. Skip the config file download.
3. **Project settings → General:** note the *Project ID*, *Web API key* and *App ID*. **Cloud Messaging** tab: note the *Sender ID*.
4. **Project settings → Service accounts → Generate new private key.** This file is a **secret**. Never put it in GitHub or in a chat.
5. Give both to the server:
   ```
   npx supabase secrets set --project-ref <PROJECT_REF> FIREBASE_APP_CONFIG='{"apiKey":"…","appId":"…","projectId":"…","senderId":"…"}'
   npx supabase secrets set --project-ref <PROJECT_REF> FIREBASE_SERVICE_ACCOUNT="$(cat the-downloaded-file.json)"
   ```
6. In the app: **Profile → Check my reminders → Send a test notification.**

No new APK is needed. The app gets the public Firebase settings from your server.

## 3. The app

- Send the APK to your group. Everyone allows "install from this source" once, and types the server address once.
- Or build an APK that already knows the address: set `CRICFY_SERVER_URL` when building (see `README.md`).
- **Keep the signing key and its password in two safe places.** Every update must be signed with it. If it's lost, everyone has to uninstall and start again.

To tell people about an update: set `LATEST_APP_BUILD` to the new number and `DOWNLOAD_URL` to where the APK is. The app then shows "A new version is ready".

## Another host

Any Node.js 22 host with PostgreSQL works: `npm ci && npm run build && npm start`, with the settings named in `server/.env.example`. It creates its own tables and runs its own every-minute job, so it must not go to sleep.

## Before you share it widely

- Google is starting to require **registered developers**, also for APKs shared directly. It goes worldwide in 2027. For a group of friends there is a free "limited distribution" account for up to 50 devices.
- The screen "What we store and who sees it" should be checked against India's DPDP Act before you offer the app to people outside your group.

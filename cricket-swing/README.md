# Cricket Swing

Bat with your phone, play on your laptop, and see every movement of the bat. A website, nothing to install.

- `public/index.html`: laptop page (3D ground, movement tracker, QR code)
- `public/bat.html`: phone page (motion sensors)
- `public/bowl.html`, `public/js/bowl.js`, `public/js/aim.js`: the bowler's phone in a two-player match
- `public/js/match.js`: overs, wickets, wides, chase and result
- `public/js/batter.js`: the 3D batter, whose hands hold the bat where the phone points
- `public/js/motion.js`: phone orientation to bat pose, swing detection, clock sync
- `public/js/play.js`: ball types and their path, timing judgement, shots, ball flight
- `public/js/field.js`: field settings and fielding: running, catches, jumps, dives, slides, drops, throws and runs
- `public/js/players.js`, `public/js/human.js`: the 3D bowler, keeper and fielders (models in `public/players/`)
- `public/js/fieldmap.js`: drag-and-drop field setting
- `public/js/link.js`: direct phone-to-laptop link (WebRTC)
- `netlify/functions/signal.mts` (Netlify) and `api/signal.mjs` (Vercel, settings in `vercel.json`): introduces the two devices. Connection details are deleted once read; motion data never goes through it.

## Run and test
`npm install`, then `npm run dev` for http://localhost:8123. Phones need https, so use the live site for real swings.
`npm test` runs the logic tests. `node test/e2e.mjs timing`, `timing2`, `flow`, `look` and `match` run the pages in Chromium with simulated swings.

Power is measured against the player's own hard swings, so a full swing goes far whoever is batting. The next ball's path, the real ball and the replay all use the same path from `play.js`.

A catch only happens if the fielder can really get there: 0.13 to 0.42 s to react, 5.5 m/s² up to 7 m/s, plus a 0.55 m jump or a 2.1 m dive. Hard chances can be dropped.

Third party: player model and lighting credits are in `public/players/CREDITS.txt`; three.js r149 (MIT), qrcode-generator (MIT), Barlow Condensed and Inter (SIL OFL).

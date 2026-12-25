# Cricket Swing

Bat with your phone, play on your laptop, and see every movement of the bat. A website, nothing to install.

- `public/index.html`: laptop page (3D ground, movement tracker, QR code)
- `public/bat.html`: phone page (motion sensors)
- `public/bowl.html`, `public/js/bowl.js`, `public/js/aim.js`: the bowler's phone in a two-player match
- `public/js/match.js`: overs, wickets, wides, chase and result
- `public/js/batter.js`: the 3D batter, whose hands hold the bat where the phone points
- `public/js/motion.js`: phone orientation and movement to bat pose and hand position, swing detection, clock sync
- `public/js/feet.js`: footwork: across, forward and deep in the crease. The buttons (or the camera) move the batter; the phone moves the bat and hands
- `public/js/setup.js`: the bat setup: put your bat on the drawn one, and it learns your grip, where the bowler is and your reach
- `public/js/cam.js`, `public/js/cam-worker.js`: optional, the laptop's camera moves the batter with the player's own steps. Pictures stay in the browser; the worker refuses requests to any other site
- `public/js/mates.js`: the batting partner and the umpire
- `public/js/play.js`: ball types and their path (drag, swing, spin, bounce), bat-on-ball contact, blocks, pads, ball flight
- `public/js/field.js`: field settings and fielding: running, catches, jumps, dives, slides, drops, throws and runs
- `public/js/players.js`, `public/js/human.js`: the 3D bowler, keeper and fielders (models in `public/players/`)
- `public/js/scene.js`, `public/js/fx.js`: the stadium, crowd, big screens, cameras, dust, flames and fireworks
- `public/js/fieldmap.js`: drag-and-drop field setting
- `public/js/link.js`: direct phone-to-laptop link (WebRTC)
- `netlify/functions/signal.mts` (Netlify) and `api/signal.mjs` (Vercel, settings in `vercel.json`): introduces the two devices. Connection details are deleted once read; motion data never goes through it.

## Run and test
`npm install`, then `npm run dev` for http://localhost:8123. Phones need https, so use the live site for real swings.
`npm test` runs the logic tests. `node test/e2e.mjs timing`, `timing2`, `flow`, `look`, `match`, `setup` and `camera` run the pages in Chromium with simulated swings.

The bat is a real slab: the ball is hit where the blade's path crosses the ball's path, and the spot on the blade decides how well. The help setting (Easy, Normal, Pro) moves the bat a little towards the ball, because depth can't be judged on a flat screen. Hand position comes from adding up the pushes the phone feels, so it can be a few centimetres off.

Power is measured against the player's own hard swings, so a full swing goes far whoever is batting. The next ball's path, the real ball and the replay all use the same path from `play.js`.

A catch only happens if the fielder can really get there: 0.13 to 0.42 s to react, 5.5 m/s² up to 7 m/s, plus a 0.55 m jump or a 2.1 m dive. Hard chances can be dropped.

Third party: MediaPipe Tasks Vision and its lite pose model (Apache 2.0, in `public/vendor/pose/`); player model and lighting credits are in `public/players/CREDITS.txt`; three.js r149 (MIT), qrcode-generator (MIT), Barlow Condensed and Inter (SIL OFL).

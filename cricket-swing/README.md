# Cricket Swing (MVP)

Bat with your phone, play on your laptop, and see every movement of the bat. A website, nothing to install.

- `public/index.html`: laptop page (3D ground, movement tracker, QR code)
- `public/bat.html`: phone page (motion sensors)
- `public/js/motion.js`: phone orientation to bat pose, swing detection, clock sync
- `public/js/play.js`: deliveries, timing judgement, shots, ball flight
- `public/js/link.js`: direct phone-to-laptop link (WebRTC)
- `netlify/functions/signal.mts`: introduces the two devices. Connection details are deleted once read; motion data never goes through it.

## Run and test
`npm install`, then `npm run dev` for http://localhost:8123. Phones need https, so use the live site for real swings.
`npm test` runs the logic tests. `node test/e2e.mjs timing`, `flow` and `look` run both pages in Chromium with simulated swings.

Third party: three.js r149 (MIT), qrcode-generator (MIT), Barlow Condensed and Inter (SIL OFL).

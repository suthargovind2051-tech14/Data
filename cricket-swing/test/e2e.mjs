// Runs both pages in Chromium with fake motion sensors.
// Usage: node test/e2e.mjs <part: timing|timing2|flow|look> [baseUrl|local] [shotDir]   (parts are independent, run them side by side)
import { createRequire } from 'node:module'; import { makeDelivery } from '../public/js/play.js'; import { start } from './dev-server.mjs';
const { chromium } = createRequire('/')('playwright');
const part = process.argv[2] || 'timing', port = 8124 + ['timing', 'timing2', 'flow', 'look'].indexOf(part), local = !process.argv[3]?.startsWith('http');
const base = local ? `http://localhost:${port}` : process.argv[3], shots = process.argv[4], big = part === 'look';
const server = local ? await start(port) : null;
const b = await chromium.launch({ ...(!local && process.env.HTTPS_PROXY ? { proxy: { server: process.env.HTTPS_PROXY } } : {}), args: ['--use-gl=angle', '--use-angle=swiftshader', '--enable-unsafe-swiftshader', '--ignore-gpu-blocklist'] });
const lap = await (await b.newContext({ viewport: big ? { width: 1366, height: 768 } : { width: 700, height: 420 } })).newPage(), ph = await (await b.newContext({ viewport: { width: 390, height: 780 }, hasTouch: true, isMobile: true, permissions: ['accelerometer', 'gyroscope', 'magnetometer'] })).newPage();
const errs = []; for (const [n, p] of [['laptop', lap], ['phone', ph]]) { p.on('pageerror', e => errs.push(n + ': ' + e.message)); p.on('console', m => m.type() === 'error' && errs.push(n + ' console: ' + m.text())); }
await ph.addInitScript(() => {
  const D = Math.PI / 180, mul = (a, b) => [a[3]*b[0]+a[0]*b[3]+a[1]*b[2]-a[2]*b[1], a[3]*b[1]-a[0]*b[2]+a[1]*b[3]+a[2]*b[0], a[3]*b[2]+a[0]*b[1]-a[1]*b[0]+a[2]*b[3], a[3]*b[3]-a[0]*b[0]-a[1]*b[1]-a[2]*b[2]], ax = (v, d) => { const s = Math.sin(d*D/2); return [v[0]*s, v[1]*s, v[2]*s, Math.cos(d*D/2)]; };
  const euler = ([x, y, z, w]) => { // quaternion -> W3C alpha, beta, gamma
    const m = [1-2*(y*y+z*z), 2*(x*y-w*z), 2*(x*z+w*y), 2*(x*y+w*z), 1-2*(x*x+z*z), 2*(y*z-w*x), 2*(x*z-w*y), 2*(y*z+w*x), 1-2*(x*x+y*y)];
    return [Math.atan2(-m[1], m[4])/D, Math.asin(Math.max(-1, Math.min(1, m[7])))/D, Math.atan2(-m[6], m[8])/D]; };
  const S = window.sim = { flat: true, swingAt: null, side: 0, last: null };
  // toe angle: 0 down, positive towards the bowler; peak speed exactly at swingAt
  const angle = t => { if (S.swingAt === null) return 0; const u = t - S.swingAt; return u < -520 ? 0 : u < -220 ? -110 * (u + 520) / 300 : u < 180 ? -110 * Math.cos((u + 220) / 400 * Math.PI) : u < 900 ? 110 : u < 1400 ? 110 * (1 - (u - 900) / 500) : 0; };
  S.on = true;
  setInterval(() => { if (!S.on) return; const t = performance.now(), th = angle(t), q = S.flat ? [0, 0, 0, 1] : mul(ax([0, 0, 1], S.side), mul(ax([1, 0, 0], th), ax([1, 0, 0], -90))), [a, be, g] = euler(q);
    const w = S.last ? Math.abs(th - S.last.th) / (t - S.last.t) * 1000 : 0; S.last = { t, th };
    dispatchEvent(new DeviceMotionEvent('devicemotion', { interval: 16, rotationRate: { alpha: w, beta: 0, gamma: 0 }, acceleration: { x: w / 60, y: 0, z: 0 }, accelerationIncludingGravity: { x: w / 60, y: 9.81, z: 0 } })); dispatchEvent(new DeviceOrientationEvent('deviceorientation', { alpha: a, beta: be, gamma: g })); }, 16);
});
let fails = 0; const check = (n, ok, x = '') => { console.log(ok ? 'PASS' : 'FAIL', n, x); if (!ok) fails++; }, T = (p, s) => p.locator(s).textContent(), shot = (p, n) => shots && p.screenshot({ path: `${shots}/${n}.png` });
await lap.goto(base); await lap.waitForFunction(() => document.querySelector('#qr svg')); await shot(lap, '1-pair');
const code = await T(lap, '#code'); await ph.goto(`${base}/bat.html#${code}`); await shot(ph, 'p1-start');
await ph.click('#allow'); await ph.waitForSelector('#aim:not([hidden])', { timeout: 25000 }); check('phone and laptop connect', true); await shot(ph, 'p2-aim');
await ph.click('#ready'); await ph.waitForSelector('#play:not([hidden])'); await lap.waitForSelector('#pair', { state: 'hidden' });
await ph.evaluate(() => { sim.flat = false; }); await lap.waitForTimeout(1500);
check('bat hangs straight down', Number.parseInt(await T(lap, '#tLift')) <= 2, await T(lap, '#tLift')); check('live readings', Number(await T(lap, '#tRate')) > 35, await T(lap, '#tRate') + '/s, delay ' + await T(lap, '#tDelay') + ' ms'); await shot(lap, '2-guard');
const freeSwing = async () => { await ph.evaluate(() => { sim.swingAt = performance.now() + 700; }); await lap.waitForTimeout(2600); };
const RUN = 3735, arrive = makeDelivery({ type: 'fast', speed: .7, hand: -1, rnd: () => 0.5 }).arrive * 1000; await lap.selectOption('#ball', 'fast');
const ball = async (err, side = 0) => { const n = Number(await T(lap, '#balls'));
  // the bowler takes a fixed time from the first step to release, so the whole ball can be timed from the start of the run-up
  const go = ph.waitForFunction(([a, s]) => { if (document.querySelector('#big').textContent !== 'Bowler running in') return false; sim.side = s; if (a !== null) sim.swingAt = performance.now() + a; return true; }, [err === null ? null : RUN + arrive + err, side], { timeout: 40000, polling: 5 }); if (big) { await lap.waitForTimeout(1300); await shot(lap, '3a-path'); } await go; const t0 = Date.now(), at = async (ms, n) => { await lap.waitForTimeout(Math.max(0, t0 + RUN + ms - Date.now())); await shot(lap, n); };
  if (big) { await at(-1500, '3b-runup'); await at(arrive - 150, '3-impact'); await at(arrive + 600, '4-flight'); await lap.waitForFunction(() => cricket.state === 'over', null, { timeout: 30000 }); await lap.waitForTimeout(500); await shot(lap, '4b-trail'); }
  await lap.waitForFunction(k => Number(document.querySelector('#balls').textContent) > k, n, { timeout: 40000 }); const r = (await lap.locator('#log tbody tr').first().locator('td').allTextContents()).join(' | '); await ph.waitForFunction(() => document.querySelector('#big').textContent !== 'Watch the ball', null, { timeout: 15000 }); return r; };
await lap.evaluate(() => { Math.random = () => 0.5; }); // from here every ball is the same
const ms = r => { const m = r.match(/(\d+) ms (early|late)/); return m ? (m[2] === 'early' ? -1 : 1) * m[1] : NaN; };
const tap = s => lap.evaluate(q => document.querySelector(q).click(), s); let r;
if (part.startsWith('timing')) { await tap('[data-path=off]'); await tap('[data-field=attacking]'); await tap('#bowl'); }
// where the bowler is when each run-up begins
if (part.startsWith('timing')) await lap.evaluate(() => { window.runs = []; let was = ''; setInterval(() => { const s = cricket.state; if (s === 'run' && was !== 'run') runs.push(Math.round(cricket.bowler)); was = s; }, 10); });
if (part === 'timing') {
  r = await ball(0); check('on-time swing is hit', Math.abs(ms(r)) < 45 && /drive/i.test(r), r);
  r = await ball(250); check('late swing misses', /Miss|Bowled/.test(r) && ms(r) > 190, r);
}
if (part === 'timing2') {
  r = await ball(-70); check('early swing measured', ms(r) < -35 && ms(r) > -115, r);
  for (let i = 0; i < 5; i++) await tap('#move [data-move="1"]'); const far = await ball(0); check('too far across, out of reach', /Miss|Bowled/.test(far), far); await tap('#stance');
  const outs = Number(await T(lap, '#outs')); r = await ball(132); check('late edge is caught behind or in the slips', /edge/i.test(r) && /Caught/.test(r) && Number(await T(lap, '#outs')) === outs + 1, r);
  r = await ball(null); check('no swing, no shot', /No shot/.test(r), r);
}
if (part === 'flow') {
  await freeSwing(); await tap('#tabM'); await lap.waitForTimeout(500); check('practice swing logged once', (await lap.locator('#log tbody tr').count()) === 1, (await lap.locator('#log tbody tr').first().locator('td').allTextContents()).join(' | ')); await tap('#tabB');
  await ph.locator('[data-move="1"]').dispatchEvent('pointerdown'); await ph.locator('[data-move="1"]').dispatchEvent('pointerup'); await lap.waitForFunction(() => Math.abs(cricket.shift - .15) < .001, null, { timeout: 5000 }).catch(() => {}); check('phone + moves right', Math.abs(await lap.evaluate(() => cricket.shift) - .15) < .001 && (await T(ph, '#stance')) === '15 cm right', await T(ph, '#stance'));
  await lap.evaluate(() => document.activeElement.blur()); await lap.keyboard.press('-'); await lap.keyboard.press('ArrowLeft'); check('laptop keys move left', (await T(lap, '#stance')) === '15 cm left', await T(lap, '#stance')); await tap('#stance'); check('centre button', (await T(lap, '#stance')) === 'Centre');
  const [dl] = await Promise.all([lap.waitForEvent('download'), tap('#csvRaw')]); check('raw motion downloads', dl.suggestedFilename().endsWith('.csv'));
  await tap('#bowl'); check('bowling starts', (await T(lap, '#bowl')) === 'Pause bowling'); await tap('#bowl'); check('pause works', (await T(lap, '#bowl')) === 'Start bowling');
  await tap('#fieldBtn'); await tap('[data-field=attacking]'); check('field map opens with nine fielders', (await lap.locator('#map .man').count()) === 9 && (await lap.locator('#map .man text').allTextContents()).includes('Second slip'));
  const man = lap.locator('#map .man').first(); await man.focus(); for (let i = 0; i < 3; i++) await lap.keyboard.press('ArrowUp'); const own = await lap.evaluate(() => JSON.parse(localStorage.getItem('cs.field'))[0][1]); check('fielder moves and is saved', own === 9, String(own)); await tap('#fieldDone');
  await lap.reload(); await ph.waitForSelector('#aim:not([hidden])', { timeout: 30000 }).then(() => check('phone reconnects after laptop reload', true), () => check('phone reconnects after laptop reload', false));
}
if (part === 'look') { for (let i = 0; i < 3; i++) await tap('#move [data-move="-1"]'); await lap.waitForTimeout(900); await shot(lap, '2a-left'); await shot(ph, 'p4-play'); await tap('#stance'); await tap('#fieldBtn'); await lap.waitForTimeout(1500); await shot(lap, '2b-field'); await tap('#fieldDone'); await tap('#bowl'); r = await ball(0, -45); check('swing across goes to one side', !/Straight/.test(r), r); r = await ball(null); await shot(lap, '5-after'); await shot(ph, 'p3-result'); }
if (part.startsWith('timing')) { const z = await lap.evaluate(() => runs); check('the bowler runs in from his mark every ball', z.length >= 2 && z.every(v => v <= -34), z.join(', ')); }
check('no page errors', !errs.length, errs.join(' ; ')); console.log(fails ? `${part}: ${fails} failed` : `${part}: all passed`); process.exit(fails ? 1 : 0);

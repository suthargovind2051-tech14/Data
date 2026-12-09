// Renders each card in splash.html to PNG: node render_splash.js <outdir> <scale>
const { chromium } = require('playwright');
const fs = require('fs');
const out = process.argv[2], scale = +process.argv[3] || 1;
if (process.argv[2] !== "--pdf") (async () => {
  const b = await chromium.launch();
  const p = await b.newPage({ viewport: { width: 2350, height: 1200 }, deviceScaleFactor: scale });
  await p.goto('file://' + __dirname + '/splash.html', { waitUntil: 'networkidle' });
  await p.evaluate(() => document.fonts.ready);
  await p.waitForTimeout(500);
  fs.mkdirSync(out, { recursive: true });
  for (const id of fs.readFileSync(__dirname + '/splash-ids.txt', 'utf8').trim().split('\n'))
    await p.locator(`#${id} .card`).screenshot({ path: `${out}/${id}.png` });
  if (scale === 1) await p.screenshot({ path: `${out}/_overview.png`, fullPage: true });
  await b.close();
})();

// PDF export: node render_splash.js --pdf <html> <out.pdf>
if (process.argv[2] === '--pdf') (async () => {
  const b = await chromium.launch();
  const p = await b.newPage();
  await p.goto('file://' + __dirname + '/' + process.argv[3], { waitUntil: 'networkidle' });
  await p.evaluate(() => document.fonts.ready);
  await p.waitForTimeout(500);
  await p.pdf({ path: process.argv[4], printBackground: true, preferCSSPageSize: true });
  await b.close();
})();

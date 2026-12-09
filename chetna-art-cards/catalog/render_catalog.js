// node render_catalog.js <png-outdir> [scale]  -> page PNGs + Chetna-Art-Catalogue.pdf
const { chromium } = require('playwright');
const fs = require('fs');
const out = process.argv[2], scale = +process.argv[3] || 1;
(async () => {
  const b = await chromium.launch();
  const p = await b.newPage({ viewport: { width: 900, height: 1200 }, deviceScaleFactor: scale });
  await p.goto('file://' + __dirname + '/catalog.html', { waitUntil: 'networkidle' });
  await p.evaluate(() => document.fonts.ready);
  await p.waitForTimeout(600);
  fs.mkdirSync(out, { recursive: true });
  const pages = await p.locator('section.page').all();
  for (let i = 0; i < pages.length; i++) await pages[i].screenshot({ path: `${out}/page-${String(i + 1).padStart(2, '0')}.png` });
  if (process.argv[4] === 'pdf') await p.pdf({ path: __dirname + '/../Chetna-Art-Catalogue.pdf', printBackground: true, preferCSSPageSize: true });
  await b.close();
})();

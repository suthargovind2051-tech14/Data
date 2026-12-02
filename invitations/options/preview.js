const { chromium } = require('playwright'); const fs = require('fs');
const D = require('./designs'); const { TXT, W, H } = require('./lib');
const which = process.argv.slice(2).length ? process.argv.slice(2) : Object.keys(D);
(async () => {
  const b = await chromium.launch();
  for (const k of which) {
    const f = `${__dirname}/${k}.html`; fs.writeFileSync(f, D[k](TXT.en));
    const p = await b.newPage({ viewport: { width: W, height: H } });
    await p.goto('file://' + f, { waitUntil: 'networkidle' }); await p.evaluate(() => document.fonts.ready);
    console.log(k, await p.evaluate(() => { const c = document.querySelector('.c'); return [c.scrollHeight, c.clientHeight]; }));
    await p.screenshot({ path: `${__dirname}/${k}.png` }); await p.close();
  }
  await b.close();
})();

const { chromium } = require('playwright'); const fs = require('fs');
const names = [['royal', '1 — Royal Palace'], ['midnight', '2 — Midnight Diyas'], ['festive', '3 — Marigold Festive'], ['blackgold', '4 — Black & Gold Farsan']];
const OUT = '/home/user/Data/invitations/options';
(async () => {
  const b = await chromium.launch();
  const p = await b.newPage({ viewport: { width: 794, height: 1123 }, deviceScaleFactor: 1.5 });
  for (const [k, n] of names) {
    await p.goto(`file://${__dirname}/${k}.html`, { waitUntil: 'networkidle' }); await p.evaluate(() => document.fonts.ready);
    await p.screenshot({ path: `${OUT}/Option_${n[0]}_${k}.jpg`, type: 'jpeg', quality: 90 });
  }
  const html = `<html><body style="margin:0;background:#1a1a1a;font-family:Arial;padding:30px;display:grid;grid-template-columns:repeat(4,1fr);gap:24px;width:1800px">` +
    names.map(([k, n]) => `<div style="text-align:center;color:#fff;font-size:30px;font-weight:bold"><div style="margin-bottom:12px">Option ${n}</div><img src="${OUT}/Option_${n[0]}_${k}.jpg" style="width:100%;border-radius:6px;box-shadow:0 6px 20px #000"></div>`).join('') + `</body></html>`;
  fs.writeFileSync(__dirname + '/sheet.html', html);
  const q = await b.newPage({ viewport: { width: 1860, height: 700 } });
  await q.goto(`file://${__dirname}/sheet.html`, { waitUntil: 'load' });
  await q.screenshot({ path: `${OUT}/All_Options_Comparison.jpg`, type: 'jpeg', quality: 88, fullPage: true });
  await b.close();
})();

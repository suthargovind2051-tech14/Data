// Loads each registrar's public allotment page in a real browser and records how the form works:
// fields, dropdowns, whether a captcha is present, and the network call made on search (dummy PAN).
// Output: probe/probe.json + one screenshot per site. Runs in CI only.
import { chromium } from 'playwright';
import fs from 'node:fs';

const sites = {
  bigshare: 'https://ipo.bigshareonline.com/IPO_Status.html',
  kfin: 'https://ipostatus.kfintech.com/',
  mufg: 'https://in.mpms.mufg.com/Initial_Offer/public-issues.html',
  cameo: 'https://ipostatus.cameoindia.com/',
  skyline: 'https://www.skylinerta.com/ipo.php',
  maashitla: 'https://maashitla.com/allotment-status/public-issues',
  purva: 'https://www.purvashare.com/investor-service/ipo-query',
  bse: 'https://www.bseindia.com/investors/appli_check.aspx',
};
const DUMMY_PAN = 'ABCDE1234F';
fs.mkdirSync('probe', { recursive: true });
const browser = await chromium.launch();
const out = {};

for (const [key, url] of Object.entries(sites)) {
  const r = { url, requests: [], searchRequests: [] };
  const ctx = await browser.newContext({ userAgent: 'Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36' });
  const page = await ctx.newPage();
  let phase = 'load';
  page.on('request', (q) => {
    const t = q.resourceType();
    if (t === 'xhr' || t === 'fetch' || (t === 'document' && q.method() === 'POST')) {
      (phase === 'load' ? r.requests : r.searchRequests).push({ url: q.url(), method: q.method(), post: (q.postData() || '').slice(0, 600) });
    }
  });
  page.on('response', async (s) => {
    const t = s.request().resourceType();
    if (phase === 'search' && (t === 'xhr' || t === 'fetch' || t === 'document')) {
      let body = '';
      try { body = (await s.text()).slice(0, 800); } catch {}
      r.searchRequests.push({ response: s.url(), status: s.status(), body });
    }
  });
  try {
    await page.goto(url, { waitUntil: 'networkidle', timeout: 45000 });
  } catch (e) { r.loadError = String(e).slice(0, 200); }
  try {
    r.finalUrl = page.url();
    r.title = await page.title();
    r.form = await page.evaluate(() => {
      const vis = (e) => !!(e.offsetWidth || e.offsetHeight || e.getClientRects().length);
      const selects = [...document.querySelectorAll('select')].map((s) => ({
        id: s.id, name: s.name, visible: vis(s), count: s.options.length,
        options: [...s.options].slice(0, 8).map((o) => `${o.value}=${o.text.trim()}`),
      }));
      const inputs = [...document.querySelectorAll('input')].filter((i) => i.type !== 'hidden').map((i) => ({
        id: i.id, name: i.name, type: i.type, placeholder: i.placeholder, value: i.type === 'radio' ? i.value : '', visible: vis(i),
        label: (i.labels && i.labels[0] ? i.labels[0].innerText.trim() : ''),
      }));
      const buttons = [...document.querySelectorAll('button, input[type=submit], input[type=button], a.btn')].map((b) => (b.innerText || b.value || '').trim()).filter(Boolean).slice(0, 12);
      const captcha = {
        images: [...document.querySelectorAll('img')].map((i) => i.src).filter((s) => /captcha|cimage|verify|code/i.test(s)),
        recaptcha: !!document.querySelector('iframe[src*="recaptcha"], .g-recaptcha, iframe[src*="hcaptcha"], iframe[src*="turnstile"]'),
        text: /captcha/i.test(document.body.innerText),
        inputs: [...document.querySelectorAll('input')].filter((i) => /captcha|code|verif/i.test(i.id + i.name + i.placeholder)).map((i) => i.id || i.name),
      };
      const scripts = [...document.querySelectorAll('script[src]')].map((s) => s.src).slice(0, 15);
      return { selects, inputs, buttons, captcha, scripts };
    });
    await page.screenshot({ path: `probe/${key}-1.png`, fullPage: true });

    // Try a search with a dummy PAN: pick the first company, choose PAN mode, fill, submit.
    phase = 'search';
    r.attempt = await page.evaluate((pan) => {
      const log = [];
      const sel = [...document.querySelectorAll('select')];
      const company = sel.find((s) => s.options.length > 3);
      if (company) { company.selectedIndex = 1; company.dispatchEvent(new Event('change', { bubbles: true })); log.push('company=' + company.options[1].text.trim()); }
      for (const s of sel) {
        for (let i = 0; i < s.options.length; i++) {
          const t = (s.options[i].text + ' ' + s.options[i].value).toLowerCase();
          if (/\bpan\b/.test(t) && s.options.length < 8) { s.selectedIndex = i; s.dispatchEvent(new Event('change', { bubbles: true })); log.push('mode=' + s.options[i].text.trim()); }
        }
      }
      for (const r of document.querySelectorAll('input[type=radio]')) {
        const t = ((r.value || '') + ' ' + (r.id || '') + ' ' + (r.labels && r.labels[0] ? r.labels[0].innerText : '')).toLowerCase();
        if (/\bpan\b/.test(t)) { r.click(); log.push('radio=' + (r.id || r.value)); }
      }
      return log;
    }, DUMMY_PAN);
    await page.waitForTimeout(1500);
    r.attempt.push(...(await page.evaluate((pan) => {
      const log = [];
      const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set;
      for (const i of document.querySelectorAll('input')) {
        const t = (i.name + ' ' + i.id + ' ' + i.placeholder).toLowerCase();
        if (t.includes('pan') && !t.includes('company') && !t.includes('captcha')) {
          setter.call(i, pan); i.dispatchEvent(new Event('input', { bubbles: true })); i.dispatchEvent(new Event('change', { bubbles: true }));
          log.push('filled=' + (i.id || i.name));
        }
      }
      const btn = [...document.querySelectorAll('button, input[type=submit], input[type=button], a')]
        .find((b) => /search|submit|check|go\b/i.test((b.innerText || b.value || '').trim()));
      if (btn) { btn.click(); log.push('clicked=' + (btn.innerText || btn.value).trim()); }
      return log;
    }, DUMMY_PAN)));
    await page.waitForTimeout(6000);
    r.resultText = (await page.evaluate(() => document.body.innerText)).replace(/\s+/g, ' ').slice(0, 1500);
    r.dialogs = [];
    await page.screenshot({ path: `probe/${key}-2.png`, fullPage: true });
  } catch (e) { r.error = String(e).slice(0, 300); }
  out[key] = r;
  await ctx.close();
}
await browser.close();
fs.writeFileSync('probe/probe.json', JSON.stringify(out, null, 2));
console.log(JSON.stringify(out, null, 2).slice(0, 60000));

// KFin Technologies: record the page's own API calls and whether a captcha/token is part of the PAN search.
import { chromium } from 'playwright';
import fs from 'node:fs';

const PAN = 'ABCDE1234F';
fs.mkdirSync('probe', { recursive: true });
const browser = await chromium.launch();
const out = {};

for (const url of ['https://ipostatus.kfintech.com/', 'https://kosmic.kfintech.com/ipostatus/']) {
  const r = { url, net: [], log: [] };
  const ctx = await browser.newContext({ viewport: { width: 1280, height: 900 } });
  const page = await ctx.newPage();
  page.on('request', (q) => {
    const t = q.resourceType();
    if (t === 'xhr' || t === 'fetch') r.net.push({ url: q.url(), method: q.method(), headers: Object.keys(q.headers()).join(','), post: (q.postData() || '').slice(0, 600) });
  });
  page.on('response', async (s) => {
    const t = s.request().resourceType();
    if (t === 'xhr' || t === 'fetch') { let b = ''; try { b = (await s.text()).slice(0, 900); } catch {} r.net.push({ response: s.url(), status: s.status(), body: b }); }
  });
  try {
    await page.goto(url, { waitUntil: 'domcontentloaded', timeout: 60000 });
    await page.waitForTimeout(12000);
    r.finalUrl = page.url();
    await page.screenshot({ path: `probe/kfin-${out[url] ? 2 : 1}-load.png`, fullPage: true });
    r.dom = await page.evaluate(() => ({
      text: document.body.innerText.replace(/\s+/g, ' ').slice(0, 800),
      roles: [...document.querySelectorAll('[role]')].map((e) => `${e.getAttribute('role')}:${(e.innerText || '').trim().slice(0, 40)}`).slice(0, 40),
      inputs: [...document.querySelectorAll('input')].map((i) => `${i.id}|${i.name}|${i.type}|${i.placeholder}|${i.value}`),
      captcha: {
        canvas: document.querySelectorAll('canvas').length,
        imgs: [...document.querySelectorAll('img')].map((i) => i.src).filter((s) => /captcha|data:image/i.test(s)).length,
        recaptcha: !!document.querySelector('iframe[src*="recaptcha"], .g-recaptcha, script[src*="recaptcha"], iframe[src*="hcaptcha"], iframe[src*="turnstile"]'),
        words: /captcha/i.test(document.body.innerHTML),
      },
      scripts: [...document.querySelectorAll('script[src]')].map((s) => s.src),
    }));
    // Open the company picker
    const opener = page.locator('[role="combobox"], [aria-haspopup="listbox"], .MuiSelect-select, .MuiAutocomplete-input').first();
    if (await opener.count()) {
      await opener.click({ timeout: 10000 }).catch((e) => r.log.push('open failed ' + e));
      await page.waitForTimeout(2000);
      const opts = page.locator('[role="option"]');
      r.log.push('options ' + (await opts.count()));
      r.log.push((await opts.allInnerTexts().catch(() => [])).slice(0, 10).join(' | '));
      if (await opts.count()) await opts.first().click().catch((e) => r.log.push('pick failed ' + e));
    } else r.log.push('no picker found');
    await page.waitForTimeout(1000);
    await page.locator('input[type=radio][value*="pan" i], input[type=radio]').nth(2).check().catch((e) => r.log.push('radio ' + e));
    await page.locator('input[placeholder*="PAN" i]').fill(PAN).catch((e) => r.log.push('fill ' + e));
    await page.waitForTimeout(1500);
    r.afterFill = await page.evaluate(() => ({
      text: document.body.innerText.replace(/\s+/g, ' ').slice(0, 600),
      captchaWords: /captcha/i.test(document.body.innerHTML),
      canvas: document.querySelectorAll('canvas').length,
      recaptcha: !!document.querySelector('iframe[src*="recaptcha"], .g-recaptcha, iframe[src*="hcaptcha"], iframe[src*="turnstile"]'),
    }));
    await page.screenshot({ path: `probe/kfin-filled.png`, fullPage: true });
    await page.getByRole('button', { name: /submit/i }).click({ timeout: 10000 }).catch((e) => r.log.push('submit ' + e));
    await page.waitForTimeout(6000);
    r.result = (await page.evaluate(() => document.body.innerText)).replace(/\s+/g, ' ').slice(0, 800);
    await page.screenshot({ path: `probe/kfin-result.png`, fullPage: true });
  } catch (e) { r.error = String(e).slice(0, 300); }
  out[url] = r;
  await ctx.close();
}
await browser.close();
fs.writeFileSync('probe/probe-kfin.json', JSON.stringify(out, null, 2));
console.log(JSON.stringify(out, null, 2).slice(0, 40000));

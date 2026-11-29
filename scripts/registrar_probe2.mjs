// Second pass: site-specific steps for KFin, Maashitla, Purva and Cameo (dummy PAN only).
import { chromium } from 'playwright';
import fs from 'node:fs';

const PAN = 'ABCDE1234F';
fs.mkdirSync('probe', { recursive: true });
const browser = await chromium.launch();
const out = {};

async function run(key, url, steps) {
  const r = { url, net: [] };
  const ctx = await browser.newContext({ userAgent: 'Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36' });
  const page = await ctx.newPage();
  page.on('request', (q) => {
    const t = q.resourceType();
    if (t === 'xhr' || t === 'fetch' || (t === 'document' && q.method() === 'POST')) r.net.push({ url: q.url(), method: q.method(), post: (q.postData() || '').slice(0, 500) });
  });
  page.on('response', async (s) => {
    const t = s.request().resourceType();
    if (t === 'xhr' || t === 'fetch') { let b = ''; try { b = (await s.text()).slice(0, 700); } catch {} r.net.push({ response: s.url(), status: s.status(), body: b }); }
  });
  try {
    await page.goto(url, { waitUntil: 'networkidle', timeout: 45000 });
    r.finalUrl = page.url();
    r.log = await steps(page);
    await page.waitForTimeout(5000);
    r.text = (await page.evaluate(() => document.body.innerText)).replace(/\s+/g, ' ').slice(0, 1500);
    r.captcha = await page.evaluate(() => ({
      canvas: document.querySelectorAll('canvas').length,
      imgs: [...document.querySelectorAll('img')].map((i) => i.src).filter((s) => /captcha|code|verify|data:image/i.test(s)).slice(0, 5),
      recaptcha: !!document.querySelector('iframe[src*="recaptcha"], .g-recaptcha, iframe[src*="hcaptcha"], iframe[src*="turnstile"]'),
      inputs: [...document.querySelectorAll('input')].map((i) => `${i.id}|${i.name}|${i.placeholder}|${i.type}`).slice(0, 20),
      forms: [...document.querySelectorAll('form')].map((f) => `${f.method} ${f.action}`),
      inline: [...document.querySelectorAll('script:not([src])')].map((s) => s.textContent).join('\n').match(/(ajax|fetch|\$\.post|url\s*:)[^\n]{0,160}/gi)?.slice(0, 10) || [],
    }));
    await page.screenshot({ path: `probe/${key}.png`, fullPage: true });
  } catch (e) { r.error = String(e).slice(0, 300); }
  out[key] = r;
  await ctx.close();
}

await run('kfin', 'https://ipostatus.kfintech.com/', async (page) => {
  const log = [];
  const combo = page.locator('[role="combobox"], .MuiSelect-select, input').first();
  await combo.click().catch((e) => log.push('combo click failed ' + e));
  await page.waitForTimeout(1500);
  const opts = page.locator('li[role="option"]');
  log.push('options=' + (await opts.count()));
  log.push('first options=' + (await opts.allInnerTexts().catch(() => [])).slice(0, 6).join(' | '));
  if (await opts.count() > 1) await opts.nth(1).click();
  await page.waitForTimeout(800);
  await page.getByLabel('PAN', { exact: true }).check().catch(() => log.push('pan radio not found by label'));
  await page.getByPlaceholder(/PAN/i).fill(PAN).catch((e) => log.push('fill failed ' + e));
  await page.waitForTimeout(800);
  log.push('html-after-fill=' + (await page.evaluate(() => document.body.innerText.replace(/\s+/g, ' ').slice(0, 600))));
  await page.getByRole('button', { name: /submit/i }).click().catch((e) => log.push('submit failed ' + e));
  return log;
});

await run('maashitla', 'https://maashitla.com/allotment-status/public-issues', async (page) => {
  const log = [];
  await page.selectOption('select', { index: 1 }).catch((e) => log.push('select failed ' + e));
  await page.check('input[type=radio][value=pan]').catch(() => page.getByLabel('PAN').check().catch((e) => log.push('radio failed ' + e)));
  await page.fill('#identifier', PAN).catch((e) => log.push('fill failed ' + e));
  await page.getByRole('button', { name: /search/i }).click().catch((e) => log.push('click failed ' + e));
  return log;
});

await run('purva', 'https://www.purvashare.com/investor-service/ipo-query', async (page) => {
  const log = [];
  log.push('companies=' + (await page.locator('select option').count()));
  await page.fill('#panNumber', PAN).catch((e) => log.push('fill failed ' + e));
  await page.getByRole('button', { name: /search/i }).click().catch((e) => log.push('click failed ' + e));
  return log;
});

for (const u of ['https://ipostatus1.cameoindia.com/', 'https://ipo.cameoindia.com/', 'https://www.cameoindia.com/ipo-status', 'https://cameoindia.com/']) {
  await run('cameo ' + u, u, async (page) => [await page.title()]);
}

await browser.close();
fs.writeFileSync('probe/probe2.json', JSON.stringify(out, null, 2));
console.log(JSON.stringify(out, null, 2).slice(0, 60000));

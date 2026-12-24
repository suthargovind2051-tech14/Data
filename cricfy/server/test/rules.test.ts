import { test } from 'node:test';
import assert from 'node:assert/strict';
import { writeFileSync } from 'node:fs';
import * as r from '../src/rules.ts';
import { words } from '../src/events.ts';

const free = (n: number) => Array<null>(n).fill(null);

test('T28 examples A to F: the sums', () => {
  assert.equal(r.boxTotal(1500, 180), 4500);
  assert.deepEqual(r.split(4500, free(10)).shares, Array(10).fill(450)); // A
  assert.deepEqual(r.split(4500, free(11)).shares, [410, ...Array(10).fill(409)]); // B
  assert.deepEqual(r.split(4500, free(7)).shares, [643, 643, 643, 643, 643, 643, 642]); // C
  assert.deepEqual(r.split(4500, free(9)).shares, Array(9).fill(500)); // D
  assert.equal(r.boxTotal(1500, 150), 3750); // F
  assert.equal(r.boxTotal(1, 30), 1); // exactly half rounds up
  assert.equal(r.boxTotal(1, 29), 0);
});

test('T29 1 to 30 players, 1,000 random totals: always exact, never more than ₹1 apart', () => {
  for (let n = 1; n <= 30; n++) for (let i = 0; i < 1000; i++) {
    const total = 1 + Math.floor(Math.random() * 1_000_000), { shares } = r.split(total, free(n));
    assert.equal(shares.reduce((a, b) => a + b, 0), total);
    assert.ok(Math.max(...shares) - Math.min(...shares) <= 1);
  }
});

test('T31 shares typed by hand', () => {
  assert.deepEqual(r.split(4500, [200, ...free(9)]), { problem: 0, shares: [200, 478, 478, 478, 478, 478, 478, 478, 477, 477] });
  assert.equal(r.split(500, [200, 150]).problem, 150);
  assert.equal(r.split(500, [400, 250]).problem, -150);
  assert.equal(r.split(500, [600, null]).problem, -100);
  assert.equal(r.split(500, [250, 250]).problem, 0);
});

test('reminder times and quiet hours', () => {
  const next = (t: string, q = true) => r.nextReminder(new Date(`${t}+05:30`), q).toISOString();
  const ist = (t: string) => new Date(`${t}+05:30`).toISOString();
  assert.equal(next('2027-01-02T22:15:00'), ist('2027-01-03T08:00:00'));
  assert.equal(next('2027-01-02T22:15:00', false), ist('2027-01-03T00:15:00'));
  assert.equal(next('2027-01-02T21:00:00'), ist('2027-01-03T08:00:00'));
  assert.equal(next('2027-01-02T20:59:00'), ist('2027-01-02T22:59:00'));
  assert.equal(next('2027-01-03T05:59:00'), ist('2027-01-03T08:00:00'));
  assert.equal(next('2027-01-03T06:00:00'), ist('2027-01-03T08:00:00'));
  assert.equal(next('2027-12-31T22:00:00'), ist('2028-01-01T08:00:00'));
});

test('T2 T3 what people type', () => {
  for (const p of ['+91 98765 43210', '098765 43210', '919876543210', '98765-43210', '9876543210']) assert.equal(r.cleanPhone(p), '+919876543210');
  for (const p of ['5876543210', '987654321', '', '+1 9876543210', null]) assert.equal(r.cleanPhone(p), null);
  assert.equal(r.cleanUpi(' arjun @okbank '), 'arjun@okbank');
  for (const u of ['rahul', 'a@bank', 'rahul@1bank', 'ra hul', 'rahul@bank.com']) assert.equal(r.cleanUpi(u), null);
  assert.equal(r.cleanAge(17), null); assert.equal(r.cleanAge(18), 18); assert.equal(r.cleanAge(101), null); assert.equal(r.cleanAge(20.5), null);
  assert.equal(r.cleanName('  अर्जुन  '), 'अर्जुन'); assert.equal(r.cleanName("O'Neil Jr."), "O'Neil Jr."); assert.equal(r.cleanName('A'), null); assert.equal(r.cleanName('Bob99'), null); assert.equal(r.cleanName('...'), null);
  assert.equal(r.cleanUsername('Arjun_11'), 'arjun_11'); assert.equal(r.cleanUsername('1arjun'), null); assert.equal(r.cleanUsername('ab'), null);
});

test('T11 only Google Maps links', () => {
  for (const u of ['https://maps.app.goo.gl/x', 'https://goo.gl/maps/x', 'https://www.google.com/maps/place/x', 'https://google.com/maps?q=1', 'https://maps.google.com/?q=1']) assert.ok(r.cleanMapUrl(u), u);
  for (const u of ['http://maps.google.com', 'https://evil.com/maps', 'https://goo.gl/x', 'https://google.com/search', 'https://google.com/mapsevil', 'https://maps.google.com.evil.com/', 'https://a@maps.google.com/', 'javascript:alert(1)', 'https://maps.google.com:8443/'])
    assert.equal(r.cleanMapUrl(u), null, u);
});

test('dates and money read the Indian way', () => {
  const a = new Date('2027-01-02T19:00:00+05:30'), b = new Date('2027-01-02T22:00:00+05:30'), c = new Date('2027-01-03T01:00:00+05:30');
  assert.equal(r.fmtDate(a), 'Sat 2 Jan'); assert.equal(r.fmtTime(a), '7:00 PM');
  assert.equal(r.fmtRange(a, b), '7:00 to 10:00 PM'); assert.equal(r.fmtRange(b, c), '10:00 PM to 1:00 AM');
  assert.equal(r.fmtMoney(100000), '₹1,00,000'); assert.equal(r.weekday(a), 'sat');
  assert.equal(r.weekday(new Date('2027-01-02T00:30:00+05:30')), 'sat'); // still Friday in UTC
});

test('13.3 the exact words', () => {
  const v = { host: 'Arjun', venue: 'Green Galaxy', start: new Date('2027-01-02T19:00:00+05:30'), end: new Date('2027-01-02T22:00:00+05:30'), n: 10, amount: 450, upi: 'arjun@okbank' };
  assert.deepEqual(words('match_2h', v), { title: 'Match in 2 hours. Be on time!', body: 'Green Galaxy, 7:00 to 10:00 PM. 10 are in.' });
  assert.deepEqual(words('pay_reminder', v), { title: 'Kindly pay ₹450 to Arjun', body: 'For Green Galaxy, Sat 2 Jan. UPI ID: arjun@okbank. Or scan the QR below.' });
  assert.deepEqual(words('bill_posted', v), { title: 'Your share is ₹450', body: 'Green Galaxy, Sat 2 Jan. Pay Arjun at arjun@okbank.' });
  assert.deepEqual(words('pay_reminder', { amount: 900, count: 2 }), { title: 'You have ₹900 left to pay', body: 'For 2 matches. Tap to see each one.' });
});

test('T36 hidden data is removed from pictures, and fakes are refused', () => {
  const enc = (s: string) => new TextEncoder().encode(s);
  assert.equal(r.cleanImage(enc('<svg onload=alert(1)>')), null);
  assert.equal(r.cleanImage(new Uint8Array([0xff, 0xd8, 0xff])), null);
  assert.equal(r.cleanImage(new Uint8Array()), null);
  // PNG with a text chunk
  const chunk = (t: string, d: Uint8Array) => { const o = new Uint8Array(12 + d.length); new DataView(o.buffer).setUint32(0, d.length); o.set(enc(t), 4); o.set(d, 8); return o; };
  const parts = [new Uint8Array([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]), chunk('IHDR', new Uint8Array(13)), chunk('tEXt', enc('SECRETPLACE')), chunk('eXIf', enc('SECRETPLACE')), chunk('IDAT', new Uint8Array(5)), chunk('IEND', new Uint8Array(0)), enc('SECRETPLACE')];
  const png = r.cleanImage(new Uint8Array(Buffer.concat(parts)))!;
  assert.equal(png.type, 'image/png'); assert.ok(!Buffer.from(png.bytes).includes('SECRETPLACE'));
  // WebP with EXIF
  const riff = (t: string, d: Uint8Array) => { const o = new Uint8Array(8 + d.length + (d.length & 1)); o.set(enc(t)); new DataView(o.buffer).setUint32(4, d.length, true); o.set(d, 8); return o; };
  const x = new Uint8Array(10); x[0] = 0x08;
  const inner = Buffer.concat([riff('VP8X', x), riff('VP8 ', new Uint8Array(7)), riff('EXIF', enc('SECRETPLACE'))]);
  const head = Buffer.from('RIFF\0\0\0\0WEBP', 'latin1'); head.writeUInt32LE(inner.length + 4, 4);
  const webp = r.cleanImage(new Uint8Array(Buffer.concat([head, inner])))!;
  assert.equal(webp.type, 'image/webp'); assert.ok(!Buffer.from(webp.bytes).includes('SECRETPLACE')); assert.equal(webp.bytes[20], 0);
  assert.equal(Buffer.from(webp.bytes).readUInt32LE(4), webp.bytes.length - 8);
});

// The app works out the same preview, so both sides are checked against the same answers.
if (process.env.WRITE_VECTORS) {
  const cases = [];
  for (let i = 0; i < 200; i++) {
    const n = 1 + (i % 30), total = 1 + ((i * 7919) % 100000), fixed = Array.from({ length: n }, (_, k) => (i % 4 === 0 && k % 3 === 1 ? (k * 37) % 300 : null));
    cases.push({ total, fixed, ...r.split(total, fixed) });
  }
  writeFileSync(process.env.WRITE_VECTORS, JSON.stringify(cases));
}

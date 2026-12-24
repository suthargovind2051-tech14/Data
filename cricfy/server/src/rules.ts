// The rules of the app with no database and no network, so they can be tested on their own.
import { config, TZ_OFFSET_MS } from './config.ts';

export const MIN = 60_000;
export const HOUR = 3600_000;
export const DAY = 24 * HOUR;

// ---------- money ----------

export function boxTotal(ratePerHour: number, minutes: number): number {
  return Math.floor((ratePerHour * minutes + 30) / 60); // round half up, whole rupees
}

export type SplitResult = { shares: number[]; problem: 0 | number };

/**
 * Splits `total` between people who are already in paying order.
 * `fixed[i]` is a share typed by hand, or null. `problem` is what is still to assign:
 * above 0 means rupees missing, below 0 means rupees too many. The shares are only valid at 0.
 */
export function split(total: number, fixed: (number | null)[]): SplitResult {
  const free = fixed.filter((f) => f === null).length;
  const rest = total - fixed.reduce<number>((a, f) => a + (f ?? 0), 0);
  if (rest < 0 || (free === 0 && rest !== 0)) return { shares: fixed.map((f) => f ?? 0), problem: rest };
  const base = free ? Math.floor(rest / free) : 0;
  let extra = free ? rest % free : 0;
  return { shares: fixed.map((f) => (f !== null ? f : extra-- > 0 ? base + 1 : base)), problem: 0 };
}

export const outstanding = (d: { amount: number; confirmed_amount: number; returned_amount: number }) =>
  d.amount - d.confirmed_amount + d.returned_amount;

// ---------- time ----------

/** The same instant with its IST wall clock readable through the UTC getters. */
const ist = (t: Date) => new Date(t.getTime() + TZ_OFFSET_MS);
const fromIst = (y: number, m: number, d: number, h: number) => new Date(Date.UTC(y, m, d, h) - TZ_OFFSET_MS);

export function outOfQuietHours(t: Date): Date {
  const l = ist(t);
  const h = l.getUTCHours();
  if (h >= config.QUIET_START_HOUR) return fromIst(l.getUTCFullYear(), l.getUTCMonth(), l.getUTCDate() + 1, config.QUIET_END_HOUR);
  if (h < config.QUIET_END_HOUR) return fromIst(l.getUTCFullYear(), l.getUTCMonth(), l.getUTCDate(), config.QUIET_END_HOUR);
  return t;
}

export function nextReminder(from: Date, quietHours: boolean): Date {
  const t = new Date(from.getTime() + config.REMINDER_GAP_HOURS * HOUR);
  return quietHours && config.QUIET_HOURS_ENABLED ? outOfQuietHours(t) : t;
}

/** 10:00 AM IST on the day after `t`. */
export function nextMorning(t: Date): Date {
  const l = ist(t);
  return fromIst(l.getUTCFullYear(), l.getUTCMonth(), l.getUTCDate() + 1, 10);
}

const DAYS = ['sun', 'mon', 'tue', 'wed', 'thu', 'fri', 'sat'] as const;
export const weekday = (t: Date) => DAYS[ist(t).getUTCDay()];
const DAY_NAMES = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];
const MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];

export const fmtDate = (t: Date) => `${DAY_NAMES[ist(t).getUTCDay()]} ${ist(t).getUTCDate()} ${MONTHS[ist(t).getUTCMonth()]}`;
export function fmtTime(t: Date): string {
  const h = ist(t).getUTCHours();
  return `${h % 12 || 12}:${String(ist(t).getUTCMinutes()).padStart(2, '0')} ${h < 12 ? 'AM' : 'PM'}`;
}
/** "7:00 to 10:00 PM", or "10:00 PM to 1:00 AM" when AM and PM differ. */
export function fmtRange(a: Date, b: Date): string {
  const x = fmtTime(a), y = fmtTime(b);
  return x.slice(-2) === y.slice(-2) && b.getTime() - a.getTime() < 12 * HOUR ? `${x.slice(0, -3)} to ${y}` : `${x} to ${y}`;
}
export const fmtMoney = (n: number) => `₹${n.toLocaleString('en-IN')}`;

// ---------- what people type ----------

const NAME = /^[\p{L}\p{M} .'’-]{2,40}$/u;
export const cleanName = (v: unknown) => {
  const s = typeof v === 'string' ? v.trim().replace(/\s+/g, ' ') : '';
  return NAME.test(s) && /\p{L}/u.test(s) && [...s].length <= 40 ? s : null;
};
export const cleanUsername = (v: unknown) => {
  const s = typeof v === 'string' ? v.trim().toLowerCase() : '';
  return /^[a-z][a-z0-9_]{2,19}$/.test(s) && !s.startsWith('deleted_') ? s : null;
};
export const cleanAge = (v: unknown) => (Number.isInteger(v) && (v as number) >= config.MIN_AGE && (v as number) <= 100 ? (v as number) : null);
export const cleanUpi = (v: unknown) => {
  const s = typeof v === 'string' ? v.replace(/\s+/g, '') : '';
  return /^[A-Za-z0-9._-]{2,256}@[A-Za-z][A-Za-z0-9]{1,63}$/.test(s) ? s : null;
};
/** Accepts a pasted number with +91, 91 or 0 in front. Returns +91XXXXXXXXXX. */
export const cleanPhone = (v: unknown) => {
  let s = typeof v === 'string' ? v.replace(/[^\d+]/g, '') : '';
  if (s.startsWith('+91')) s = s.slice(3);
  s = s.replace(/\+/g, '');
  if (s.length === 12 && s.startsWith('91')) s = s.slice(2);
  if (s.length === 11 && s.startsWith('0')) s = s.slice(1);
  return /^[6-9]\d{9}$/.test(s) ? `+91${s}` : null;
};
export const cleanMapUrl = (v: unknown): string | null => {
  if (typeof v !== 'string' || v.length > 1000) return null;
  let u: URL;
  try { u = new URL(v.trim()); } catch { return null; }
  if (u.protocol !== 'https:' || u.username || u.password || u.port) return null;
  const maps = u.pathname === '/maps' || u.pathname.startsWith('/maps/');
  const ok = u.hostname === 'maps.app.goo.gl' || u.hostname === 'maps.google.com' ||
    (['goo.gl', 'www.google.com', 'google.com'].includes(u.hostname) && maps);
  return ok ? u.toString() : null;
};

// ---------- pictures ----------

export type ImageKind = 'image/jpeg' | 'image/png' | 'image/webp';

const u32 = (b: Uint8Array, i: number) => ((b[i] << 24) | (b[i + 1] << 16) | (b[i + 2] << 8) | b[i + 3]) >>> 0;
const tag = (b: Uint8Array, i: number) => String.fromCharCode(b[i], b[i + 1], b[i + 2], b[i + 3]);
const join = (parts: Uint8Array[]) => {
  const out = new Uint8Array(parts.reduce((n, p) => n + p.length, 0));
  let at = 0;
  for (const p of parts) { out.set(p, at); at += p.length; }
  return out;
};

/**
 * Writes a picture again with only the parts needed to draw it. Location, camera details,
 * comments and anything glued to the end are dropped. Returns null when it isn't really
 * a JPEG, PNG or WebP, whatever its file name says.
 */
export function cleanImage(b: Uint8Array): { type: ImageKind; bytes: Uint8Array } | null {
  try {
    if (b[0] === 0xff && b[1] === 0xd8) return cleanJpeg(b);
    if (u32(b, 0) === 0x89504e47 && u32(b, 4) === 0x0d0a1a0a) return cleanPng(b);
    if (tag(b, 0) === 'RIFF' && tag(b, 8) === 'WEBP') return cleanWebp(b);
  } catch { /* cut short or damaged */ }
  return null;
}

function cleanJpeg(b: Uint8Array) {
  const parts = [b.subarray(0, 2)];
  let i = 2, frame = false;
  while (i < b.length) {
    if (b[i] !== 0xff) return null;
    while (b[i + 1] === 0xff) i++;
    const m = b[i + 1];
    if (m === 0xd9) { parts.push(b.subarray(i, i + 2)); return frame ? { type: 'image/jpeg' as const, bytes: join(parts) } : null; }
    const len = (b[i + 2] << 8) | b[i + 3];
    if (!(len >= 2) || i + 2 + len > b.length) return null;
    // Keep tables, frames and scans, plus APP14, which says how the colours are stored.
    const appOrComment = (m >= 0xe0 && m <= 0xef && m !== 0xee) || m === 0xfe;
    if (m >= 0xc0 && m <= 0xcf && m !== 0xc4 && m !== 0xc8 && m !== 0xcc) frame = true;
    if (!appOrComment) parts.push(b.subarray(i, i + 2 + len));
    i += 2 + len;
    if (m === 0xda) {
      const from = i;
      while (i < b.length && !(b[i] === 0xff && b[i + 1] !== 0 && !(b[i + 1] >= 0xd0 && b[i + 1] <= 0xd7) && b[i + 1] !== 0xff)) i++;
      parts.push(b.subarray(from, i));
    }
  }
  return null;
}

function cleanPng(b: Uint8Array) {
  const keep = new Set(['IHDR', 'PLTE', 'tRNS', 'IDAT', 'IEND', 'gAMA', 'sRGB']);
  const parts = [b.subarray(0, 8)];
  let i = 8, data = false;
  while (i + 12 <= b.length) {
    const end = i + 12 + u32(b, i);
    if (end > b.length) return null;
    const t = tag(b, i + 4);
    if (i === 8 && t !== 'IHDR') return null;
    if (keep.has(t)) parts.push(b.subarray(i, end));
    if (t === 'IDAT') data = true;
    if (t === 'IEND') return data ? { type: 'image/png' as const, bytes: join(parts) } : null;
    i = end;
  }
  return null;
}

function cleanWebp(b: Uint8Array) {
  const keep = new Set(['VP8 ', 'VP8L', 'VP8X', 'ALPH', 'ANIM', 'ANMF']);
  const parts: Uint8Array[] = [];
  let i = 12, data = false;
  while (i + 8 <= b.length) {
    const size = (b[i + 4] | (b[i + 5] << 8) | (b[i + 6] << 16) | (b[i + 7] << 24)) >>> 0;
    const end = i + 8 + size + (size & 1);
    if (i + 8 + size > b.length) return null;
    const t = tag(b, i);
    if (keep.has(t)) {
      let c = b.slice(i, Math.min(end, b.length));
      if (t === 'VP8X') c[8] &= ~(0x20 | 0x08 | 0x04); // colour profile, EXIF and XMP are gone
      if (size & 1 && c.length < end - i) c = join([c, new Uint8Array(1)]);
      parts.push(c);
      if (t !== 'VP8X' && t !== 'ALPH' && t !== 'ANIM') data = true;
    }
    i = end;
  }
  if (!data) return null;
  const body = join(parts), head = b.slice(0, 12), n = body.length + 4;
  head.set([n & 255, (n >> 8) & 255, (n >> 16) & 255, (n >> 24) & 255], 4);
  return { type: 'image/webp' as const, bytes: join([head, body]) };
}

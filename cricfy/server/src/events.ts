// One row in `events` for each person and each thing worth telling them.
// The row is written in the same transaction as the change that caused it.
import type { Services, Tx } from './core.ts';
import { APP_NAME, config } from './config.ts';
import { fmtDate, fmtMoney, fmtRange, fmtTime, HOUR, MIN, outstanding } from './rules.ts';

export type EventType =
  | 'friend_request' | 'friend_accepted' | 'match_invite' | 'match_time_changed' | 'match_venue_changed'
  | 'match_cancelled' | 'match_removed' | 'vote_changed' | 'late_out' | 'nudge' | 'match_2h' | 'match_1h'
  | 'add_cost' | 'bill_posted' | 'bill_changed' | 'pay_reminder' | 'proof_sent' | 'proof_approved'
  | 'proof_rejected' | 'upi_changed' | 'settled' | 'test';

type V = {
  name?: string; host?: string; venue?: string; start?: Date; end?: Date; reason?: string | null; vote?: string;
  n?: number; m?: number; amount?: number; upi?: string; count?: number; ask?: boolean; now?: Date;
};

/** The exact words of section 13.3. */
export function words(type: EventType, v: V): { title: string; body: string } {
  const date = v.start ? fmtDate(v.start) : '', start = v.start ? fmtTime(v.start) : '';
  const range = v.start && v.end ? fmtRange(v.start, v.end) : '';
  const rs = fmtMoney(v.amount ?? 0);
  const t = (title: string, body: string) => ({ title, body });
  switch (type) {
    case 'friend_request': return t(`${v.name} wants to be friends`, `Tap to answer on ${APP_NAME}.`);
    case 'friend_accepted': return t(`You and ${v.name} are friends`, 'You can now invite each other to matches.');
    case 'match_invite': {
      const left = Math.max(1, Math.round((v.start!.getTime() - v.now!.getTime()) / MIN));
      return left < 120
        ? t(`${v.host}'s match starts in ${left} min`, `${v.venue}, ${start}. Are you in?`)
        : t(`${v.host} is planning a match`, `${v.venue}, ${date}, ${range}. Are you in?`);
    }
    case 'match_time_changed': return t(`New time: ${date}, ${start}`, `${v.venue}. ${v.host} changed the match. Are you still in?`);
    case 'match_venue_changed': return t(`New venue: ${v.venue}`, `${date}, ${range}. Your vote stays the same.`);
    case 'match_cancelled': return t('Match cancelled', `${v.venue}, ${date}.${v.reason ? ` ${v.reason}` : ''}`);
    case 'match_removed': return t("You're no longer on the list", `${v.host} updated the players for ${v.venue}, ${date}.`);
    case 'vote_changed': return t(`${v.name} is ${v.vote === 'in' ? 'IN' : 'OUT'}`, `${v.venue}, ${date}. ${v.n} in, ${v.m} waiting.`);
    case 'late_out': return t(`${v.name} just dropped out`, `${v.venue} starts at ${start}. ${v.n} still in.`);
    case 'nudge': return t(`Are you in, ${v.name}?`, `${v.host} needs a count for ${v.venue}, ${date}, ${start}.`);
    case 'match_2h': return v.ask
      ? t('Match in 2 hours. Are you in?', `${v.venue}, ${start}. ${v.n} are in so far.`)
      : t('Match in 2 hours. Be on time!', `${v.venue}, ${range}. ${v.n} are in.`);
    case 'match_1h': return v.ask
      ? t('Match in 1 hour. Are you in?', `${v.venue}, ${start}. ${v.n} are in so far.`)
      : t('Match in 1 hour', `${v.venue}, ${start}. Time to get moving.`);
    case 'add_cost': return t('How much was the box?', `Add the cost for ${v.venue} and split it.`);
    case 'bill_posted': return t(`Your share is ${rs}`, `${v.venue}, ${date}. Pay ${v.host} at ${v.upi}.`);
    case 'bill_changed': return t('The cost changed', `${v.venue}, ${date}. You have ${rs} left to pay.`);
    case 'pay_reminder': return v.count
      ? t(`You have ${rs} left to pay`, `For ${v.count} matches. Tap to see each one.`)
      : t(`Kindly pay ${rs} to ${v.host}`, `For ${v.venue}, ${date}. UPI ID: ${v.upi}. Or scan the QR below.`);
    case 'proof_sent': return t(`${v.name} paid ${rs}`, 'Check your account, then approve it.');
    case 'proof_approved': return t('Paid ✓', `${v.host} got your ${rs} for ${v.venue}.`);
    case 'proof_rejected': return t(`${v.host} couldn't match your payment`, `${(v.reason ?? '').replace(/[.!?]$/, '')}. Please check it and send it again.`);
    case 'upi_changed': return t(`${v.host} changed their UPI ID`, `Check with ${v.host} before you pay for ${v.venue}.`);
    case 'settled': return t('Everyone has paid', `${v.venue}, ${date}: ${rs} received.`);
    case 'test': return t('Reminders are working', 'This test came through the server.');
  }
}

export type NewEvent = {
  to: string; type: EventType; v: V; match?: string; actor?: string; key?: string; sendAfter?: Date;
  /** Extra values for the app: due_id, and what it needs to draw the QR code. */
  data?: Record<string, string | number | boolean | null>;
};

export async function tell(tx: Tx, now: Date, list: NewEvent[]) {
  for (const e of list) {
    const { title, body } = words(e.type, { now, ...e.v });
    const data: Record<string, unknown> = { ...e.data, title, body };
    if (e.v.start) data.start_at = e.v.start.toISOString();
    if (e.v.ask) data.ask = true;
    if (e.v.upi) Object.assign(data, { upi_id: e.v.upi, payee: e.v.host, amount: e.v.amount, venue: e.v.venue });
    const at = e.sendAfter ?? now;
    await tx`
      insert into events (user_id, type, match_id, actor_id, data, dedupe_key, created_at, send_after, next_try_at)
      select ${e.to}, ${e.type}, ${e.match ?? null}, ${e.actor ?? null}, ${tx.json(data as any)},
             ${e.key ?? crypto.randomUUID()}, ${now}, ${at}, ${at}
      from users where id = ${e.to} and deleted_at is null
      on conflict (dedupe_key) do nothing`;
  }
}

const RETRY_MINUTES = [1, 5, 15];
const ttl = (type: string) => (type === 'match_2h' || type === 'match_1h' ? 3600 : type === 'pay_reminder' ? 7200 : 86400);

/** Sends everything that is waiting. Safe to run many times at once: each row is claimed first. */
export async function deliver(s: Services): Promise<number> {
  let sent = 0;
  for (let round = 0; round < 10; round++) {
    const now = s.now();
    const rows = await s.sql`
      update events set attempts = attempts + 1, next_try_at = ${new Date(now.getTime() + 2 * MIN)}
      where id in (select id from events where pushed_at is null and next_try_at <= ${now}
                   order by id limit 50 for update skip locked)
      returning id, user_id, type, match_id, data, created_at, send_after, attempts`;
    if (!rows.length) break;
    await Promise.all(rows.map(async (e) => {
      const seconds = ttl(e.type) - (now.getTime() - e.send_after.getTime()) / 1000;
      let again = false;
      if (s.push.ready && seconds > 0 && (await stillTrue(s, e))) {
        const phones = await s.sql`select id, push_token from sessions
          where user_id = ${e.user_id} and push_token is not null and expires_at > ${now}`;
        const data: Record<string, string> = { type: e.type, event_id: String(e.id) };
        if (e.match_id) data.match_id = e.match_id;
        for (const [k, v] of Object.entries(e.data)) if (v !== null && v !== undefined) data[k] = String(v);
        for (const p of phones) {
          const r = await s.push.send(p.push_token, data, Math.floor(seconds)).catch(() => 'retry' as const);
          if (r === 'ok') sent++;
          if (r === 'gone') await s.sql`update sessions set push_token = null where id = ${p.id} and push_token = ${p.push_token}`;
          if (r === 'retry') again = true;
        }
      }
      const wait = RETRY_MINUTES[e.attempts - 1];
      if (again && wait) await s.sql`update events set next_try_at = ${new Date(now.getTime() + wait * MIN)} where id = ${e.id}`;
      else await s.sql`update events set pushed_at = ${now} where id = ${e.id}`;
    }));
    if (rows.length < 50) break;
  }
  return sent;
}

/** A last look before sending: someone may have paid, or the match may be off. */
async function stillTrue(s: Services, e: any): Promise<boolean> {
  if (e.type === 'pay_reminder') {
    const ids = String(e.data.due_ids ?? '').split(',').filter(Boolean);
    const rows = await s.sql`select * from dues where id = any(${ids}::uuid[])`;
    return rows.some((d) => (d.status === 'due' || d.status === 'rejected') && !d.reminders_paused && outstanding(d as any) > 0);
  }
  if (e.type === 'match_2h' || e.type === 'match_1h') {
    const [r] = await s.sql`select m.status, m.host_id, p.vote from matches m
      join match_people p on p.match_id = m.id and p.user_id = ${e.user_id} where m.id = ${e.match_id}`;
    return !!r && r.status === 'open' && (r.vote !== 'out' || r.host_id === e.user_id);
  }
  return true;
}

/** Call after a change is saved. Undo-able answers wait 10 seconds first. */
export function flush(s: Services, delayed = false) {
  s.later(() => deliver(s).catch(logError));
  if (delayed) s.later(() => new Promise((r) => setTimeout(r, (config.UNDO_SECONDS + 1) * 1000)).then(() => deliver(s)).catch(logError));
}
/** Never logs what was in the request: only the kind of failure. */
export const logError = (e: unknown) => console.error('error', (e as any)?.code ?? (e as any)?.name ?? 'unknown', String((e as any)?.stack ?? '').split('\n').slice(1, 4).join(' | '));
export const LATE = config.LATE_OUT_HOURS * HOUR;

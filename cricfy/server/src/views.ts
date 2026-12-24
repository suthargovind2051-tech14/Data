// What each person is allowed to see (section 17). Every answer about a match goes through here.
import type { Db } from './core.ts';
import { DAY, fmtDate, fmtMoney, fmtTime, outstanding } from './rules.ts';
import { config } from './config.ts';

export type MatchState = 'open' | 'live' | 'awaiting_bill' | 'settling' | 'settled' | 'cancelled';
export function stateOf(m: any, now: Date): MatchState {
  if (m.status !== 'open') return m.status;
  if (now < m.start_at) return 'open';
  return now < m.end_at && !m.ended_early_at ? 'live' : 'awaiting_bill';
}

export const avatarUrl = (path: string | null) => (path ? `/v1/avatars/${path.replace('avatars/', '')}` : null);
export const card = (u: any) => ({ id: u.id, name: u.name, username: u.deleted_at ? null : u.username, avatar: avatarUrl(u.avatar_path) });

export function me(u: any, now: Date) {
  return {
    ...card(u), age: u.age, phone: u.phone, upi_id: u.upi_id, quiet_hours: u.quiet_hours, created_at: u.created_at,
    ask_age: now.getTime() - u.age_checked_at.getTime() > 365 * DAY,
  };
}

export const venueView = (v: any, viewer: string) => ({
  id: v.id, name: v.name, map_url: v.map_url, phone: v.phone, notes: v.notes, mine: v.owner_id === viewer, owner_name: v.owner_name,
  rates: [v.rate_mon, v.rate_tue, v.rate_wed, v.rate_thu, v.rate_fri, v.rate_sat, v.rate_sun],
});

/** Matches as `viewer` may see them. Ids the viewer has no part in are left out. */
export async function loadMatches(sql: Db, viewer: string, ids: string[], now: Date, full = true) {
  if (!ids.length) return [];
  const matches = await sql`
    select m.*, h.name as host_name, h.username as host_username, h.avatar_path as host_avatar, h.deleted_at as host_deleted,
           v.notes as venue_notes, v.phone as venue_phone
    from matches m join users h on h.id = m.host_id left join venues v on v.id = m.venue_id and v.deleted_at is null
    where m.id = any(${ids}::uuid[])
      and exists (select 1 from match_people p where p.match_id = m.id and p.user_id = ${viewer})`;
  const found = matches.map((m) => m.id);
  if (!found.length) return [];
  const [people, bills, shares, dues, proofs, history] = await Promise.all([
    sql`select p.*, u.name, u.username, u.avatar_path, u.deleted_at from match_people p left join users u on u.id = p.user_id
        where p.match_id = any(${found}::uuid[]) order by p.added_at, p.id`,
    sql`select * from bills where match_id = any(${found}::uuid[])`,
    sql`select * from shares where match_id = any(${found}::uuid[])`,
    sql`select * from dues where match_id = any(${found}::uuid[])`,
    sql`select p.*, d.match_id from proofs p join dues d on d.id = p.due_id where d.match_id = any(${found}::uuid[]) order by p.submitted_at, p.decision nulls last, p.id`,
    full ? sql`select h.*, u.name as actor_name from match_history h left join users u on u.id = h.actor_id
        where h.match_id = any(${found}::uuid[]) order by h.id desc limit 500` : Promise.resolve([] as any[]),
  ]);

  return ids.map((id) => matches.find((m) => m.id === id)).filter((m) => !!m).map((m: any) => {
    const isHost = m.host_id === viewer;
    const mine = people.filter((p) => p.match_id === m.id);
    const names = guestNames(mine);
    const bill = bills.find((b) => b.match_id === m.id);
    const myDues = dues.filter((d) => d.match_id === m.id);
    const share = new Map(shares.filter((s) => s.match_id === m.id).map((s) => [s.person_id, s]));
    const self = mine.find((p) => p.user_id === viewer)!;
    const dueOf = new Map(myDues.map((d) => [d.payer_person_id, d]));
    const inSplit = isHost || share.has(self.id) || (dueOf.get(self.id)?.amount ?? 0) > 0;
    const nameOf = (p: any) => (p.user_id ? p.name : names.get(p.id));

    const dueView = (d: any) => {
      const payer = mine.find((p) => p.id === d.payer_person_id)!;
      return {
        id: d.id, match_id: m.id, person_id: d.payer_person_id, name: nameOf(payer), amount: d.amount, outstanding: outstanding(d),
        confirmed_amount: d.confirmed_amount, returned_amount: d.returned_amount, status: d.status, reminders_paused: d.reminders_paused,
        parts: mine.filter((p) => share.has(p.id) && (p.id === payer.id || p.payer_id === payer.id))
          .map((p) => ({ name: nameOf(p), own: p.id === payer.id, amount: share.get(p.id)!.amount })),
        proofs: proofs.filter((p) => p.due_id === d.id).map((p) => ({
          id: p.id, method: p.method, amount: p.amount, has_image: !!p.image_path, reference_no: p.reference_no, submitted_at: p.submitted_at,
          decision: p.decision, reason: p.reason, decided_at: p.decided_at,
          undo_until: isHost && p.decided_at && p.decision !== 'replaced' && p.notify_after > now ? p.notify_after : null,
        })),
      };
    };

    return {
      id: m.id, version: m.version, state: stateOf(m, now), was_cancelled: !!m.cancelled_at, cancel_reason: m.cancel_reason,
      host: { id: m.host_id, name: m.host_name, username: m.host_deleted ? null : m.host_username, avatar: avatarUrl(m.host_avatar) },
      is_host: isHost, my_person_id: self.id, my_vote: self.vote, in_split: !!bill && inSplit,
      venue: { id: m.venue_id, name: m.venue_name, map_url: m.venue_map_url, notes: m.venue_notes, phone: m.venue_phone },
      est_rate: m.est_rate, start_at: m.start_at, end_at: m.end_at, ended_early_at: m.ended_early_at, note: m.note, time_version: m.time_version,
      nudge_after: isHost && m.nudged_at ? new Date(m.nudged_at.getTime() + config.NUDGE_HOURS * 3600_000) : null,
      settled_at: m.settled_at,
      people: mine.map((p) => {
        const d = dueOf.get(p.payer_id ?? p.id);
        return {
          id: p.id, user_id: p.user_id, name: nameOf(p), username: p.deleted_at ? null : p.username, avatar: avatarUrl(p.avatar_path),
          guest: !p.user_id, host: p.user_id === m.host_id, vote: p.vote, voted_at: p.voted_at, added_at: p.added_at, payer_person_id: p.payer_id,
          phone: isHost ? p.guest_phone : null,
          share: share.get(p.id)?.amount ?? null, adjusted: share.get(p.id)?.adjusted ?? false,
          paid: !share.has(p.id) ? null : p.user_id === m.host_id ? true : !!d && d.status === 'confirmed',
        };
      }),
      bill: bill ? {
        start_at: bill.start_at, end_at: bill.end_at, rate_per_hour: bill.rate_per_hour, box_total: bill.box_total, extras: bill.extras, total: bill.total,
        posted_at: bill.posted_at, updated_at: bill.updated_at,
        host_upi_id: inSplit ? bill.host_upi_id : null,
        upi_changed_at: inSplit && bill.upi_changed_at && now.getTime() - bill.upi_changed_at.getTime() < 7 * DAY ? bill.upi_changed_at : null,
      } : null,
      dues: myDues.filter((d) => isHost || d.payer_person_id === self.id)
        .filter((d) => d.amount > 0 || d.confirmed_amount > 0 || d.status === 'submitted').map(dueView),
      history: history.filter((h) => h.match_id === m.id).map((h) => ({ at: h.at, text: historyText(h) })),
    };
  });
}

/** "Amit" and "Amit (2)" when two guests share a name. */
export function guestNames(people: any[]): Map<string, string> {
  const seen = new Map<string, number>(), out = new Map<string, string>();
  for (const p of people) if (p.guest_name) {
    const k = p.guest_name.toLowerCase(), n = (seen.get(k) ?? 0) + 1;
    seen.set(k, n);
    out.set(p.id, n === 1 ? p.guest_name : `${p.guest_name} (${n})`);
  }
  return out;
}

function historyText(h: any): string {
  const who = h.actor_name ?? 'Someone', a = h.before ?? {}, b = h.after ?? {};
  const t = (s: string) => fmtTime(new Date(s)), d = (s: string) => fmtDate(new Date(s));
  switch (h.action) {
    case 'created': return `${who} planned the match.`;
    case 'time': return d(a.start_at) === d(b.start_at)
      ? `${who} changed the time from ${t(a.start_at)} – ${t(a.end_at)} to ${t(b.start_at)} – ${t(b.end_at)}.`
      : `${who} moved the match from ${d(a.start_at)}, ${t(a.start_at)} to ${d(b.start_at)}, ${t(b.start_at)}.`;
    case 'venue': return `${who} changed the venue from ${a.name} to ${b.name}.`;
    case 'invited': return `${who} invited ${b.names}.`;
    case 'removed': return `${who} removed ${a.name}.`;
    case 'guest_added': return `${who} added ${b.name} as a guest.`;
    case 'cancelled': return `${who} cancelled the match.${b.reason ? ` ${b.reason}` : ''}`;
    case 'ended': return `${who} ended the match early.`;
    case 'bill': return `${who} posted the bill: ${fmtMoney(b.total)}.`;
    case 'bill_edit': return a.total === b.total ? `${who} changed how the bill is split.` : `${who} changed the bill from ${fmtMoney(a.total)} to ${fmtMoney(b.total)}.`;
    case 'upi': return `${who} changed the UPI ID for this match.`;
    case 'returned': return `${who} returned ${fmtMoney(b.amount)} to ${b.name}.`;
    default: return `${who} updated the match.`;
  }
}


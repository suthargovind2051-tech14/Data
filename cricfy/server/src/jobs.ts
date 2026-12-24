// The every-minute job: finds what is due, writes the rows, moves reminders on, and sends them.
import type { Services } from './core.ts';
import { config } from './config.ts';
import { deliver, tell, type NewEvent } from './events.ts';
import { DAY, HOUR, MIN, nextMorning, nextReminder, outOfQuietHours, outstanding } from './rules.ts';

export async function tick(s: Services) {
  const now = s.now();
  await s.sql.begin(async (tx) => {
    const [lock] = await tx`select pg_try_advisory_xact_lock(727411) as ok`;
    if (!lock.ok) return; // another run is still busy

    // 2 hours and 1 hour before the start, at most 20 minutes late.
    for (const [type, hours] of [['match_2h', 2], ['match_1h', 1]] as const) {
      const from = new Date(+now + hours * HOUR - 20 * MIN), to = new Date(+now + hours * HOUR);
      const rows = await tx`
        select m.*, p.user_id as who, p.vote, (select count(*)::int from match_people x where x.match_id = m.id and x.vote = 'in') as n
        from matches m join match_people p on p.match_id = m.id and p.user_id is not null
        where m.status = 'open' and m.start_at > ${from} and m.start_at <= ${to}
          and greatest(m.time_set_at, p.added_at) <= m.start_at - ${`${hours} hours`}::interval
          and (p.vote <> 'out' or p.user_id = m.host_id)`;
      await tell(tx, now, rows.map((m): NewEvent => ({
        to: m.who, type, match: m.id, key: `${type}:${m.id}:${m.time_version}:${m.who}`, data: { map_url: m.venue_map_url, time_version: m.time_version },
        v: { venue: m.venue_name, start: m.start_at, end: m.end_at, n: m.n, ask: m.vote === 'pending' },
      })));
    }

    // Time to add the cost: at the end, and once more the next morning at 10.
    const over = await tx`select * from matches where status = 'open' and end_at <= ${now} and end_at > ${new Date(+now - 2 * DAY)}`;
    for (const m of over) {
      const again = nextMorning(m.end_at);
      const ask = (part: number): NewEvent => ({ to: m.host_id, type: 'add_cost', match: m.id, key: `add_cost:${m.id}:${m.time_version}:${part}`, v: { venue: m.venue_name, start: m.start_at } });
      if (!m.ended_early_at && +now - +m.end_at < 6 * HOUR) await tell(tx, now, [ask(1)]);
      if (+now >= +again && +now - +again < 6 * HOUR) await tell(tx, now, [ask(2)]);
    }

    // Payments, every 2 hours until they're made.
    const dues = await tx`
      select d.*, p.user_id, u.quiet_hours, m.venue_name, m.start_at, m.end_at, b.host_upi_id, h.name as host_name, h.id as host_id
      from dues d join match_people p on p.id = d.payer_person_id join users u on u.id = p.user_id and u.deleted_at is null
      join matches m on m.id = d.match_id join bills b on b.match_id = m.id join users h on h.id = m.host_id
      where d.next_reminder_at <= ${now} and m.status = 'settling' order by p.user_id, m.start_at for update of d skip locked`;
    const byUser = new Map<string, any[]>();
    for (const d of dues) {
      const quiet = d.quiet_hours && config.QUIET_HOURS_ENABLED ? outOfQuietHours(now) : now;
      if ((d.status !== 'due' && d.status !== 'rejected') || d.reminders_paused || outstanding(d as any) <= 0) await tx`update dues set next_reminder_at = null where id = ${d.id}`;
      else if (+quiet > +now) await tx`update dues set next_reminder_at = ${quiet} where id = ${d.id}`; // the job was down, and now it's night
      else byUser.set(d.user_id, [...(byUser.get(d.user_id) ?? []), d]);
    }
    for (const [user, list] of byUser) {
      const total = list.reduce((a, d) => a + outstanding(d), 0), one = list[0];
      await tell(tx, now, [{
        to: user, type: 'pay_reminder', key: `pay:${one.id}:${one.next_reminder_at.toISOString()}`,
        ...(list.length === 1 ? { match: one.match_id, actor: one.host_id } : {}),
        data: { due_ids: list.map((d) => d.id).join(','), ...(list.length === 1 ? { due_id: one.id } : { count: list.length }) },
        v: list.length === 1
          ? { host: one.host_name, venue: one.venue_name, start: one.start_at, end: one.end_at, amount: total, upi: one.host_upi_id }
          : { count: list.length, amount: total },
      }]);
      for (const d of list) {
        let next = nextReminder(d.next_reminder_at, d.quiet_hours); // keeps the 8, 10, 12 rhythm
        if (+next <= +now) next = nextReminder(now, d.quiet_hours);
        await tx`update dues set next_reminder_at = ${next} where id = ${d.id}`;
      }
    }

    // Tidy up.
    await tx`delete from idempotency_keys where created_at < ${new Date(+now - DAY)}`;
    await tx`delete from events where created_at < ${new Date(+now - 60 * DAY)}`;
    await tx`delete from sessions where expires_at < ${now}`;
    await tx`delete from rate_limits where resets_at < ${now}`;
  });

  // Pictures of payments, 90 days after the match was settled.
  const old = await s.sql`select p.id, p.image_path from proofs p join dues d on d.id = p.due_id join matches m on m.id = d.match_id
    where p.image_path is not null and m.status = 'settled' and m.settled_at < ${new Date(+now - config.PROOF_RETENTION_DAYS * DAY)} limit 100`;
  if (old.length) {
    await s.files.remove(old.map((p) => p.image_path));
    await s.sql`update proofs set image_path = null where id = any(${old.map((p) => p.id)}::uuid[])`;
  }
  return deliver(s);
}

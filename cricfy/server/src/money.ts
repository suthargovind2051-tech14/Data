import { Hono } from 'hono';
import { bad, conflict, AppError, hex, isUuid, limit, notFound, random, sign, type Tx } from './core.ts';
import { config } from './config.ts';
import { flush, tell, type EventType } from './events.ts';
import { body, id, type C, type Vars } from './http.ts';
import { answer, checkVersion, lockMatch, remember } from './matches.ts';
import { boxTotal, fmtMoney, MIN, nextReminder, outstanding, split } from './rules.ts';
import { picture } from './people.ts';
import { guestNames, loadMatches, stateOf } from './views.ts';

export const money = new Hono<Vars>();

// ---------- the bill ----------

type Extra = { label: string; amount: number };
type Bill = {
  start: Date; end: Date; rate: number | null; box: number; extras: Extra[]; total: number;
  shares: { person: any; amount: number; adjusted: boolean }[]; dues: Map<string, number>; problem: number;
};

/** Host first, then players by when they voted IN, then ticked players who hadn't, by name, then guests by when they were added. */
export function payingOrder(people: any[], hostId: string) {
  const group = (p: any) => (p.user_id === hostId ? 0 : p.user_id ? (p.vote === 'in' ? 1 : 2) : 3);
  const cmp = (a: any, b: any) => (a < b ? -1 : a > b ? 1 : 0);
  return [...people].sort((a, b) => {
    const g = group(a) - group(b);
    if (g) return g;
    if (group(a) === 1) return cmp(+a.voted_at, +b.voted_at) || cmp(a.id, b.id);
    if (group(a) === 2) return cmp(a.name.toLowerCase(), b.name.toLowerCase()) || cmp(a.id, b.id);
    return cmp(+a.added_at, +b.added_at) || cmp(a.id, b.id);
  });
}

function workOut(m: any, people: any[], b: Record<string, any>): Bill {
  const start = new Date(b.start_at ?? m.start_at), end = new Date(b.end_at ?? m.end_at);
  const minutes = (+end - +start) / MIN;
  if (!Number.isInteger(minutes) || minutes < 30 || minutes > 720) throw bad('The time must be from 30 minutes to 12 hours.', 'end_at');
  const typed = b.box_total !== null && b.box_total !== undefined;
  if (typed === (b.rate_per_hour !== null && b.rate_per_hour !== undefined)) throw bad('Enter a price per hour or a total.', 'rate_per_hour');
  const whole = (v: any, max: number) => Number.isInteger(v) && v >= 0 && v <= max;
  if (typed ? !whole(b.box_total, 1_000_000) : !whole(b.rate_per_hour, 1_000_000)) throw bad('Enter the cost in whole rupees.', typed ? 'box_total' : 'rate_per_hour');
  const box = typed ? b.box_total : boxTotal(b.rate_per_hour, minutes);
  const list = b.extras ?? [];
  if (!Array.isArray(list) || list.length > 20) throw bad('Add at most 20 extras.', 'extras');
  const extras: Extra[] = list.map((e: any) => {
    const label = typeof e?.label === 'string' ? e.label.trim() : '';
    if (!label || [...label].length > 40) throw bad('Name each extra, up to 40 letters.', 'extras');
    if (!whole(e.amount, 1_000_000) || e.amount < 1) throw bad(`Enter an amount for ${label}.`, 'extras');
    return { label, amount: e.amount };
  });
  const total = box + extras.reduce((a, e) => a + e.amount, 0);
  if (total < 1) throw bad('The total must be at least ₹1.', 'total');
  if (total > 1_000_000) throw bad('The total can be at most ₹10,00,000.', 'total');

  const played: unknown[] = Array.isArray(b.played_person_ids) ? [...new Set(b.played_person_ids)] : [];
  if (!played.length) throw bad('Tick at least one person who played.', 'played_person_ids');
  const who = played.map((x) => people.find((p) => p.id === x));
  if (who.some((p) => !p)) throw bad('Someone on this list is no longer in the match.', 'played_person_ids');
  const order = payingOrder(who, m.host_id);
  const fixed = new Map<string, number>();
  for (const a of Array.isArray(b.adjusted) ? b.adjusted : []) {
    if (!isUuid(a?.person_id) || !whole(a.amount, 1_000_000)) throw bad('Enter each share in whole rupees.', 'adjusted');
    if (order.some((p) => p.id === a.person_id)) fixed.set(a.person_id, a.amount);
  }
  const { shares, problem } = split(total, order.map((p) => fixed.get(p.id) ?? null));
  const host = people.find((p) => p.user_id === m.host_id);
  const dues = new Map<string, number>();
  order.forEach((p, i) => {
    const payer = p.payer_id ?? p.id;
    if (payer !== host.id) dues.set(payer, (dues.get(payer) ?? 0) + shares[i]);
  });
  return { start, end, rate: typed ? null : b.rate_per_hour, box, extras, total, dues, problem, shares: order.map((p, i) => ({ person: p, amount: shares[i], adjusted: fixed.has(p.id) })) };
}
const loadPeople = (tx: any, m: string) => tx`select p.*, u.name, u.quiet_hours, u.deleted_at from match_people p left join users u on u.id = p.user_id where p.match_id = ${m} order by p.added_at, p.id`;
const problemText = (n: number) => (n > 0 ? `${fmtMoney(n)} still to assign` : `${fmtMoney(-n)} too much`);
const canBill = (m: any, now: Date) => {
  const st = stateOf(m, now);
  if (st === 'open') throw conflict('not_over', 'You can add the cost once the match has started and ended.');
  if (st === 'live') throw conflict('not_over', 'End the match first, then add the cost.');
};

money.post('/matches/:id/bill/preview', async (c) => {
  const s = c.get('s'), b = await body(c);
  return s.sql.begin(async (tx) => {
    const { m } = await lockMatch(tx, c, 'host');
    const people = await loadPeople(tx, m.id), names = guestNames(people), w = workOut(m, people, b);
    return c.json({
      box_total: w.box, total: w.total, problem: w.problem, problem_text: w.problem ? problemText(w.problem) : null,
      shares: w.shares.map((x) => ({ person_id: x.person.id, name: x.person.name ?? names.get(x.person.id), amount: x.amount, adjusted: x.adjusted })),
      dues: [...w.dues].map(([person_id, amount]) => ({ person_id, amount })),
    });
  });
});

money.put('/matches/:id/bill', async (c) => {
  const s = c.get('s'), u = c.get('user'), b = await body(c), now = s.now(), mid = id(c);
  await s.sql.begin(async (tx) => {
    const { m } = await lockMatch(tx, c, 'host');
    await checkVersion(tx, c, m, b.version);
    canBill(m, now);
    const people = await loadPeople(tx, m.id), w = workOut(m, people, b);
    if (w.problem) throw bad(problemText(w.problem), 'adjusted', 'shares_dont_add_up');
    const [old] = await tx`select * from bills where match_id = ${m.id}`;
    const values = { start_at: w.start, end_at: w.end, rate_per_hour: w.rate, box_total: w.box, extras: tx.json(w.extras), total: w.total, updated_at: now };
    if (old) await tx`update bills set ${tx(values as any)} where match_id = ${m.id}`;
    else await tx`insert into bills ${tx({ match_id: m.id, host_upi_id: u.upi_id, posted_at: now, ...values } as any)}`;
    const upi = old?.host_upi_id ?? u.upi_id;

    await tx`delete from shares where match_id = ${m.id}`;
    for (const x of w.shares) await tx`insert into shares (match_id, person_id, amount, adjusted) values (${m.id}, ${x.person.id}, ${x.amount}, ${x.adjusted})`;

    const before = new Map((await tx`select * from dues where match_id = ${m.id} order by id for update`).map((d) => [d.payer_person_id, d as any]));
    for (const who of new Set([...w.dues.keys(), ...before.keys()])) {
      const amount = w.dues.get(who) ?? 0, d = before.get(who), p = people.find((x: any) => x.id === who)!;
      const app = !!p.user_id && !p.deleted_at; // a guest has no app to remind
      const facts = { amount, confirmed_amount: d?.confirmed_amount ?? 0, returned_amount: d?.returned_amount ?? 0 };
      const left = outstanding(facts);
      if (d && d.amount === amount) continue;
      if (!d && amount === 0) continue;
      // A picture that is waiting stays attached, whatever the new amount is.
      const status = d?.status === 'submitted' ? 'submitted' : left <= 0 ? 'confirmed' : d?.status === 'rejected' ? 'rejected' : 'due';
      const remind = app && (status === 'due' || status === 'rejected') && !d?.reminders_paused ? nextReminder(now, p.quiet_hours) : null;
      const [row] = d
        ? await tx`update dues set amount = ${amount}, status = ${status}, next_reminder_at = ${remind} where id = ${d.id} returning *`
        : await tx`insert into dues (match_id, payer_person_id, amount, status, next_reminder_at) values (${m.id}, ${who}, ${amount}, ${status}, ${remind}) returning *`;
      if (app && left > 0) {
        const type: EventType = d && d.amount > 0 ? 'bill_changed' : 'bill_posted';
        await tell(tx, now, [{ to: p.user_id, type, match: m.id, actor: u.id, data: { due_id: row.id }, v: { host: u.name, venue: m.venue_name, start: m.start_at, end: m.end_at, amount: left, upi } }]);
      }
    }
    await tx`update matches set version = version + 1, status = 'settling', settled_at = null where id = ${m.id}`;
    await tx`update events set read_at = coalesce(read_at, ${now}) where user_id = ${u.id} and match_id = ${m.id} and type = 'add_cost'`;
    await remember(tx, now, m.id, u.id, old ? 'bill_edit' : 'bill', old ? { total: old.total } : null, { total: w.total });
    await settleIfDone(tx, m.id, now, false);
  });
  flush(s);
  return answer(c, mid);
});

/** When nobody owes anything, either way, the match is settled. */
async function settleIfDone(tx: Tx, matchId: string, now: Date, announce = true, sendAfter?: Date) {
  const dues = await tx`select * from dues where match_id = ${matchId}`;
  const done = dues.every((d) => d.status === 'confirmed' && outstanding(d as any) === 0);
  if (!done) { await tx`update matches set status = 'settling', settled_at = null where id = ${matchId} and status = 'settled'`; return; }
  const [m] = await tx`update matches set status = 'settled', settled_at = ${now} where id = ${matchId} and status = 'settling' returning *`;
  if (!m || !announce) return;
  await tell(tx, now, [{
    to: m.host_id, type: 'settled', match: m.id, sendAfter, key: `settled:${m.id}:${m.version}:${+now}`,
    v: { venue: m.venue_name, start: m.start_at, amount: dues.reduce((a, d) => a + d.confirmed_amount - d.returned_amount, 0) },
  }]);
}

// ---------- dues and proofs ----------

/** Locks the match first, always, so two taps at once can't count one payment twice. */
async function lockDue(tx: Tx, c: C, dueId: string, who: 'host' | 'payer' | 'both') {
  const u = c.get('user');
  const [r] = await tx`select match_id from dues where id = ${dueId}`;
  if (!r) throw notFound();
  const { m, p } = await lockMatch(tx, c, 'player', r.match_id);
  const [d] = await tx`select * from dues where id = ${dueId} for update`;
  const isHost = m.host_id === u.id, isPayer = d?.payer_person_id === p.id;
  if (!d || !(isHost || isPayer)) throw notFound(); // others may not know it exists
  if (who === 'host' && !isHost) throw new AppError(403, 'host_only', 'Only the host can do that.');
  if (who === 'payer' && !isPayer) throw new AppError(403, 'payer_only', 'Only the person who pays can do that.');
  const [payer] = await tx`select p.*, u.name, u.quiet_hours, u.deleted_at from match_people p left join users u on u.id = p.user_id where p.id = ${d.payer_person_id}`;
  return { m, d: d as any, payer: payer as any };
}
async function lockProof(tx: Tx, c: C, proofId: string, who: 'host' | 'both') {
  const [r] = await tx`select due_id from proofs where id = ${proofId}`;
  if (!r) throw notFound();
  const all = await lockDue(tx, c, r.due_id, who);
  const [proof] = await tx`select * from proofs where id = ${proofId} for update`;
  return { ...all, proof: proof as any };
}
const remindFrom = (now: Date, payer: any, d: any) => (payer.user_id && !payer.deleted_at && !d.reminders_paused ? nextReminder(now, payer.quiet_hours) : null);
const undoUntil = (now: Date) => new Date(+now + config.UNDO_SECONDS * 1000);

money.get('/dues', async (c) => {
  const s = c.get('s'), u = c.get('user'), now = s.now(), all = c.req.query('status') !== 'open';
  const rows = await s.sql`select distinct m.id, m.start_at from matches m join bills b on b.match_id = m.id join match_people p on p.match_id = m.id and p.user_id = ${u.id}
    ${all ? s.sql`` : s.sql`where m.status = 'settling'`} order by m.start_at limit 200`;
  const list = await loadMatches(s.sql, u.id, rows.map((r) => r.id), now, false);
  const info = (m: any) => ({ match_id: m.id, venue: m.venue.name, start_at: m.start_at, host: m.host.name });
  return c.json({
    you_owe: list.filter((m) => !m.is_host).flatMap((m) => m.dues.filter((d: any) => all || d.status !== 'confirmed').map((d: any) => ({ ...info(m), upi_id: m.bill!.host_upi_id, ...d }))),
    youre_owed: list.filter((m) => m.is_host).map((m) => ({
      ...info(m), dues: m.dues, total: m.dues.reduce((a: number, d: any) => a + d.amount, 0), received: m.dues.reduce((a: number, d: any) => a + d.confirmed_amount - d.returned_amount, 0),
    })),
  });
});

money.get('/dues/:id', async (c) => {
  const s = c.get('s'), u = c.get('user'), did = id(c);
  const [r] = await s.sql`select match_id from dues where id = ${did}`;
  const [m] = r ? await loadMatches(s.sql, u.id, [r.match_id], s.now(), false) : [];
  const d = m?.dues.find((x: any) => x.id === did);
  if (!m || !d) throw notFound();
  return c.json({ ...d, host: m.host, upi_id: m.bill!.host_upi_id, upi_changed_at: m.bill!.upi_changed_at, venue: m.venue.name, start_at: m.start_at, is_host: m.is_host });
});

money.post('/dues/:id/proofs', async (c) => {
  const s = c.get('s'), u = c.get('user'), did = id(c), now = s.now();
  // Say no before the picture is read, not after.
  await s.sql.begin((tx) => lockDue(tx, c, did, 'payer'));
  if (!s.env.TEST_CLOCK) await limit(s.sql, now, `upload:${u.id}`, 20, 3600, 'That is a lot of pictures. Try again in an hour.');
  const form = await c.req.parseBody().catch(() => ({}) as any);
  const ref = typeof form.reference_no === 'string' ? form.reference_no.trim() : '';
  if ([...ref].length > 40) throw bad('Keep the reference number under 40 letters.', 'reference_no');
  const image = await picture(c);
  const path = `proofs/${hex(random(24))}`;
  await s.files.put(path, image.type, image.bytes);
  let mid = '';
  try {
    mid = await s.sql.begin(async (tx) => {
      const { m, d } = await lockDue(tx, c, did, 'payer');
      const left = outstanding(d);
      if (d.status === 'confirmed' || left <= 0) throw conflict('already_paid', 'This is already marked as paid.');
      if (m.status !== 'settling') throw conflict('settled', 'This match is settled.');
      await tx`update proofs set decision = 'replaced', decided_at = ${now} where due_id = ${d.id} and decision is null`;
      await tx`insert into proofs (due_id, method, amount, image_path, reference_no, submitted_by, submitted_at) values (${d.id}, 'upi', ${left}, ${path}, ${ref || null}, ${u.id}, ${now})`;
      await tx`update dues set status = 'submitted', next_reminder_at = null where id = ${d.id}`;
      await tx`update events set read_at = coalesce(read_at, ${now}) where user_id = ${u.id} and match_id = ${m.id} and type in ('bill_posted','bill_changed','pay_reminder','proof_rejected')`;
      await tell(tx, now, [{ to: m.host_id, type: 'proof_sent', match: m.id, actor: u.id, data: { due_id: d.id }, v: { name: u.name, amount: left } }]);
      return m.id as string;
    });
  } catch (e) { await s.files.remove([path]); throw e; }
  flush(s);
  return answer(c, mid, 201);
});

money.get('/proofs/:id/image', async (c) => {
  const s = c.get('s'), pid = id(c);
  const { proof } = await s.sql.begin((tx) => lockProof(tx, c, pid, 'both'));
  if (!proof.image_path) throw notFound();
  return c.json({ url: await signedLink(c, proof.image_path), expires_in: 300 });
});
async function signedLink(c: C, path: string) {
  const s = c.get('s'), until = Math.floor(+s.now() / 1000) + 300;
  return `/v1/files/${path}?until=${until}&sig=${await sign(s.env.APP_SECRET, `${path}:${until}`)}`;
}

money.post('/proofs/:id/approve', async (c) => {
  const s = c.get('s'), u = c.get('user'), now = s.now();
  const mid = await s.sql.begin(async (tx) => {
    const { m, d, payer, proof } = await lockProof(tx, c, id(c), 'host');
    if (proof.decision === 'approved') return m.id as string; // the second of two quick taps
    if (proof.decision) throw conflict('answered', proof.decision === 'replaced' ? 'They sent a newer picture. Check that one.' : 'You already answered this one.');
    await approve(tx, { m, d, payer, proof, host: u, now });
    return m.id as string;
  });
  flush(s, true);
  return answer(c, mid);
});

async function approve(tx: Tx, x: { m: any; d: any; payer: any; proof: any; host: any; now: Date }) {
  const { m, d, payer, proof, host, now } = x, later = undoUntil(now);
  await tx`update proofs set decision = 'approved', decided_at = ${now}, notify_after = ${later} where id = ${proof.id}`;
  const left = outstanding({ ...d, confirmed_amount: d.confirmed_amount + proof.amount });
  await tx`update dues set confirmed_amount = confirmed_amount + ${proof.amount}, status = ${left > 0 ? 'due' : 'confirmed'},
    next_reminder_at = ${left > 0 ? remindFrom(now, payer, d) : null} where id = ${d.id}`;
  if (payer.user_id) await tell(tx, now, [{
    to: payer.user_id, type: 'proof_approved', match: m.id, actor: host.id, sendAfter: later, key: `answer:${proof.id}:${+now}`, data: { due_id: d.id }, v: { host: host.name, venue: m.venue_name, amount: proof.amount },
  }]);
  await settleIfDone(tx, m.id, now, true, later);
}

money.post('/proofs/:id/reject', async (c) => {
  const s = c.get('s'), u = c.get('user'), b = await body(c), now = s.now(), later = undoUntil(now);
  const reason = typeof b.reason === 'string' ? b.reason.trim() : '';
  if (!reason || [...reason].length > 120) throw bad("Say what's wrong, in up to 120 letters.", 'reason');
  const mid = await s.sql.begin(async (tx) => {
    const { m, d, payer, proof } = await lockProof(tx, c, id(c), 'host');
    if (proof.decision === 'rejected') return m.id as string;
    if (proof.decision) throw conflict('answered', proof.decision === 'replaced' ? 'They sent a newer picture. Check that one.' : 'You already answered this one.');
    await tx`update proofs set decision = 'rejected', reason = ${reason}, decided_at = ${now}, notify_after = ${later} where id = ${proof.id}`;
    const left = outstanding(d); // the bill may have changed while the picture waited
    await tx`update dues set status = ${left > 0 ? 'rejected' : 'confirmed'}, next_reminder_at = ${left > 0 ? remindFrom(now, payer, d) : null} where id = ${d.id}`;
    if (payer.user_id) await tell(tx, now, [{
      to: payer.user_id, type: 'proof_rejected', match: m.id, actor: u.id, sendAfter: later, key: `answer:${proof.id}:${+now}`, data: { due_id: d.id }, v: { host: u.name, reason },
    }]);
    if (left <= 0) await settleIfDone(tx, m.id, now, true, later);
    return m.id as string;
  });
  flush(s, true);
  return answer(c, mid);
});

money.post('/proofs/:id/undo', async (c) => {
  const s = c.get('s'), now = s.now();
  const mid = await s.sql.begin(async (tx) => {
    const { m, d, payer, proof } = await lockProof(tx, c, id(c), 'host');
    if (!proof.decision || proof.decision === 'replaced') return m.id as string;
    if (now >= proof.notify_after) throw conflict('too_late', "It's too late to undo. They have been told.");
    const [newer] = await tx`select 1 from proofs where due_id = ${d.id} and submitted_at > ${proof.decided_at} and id <> ${proof.id}`;
    if (newer) throw conflict('too_late', 'They already sent another picture.');
    await tx`delete from events where dedupe_key like ${`answer:${proof.id}:%`} and pushed_at is null`;
    await tx`delete from events where type = 'settled' and match_id = ${m.id} and pushed_at is null`;
    const back = proof.decision === 'approved' ? proof.amount : 0;
    if (proof.image_path) {
      await tx`update proofs set decision = null, reason = null, decided_at = null, notify_after = null where id = ${proof.id}`;
      await tx`update dues set confirmed_amount = confirmed_amount - ${back}, status = 'submitted', next_reminder_at = null where id = ${d.id}`;
    } else { // it was marked as paid by hand
      await tx`delete from proofs where id = ${proof.id}`;
      await tx`update dues set confirmed_amount = confirmed_amount - ${back}, status = 'due', next_reminder_at = ${remindFrom(now, payer, d)} where id = ${d.id}`;
    }
    await tx`update matches set status = 'settling', settled_at = null where id = ${m.id} and status = 'settled'`;
    return m.id as string;
  });
  return answer(c, mid);
});

money.post('/dues/:id/mark-paid', async (c) => {
  const s = c.get('s'), u = c.get('user'), b = await body(c), now = s.now();
  if (b.method !== 'cash' && b.method !== 'upi') throw bad('Pick UPI or Cash.', 'method');
  const mid = await s.sql.begin(async (tx) => {
    const { m, d, payer } = await lockDue(tx, c, id(c), 'host');
    const left = outstanding(d);
    if (d.status === 'confirmed' || left <= 0) return m.id as string;
    const [waiting] = await tx`select * from proofs where due_id = ${d.id} and decision is null`;
    const proof = waiting ?? (await tx`insert into proofs (due_id, method, amount, submitted_by, submitted_at) values (${d.id}, ${b.method}, ${left}, ${u.id}, ${now}) returning *`)[0];
    await approve(tx, { m, d, payer, proof, host: u, now });
    return m.id as string;
  });
  flush(s, true);
  return answer(c, mid);
});

money.post('/dues/:id/mark-returned', async (c) => {
  const s = c.get('s'), b = await body(c), now = s.now();
  const mid = await s.sql.begin(async (tx) => {
    const { m, d, payer } = await lockDue(tx, c, id(c), 'host');
    const back = -outstanding(d);
    if (back <= 0) return m.id as string;
    if (!Number.isInteger(b.amount) || b.amount < 1 || b.amount > back) throw bad(`Enter an amount up to ${fmtMoney(back)}.`, 'amount');
    await tx`update dues set returned_amount = returned_amount + ${b.amount} where id = ${d.id}`;
    await remember(tx, now, m.id, c.get('user').id, 'returned', null, { amount: b.amount, name: payer.name ?? payer.guest_name });
    await settleIfDone(tx, m.id, now);
    return m.id as string;
  });
  flush(s);
  return answer(c, mid);
});

money.patch('/dues/:id', async (c) => {
  const s = c.get('s'), b = await body(c), now = s.now();
  if (typeof b.reminders_paused !== 'boolean') throw bad('Pause or turn on reminders.', 'reminders_paused');
  const mid = await s.sql.begin(async (tx) => {
    const { m, d, payer } = await lockDue(tx, c, id(c), 'host');
    const on = !b.reminders_paused && (d.status === 'due' || d.status === 'rejected');
    await tx`update dues set reminders_paused = ${b.reminders_paused}, next_reminder_at = ${on ? remindFrom(now, payer, { reminders_paused: false }) : null} where id = ${d.id}`;
    return m.id as string;
  });
  return answer(c, mid);
});

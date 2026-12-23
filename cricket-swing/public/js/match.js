// Two-player match: scoring, overs, innings and the result. No drawing here.
const lim = (v, a, b, d) => { v = Math.round(Number(v)); return Number.isFinite(v) ? Math.max(a, Math.min(b, v)) : d; };
const cap = s => (s || '').replace(/\s+/g, ' ').trim().slice(0, 16);
export function newMatch({ overs = 2, wickets = 2, names = [] } = {}) {
  const side = i => ({ name: cap(names[i]) || `Player ${i + 1}`, runs: 0, outs: 0, balls: 0, last: [] });
  return { overs: lim(overs, 1, 50, 2), wickets: lim(wickets, 1, 10, 2), inn: 0, sides: [side(0), side(1)], done: false };
}
export const batting = m => m.sides[m.inn], bowling = m => m.sides[1 - m.inn];
export const oversText = b => `${Math.floor(b / 6)}.${b % 6}`;
export const target = m => m.inn ? m.sides[0].runs + 1 : null;
// b: { runs, out, wide }. Returns what just ended: null, 'over', 'innings' or 'match'.
export function addBall(m, b) {
  if (m.done) return 'match'; const s = batting(m); s.runs += b.runs; if (b.out) s.outs++; if (!b.wide) s.balls++;
  s.last.push(b.out ? 'W' : b.wide ? 'Wd' : String(b.runs)); if (s.last.length > 6) s.last.shift();
  const chased = m.inn && s.runs >= target(m), over = s.balls >= m.overs * 6 || s.outs >= m.wickets || chased;
  if (over) { if (m.inn) { m.done = true; return 'match'; } return 'innings'; }
  return !b.wide && s.balls % 6 === 0 ? 'over' : null;
}
export function chase(m) { if (!m.inn || m.done) return ''; const s = batting(m), r = target(m) - s.runs, b = m.overs * 6 - s.balls; return `Needs ${r} from ${b} ball${b === 1 ? '' : 's'}`; }
export function result(m) {
  const [a, b] = m.sides, n = (x, w) => `${x} ${w}${x === 1 ? '' : 's'}`;
  return b.runs > a.runs ? { win: b.name, by: `by ${n(m.wickets - b.outs, 'wicket')}` } : a.runs > b.runs ? { win: a.name, by: `by ${n(a.runs - b.runs, 'run')}` } : { win: null, by: 'Scores level' };
}

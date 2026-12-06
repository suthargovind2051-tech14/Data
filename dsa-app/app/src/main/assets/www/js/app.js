/* Screens, routing and rewards. Routes use the URL hash, so the Android back
   button walks back through screens. */
const $ = (s, el = document) => el.querySelector(s);
const view = $('#view');
const byId = Object.fromEntries(ALGOS.map(a => [a.id, a]));
const catOf = id => CATS.find(c => c.id === id);
const AVATARS = ['🦊', '🐼', '🐯', '🐸', '🦉', '🐙', '🐲', '🦄', '🐱', '🐵', '🤖', '🥷'];
const XP = { lesson: 20, anim: 10, quizQ: 10, lab: 15, task: 5, drill: 30 };
let player = null, lastTab = 'home';

/* ---------- small UI helpers ---------- */
function toast(t) { const el = $('#toast'); el.textContent = t; el.classList.add('show'); clearTimeout(el._t); el._t = setTimeout(() => el.classList.remove('show'), 2200); }
function xpBurst(n, from) {
  const r = from ? from.getBoundingClientRect() : { left: innerWidth / 2, top: innerHeight / 2, width: 0 };
  const el = document.createElement('div'); el.className = 'xpfloat'; el.textContent = `+${n} XP`;
  el.style.left = (r.left + r.width / 2 - 30) + 'px'; el.style.top = (r.top - 10) + 'px';
  document.body.appendChild(el); setTimeout(() => el.remove(), 1300);
}
function confetti() {
  const colors = ['#7C5CFF', '#FF5C9D', '#FFD166', '#3DDC97', '#4CC9F0'];
  for (let i = 0; i < 40; i++) {
    const c = document.createElement('div'); c.className = 'confetti';
    c.style.left = Math.random() * 100 + 'vw'; c.style.background = colors[i % colors.length];
    c.style.animationDuration = (1.4 + Math.random() * 1.4) + 's'; c.style.animationDelay = Math.random() * .3 + 's';
    document.body.appendChild(c); setTimeout(() => c.remove(), 3200);
  }
}
function reward(n, from, why) {
  const before = Store.level().lv;
  Store.addXp(n); xpBurst(n, from); updateChip();
  if (Store.level().lv > before) { confetti(); toast(`🎉 Level up! You are now level ${Store.level().lv}`); }
  else if (why) toast(why);
  checkBadges();
}
function updateChip() {
  const c = $('#xpChip'); if (!Store.user) { c.hidden = true; return; }
  c.hidden = false; c.innerHTML = `🔥${Store.p.streak} · ⭐${Store.p.xp}`;
}
function hl(code) {
  // Tiny tokenizer-based highlighter: comments, strings, numbers, keywords.
  const KW = /^(def|return|if|elif|else|for|while|in|not|and|or|class|import|from|None|True|False|int|void|bool|boolean|long|static|struct|auto|const|vector|string|new|null|nullptr|true|false|break|continue|public|private|lambda|yield|with|as|pass|char|double|float|this|self|Node|List|Map|Deque|queue|stack|pair|var|let|function)$/;
  return code.replace(/(#[^\n]*|\/\/[^\n]*)|("(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*')|(\b\d+\b)|([A-Za-z_]\w*)|([\s\S])/g, (m, c, s, n, w) => {
    if (c) return `<span class="c">${esc(c)}</span>`;
    if (s) return `<span class="s">${esc(s)}</span>`;
    if (n) return `<span class="n">${n}</span>`;
    if (w) return KW.test(w) ? `<span class="k">${w}</span>` : w;
    return esc(m);
  });
}
const levelBadge = l => `<span class="badge lv-${l}">${l}</span>`;
const pct = (a, b) => b ? Math.round(a / b * 100) : 0;

/* ---------- progress logic ---------- */
function taskDone(t) {
  const p = Store.p;
  switch (t.kind) {
    case 'lesson': return !!p.done[t.algo];
    case 'quiz': return (p.quiz[t.algo] || 0) >= Math.ceil(byId[t.algo].quiz.length * 0.6);
    case 'lab': return !!p.trained[t.algo];
    case 'concept': return !!p.tasks['concept-' + t.concept];
    case 'drill': return (p.tasks.drillBest || 0) >= 8;
    default: return !!p.tasks[t.id];
  }
}
function taskLabel(t) {
  switch (t.kind) {
    case 'lesson': return { text: `Learn: ${byId[t.algo].name}`, href: `#/algo/${t.algo}` };
    case 'quiz': return { text: `Pass the quiz: ${byId[t.algo].name}`, href: `#/algo/${t.algo}/quiz` };
    case 'lab': return { text: `Training lab: ${byId[t.algo].scenario.title}`, href: `#/lab/${t.algo}` };
    case 'concept': return { text: `Read: ${CONCEPTS[t.concept].title}`, href: `#/concept/${t.concept}` };
    case 'drill': return { text: 'Score 8/10 or more in the Pattern Drill', href: '#/drill' };
    default: return { text: t.text, diff: t.diff };
  }
}
function roadmapStats() {
  let done = 0, total = 0; for (const lv of ROADMAP) for (const t of lv.tasks) { total++; if (taskDone(t)) done++; }
  return { done, total };
}
function nextTask() { for (const lv of ROADMAP) for (const t of lv.tasks) if (!taskDone(t)) return { lv, t }; return null; }

const BADGES = [
  { id: 'first', icon: '🎓', name: 'First Step', desc: 'Complete your first lesson', test: p => Object.keys(p.done).length >= 1 },
  { id: 'five', icon: '📘', name: 'Bookworm', desc: 'Complete 5 lessons', test: p => Object.keys(p.done).length >= 5 },
  { id: 'all', icon: '👑', name: 'Algo Master', desc: `Complete all ${ALGOS.length} lessons`, test: p => Object.keys(p.done).length >= ALGOS.length },
  { id: 'quiz', icon: '🧠', name: 'Quiz Whiz', desc: 'Get full marks on 5 quizzes', test: p => ALGOS.filter(a => (p.quiz[a.id] || 0) >= a.quiz.length).length >= 5 },
  { id: 'lab', icon: '🛠️', name: 'Engineer', desc: 'Finish 5 training labs', test: p => Object.keys(p.trained).length >= 5 },
  { id: 'streak3', icon: '🔥', name: 'On Fire', desc: '3-day streak', test: p => p.best >= 3 },
  { id: 'streak7', icon: '⚡', name: 'Unstoppable', desc: '7-day streak', test: p => p.best >= 7 },
  { id: 'drill', icon: '🎯', name: 'Pattern Spotter', desc: 'Score 8+ in the Pattern Drill', test: p => (p.tasks.drillBest || 0) >= 8 },
];
function checkBadges() {
  const p = Store.p;
  for (const b of BADGES) if (!p.badges.includes(b.id) && b.test(p)) { p.badges.push(b.id); Store.save(); setTimeout(() => { confetti(); toast(`${b.icon} Badge unlocked: ${b.name}!`); }, 600); }
}

/* ---------- router ---------- */
const routes = {
  auth: renderAuth, home: renderHome, learn: renderLearn, algo: renderAlgo, roadmap: renderRoadmap,
  train: renderTrain, lab: renderLab, drill: renderDrill, profile: renderProfile, concept: renderConcept,
};
const TAB_OF = { home: 'home', learn: 'learn', algo: 'learn', concept: 'learn', roadmap: 'roadmap', train: 'train', lab: 'train', drill: 'train', profile: 'profile' };
const TOP = ['home', 'learn', 'roadmap', 'train', 'profile'];

function route() {
  if (player) { player.destroy(); player = null; }
  view.onclick = null;
  let [name, ...args] = location.hash.replace(/^#\/?/, '').split('/');
  if (!Store.user && name !== 'auth') { location.replace('#/auth'); return; }
  if (Store.user && (name === 'auth' || !routes[name])) { location.replace('#/home'); return; }
  const tab = TAB_OF[name];
  $('#tabs').hidden = !Store.user;
  document.querySelectorAll('#tabs a').forEach(a => a.classList.toggle('on', a.dataset.tab === tab));
  $('#backBtn').hidden = !Store.user || TOP.includes(name);
  if (TOP.includes(name)) lastTab = name;
  view.style.animation = 'none'; void view.offsetWidth; view.style.animation = '';
  routes[name](...args.map(decodeURIComponent));
  updateChip();
  window.scrollTo(0, 0);
}
function setTitle(t) { $('#title').textContent = t; }
$('#backBtn').onclick = () => history.length > 1 ? history.back() : (location.hash = '#/' + lastTab);
addEventListener('hashchange', route);

/* ---------- auth ---------- */
function renderAuth(mode = '') {
  setTitle('AlgoDojo');
  const users = Store.users(), names = Object.keys(users);
  if (!mode) mode = names.length ? 'login' : 'signup';
  let avatar = AVATARS[Math.floor(Math.random() * AVATARS.length)];
  view.innerHTML = `<div class="auth">
    <div class="logo">🦊</div>
    <h2 style="margin:6px 0 2px">AlgoDojo</h2>
    <p class="muted">Learn every DSA algorithm with animations, real-world training and a step-by-step roadmap.</p>
    ${mode === 'login' ? `
      ${names.length ? `<h3 style="text-align:left">Accounts on this phone</h3><div class="users">${names.map(u => `<button class="ucard" data-u="${esc(u)}"><div class="avatar">${users[u].avatar}</div><div class="small">${esc(users[u].name)}</div><div class="small muted">@${esc(u)}</div></button>`).join('')}</div>` : ''}
      <form id="f" class="card">
        <label for="u">Username</label><input id="u" autocomplete="username" autocapitalize="none" required>
        <label for="p">Password</label><input id="p" type="password" autocomplete="current-password" required>
        <div class="err" id="err"></div>
        <button class="btn primary block" type="submit">Log in</button>
      </form>
      <p>New here? <button class="link" id="sw">Create an account</button></p>` : `
      <form id="f" class="card">
        <label>Choose your avatar</label><div class="avpick">${AVATARS.map(a => `<button type="button" data-a="${a}" class="${a === avatar ? 'on' : ''}">${a}</button>`).join('')}</div>
        <label for="n">Your name</label><input id="n" autocomplete="name" required>
        <label for="u">Username</label><input id="u" autocomplete="username" autocapitalize="none" placeholder="e.g. riya_codes" required>
        <label for="p">Password</label><input id="p" type="password" autocomplete="new-password" required>
        <div class="err" id="err"></div>
        <button class="btn primary block" type="submit">Create account & start</button>
        <p class="small muted" style="margin-top:10px">Your account and progress are saved on this phone. Several people can each have their own account here.</p>
      </form>
      ${names.length ? `<p>Already have an account? <button class="link" id="sw">Log in</button></p>` : ''}`}
  </div>`;
  const sw = $('#sw'); if (sw) sw.onclick = () => renderAuth(mode === 'login' ? 'signup' : 'login');
  view.querySelectorAll('.ucard').forEach(b => b.onclick = () => { $('#u').value = b.dataset.u; $('#p').focus(); });
  view.querySelectorAll('.avpick button').forEach(b => b.onclick = () => { avatar = b.dataset.a; view.querySelectorAll('.avpick button').forEach(x => x.classList.toggle('on', x === b)); });
  $('#f').onsubmit = async e => {
    e.preventDefault(); const btn = $('#f button[type=submit]'); btn.disabled = true; $('#err').textContent = '';
    try {
      if (mode === 'login') await Store.login($('#u').value, $('#p').value);
      else await Store.signup({ name: $('#n').value, username: $('#u').value, password: $('#p').value, avatar });
      confetti(); location.hash = '#/home';
      toast(`Welcome${mode === 'login' ? ' back' : ''}, ${Store.user.name}!`);
    } catch (err) { $('#err').textContent = err.message; btn.disabled = false; }
  };
}

/* ---------- home ---------- */
function dailyQuestion() {
  const all = ALGOS.flatMap(a => a.quiz.map((q, i) => ({ a, q, i })));
  const d = new Date(); const seed = d.getFullYear() * 400 + d.getMonth() * 31 + d.getDate();
  return all[seed % all.length];
}
function renderHome() {
  const u = Store.user, p = Store.p, lv = Store.level(), rs = roadmapStats(), nt = nextTask();
  setTitle('Home');
  const hour = new Date().getHours(), greet = hour < 12 ? 'Good morning' : hour < 17 ? 'Good afternoon' : 'Good evening';
  const lines = ['Small steps every day beat cramming! 💪', 'Tip: watch an animation, then explain it out loud.', 'Stuck? Try a brute force first, then optimize.', 'Every expert was once a beginner. Keep going!'];
  const dq = dailyQuestion(), dqKey = 'daily-' + new Date().toISOString().slice(0, 10);
  view.innerHTML = `
    <div class="hero">
      <div class="row"><div class="avatar" style="background:rgba(255,255,255,.2)">${u.avatar}</div>
        <div class="grow"><h2>${greet}, ${esc(u.name.split(' ')[0])}!</h2><div class="small">Level ${lv.lv} · ${p.xp} XP</div></div>
        <div style="font-size:30px" class="sparkle">${p.streak > 1 ? '🔥' : '✨'}</div></div>
      <div class="bar" style="background:rgba(255,255,255,.25);margin-top:10px"><i style="width:${pct(lv.into, lv.need)}%;background:#fff"></i></div>
      <div class="small" style="margin-top:4px">${lv.need - lv.into} XP to level ${lv.lv + 1}</div>
      <div class="bubble">🦊 ${lines[new Date().getDate() % lines.length]}</div>
    </div>
    <div class="grid2" style="grid-template-columns:repeat(3,1fr)">
      <div class="card stat"><b>🔥 ${p.streak}</b><span>day streak</span></div>
      <div class="card stat"><b>${Object.keys(p.done).length}/${ALGOS.length}</b><span>lessons</span></div>
      <div class="card stat"><b>${pct(rs.done, rs.total)}%</b><span>roadmap</span></div>
    </div>
    ${nt ? (() => { const tl = taskLabel(nt.t); return `<h3>Next on your roadmap</h3>
      <a class="card tap row" href="${tl.href || '#/roadmap'}"><div class="cat-ico">${nt.lv.icon}</div><div class="grow"><b>${esc(tl.text)}</b><div class="small muted">${nt.lv.name} · ${nt.lv.level}</div></div><span>›</span></a>`; })() : '<div class="card">🏆 You finished the whole roadmap. Amazing!</div>'}
    ${p.recent.length ? `<h3>Continue learning</h3>${p.recent.slice(0, 3).filter(id => byId[id]).map(id => algoCard(byId[id])).join('')}` : ''}
    <h3>Question of the day</h3>
    <div class="card" id="dq"><p><b>${esc(dq.q.q)}</b></p><p class="small muted">From: ${dq.a.name}</p>
      ${dq.q.o.map((o, i) => `<button class="opt" data-i="${i}">${esc(o)}</button>`).join('')}<div id="dqx"></div></div>
    <h3>Explore topics</h3>
    <div class="grid2">${CATS.map(c => `<a class="card tap" href="#/learn/${c.id}"><div class="cat-ico">${c.icon}</div><b style="display:block;margin-top:6px">${c.name}</b><span class="small muted">${ALGOS.filter(a => a.cat === c.id).length} lessons</span></a>`).join('')}</div>`;
  const box = $('#dq');
  box.onclick = e => {
    const b = e.target.closest('.opt'); if (!b || box.dataset.done) return; box.dataset.done = 1;
    const i = +b.dataset.i, ok = i === dq.q.a;
    box.querySelectorAll('.opt').forEach((x, k) => { if (k === dq.q.a) x.classList.add('right'); else if (k === i) x.classList.add('wrong'); });
    $('#dqx').innerHTML = `<p class="small">${ok ? '✅ Correct!' : '❌ Not quite.'} ${esc(dq.q.why)}</p>`;
    if (ok && Store.once('tasks', dqKey)) reward(10, b, 'Daily question done!');
  };
}
function algoCard(a) {
  const done = Store.p.done[a.id], c = catOf(a.cat);
  return `<a class="card tap row" href="#/algo/${a.id}"><div class="cat-ico">${c.icon}</div>
    <div class="grow"><b>${a.name}</b> ${done ? '<span class="done-dot">✓</span>' : ''}<div class="small muted" style="white-space:nowrap;overflow:hidden;text-overflow:ellipsis">${esc(a.short)}</div>
    <div style="margin-top:4px">${levelBadge(a.level)} <span class="badge">${a.tc[1]}</span></div></div><span>›</span></a>`;
}

/* ---------- learn ---------- */
function renderLearn(cat = 'all') {
  setTitle('Learn');
  const done = Object.keys(Store.p.done).length;
  view.innerHTML = `
    <div class="card"><div class="row"><div class="grow"><b>Your progress</b><div class="small muted">${done} of ${ALGOS.length} lessons completed</div></div><b>${pct(done, ALGOS.length)}%</b></div>
      <div class="bar" style="margin-top:8px"><i style="width:${pct(done, ALGOS.length)}%"></i></div></div>
    <div class="pills">${Object.entries(CONCEPTS).map(([k, c]) => `<a class="pill" href="#/concept/${k}">${c.icon} ${c.title.split(':')[0].split('(')[0]}</a>`).join('')}</div>
    <input class="search" id="q" placeholder="🔍 Search algorithms, e.g. 'graph' or 'sort'" aria-label="Search">
    <div class="pills" id="cats"><button class="pill" data-c="all">All</button>${CATS.map(c => `<button class="pill" data-c="${c.id}">${c.icon} ${c.name}</button>`).join('')}</div>
    <div class="pills" id="lvls">${['Any level', 'Beginner', 'Intermediate', 'Advanced'].map(l => `<button class="pill" data-l="${l}">${l}</button>`).join('')}</div>
    <div id="list"></div>`;
  let lvl = 'Any level';
  const draw = () => {
    const q = $('#q').value.trim().toLowerCase();
    const items = ALGOS.filter(a => (cat === 'all' || a.cat === cat) && (lvl === 'Any level' || a.level === lvl) &&
      (!q || (a.name + ' ' + a.short + ' ' + catOf(a.cat).name + ' ' + a.real.map(r => r.t).join(' ')).toLowerCase().includes(q)));
    view.querySelectorAll('#cats .pill').forEach(p => p.classList.toggle('on', p.dataset.c === cat));
    view.querySelectorAll('#lvls .pill').forEach(p => p.classList.toggle('on', p.dataset.l === lvl));
    $('#list').innerHTML = items.length ? CATS.filter(c => items.some(a => a.cat === c.id)).map(c =>
      `<h3>${c.icon} ${c.name}</h3>` + items.filter(a => a.cat === c.id).map(algoCard).join('')).join('') : '<div class="empty">No algorithm matches. Try another word.</div>';
  };
  $('#cats').onclick = e => { const b = e.target.closest('.pill'); if (b) { cat = b.dataset.c; draw(); } };
  $('#lvls').onclick = e => { const b = e.target.closest('.pill'); if (b) { lvl = b.dataset.l; draw(); } };
  $('#q').oninput = draw;
  draw();
}

function renderConcept(id) {
  const c = CONCEPTS[id]; if (!c) return renderLearn();
  setTitle(c.title);
  view.innerHTML = `<h2>${c.icon} ${c.title}</h2>${c.html}<button class="btn primary block" id="ok" style="margin-top:14px">${Store.p.tasks['concept-' + id] ? '✓ Read' : 'Mark as read (+5 XP)'}</button>`;
  const g = $('#growth');
  if (g) {
    const fns = [['O(1)', () => 1], ['O(log n)', n => Math.log2(n)], ['O(n)', n => n], ['O(n log n)', n => n * Math.log2(n)], ['O(n²)', n => n * n]];
    g.innerHTML = `<b>Steps needed as n grows</b><div class="speed" style="margin:8px 0"><span>n =</span><input type="range" id="gn" min="2" max="64" value="8" aria-label="n"><b id="gv">8</b></div><div id="gb"></div>`;
    const draw = () => {
      const n = +$('#gn').value; $('#gv').textContent = n;
      const vals = fns.map(([k, f]) => [k, f(n)]), max = 64 * 64;
      $('#gb').innerHTML = vals.map(([k, v]) => `<div class="row small" style="margin:4px 0"><span style="width:76px" class="kbd">${k}</span><div class="bar grow"><i style="width:${Math.max(1, Math.sqrt(v / max) * 100)}%"></i></div><span style="width:52px;text-align:right">${Math.round(v)}</span></div>`).join('');
    };
    $('#gn').oninput = draw; draw();
  }
  $('#ok').onclick = e => { if (Store.once('tasks', 'concept-' + id)) { reward(XP.task, e.target, 'Nice!'); e.target.textContent = '✓ Read'; } };
}

/* ---------- algorithm lesson ---------- */
function parseNums(s) { return s.split(/[\s,]+/).map(Number).filter(x => !isNaN(x) && isFinite(x)).slice(0, 14); }

function renderAlgo(id, tab = 'learn') {
  const a = byId[id]; if (!a) return renderLearn();
  setTitle(a.name); Store.markRecent(id);
  view.innerHTML = `
    <div class="row" style="margin:6px 0 10px"><div class="cat-ico">${catOf(a.cat).icon}</div><div class="grow"><b style="font-size:18px">${a.name}</b><div>${levelBadge(a.level)} <span class="badge">${catOf(a.cat).name}</span> ${Store.p.done[id] ? '<span class="done-dot">✓ completed</span>' : ''}</div></div></div>
    <div class="seg" id="seg">${[['learn', '📖 Learn'], ['animate', '🎬 Animate'], ['code', '💻 Code'], ['quiz', '❓ Quiz']].map(([k, t]) => `<button data-t="${k}">${t}</button>`).join('')}</div>
    <div id="pane"></div>`;
  const show = t => {
    if (player) { player.destroy(); player = null; }
    view.querySelectorAll('#seg button').forEach(b => b.classList.toggle('on', b.dataset.t === t));
    ({ learn: paneLearn, animate: paneAnimate, code: paneCode, quiz: paneQuiz })[t](a, $('#pane'));
    history.replaceState(null, '', `#/algo/${id}/${t}`);
  };
  $('#seg').onclick = e => { const b = e.target.closest('button'); if (b) { show(b.dataset.t); window.scrollTo(0, 0); } };
  show(['learn', 'animate', 'code', 'quiz'].includes(tab) ? tab : 'learn');
}

function paneLearn(a, el) {
  el.innerHTML = `
    <div class="card"><b>In one line</b><p>${esc(a.short)}</p>
      <div class="cx"><div><b>${a.tc[0]}</b><span>best</span></div><div><b>${a.tc[1]}</b><span>average</span></div><div><b>${a.tc[2]}</b><span>worst</span></div><div><b>${a.sc}</b><span>space</span></div></div></div>
    <h3>💡 The idea</h3><p>${esc(a.idea)}</p>
    <div class="card analogy"><b>Real-life picture</b><p>${esc(a.analogy)}</p></div>
    <h3>🪜 Step by step</h3><ol class="steps">${a.steps.map(s => `<li>${esc(s)}</li>`).join('')}</ol>
    <button class="btn block" data-go="animate">🎬 Watch it step by step</button>
    <h3>🎯 When to use it</h3><ul class="dots">${a.when.map(s => `<li>${esc(s)}</li>`).join('')}</ul>
    <h3>✨ How to make solving easy</h3><div class="card tipbox"><ul class="dots">${a.tips.map(s => `<li>${esc(s)}</li>`).join('')}</ul></div>
    <h3>⚠️ Common mistakes</h3><div class="card mistake"><ul class="dots">${a.mistakes.map(s => `<li>${esc(s)}</li>`).join('')}</ul></div>
    <h3>🌍 Used in real life</h3>${a.real.map(r => `<div class="card"><b>${esc(r.t)}</b><p class="small muted">${esc(r.d)}</p></div>`).join('')}
    <a class="card tap row" href="#/lab/${a.id}"><div class="cat-ico">🏋️</div><div class="grow"><b>Training lab: ${esc(a.scenario.title)}</b><div class="small muted">Use ${a.name} on a real case</div></div><span>›</span></a>
    <h3>📝 Practice problems</h3><div class="card">${a.problems.map(([n, d]) => `<div class="row small" style="padding:5px 0"><span class="grow">${esc(n)}</span><span class="badge lv-${d === 'Easy' ? 'Beginner' : d === 'Medium' ? 'Intermediate' : 'Advanced'}">${d}</span></div>`).join('')}
      <p class="small muted" style="margin-top:6px">Search these names on LeetCode, GeeksforGeeks or HackerRank.</p></div>
    <button class="btn primary block" id="complete" style="margin-top:14px">${Store.p.done[a.id] ? '✓ Lesson completed' : `Mark lesson complete (+${XP.lesson} XP)`}</button>`;
  el.querySelector('[data-go]').onclick = () => $('#seg [data-t=animate]').click();
  $('#complete').onclick = e => {
    if (Store.once('done', a.id)) { reward(XP.lesson, e.target, 'Lesson complete! Try the quiz next.'); confetti(); e.target.textContent = '✓ Lesson completed'; }
  };
}

function paneAnimate(a, el, input, onEnd) {
  const g = G[a.id], inp = Object.assign(clone(g.input), input || {});
  const f = g.fields;
  el.innerHTML = `
    ${f.length && !input ? `<details class="card"><summary><b>✏️ Try your own input</b></summary>
      ${f.includes('a') ? `<label for="ia">${g.al || 'numbers (comma separated)'}</label><input id="ia" inputmode="text" value="${inp.a.join(', ')}">` : ''}
      ${f.includes('t') ? `<label for="it">${g.tl}</label><input id="it" type="number" inputmode="numeric" value="${inp.t}">` : ''}
      ${f.includes('s') ? `<label for="is">${g.sl}</label><input id="is" value="${esc(inp.s)}">` : ''}
      ${f.includes('s2') ? `<label for="is2">${g.s2l}</label><input id="is2" value="${esc(inp.s2)}">` : ''}
      <div class="row" style="margin-top:10px"><button class="btn primary grow" id="run">▶ Run with my input</button>${f.includes('a') ? '<button class="btn" id="rnd">🎲 Random</button>' : ''}</div>
    </details>` : ''}
    <div id="pl"></div>
    <div class="card small muted">Colours: <span style="color:var(--warn)">■ comparing</span> · <span style="color:var(--bad)">■ swapping</span> · <span style="color:var(--ok)">■ done/found</span> · <span style="color:var(--brand)">■ visited/window</span></div>`;
  const start = data => {
    if (player) player.destroy();
    let out; try { out = g.run(data); } catch (e) { toast('That input did not work. Try different values.'); return; }
    player = new Player($('#pl', el), { type: out.type, frames: out.frames, spec: out.spec, pseudo: g.pseudo, onEnd: onEnd || (() => {
      if (Store.once('tasks', 'anim-' + a.id)) reward(XP.anim, $('#pl .play'), 'You watched the whole animation!');
    }) });
    setTimeout(() => player && player.play(), 350);
  };
  const run = $('#run', el);
  if (run) run.onclick = () => {
    const d = clone(g.input);
    if (f.includes('a')) { d.a = parseNums($('#ia').value); if (d.a.length < 2) return toast('Enter at least 2 numbers.'); }
    if (f.includes('t')) d.t = Number($('#it').value);
    if (f.includes('s')) d.s = $('#is').value || g.input.s;
    if (f.includes('s2')) d.s2 = $('#is2').value || g.input.s2;
    start(d);
  };
  const rnd = $('#rnd', el);
  if (rnd) rnd.onclick = () => { const n = 6 + Math.floor(Math.random() * 3), max = a.id === 'counting' ? 9 : 60; $('#ia').value = Array.from({ length: n }, () => (a.id === 'kadane' ? -20 : 1) + Math.floor(Math.random() * (a.id === 'kadane' ? 40 : max))).join(', '); run.click(); };
  start(inp);
}

function paneCode(a, el) {
  const langs = [['py', 'Python'], ['cpp', 'C++'], ['java', 'Java']];
  let cur = localStorage.getItem('ad.lang') || 'py';
  el.innerHTML = `<div class="pills" id="langs" style="margin-top:10px">${langs.map(([k, n]) => `<button class="pill" data-l="${k}">${n}</button>`).join('')}</div>
    <pre class="code" id="code"></pre><button class="btn sm" id="copy">📋 Copy code</button>
    <h3>Pseudo-code</h3><div class="pseudo">${G[a.id].pseudo.map(l => `<div>${esc(l)}</div>`).join('')}</div>
    <div class="card tipbox small"><b>Complexity:</b> time ${a.tc[1]} on average (${a.tc[2]} worst), extra space ${a.sc}.</div>`;
  const draw = () => { $('#code').innerHTML = hl(a.code[cur]); view.querySelectorAll('#langs .pill').forEach(p => p.classList.toggle('on', p.dataset.l === cur)); };
  $('#langs').onclick = e => { const b = e.target.closest('.pill'); if (b) { cur = b.dataset.l; localStorage.setItem('ad.lang', cur); draw(); } };
  $('#copy').onclick = async () => {
    try { await navigator.clipboard.writeText(a.code[cur]); toast('Copied!'); }
    catch { const r = document.createRange(); r.selectNodeContents($('#code')); getSelection().removeAllRanges(); getSelection().addRange(r); toast('Code selected: tap Copy'); }
  };
  draw();
}

function paneQuiz(a, el) {
  let i = 0, score = 0;
  const step = () => {
    if (i >= a.quiz.length) {
      const prev = Store.p.quiz[a.id] || 0, need = Math.ceil(a.quiz.length * 0.6);
      if (score > prev) { Store.p.quiz[a.id] = score; Store.save(); }
      const perfect = score === a.quiz.length;
      el.innerHTML = `<div class="card" style="text-align:center;margin-top:14px"><div style="font-size:54px" class="sparkle">${perfect ? '🏆' : score >= need ? '🎉' : '📚'}</div>
        <h2>${score} / ${a.quiz.length}</h2><p>${perfect ? 'Perfect score!' : score >= need ? 'Passed! Great job.' : 'Review the lesson and try again.'}</p>
        <div class="row"><button class="btn grow" id="again">Try again</button><a class="btn primary grow" style="text-align:center" href="#/lab/${a.id}">Training lab ›</a></div></div>`;
      if (perfect) confetti();
      $('#again').onclick = () => paneQuiz(a, el);
      checkBadges();
      return;
    }
    const q = a.quiz[i];
    el.innerHTML = `<div class="card" style="margin-top:14px"><div class="row small muted"><span class="grow">Question ${i + 1} of ${a.quiz.length}</span><span>Score ${score}</span></div>
      <div class="bar" style="margin:6px 0 10px"><i style="width:${pct(i, a.quiz.length)}%"></i></div>
      <p><b>${esc(q.q)}</b></p>${q.o.map((o, k) => `<button class="opt" data-k="${k}">${esc(o)}</button>`).join('')}<div id="why"></div></div>`;
    el.querySelector('.card').onclick = e => {
      const b = e.target.closest('.opt'); if (!b || el.dataset.lock === '1') return; el.dataset.lock = '1';
      const k = +b.dataset.k, ok = k === q.a;
      el.querySelectorAll('.opt').forEach((x, j) => { if (j === q.a) x.classList.add('right'); else if (j === k) x.classList.add('wrong'); });
      if (ok) { score++; if (Store.once('tasks', `qq-${a.id}-${i}`)) reward(XP.quizQ, b); }
      $('#why').innerHTML = `<p class="small">${ok ? '✅ Correct!' : '❌ Not quite.'} ${esc(q.why)}</p><button class="btn primary block" id="nx">${i + 1 < a.quiz.length ? 'Next question' : 'See result'}</button>`;
      $('#nx').onclick = () => { i++; el.dataset.lock = '0'; step(); };
    };
  };
  el.dataset.lock = '0'; step();
}

/* ---------- roadmap ---------- */
function renderRoadmap() {
  setTitle('Roadmap');
  const rs = roadmapStats();
  view.innerHTML = `<div class="card"><div class="row"><div class="grow"><b>Beginner → Advanced</b><div class="small muted">${rs.done} of ${rs.total} tasks done. Lessons, quizzes and labs tick themselves; tap the box for practice problems.</div></div><b>${pct(rs.done, rs.total)}%</b></div>
    <div class="bar" style="margin-top:8px"><i style="width:${pct(rs.done, rs.total)}%"></i></div></div>
    ${ROADMAP.map((lv, k) => {
      const d = lv.tasks.filter(taskDone).length, full = d === lv.tasks.length;
      return `<div class="level"><div class="lvdot ${full ? 'full' : ''}">${full ? '✓' : k + 1}</div>
        <details class="card" ${!full && (k === 0 || ROADMAP[k - 1].tasks.every(taskDone)) ? 'open' : ''}>
          <summary class="row"><span style="font-size:22px">${lv.icon}</span><div class="grow"><b>${lv.name}</b><div class="small muted">${levelBadge(lv.level)} ${d}/${lv.tasks.length} · ${lv.goal}</div></div></summary>
          <div style="margin-top:8px">${lv.tasks.map(t => {
            const tl = taskLabel(t), done = taskDone(t);
            return `<div class="task"><button class="chk ${done ? 'on' : ''}" data-id="${t.id}" data-kind="${t.kind}" aria-label="${done ? 'Done' : 'Not done'}">${done ? '✓' : ''}</button>
              <div class="grow">${tl.href ? `<a href="${tl.href}"><b>${esc(tl.text)}</b> ›</a>` : `<b>${esc(tl.text)}</b> ${tl.diff ? `<span class="badge lv-${tl.diff === 'Easy' ? 'Beginner' : tl.diff === 'Medium' ? 'Intermediate' : 'Advanced'}">${tl.diff}</span>` : ''}`}
              <div class="small muted">${{ lesson: 'Complete the lesson', quiz: 'Score at least 60%', lab: 'Finish the training lab', concept: 'Read and mark as read', drill: 'Training → Pattern Drill', manual: 'Practice on any coding site, then tick' }[t.kind]}</div></div></div>`;
          }).join('')}</div>
        </details></div>`;
    }).join('')}`;
  view.onclick = e => {
    const b = e.target.closest('.chk'); if (!b) return;
    if (b.dataset.kind !== 'manual') { toast('This one ticks itself when you finish it.'); return; }
    const id = b.dataset.id, on = !Store.p.tasks[id];
    if (on) { Store.p.tasks[id] = true; Store.save(); if (Store.once('tasks', 'xp-' + id)) reward(XP.task, b, 'Task done! 💪'); }
    else { delete Store.p.tasks[id]; Store.save(); }
    const y = scrollY; renderRoadmap(); window.scrollTo(0, y);
  };
}

/* ---------- training ---------- */
function renderTrain() {
  setTitle('Train');
  view.onclick = null;
  const best = Store.p.tasks.drillBest || 0, labs = Object.keys(Store.p.trained).length;
  view.innerHTML = `
    <div class="hero"><h2>🏋️ Training Ground</h2><p class="small">See each algorithm solve a real-life problem, then train your eye to spot which algorithm fits a new problem.</p></div>
    <a class="card tap row" href="#/drill"><div class="cat-ico">🎯</div><div class="grow"><b>Pattern Drill</b><div class="small muted">10 real-world problems: pick the right algorithm. Best: ${best}/10</div></div><span>›</span></a>
    <h3>Real-world labs <span class="small muted">(${labs}/${ALGOS.length} done)</span></h3>
    ${CATS.map(c => `<h3 class="small muted">${c.icon} ${c.name}</h3>` + ALGOS.filter(a => a.cat === c.id).map(a => `
      <a class="card tap row" href="#/lab/${a.id}"><div class="cat-ico">${Store.p.trained[a.id] ? '✅' : '🧪'}</div>
        <div class="grow"><b>${esc(a.scenario.title)}</b><div class="small muted">${a.name} · ${esc(a.real[0].t)}</div></div><span>›</span></a>`).join('')).join('')}`;
}

function renderLab(id) {
  const a = byId[id]; if (!a) return renderTrain();
  setTitle('Training lab');
  const s = a.scenario;
  view.innerHTML = `
    <div class="hero"><div class="small">🧪 ${a.name}</div><h2>${esc(s.title)}</h2><p class="small">${esc(s.story)}</p></div>
    <h3>1. Think first</h3>
    <div class="card"><p class="small">Before you watch: which clue in the story tells you to use <b>${a.name}</b>?</p>
      <details><summary class="small"><b>Show the clue</b></summary><p class="small">${esc(s.takeaway)}</p></details></div>
    <h3>2. Watch it solve the case</h3><div id="pane"></div>
    <h3>3. Where else is this used?</h3>${a.real.map(r => `<div class="card"><b>${esc(r.t)}</b><p class="small muted">${esc(r.d)}</p></div>`).join('')}
    <h3>4. Code you would write</h3><pre class="code">${hl(a.code[localStorage.getItem('ad.lang') || 'py'])}</pre>
    <button class="btn primary block" id="done">${Store.p.trained[id] ? '✓ Lab completed' : `Complete lab (+${XP.lab} XP)`}</button>
    <a class="btn block" style="margin-top:8px;text-align:center" href="#/algo/${id}">Open the full lesson</a>`;
  paneAnimate(a, $('#pane'), s.input, () => {});
  $('#done').onclick = e => { if (Store.once('trained', id)) { reward(XP.lab, e.target, 'Lab complete! 🛠️'); e.target.textContent = '✓ Lab completed'; } };
}

function renderDrill() {
  setTitle('Pattern Drill');
  const shuffle = arr => { for (let i = arr.length - 1; i > 0; i--) { const j = Math.floor(Math.random() * (i + 1)); [arr[i], arr[j]] = [arr[j], arr[i]]; } return arr; };
  const qs = shuffle([...ALGOS]).slice(0, 10).map(a => {
    const others = shuffle(ALGOS.filter(x => x.id !== a.id)).slice(0, 3);
    return { a, opts: shuffle([a, ...others]) };
  });
  let i = 0, score = 0;
  const step = () => {
    if (i >= qs.length) {
      const prev = Store.p.tasks.drillBest || 0;
      if (score > prev) { Store.p.tasks.drillBest = score; Store.save(); }
      if (score >= 8 && Store.once('tasks', 'drill-xp')) reward(XP.drill, null, 'Pattern Spotter! 🎯');
      if (score >= 8) confetti();
      view.innerHTML = `<div class="card" style="text-align:center;margin-top:20px"><div style="font-size:54px">${score >= 8 ? '🎯' : '💪'}</div><h2>${score} / 10</h2>
        <p>${score >= 8 ? 'You can spot patterns like a pro!' : 'Read the "clue" in each lab and try again.'}</p>
        <div class="row"><button class="btn grow" id="again">Play again</button><a class="btn primary grow" style="text-align:center" href="#/train">Back to training</a></div></div>`;
      checkBadges();
      $('#again').onclick = renderDrill; return;
    }
    const { a, opts } = qs[i];
    view.innerHTML = `<div class="card" style="margin-top:10px"><div class="row small muted"><span class="grow">Problem ${i + 1} of 10</span><span>Score ${score}</span></div>
      <div class="bar" style="margin:6px 0 10px"><i style="width:${i * 10}%"></i></div>
      <p><b>${esc(a.scenario.title)}</b></p><p class="small">${esc(a.scenario.story)}</p><p class="small muted">Which algorithm fits best?</p>
      ${opts.map((o, k) => `<button class="opt" data-k="${k}">${catOf(o.cat).icon} ${o.name}</button>`).join('')}<div id="why"></div></div>`;
    let locked = false;
    view.querySelector('.card').onclick = e => {
      const b = e.target.closest('.opt'); if (!b || locked) return; locked = true;
      const k = +b.dataset.k, ok = opts[k] === a;
      view.querySelectorAll('.opt').forEach((x, j) => { if (opts[j] === a) x.classList.add('right'); else if (j === k) x.classList.add('wrong'); });
      if (ok) score++;
      $('#why').innerHTML = `<p class="small">${ok ? '✅' : '❌'} ${esc(a.scenario.takeaway)}</p><button class="btn primary block" id="nx">${i < 9 ? 'Next' : 'Finish'}</button>`;
      $('#nx').onclick = () => { i++; step(); };
    };
  };
  step();
}

/* ---------- profile ---------- */
function renderProfile() {
  const u = Store.user, p = Store.p, lv = Store.level(), rs = roadmapStats();
  setTitle('Profile');
  view.onclick = null;
  const days = Array.from({ length: 28 }, (_, k) => new Date(Date.now() - (27 - k) * 864e5).toISOString().slice(0, 10));
  view.innerHTML = `
    <div class="card" style="text-align:center"><div class="avatar big">${u.avatar}</div><h2 style="margin:6px 0 0">${esc(u.name)}</h2><div class="muted small">@${esc(u.username)} · Level ${lv.lv}</div>
      <div class="bar" style="margin:10px 0 4px"><i style="width:${pct(lv.into, lv.need)}%"></i></div><div class="small muted">${p.xp} XP · ${lv.need - lv.into} to next level</div></div>
    <div class="grid2">
      <div class="card stat"><b>🔥 ${p.streak}</b><span>current streak (best ${p.best})</span></div>
      <div class="card stat"><b>${Object.keys(p.done).length}</b><span>lessons completed</span></div>
      <div class="card stat"><b>${ALGOS.filter(a => (p.quiz[a.id] || 0) >= a.quiz.length).length}</b><span>perfect quizzes</span></div>
      <div class="card stat"><b>${rs.done}/${rs.total}</b><span>roadmap tasks</span></div>
    </div>
    <h3>Last 4 weeks</h3><div class="card"><div style="display:grid;grid-template-columns:repeat(14,1fr);gap:4px">${days.map(d => `<div title="${d}" style="aspect-ratio:1;border-radius:4px;background:${p.days[d] ? 'var(--ok)' : 'var(--card2)'}"></div>`).join('')}</div></div>
    <h3>Badges</h3><div class="grid2">${BADGES.map(b => { const on = p.badges.includes(b.id); return `<div class="card row" style="${on ? '' : 'opacity:.45'}"><span style="font-size:28px" class="${on ? 'sparkle' : ''}">${on ? b.icon : '🔒'}</span><div><b class="small">${b.name}</b><div class="small muted">${b.desc}</div></div></div>`; }).join('')}</div>
    <h3>Settings</h3>
    <div class="card">
      <div class="row" style="padding:6px 0"><span class="grow">🌗 Light theme</span><input type="checkbox" id="theme" style="width:auto" ${document.documentElement.classList.contains('light') ? 'checked' : ''}></div>
      <button class="btn block" id="edit" style="margin-top:8px">✏️ Edit name & avatar</button>
      <button class="btn block" id="pw" style="margin-top:8px">🔑 Change password</button>
      <button class="btn block" id="exp" style="margin-top:8px">💾 Back up progress (copy code)</button>
      <button class="btn block" id="imp" style="margin-top:8px">📥 Restore progress from code</button>
    </div>
    <div id="form"></div>
    <div class="card">
      <button class="btn block" id="switch">👥 Switch account</button>
      <button class="btn block" id="logout" style="margin-top:8px">🚪 Log out</button>
      <button class="btn block" id="reset" style="margin-top:8px;color:var(--bad)">♻️ Reset my progress</button>
      <button class="btn block" id="del" style="margin-top:8px;color:var(--bad)">🗑️ Delete my account</button>
    </div>
    <p class="small muted" style="text-align:center">AlgoDojo · works offline · accounts are stored on this phone</p>`;
  const form = $('#form');
  $('#theme').onchange = e => { document.documentElement.classList.toggle('light', e.target.checked); localStorage.setItem('ad.theme', e.target.checked ? 'light' : 'dark'); };
  $('#edit').onclick = () => {
    let av = u.avatar;
    form.innerHTML = `<div class="card"><label>Avatar</label><div class="avpick">${AVATARS.map(x => `<button type="button" data-a="${x}" class="${x === av ? 'on' : ''}">${x}</button>`).join('')}</div>
      <label for="nn">Name</label><input id="nn" value="${esc(u.name)}"><button class="btn primary block" id="sv" style="margin-top:10px">Save</button></div>`;
    form.querySelectorAll('.avpick button').forEach(b => b.onclick = () => { av = b.dataset.a; form.querySelectorAll('.avpick button').forEach(x => x.classList.toggle('on', x === b)); });
    $('#sv').onclick = () => { const n = $('#nn').value.trim(); if (!n) return toast('Name cannot be empty.'); Store.updateProfile({ name: n, avatar: av }); toast('Saved!'); renderProfile(); };
  };
  $('#pw').onclick = () => {
    form.innerHTML = `<div class="card"><label for="op">Current password</label><input id="op" type="password"><label for="np">New password</label><input id="np" type="password"><div class="err" id="perr"></div><button class="btn primary block" id="sv">Change password</button></div>`;
    $('#sv').onclick = async () => { try { await Store.changePassword($('#op').value, $('#np').value); toast('Password changed.'); form.innerHTML = ''; } catch (e) { $('#perr').textContent = e.message; } };
  };
  $('#exp').onclick = async () => {
    const code = btoa(unescape(encodeURIComponent(Store.exportData())));
    form.innerHTML = `<div class="card"><label>Your backup code: keep it somewhere safe (notes app, email to yourself)</label><textarea id="bk" rows="4" readonly>${code}</textarea><button class="btn primary block" id="cp" style="margin-top:8px">Copy</button></div>`;
    $('#cp').onclick = async () => { try { await navigator.clipboard.writeText(code); toast('Copied!'); } catch { $('#bk').select(); toast('Selected: tap Copy'); } };
  };
  $('#imp').onclick = () => {
    form.innerHTML = `<div class="card"><label for="bk">Paste your backup code</label><textarea id="bk" rows="4"></textarea><div class="err" id="ierr"></div><button class="btn primary block" id="go">Restore</button></div>`;
    $('#go').onclick = () => { try { Store.importData(decodeURIComponent(escape(atob($('#bk').value.trim())))); toast('Progress restored!'); renderProfile(); } catch (e) { $('#ierr').textContent = e.message || 'That code is not valid.'; } };
  };
  $('#switch').onclick = $('#logout').onclick = () => { Store.logout(); location.hash = '#/auth'; };
  $('#reset').onclick = () => { if (confirm('Erase all your XP, lessons and roadmap progress? This cannot be undone.')) { Store.resetProgress(); toast('Progress reset.'); renderProfile(); } };
  $('#del').onclick = () => { if (confirm(`Delete the account @${u.username} and all its progress from this phone? This cannot be undone.`)) { Store.deleteAccount(); location.hash = '#/auth'; } };
}

/* ---------- start ---------- */
if (localStorage.getItem('ad.theme') === 'light') document.documentElement.classList.add('light');
if (Store.restore()) Store.touchDay();
if (!location.hash) location.replace(Store.user ? '#/home' : '#/auth');
route();

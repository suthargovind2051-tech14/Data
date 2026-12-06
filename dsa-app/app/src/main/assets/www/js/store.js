/* Accounts and per-user progress, kept on this device (localStorage).
   Passwords are never stored: only a salted PBKDF2 hash. */
const Store = (() => {
  const K_USERS = 'ad.users', K_SESSION = 'ad.session';
  const read = (k, d) => { try { const v = JSON.parse(localStorage.getItem(k)); return v ?? d; } catch { return d; } };
  const write = (k, v) => localStorage.setItem(k, JSON.stringify(v));
  const today = () => new Date().toISOString().slice(0, 10);
  const hex = buf => [...new Uint8Array(buf)].map(b => b.toString(16).padStart(2, '0')).join('');

  async function hashPw(pw, salt) {
    if (window.crypto && crypto.subtle) {
      const key = await crypto.subtle.importKey('raw', new TextEncoder().encode(pw), 'PBKDF2', false, ['deriveBits']);
      const bits = await crypto.subtle.deriveBits({ name: 'PBKDF2', salt: new TextEncoder().encode(salt), iterations: 120000, hash: 'SHA-256' }, key, 256);
      return 'p2:' + hex(bits);
    }
    // Fallback for non-secure previews: FNV-1a rounds (weaker, still not plain text).
    let h = 2166136261; const s = salt + pw;
    for (let r = 0; r < 5000; r++) for (let i = 0; i < s.length; i++) { h ^= s.charCodeAt(i) + r; h = Math.imul(h, 16777619) >>> 0; }
    return 'f1:' + h.toString(16);
  }
  const newSalt = () => {
    const a = new Uint8Array(16);
    (window.crypto && crypto.getRandomValues) ? crypto.getRandomValues(a) : a.forEach((_, i) => a[i] = Math.random() * 256);
    return hex(a);
  };

  const blankProgress = () => ({ xp: 0, done: {}, quiz: {}, tasks: {}, trained: {}, days: {}, streak: 0, best: 0, last: null, recent: [], badges: [] });

  let user = null, prog = null;
  const pkey = u => 'ad.p.' + u;

  function users() { return read(K_USERS, {}); }

  async function signup({ name, username, password, avatar }) {
    username = (username || '').trim().toLowerCase();
    name = (name || '').trim();
    if (!name) throw new Error('Please enter your name.');
    if (!/^[a-z0-9_.]{3,20}$/.test(username)) throw new Error('Username: 3–20 letters, numbers, _ or .');
    if ((password || '').length < 4) throw new Error('Password must be at least 4 characters.');
    const all = users();
    if (all[username]) throw new Error('That username is taken on this phone.');
    const salt = newSalt();
    all[username] = { name, avatar: avatar || '🦊', salt, hash: await hashPw(password, salt), created: Date.now() };
    write(K_USERS, all);
    write(pkey(username), blankProgress());
    return login(username, password);
  }

  async function login(username, password) {
    username = (username || '').trim().toLowerCase();
    const u = users()[username];
    if (!u) throw new Error('No account with that username on this phone.');
    if (await hashPw(password || '', u.salt) !== u.hash) throw new Error('Wrong password.');
    localStorage.setItem(K_SESSION, username);
    load(username);
    touchDay();
    return u;
  }

  function load(username) {
    const u = users()[username];
    if (!u) { user = null; prog = null; return false; }
    user = { username, ...u };
    prog = Object.assign(blankProgress(), read(pkey(username), {}));
    return true;
  }
  function restore() { const s = localStorage.getItem(K_SESSION); return s ? load(s) : false; }
  function logout() { localStorage.removeItem(K_SESSION); user = null; prog = null; }
  function save() { if (user) write(pkey(user.username), prog); }

  function updateProfile(patch) {
    const all = users(); Object.assign(all[user.username], patch); write(K_USERS, all); Object.assign(user, patch);
  }
  async function changePassword(oldPw, newPw) {
    const all = users(), u = all[user.username];
    if (await hashPw(oldPw, u.salt) !== u.hash) throw new Error('Current password is wrong.');
    if ((newPw || '').length < 4) throw new Error('New password must be at least 4 characters.');
    u.salt = newSalt(); u.hash = await hashPw(newPw, u.salt); write(K_USERS, all);
  }
  function deleteAccount() {
    const all = users(); delete all[user.username]; write(K_USERS, all);
    localStorage.removeItem(pkey(user.username)); logout();
  }
  function resetProgress() { prog = blankProgress(); save(); }

  // A study day keeps the streak alive; missing a day resets it.
  function touchDay() {
    const t = today();
    if (prog.last === t) return;
    const y = new Date(Date.now() - 864e5).toISOString().slice(0, 10);
    prog.streak = prog.last === y ? prog.streak + 1 : 1;
    prog.best = Math.max(prog.best, prog.streak);
    prog.last = t; prog.days[t] = true; save();
  }

  function addXp(n) { prog.xp += n; prog.days[today()] = true; save(); return n; }
  function level(xp = prog.xp) {
    // Each level needs 100 more XP than the one before: 100, 200, 300...
    let lv = 1, need = 100, left = xp;
    while (left >= need) { left -= need; lv++; need += 100; }
    return { lv, into: left, need };
  }
  function markRecent(id) { prog.recent = [id, ...prog.recent.filter(x => x !== id)].slice(0, 6); save(); }

  // Returns true the first time a reward is earned (so XP is given once).
  function once(bucket, id, value = true) {
    if (prog[bucket][id]) return false;
    prog[bucket][id] = value; save(); return true;
  }

  function exportData() { return JSON.stringify({ app: 'AlgoDojo', user: user.username, name: user.name, progress: prog }); }
  function importData(text) {
    const d = JSON.parse(text);
    if (!d || d.app !== 'AlgoDojo' || !d.progress) throw new Error('This is not an AlgoDojo backup.');
    prog = Object.assign(blankProgress(), d.progress); save();
  }

  return {
    users, signup, login, logout, restore, save, updateProfile, changePassword, deleteAccount, resetProgress,
    addXp, level, markRecent, once, touchDay, exportData, importData,
    get user() { return user; }, get p() { return prog; },
  };
})();

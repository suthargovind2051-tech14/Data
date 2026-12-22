/* From Cricket Coach's 3D replay, without the batting part.
   Human3D: a skinned cricketer with a small motion rig (planted feet, two-bone limbs, hands locked on the bat).
   Player space: y up, facing +z, left = +x. Everything is authored right-handed; left-handers are mirrored by scale.x = -1. */
(function () {
  'use strict';
  var T = window.THREE, PI = Math.PI;
  var v3 = function (x, y, z) { return new T.Vector3(x, y, z); }, X = v3(1, 0, 0), Y = v3(0, 1, 0), Z = v3(0, 0, 1);
  function clamp(x, a, b) { return x < a ? a : x > b ? b : x; }
  function smooth(x) { x = clamp(x, 0, 1); return x * x * (3 - 2 * x); }
  function basis(a, b) { // right-handed frame from a main direction and a rough second one
    var x = a.clone().normalize(), y = b.clone().addScaledVector(x, -b.dot(x)).normalize(), z = x.clone().cross(y);
    return new T.Quaternion().setFromRotationMatrix(new T.Matrix4().makeBasis(x, y, z));
  }
  function mapFrame(a0, b0, a1, b1) { return basis(a1, b1).multiply(basis(a0, b0).invert()); }
  function eul(r) { return new T.Quaternion().setFromEuler(new T.Euler(r[1], r[0], r[2], 'YXZ')); }

  /* ---- keyframe track: numbers use monotone cubics (no overshoot, so planted feet stay planted) ---- */
  function hermite(a, b, ma, mb, h, u) { var u2 = u * u, u3 = u2 * u; return (2 * u3 - 3 * u2 + 1) * a + (u3 - 2 * u2 + u) * h * ma + (-2 * u3 + 3 * u2) * b + (u3 - u2) * h * mb; }
  function track(ts, vs, free) {
    var n = ts.length, m = [];
    for (var i = 0; i < n; i++) m.push(vs[i].map(function (_, k) {
      if (n < 2 || (!free && (i === 0 || i === n - 1))) return 0;
      if (i === 0) return (vs[1][k] - vs[0][k]) / (ts[1] - ts[0]); if (i === n - 1) return (vs[i][k] - vs[i - 1][k]) / (ts[i] - ts[i - 1]);
      var h0 = ts[i] - ts[i - 1], h1 = ts[i + 1] - ts[i], d0 = (vs[i][k] - vs[i - 1][k]) / h0, d1 = (vs[i + 1][k] - vs[i][k]) / h1;
      if (free) return (d0 * h1 + d1 * h0) / (h0 + h1);
      if (d0 * d1 <= 0) return 0; var w1 = 2 * h1 + h0, w2 = h1 + 2 * h0; return (w1 + w2) / (w1 / d0 + w2 / d1);
    }));
    return function (t) {
      if (t <= ts[0]) return vs[0]; if (t >= ts[n - 1]) return vs[n - 1];
      var i = 0; while (t > ts[i + 1]) i++; var h = ts[i + 1] - ts[i], u = (t - ts[i]) / h;
      return vs[i].map(function (a, k) { return hermite(a, vs[i + 1][k], m[i][k], m[i + 1][k], h, u); });
    };
  }

  /* ---- rig ---- */
  function Rig(A, opt) {
    var self = this, N = A.meta.bones, ix = {}; N.forEach(function (n, i) { ix[n] = i; });
    this.ix = ix; this.H = A.meta.head.map(function (p) { return v3(p[0], p[1], p[2]); }); this.TL = A.meta.tail.map(function (p) { return v3(p[0], p[1], p[2]); });
    this.root = new T.Group(); this.P = N.map(function () { return v3(0, 0, 0); }); this.Q = N.map(function () { return new T.Quaternion(); });
    this.bones = N.map(function () { var b = new T.Bone(); self.root.add(b); return b; });
    var inv = this.H.map(function (h) { return new T.Matrix4().makeTranslation(-h.x, -h.y, -h.z); });
    inv[ix.ftwist_l] = inv[ix.lowerarm_l].clone(); inv[ix.ftwist_r] = inv[ix.lowerarm_r].clone();
    this.skel = new T.Skeleton(this.bones, inv); this.mesh = {};
    opt.parts.forEach(function (n) {
      var m = new T.SkinnedMesh(A.geo[n], opt.mats[n]); m.frustumCulled = false; m.castShadow = m.receiveShadow = true; m.bind(self.skel, new T.Matrix4()); self.root.add(m); self.mesh[n] = m;
    });
    this.bat = null;
    if (opt.bat) { this.bat = new T.Group(); ['blade', 'handle'].forEach(function (n) { var m = new T.Mesh(A.geo[n], opt.mats[n]); m.castShadow = m.receiveShadow = true; m.frustumCulled = false; self.bat.add(m); }); this.root.add(this.bat); }
    this.sides = {};
    ['l', 'r'].forEach(function (s) {
      var H = self.H, h = H[ix['hand_' + s]], i1 = H[ix['index_01_' + s]], p1 = H[ix['pinky_01_' + s]], m1 = H[ix['middle_01_' + s]], o = {};
      o.along = m1.clone().sub(h).normalize(); o.across = i1.clone().sub(p1); o.across.addScaledVector(o.along, -o.across.dot(o.along)).normalize();
      o.palm = o.along.clone().cross(o.across); var tip = self.TL[ix['middle_03_' + s]].clone().sub(m1); if (tip.dot(o.palm) < 0) o.palm.negate();
      var S = H[ix['upperarm_' + s]], E = H[ix['lowerarm_' + s]], ax = h.clone().sub(S).normalize(); o.a = E.distanceTo(S); o.b = h.distanceTo(E);
      o.pole = E.clone().sub(S); o.pole.addScaledVector(ax, -o.pole.dot(ax)).normalize(); o.u = E.clone().sub(S).normalize(); o.l = h.clone().sub(E).normalize(); o.hinge = o.pole.clone().cross(ax).normalize();
      var hp = H[ix['thigh_' + s]], kn = H[ix['calf_' + s]], an = H[ix['foot_' + s]]; o.la = kn.distanceTo(hp); o.lb = an.distanceTo(kn); o.lu = kn.clone().sub(hp).normalize(); o.ll = an.clone().sub(kn).normalize();
      o.fingers = ['index', 'middle', 'ring', 'pinky', 'thumb'].map(function (f) {
        return [1, 2, 3].map(function (k) { var i = ix[f + '_0' + k + '_' + s], d = self.TL[i].clone().sub(H[i]).normalize(); return { i: i, ax: f === 'thumb' ? d.clone().cross(o.palm.clone().addScaledVector(o.across, -0.9)).normalize() : d.clone().cross(o.palm).normalize() }; });
      });
      self.sides[s] = o;
    });
    this.grip = { l: { phi: 3.5, gam: 0.75, at: 0.082 }, r: { phi: 0.35, gam: 0.62, at: -0.035 } };
    this.dbg = {};
  }
  function twoBone(S, E, a, b, pole, soft) { // returns {mid, end}
    var d = E.clone().sub(S), L = d.length(), m = (a + b) * 0.998, end = E.clone(); if (soft && L > m - soft) { var L1 = m - soft * Math.exp(-(L - m + soft) / soft); end = S.clone().addScaledVector(d, L1 / L); L = L1; } else if (L > m) { end = S.clone().addScaledVector(d, m / L); L = m; } if (L < 0.12) L = 0.12;
    d.normalize(); var x = (a * a - b * b + L * L) / (2 * L), h = Math.sqrt(Math.max(0, a * a - x * x)), p = pole.clone().addScaledVector(d, -pole.dot(d)); if (p.lengthSq() < 1e-6) p.set(0, 0, 1); p.normalize();
    return { mid: S.clone().addScaledVector(d, x).addScaledVector(p, h), end: end, axis: d, pole: p, over: E.distanceTo(end) };
  }
  Rig.prototype.rel = function (i, parent) { return this.H[i].clone().sub(this.H[parent]).applyQuaternion(this.Q[parent]).add(this.P[parent]); };
  Rig.prototype.handOnBat = function (s, q) { // hand rotation + wrist position from the bat's rotation
    var o = this.sides[s], g = this.grip[s], hp = this.hp && this.hp[s]; if (hp) g = { phi: hp[0], gam: hp[1], at: g.at }; var h = o.across.clone().multiplyScalar(Math.cos(g.gam)).addScaledVector(o.along, Math.sin(g.gam));
    var R = mapFrame(h, o.palm, v3(0, -1, 0), v3(Math.sin(g.phi), 0, Math.cos(g.phi))); R.premultiply(q);
    return { q: R, off: v3(0, g.at, 0).applyQuaternion(q).sub(o.along.clone().multiplyScalar(0.080).addScaledVector(o.palm, 0.034).applyQuaternion(R)) };
  };
  Rig.prototype.solve = function (p) {
    var ix = this.ix, P = this.P, Q = this.Q, H = this.H, self = this;
    var qp = eul(p.pr), qc = eul(p.ch), pel = v3(p.pel[0], p.pel[1], p.pel[2]);
    // feet first: ankle targets from the ground contact, heel lift rolls about the ball of the foot
    var feet = {};
    ['l', 'r'].forEach(function (s) {
      var f = s === 'l' ? p.fl : p.fr, fi = ix['foot_' + s], bi = ix['ball_' + s], qy = new T.Quaternion().setFromAxisAngle(Y, f[2]), qf = qy.clone().multiply(new T.Quaternion().setFromAxisAngle(X, f[3]));
      var ball0 = H[bi].clone().sub(H[fi]); ball0.y = -H[fi].y + 0.012; var gx = v3(f[0], f[4] + 0.012, f[1]).add(v3(ball0.x, 0, ball0.z).applyQuaternion(qy)), ank = gx.clone().sub(ball0.clone().applyQuaternion(qf));
      if (f[3] < 0) ank = v3(f[0], f[4] + H[fi].y, f[1]); feet[s] = { q: qf, qb: f[3] > 0 && f[4] < 0.05 ? qy : qf, a: ank, yaw: f[2], lift: f[4] };
    });
    // drop the hips if a planted leg would be over-stretched
    var y0 = pel.y; for (var it = 0; it < 3; it++) ['l', 'r'].forEach(function (s) {
      var o = self.sides[s], hip = H[ix['thigh_' + s]].clone().sub(H[ix.pelvis]).applyQuaternion(qp).add(pel), d = feet[s].a.clone().sub(hip), m = (o.la + o.lb) * 0.992, L = d.length(); var wl = p.drop ? (it ? 0 : 1 - smooth(feet[s].lift / 0.22)) : (feet[s].lift < 0.03 ? 1 : 0); if (L > m && wl > 0) { var h2 = Math.min(d.x * d.x + d.z * d.z, m * m * 0.98); pel.y -= wl * ((-d.y) - Math.sqrt(m * m - h2)); }
    });
    if (p.drop !== undefined) { var need = y0 - pel.y; pel.y = y0 - p.drop * (1 - Math.exp(-need / p.drop)); } // while running, a long stride stretches the ankle instead of yanking the hips
    P[ix.pelvis].copy(pel); Q[ix.pelvis].copy(qp); if (ix.Root !== undefined || ix.root !== undefined) { var ri = ix.root !== undefined ? ix.root : ix.Root; P[ri].copy(pel); Q[ri].copy(qp); }
    P[0].copy(pel).add(H[0].clone().sub(H[ix.pelvis]).applyQuaternion(qp)); Q[0].copy(qp);
    [['spine_01', 'pelvis', 0.25], ['spine_02', 'spine_01', 0.6], ['spine_03', 'spine_02', 1]].forEach(function (a) { var i = ix[a[0]]; P[i].copy(self.rel(i, ix[a[1]])); Q[i].copy(qp).slerp(qc, a[2]); });
    // head
    var ni = ix.neck_01, hi = ix.head; P[ni].copy(this.rel(ni, ix.spine_03)); var qh = qc.clone();
    if (p.look) {
      var d = p.look.clone().sub(P[ni]).add(v3(0, -0.12, 0)), yaw = Math.atan2(d.x, d.z), pit = -Math.atan2(d.y, Math.hypot(d.x, d.z)), cy = Math.atan2(2 * (qc.w * qc.y + qc.x * qc.z), 1 - 2 * (qc.y * qc.y + qc.x * qc.x)), dy = yaw - cy; while (dy > PI) dy -= 2 * PI; while (dy < -PI) dy += 2 * PI; dy = clamp(dy, -1.35, 1.35);
      qh = new T.Quaternion().setFromEuler(new T.Euler(clamp(pit, -0.5, 0.75), cy + dy, p.tilt || 0, 'YXZ')); if (p.lw !== undefined) qh = qc.clone().slerp(qh, p.lw);
    }
    Q[ni].copy(qc).slerp(qh, 0.45); P[hi].copy(this.rel(hi, ni)); Q[hi].copy(qh);
    // legs
    ['l', 'r'].forEach(function (s) {
      var o = self.sides[s], a = ix['thigh_' + s], b = ix['calf_' + s], c = ix['foot_' + s], e = ix['ball_' + s], f = feet[s]; P[a].copy(self.rel(a, ix.pelvis));
      var kn = v3(Math.sin(f.yaw), 0, Math.cos(f.yaw)).multiplyScalar(0.65).add(Z.clone().applyQuaternion(qp).multiplyScalar(0.5)).add(v3(0, 0.25, 0)); if (s === 'l' ? p.kl : p.kr) { var kk = s === 'l' ? p.kl : p.kr; kn.set(kk[0], kk[1], kk[2]); }
      var r = twoBone(P[a], f.a, o.la, o.lb, kn, p.drop ? 0.045 : 0), u = r.mid.clone().sub(P[a]).normalize(), l = r.end.clone().sub(r.mid).normalize(), hg = r.pole.clone().cross(r.axis).normalize();
      Q[a].copy(mapFrame(o.lu, X, u, hg)); P[b].copy(r.mid); Q[b].copy(mapFrame(o.ll, X, l, hg)); P[c].copy(r.end); Q[c].copy(f.q); P[e].copy(self.rel(e, c)); Q[e].copy(f.qb);
    });
    // arms
    var bq = null, bg = null, hands = {}; this.hp = p.hands || null;
    if (p.bq) { bq = p.bq; bg = v3(p.g[0], p.g[1], p.g[2]); ['l', 'r'].forEach(function (s) { hands[s] = self.handOnBat(s, bq); }); }
    function shoulder(s, tgt) { // the collarbone gives a little towards the hand
      var c = ix['clavicle_' + s], u = ix['upperarm_' + s]; P[c].copy(self.rel(c, ix.spine_03)); var r0 = H[u].clone().sub(H[c]).applyQuaternion(qc).normalize(), to = tgt.clone().sub(P[c]).normalize(), w = clamp(0.10 + 0.16 * (tgt.y - P[c].y + 0.35), 0.06, 0.30);
      var q = new T.Quaternion().setFromUnitVectors(r0, r0.clone().lerp(to, w).normalize()); Q[c].copy(q.multiply(qc)); P[u].copy(self.rel(u, c));
    }
    if (bq) { // if either arm would over-stretch, ease the bat towards the shoulders so the hands never leave it
      for (it = 0; it < 6; it++) ['l', 'r'].forEach(function (s) { var tg = bg.clone().add(hands[s].off), o = self.sides[s]; shoulder(s, tg); var d2 = tg.clone().sub(P[ix['upperarm_' + s]]), L2 = d2.length(), m2 = (o.a + o.b) * 0.985; if (L2 > m2) bg.addScaledVector(d2, -(L2 - m2) / L2); });
      this.bat.position.copy(bg); this.bat.quaternion.copy(bq); this.dbg.shift = bg.distanceTo(v3(p.g[0], p.g[1], p.g[2]));
    }
    ['l', 'r'].forEach(function (s) {
      var o = self.sides[s], U = ix['upperarm_' + s], L = ix['lowerarm_' + s], Hn = ix['hand_' + s], tw = ix['ftwist_' + s], arm = s === 'l' ? p.al : p.ar, pole = s === 'l' ? p.el : p.er, tgt, r;
      if (bq) { tgt = bg.clone().add(hands[s].off); shoulder(s, tgt); }
      else { var c0 = self.rel(U, ix.spine_03);
        if (p.tgt && p.tw > 0) { var tt = p.tgt.clone().sub(c0), tl = tt.length() || 1; tt.divideScalar(tl); tt.addScaledVector(X, s === 'l' ? 0.05 : -0.05); var kx = p.tw, want = [tt.x, tt.y, tt.z, (tl - 0.10) / (o.a + o.b)]; arm = arm.map(function (q, i) { return i < 4 ? q * (1 - kx) + want[i] * kx : q; }); }
        var dv = v3(arm[0], arm[1], arm[2]).normalize(); tgt = c0.clone().addScaledVector(dv, (o.a + o.b) * clamp(arm[3], 0.25, 0.995)); shoulder(s, tgt); tgt = P[U].clone().addScaledVector(dv, (o.a + o.b) * clamp(arm[3], 0.25, 0.995)); }
      var pv = v3(pole[0], pole[1], pole[2]); if (p.hands) pv.applyAxisAngle(tgt.clone().sub(P[U]).normalize(), p.hands[s][2]); r = twoBone(P[U], tgt, o.a, o.b, pv); var u = r.mid.clone().sub(P[U]).normalize(), l = r.end.clone().sub(r.mid).normalize(), hg = r.pole.clone().cross(r.axis).normalize();
      Q[U].copy(mapFrame(o.u, o.hinge, u, hg)); P[L].copy(r.mid); Q[L].copy(mapFrame(o.l, o.hinge, l, hg)); P[Hn].copy(r.end);
      Q[Hn].copy(bq ? hands[s].q : Q[L].clone().multiply(new T.Quaternion().setFromAxisAngle(o.l, (arm[4] || 0))));
      var dq = Q[Hn].clone().multiply(Q[L].clone().invert()), pr = l.x * dq.x + l.y * dq.y + l.z * dq.z, an = 2 * Math.atan2(pr, dq.w); if (an > PI) an -= 2 * PI; if (an < -PI) an += 2 * PI;
      P[tw].copy(P[L]); Q[tw].copy(Q[L]).premultiply(new T.Quaternion().setFromAxisAngle(l, an));
      self.dbg['wrist_' + s] = o.along.clone().applyQuaternion(Q[Hn]).angleTo(l); self.dbg['twist_' + s] = an; self.dbg['over_' + s] = r.over;
      var cu = bq ? [1.05, 1.25, 0.75] : (s === 'r' && p.hold ? [0.25, 0.45, 0.3] : [0.35, 0.5, 0.35]), th = bq ? [0.35, 0.5, 0.4] : [0.1, 0.2, 0.2];
      o.fingers.forEach(function (ch, fi) { var pq = Q[Hn], pi = Hn; ch.forEach(function (j, k) { P[j.i].copy(H[j.i]).sub(H[pi]).applyQuaternion(pq).add(P[pi]); Q[j.i].copy(pq).multiply(new T.Quaternion().setFromAxisAngle(j.ax, (fi === 4 ? th : cu)[k])); pq = Q[j.i]; pi = j.i; }); });
    });
    for (var i = 0; i < P.length; i++) { this.bones[i].position.copy(P[i]); this.bones[i].quaternion.copy(Q[i]); }
  };
  Rig.prototype.ballInHand = function (out) { var o = this.sides.r, h = this.ix.hand_r; return out.copy(o.along).multiplyScalar(0.135).addScaledVector(o.palm, 0.052).applyQuaternion(this.Q[h]).add(this.P[h]); };

  /* ---- bowling (right arm over). Local z = distance down the pitch from the bowler's stumps line, x = across ---- */
  var BW = { tB: 2.02, tF: 2.23, tR: 2.335 };
  function BowlMotion() {
    var tB = BW.tB, tF = BW.tF, tR = BW.tR, steps = [], i, step = 0.285, len = 1.62;
    // {side, on, off, x, z, yaw}
    var jump = tB - 0.31; for (i = 7; i >= 1; i--) steps.push({ s: i % 2 ? 'l' : 'r', on: jump - 0.13 - (i - 1) * step, off: jump - (i - 1) * step, x: (i % 2 ? 0.09 : -0.09), z: -2.35 - (i - 1) * len, yaw: 0 });
    steps.push({ s: 'r', on: tB, off: tF + 0.015, x: -0.12, z: -0.16, yaw: -1.25 }, { s: 'l', on: tF, off: tR + 0.25, x: 0.08, z: 0.98, yaw: -0.18 },
      { s: 'r', on: tR + 0.30, off: tR + 0.57, x: 0.22, z: 2.12, yaw: 0.25 }, { s: 'l', on: tR + 0.60, off: tR + 0.90, x: 0.60, z: 3.25, yaw: 0.30 }, { s: 'r', on: tR + 0.95, off: tR + 1.32, x: 0.62, z: 4.10, yaw: 0.25 }, { s: 'l', on: tR + 1.32, off: 99, x: 0.96, z: 4.50, yaw: 0.15 }, { s: 'r', on: tR + 1.62, off: 99, x: 0.64, z: 4.42, yaw: 0.0 });
    function foot(s, t) {
      var c = steps.filter(function (k) { return k.s === s; }), a = null, b = null; for (var j = 0; j < c.length; j++) { if (t >= c[j].on) a = c[j]; else { b = c[j]; break; } }
      if (!a) { a = { on: -9, off: c[0].on - 0.44, x: c[0].x, z: c[0].z - 2 * len, yaw: 0 }; }
      var he = a.on >= tR + 0.9 ? 0.30 : 0.75; if (t <= a.off || !b) { var fr = a.off < 50 ? clamp((t - a.on) / (a.off - a.on), 0, 1) : 0, land = clamp(1 - (t - a.on) / 0.05, 0, 1); return [a.x, a.z, a.yaw, he * Math.pow(fr, 2.2) - 0.22 * land * (a.on > 0 ? 1 : 0), 0]; }
      var u = (t - a.off) / (b.on - a.off), e = smooth(u) * 0.6 + u * 0.4, run = b.on <= tB + 0.01, big = run ? 0.42 : (b.on < tF + 0.01 ? 0.36 : 0.20), dz = b.z - a.z; if (b.on > tR + 1.5) big = 0.06;
      var lift = big * Math.pow(Math.sin(PI * Math.pow(u, 0.75)), 1.1); return [a.x + (b.x - a.x) * e, a.z + dz * e, a.yaw + (b.yaw - a.yaw) * smooth(u), he * (1 - smooth(u * 1.25)) + (big > 0.1 ? 0.45 : 0.05) * Math.pow(Math.sin(PI * Math.min(1, u * 1.25)), 2) - 0.22 * smooth((u - 0.7) / 0.3), lift];
    }
    var v = len / step, zj = -2.35 + 0.28, pz = track([-0.2, jump, tB, tF, tR, tR + 0.3, tR + 0.62, tR + 0.98, tR + 1.4, tR + 1.8], [[zj - v * (jump + 0.2)], [zj], [-0.30], [0.36], [0.76], [1.72], [2.72], [3.60], [4.28], [4.42]], true);
    var B = track([jump - 0.45, jump - 0.12, jump + 0.12, tB, tB + 0.11, tF, tR, tR + 0.10, tR + 0.30, tR + 0.62, tR + 1.1, tR + 1.8], [ // px, py, pyaw, ppitch, proll, cyaw, cpitch, croll
      [0.0, 0.93, 0, 0.12, 0, 0, 0.22, 0], [0, 0.92, -0.05, 0.10, 0, -0.1, 0.16, 0], [-0.02, 1.10, -0.55, 0.0, 0.04, -0.85, 0.0, 0.08], [-0.04, 0.95, -1.05, -0.04, 0.05, -1.35, -0.14, 0.06], [-0.03, 0.89, -0.85, 0.0, 0.0, -1.30, -0.16, -0.05], [0.0, 0.885, -0.35, 0.06, -0.06, -0.95, -0.12, -0.20], [0.05, 0.90, 0.22, 0.16, -0.12, 0.18, 0.18, -0.42], [0.08, 0.90, 0.42, 0.28, -0.08, 0.62, 0.55, -0.35], [0.15, 0.86, 0.45, 0.42, 0.0, 0.85, 0.88, -0.10], [0.42, 0.88, 0.30, 0.26, 0, 0.45, 0.55, 0], [0.62, 0.93, 0.15, 0.10, 0, 0.18, 0.22, 0], [0.80, 0.965, 0.05, 0.03, 0, 0.05, 0.05, 0]]);
    // bowling arm: angle over the shoulder (0 down, 90 behind, 180 up, 270 in front), sideways lean, extension
    var AR = track([jump - 0.05, jump + 0.14, tB - 0.02, tB + 0.10, tF, tR, tR + 0.06, tR + 0.13, tR + 0.30, tR + 0.62, tR + 1.1, tR + 1.8], [[-60, 0.0, 0.55], [-118, 0.10, 0.42], [-28, -0.10, 0.80], [28, -0.22, 0.97], [84, -0.26, 0.99], [187, -0.06, 0.995], [246, 0.10, 0.99], [302, 0.45, 0.97], [345, 0.75, 0.90], [350, 0.10, 0.80], [356, -0.2, 0.88], [360, -0.24, 0.95]]);
    var AL = track([jump - 0.05, jump + 0.14, tB, tB + 0.11, tF, tF + 0.06, tR, tR + 0.10, tR + 0.30, tR + 0.62, tR + 1.1, tR + 1.8], [[0.25, -0.6, 0.7, 0.55], [0.10, 0.45, 0.85, 0.55], [0.12, 0.88, 0.48, 0.92], [0.12, 0.72, 0.70, 0.96], [0.18, 0.20, 0.96, 0.92], [0.30, -0.25, 0.80, 0.70], [0.35, -0.85, 0.05, 0.55], [0.35, -0.75, -0.55, 0.66], [0.45, -0.35, -0.82, 0.85], [0.35, -0.85, -0.2, 0.80], [0.25, -0.95, 0.1, 0.88], [0.24, -0.97, 0.05, 0.95]]);
    var PR = track([jump - 0.05, jump + 0.14, tB, tR, tR + 0.3, tR + 1.8], [[-0.5, -0.4, -0.8], [-0.7, -0.6, -0.1], [-0.7, 0, -0.6], [-1, 0.1, 0.0], [-0.5, -0.2, -0.8], [-0.4, 0, -1]], true);
    this.k = BW; this.foot = foot; this.pz = function (t) { return pz(t)[0]; }; this.v = v; this.len = len; this.phase = function (t) { return (t - (jump - 0.065)) / step * PI; };
    this.pose = function (t, look) {
      var b = B(t), p = { pel: [b[0], b[1], pz(t)[0]], pr: [b[2], b[3], b[4]], ch: [b[5], b[6], b[7]], fl: foot('l', t), fr: foot('r', t), look: look, hold: t < tR + 0.05, drop: 0.06 };
      var w = 1 - smooth((t - (jump - 0.20)) / 0.18), ph = (t - (jump - 0.065)) / step * PI, a = AR(t), al = AL(t), th = a[0] * PI / 180, sw = Math.cos(ph); // sw = +1 when the left foot is planted
      p.ar = [a[1], -Math.cos(th), -Math.sin(th), a[2], 0]; p.al = [al[0], al[1], al[2], al[3], 0]; p.er = PR(t); var ke = smooth((t - tF + 0.06) / 0.16); p.el = [0.8 - 0.3 * ke, -0.5 + 0.6 * ke, -0.3 - 0.6 * ke];
      if (w > 0) {
        var R = function (sgn, s) { var f = 0.10 + 0.72 * s; return [sgn * 0.22 - sgn * 0.20 * Math.max(0, s), -0.72 + 0.10 * Math.abs(s), f, 0.70 - 0.05 * s, 0]; }, r = R(-1, -sw * -1), l = R(1, -sw);
        for (var i = 0; i < 4; i++) { p.ar[i] = p.ar[i] * (1 - w) + r[i] * w; p.al[i] = p.al[i] * (1 - w) + l[i] * w; }
        // running elbows trail behind the hand: pole = hand direction turned a quarter back about the sideways axis
        var pol = function (e, a, sg) { return [e[0] * (1 - w) + sg * 0.25 * w, e[1] * (1 - w) - a[2] * w, e[2] * (1 - w) + a[1] * w]; }; p.er = pol(p.er, p.ar, -1); p.el = pol(p.el, p.al, 1);
        p.pel[1] += w * -0.03 + w * 0.03 * Math.cos(2 * ph + PI) * -1 * -1; p.ch = [p.ch[0] + w * 0.22 * sw, p.ch[1], p.ch[2]]; p.pr = [p.pr[0] - w * 0.14 * sw, p.pr[1], p.pr[2] - w * 0.03 * sw];
      }
      if (t > tB - 0.3 && t < tR + 0.2) { p.kr = null; }
      return p;
    };
  }
  window.Human3D = { Rig: Rig, BowlMotion: BowlMotion, smooth: smooth, clamp: clamp };
})();

/* Human3D: a skinned cricketer with a small motion rig (planted feet, two-bone limbs, hands locked on the bat).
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
      else { var c0 = self.rel(U, ix.spine_03), dv = v3(arm[0], arm[1], arm[2]).normalize(); tgt = c0.clone().addScaledVector(dv, (o.a + o.b) * clamp(arm[3], 0.25, 0.995)); shoulder(s, tgt); tgt = P[U].clone().addScaledVector(dv, (o.a + o.b) * clamp(arm[3], 0.25, 0.995)); }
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

  /* ---- batting ---- */
  var SWEET = 0.50;
  var ST = { pel: [-0.02, 0.885, -0.05], pr: [0.10, 0.30, 0], ch: [0.22, 0.56, 0], fl: [0.20, 0.02, 0.18, 0, 0], fr: [-0.20, 0, -0.05, 0, 0], g: [-0.03, 0.83, 0.34], d: [-0.42, -0.90, 0.06], f: [0.90, -0.42, 0.15], el: [0.75, -0.2, 0.35], er: [-0.8, -0.5, 0.1] };
  function K(t, o, base) { var k = {}; for (var i in (base || ST)) k[i] = (base || ST)[i]; for (i in o) k[i] = o[i]; k.t = t; return k; }
  var LIFT = { pel: [-0.05, 0.875, -0.05], pr: [0.05, 0.28, 0], ch: [0.05, 0.46, 0.04], g: [-0.20, 1.08, 0.27], d: [-0.52, 0.82, 0.10], f: [-0.62, -0.42, 0.66], el: [0.75, 0.0, 0.5], er: [-0.75, -0.45, -0.2] };
  var SH = {};
  SH.cover = { a: 48, s: 31, vy: 1.6, L: 66, H: 0, keys: [
    K(-0.30, { pel: [0.03, 0.87, -0.04], pr: [0.08, 0.30, 0], ch: [0.06, 0.48, 0], fl: [0.42, 0.10, 0.35, -0.15, 0.07], g: [-0.17, 1.12, 0.28], d: LIFT.d, f: LIFT.f, el: LIFT.el, er: LIFT.er }),
    K(-0.12, { pel: [0.26, 0.82, 0.02], pr: [0.22, 0.34, 0], ch: [0.24, 0.58, -0.06], fl: [0.74, 0.20, 0.60, 0, 0], fr: [-0.20, 0, 0, 0.25, 0], g: [0.22, 1.03, 0.42], d: [-0.95, 0.10, 0.12], f: [-0.10, -0.88, 0.46], el: [0.85, 0.35, 0.3], er: [-0.6, -0.7, 0.1] }),
    K(0, { pel: [0.38, 0.80, 0.05], pr: [0.36, 0.34, 0], ch: [0.44, 0.62, -0.10], fl: [0.74, 0.20, 0.60, 0, 0], fr: [-0.18, 0, 0.1, 0.55, 0], g: [0.66, 0.86, 0.48], d: [-0.16, -0.95, 0.20], f: [0.80, -0.12, 0.55], el: [0.80, 0.45, 0.2], er: [-0.5, -0.8, 0.0] }),
    K(0.09, { pel: [0.42, 0.80, 0.06], pr: [0.44, 0.32, 0], ch: [0.58, 0.55, -0.08], fl: [0.74, 0.20, 0.60, 0, 0], fr: [-0.16, 0, 0.15, 0.65, 0], g: [0.86, 1.02, 0.60], d: [0.62, -0.52, 0.58], f: [0.40, 0.84, 0.32], el: [0.75, 0.35, 0.1], er: [-0.3, -0.9, 0.1] }),
    K(0.30, { pel: [0.44, 0.82, 0.05], pr: [0.50, 0.26, 0], ch: [0.72, 0.36, -0.04], fl: [0.74, 0.20, 0.60, 0, 0], fr: [-0.14, 0, 0.2, 0.75, 0], g: [0.80, 1.42, 0.50], d: [0.36, 0.86, 0.10], f: [-0.62, 0.40, -0.55], el: [0.8, -0.1, -0.2], er: [0.1, -0.8, 0.6] }),
    K(1.10, { pel: [0.43, 0.83, 0.04], pr: [0.50, 0.24, 0], ch: [0.74, 0.32, -0.03], fl: [0.74, 0.20, 0.60, 0, 0], fr: [-0.14, 0, 0.2, 0.75, 0], g: [0.76, 1.44, 0.46], d: [0.24, 0.92, 0.02], f: [-0.62, 0.35, -0.60], el: [0.8, -0.1, -0.2], er: [0.1, -0.8, 0.6] })] };
  SH.straight = { a: 4, s: 33, vy: 3.2, L: 66, H: 3, keys: [
    K(-0.30, { pel: [0.03, 0.87, -0.04], pr: [0.06, 0.30, 0], ch: [0.04, 0.48, 0], fl: [0.42, 0.06, 0.45, -0.15, 0.07], g: [-0.18, 1.12, 0.26], d: LIFT.d, f: LIFT.f, el: LIFT.el, er: LIFT.er }),
    K(-0.12, { pel: [0.26, 0.82, 0.00], pr: [0.24, 0.32, 0], ch: [0.22, 0.56, -0.06], fl: [0.74, 0.09, 0.80, 0, 0], fr: [-0.20, 0, 0, 0.25, 0], g: [0.20, 1.03, 0.34], d: [-0.97, 0.05, 0.04], f: [-0.05, -0.95, 0.25], el: [0.9, 0.35, 0.25], er: [-0.6, -0.7, 0.1] }),
    K(0, { pel: [0.38, 0.80, 0.02], pr: [0.40, 0.32, 0], ch: [0.42, 0.60, -0.10], fl: [0.74, 0.09, 0.80, 0, 0], fr: [-0.18, 0, 0.1, 0.55, 0], g: [0.66, 0.90, 0.40], d: [-0.20, -0.97, 0.07], f: [0.97, -0.20, 0.10], el: [0.85, 0.5, 0.2], er: [-0.5, -0.8, 0.0] }),
    K(0.09, { pel: [0.42, 0.80, 0.03], pr: [0.50, 0.30, 0], ch: [0.60, 0.52, -0.06], fl: [0.74, 0.09, 0.80, 0, 0], fr: [-0.16, 0, 0.15, 0.65, 0], g: [0.88, 1.08, 0.40], d: [0.78, -0.55, 0.12], f: [0.50, 0.84, 0.05], el: [0.8, 0.3, 0.1], er: [-0.3, -0.9, 0.1] }),
    K(0.30, { pel: [0.44, 0.82, 0.03], pr: [0.62, 0.24, 0], ch: [0.86, 0.32, -0.02], fl: [0.74, 0.09, 0.80, 0, 0], fr: [-0.13, 0, 0.3, 0.75, 0], g: [0.74, 1.46, 0.26], d: [0.10, 0.88, -0.36], f: [-0.86, 0.02, -0.46], el: [0.8, -0.1, -0.2], er: [0.2, -0.8, 0.6] }),
    K(1.10, { pel: [0.43, 0.83, 0.02], pr: [0.64, 0.22, 0], ch: [0.90, 0.28, -0.02], fl: [0.74, 0.09, 0.80, 0, 0], fr: [-0.13, 0, 0.3, 0.75, 0], g: [0.68, 1.46, 0.20], d: [-0.10, 0.86, -0.46], f: [-0.86, -0.10, -0.50], el: [0.8, -0.1, -0.2], er: [0.2, -0.8, 0.6] })] };
  SH.defence = { a: 6, s: 3.2, vy: -0.6, L: 5, H: 0, keys: [
    K(-0.32, { pel: [0.02, 0.87, -0.04], pr: [0.06, 0.30, 0], ch: [0.08, 0.50, 0], fl: [0.40, 0.08, 0.45, -0.12, 0.06], g: [-0.12, 1.02, 0.30], d: [-0.86, 0.45, 0.10], f: [-0.40, -0.72, 0.52], el: LIFT.el, er: LIFT.er }),
    K(-0.12, { pel: [0.28, 0.82, 0.02], pr: [0.18, 0.36, 0], ch: [0.20, 0.64, -0.06], fl: [0.72, 0.12, 0.75, 0, 0], fr: [-0.20, 0, 0, 0.25, 0], g: [0.42, 0.98, 0.40], d: [-0.62, -0.77, 0.10], f: [0.76, -0.62, 0.15], el: [0.85, 0.5, 0.3], er: [-0.6, -0.7, 0.1] }),
    K(0, { pel: [0.40, 0.80, 0.05], pr: [0.22, 0.38, 0], ch: [0.26, 0.70, -0.10], fl: [0.72, 0.12, 0.75, 0, 0], fr: [-0.18, 0, 0.05, 0.5, 0], g: [0.74, 0.98, 0.44], d: [-0.34, -0.94, 0.04], f: [0.93, -0.34, 0.08], el: [0.8, 0.6, 0.2], er: [-0.5, -0.8, 0.0] }),
    K(0.12, { pel: [0.41, 0.80, 0.05], pr: [0.23, 0.38, 0], ch: [0.27, 0.71, -0.10], fl: [0.72, 0.12, 0.75, 0, 0], fr: [-0.18, 0, 0.05, 0.5, 0], g: [0.75, 0.98, 0.44], d: [-0.33, -0.94, 0.04], f: [0.93, -0.33, 0.08], el: [0.8, 0.6, 0.2], er: [-0.5, -0.8, 0.0] }),
    K(1.10, { pel: [0.36, 0.83, 0.03], pr: [0.22, 0.33, 0], ch: [0.28, 0.60, -0.06], fl: [0.72, 0.12, 0.75, 0, 0], fr: [-0.18, 0, 0.05, 0.4, 0], g: [0.62, 0.98, 0.42], d: [-0.22, -0.97, 0.06], f: [0.96, -0.22, 0.08], el: [0.8, 0.4, 0.2], er: [-0.5, -0.8, 0.0] })] };
  SH.flick = { a: -48, s: 27, vy: 2.4, L: 58, H: 2, keys: [
    K(-0.30, { pel: [0.02, 0.87, -0.04], pr: [0.10, 0.30, 0], ch: [0.08, 0.48, 0], fl: [0.36, 0.03, 0.60, -0.12, 0.06], g: [-0.17, 1.08, 0.27], d: LIFT.d, f: LIFT.f, el: LIFT.el, er: LIFT.er }),
    K(-0.12, { pel: [0.16, 0.83, -0.01], pr: [0.30, 0.32, 0], ch: [0.32, 0.56, -0.03], fl: [0.52, 0.02, 0.95, 0, 0], fr: [-0.20, 0, 0, 0.25, 0], g: [0.22, 1.00, 0.36], d: [-0.93, -0.05, 0.25], f: [0.10, -0.92, 0.30], el: [0.85, 0.3, 0.3], er: [-0.6, -0.7, 0.1] }),
    K(0, { pel: [0.24, 0.82, 0.00], pr: [0.52, 0.30, 0], ch: [0.62, 0.56, -0.04], fl: [0.52, 0.02, 0.95, 0, 0], fr: [-0.18, 0, 0.1, 0.55, 0], g: [0.60, 0.98, 0.33], d: [0.02, -0.96, 0.10], f: [0.76, -0.04, -0.62], el: [0.85, 0.3, 0.1], er: [-0.5, -0.8, 0.0] }),
    K(0.09, { pel: [0.26, 0.82, 0.00], pr: [0.72, 0.28, 0], ch: [0.90, 0.46, 0.0], fl: [0.52, 0.02, 0.95, 0, 0], fr: [-0.16, 0, 0.2, 0.65, 0], g: [0.72, 1.10, 0.14], d: [0.74, -0.40, -0.44], f: [-0.10, 0.70, -0.72], el: [0.6, 0.1, -0.6], er: [-0.2, -0.9, 0.3] }),
    K(0.30, { pel: [0.27, 0.84, 0.00], pr: [0.90, 0.22, 0], ch: [1.20, 0.30, 0.04], fl: [0.52, 0.02, 0.95, 0, 0], fr: [-0.14, 0, 0.35, 0.75, 0], g: [0.58, 1.36, -0.04], d: [0.12, 0.62, -0.76], f: [-0.90, 0.40, 0.12], el: [0.3, -0.4, -0.9], er: [0.4, -0.8, 0.3] }),
    K(1.10, { pel: [0.26, 0.85, 0.00], pr: [0.92, 0.20, 0], ch: [1.24, 0.26, 0.04], fl: [0.52, 0.02, 0.95, 0, 0], fr: [-0.14, 0, 0.35, 0.75, 0], g: [0.54, 1.36, -0.08], d: [-0.05, 0.66, -0.74], f: [-0.92, 0.30, 0.20], el: [0.3, -0.4, -0.9], er: [0.4, -0.8, 0.3] })] };
  SH.pull = { a: -72, s: 33, vy: 8, L: 74, H: 16, keys: [
    K(-0.30, { pel: [-0.12, 0.88, -0.02], pr: [0.15, 0.22, 0], ch: [0.05, 0.36, 0.06], fl: [0.16, 0.02, 0.35, 0.2, 0.0], fr: [-0.40, 0.14, 0.35, 0.1, 0.05], g: [-0.32, 1.26, 0.26], d: [-0.34, 0.92, 0.14], f: [-0.50, -0.30, 0.80], el: LIFT.el, er: LIFT.er }),
    K(-0.12, { pel: [-0.20, 0.89, 0.02], pr: [0.60, 0.16, 0], ch: [0.45, 0.32, 0.02], fl: [0.12, -0.10, 0.80, 0.25, 0.05], fr: [-0.46, 0.18, 0.80, 0, 0], g: [-0.08, 1.30, 0.44], d: [-0.36, 0.32, 0.86], f: [0.86, 0.36, 0.22], el: [0.7, 0.0, 0.5], er: [-0.6, -0.6, 0.3] }),
    K(0, { pel: [-0.20, 0.90, 0.02], pr: [1.05, 0.12, 0], ch: [1.10, 0.26, 0.0], fl: [0.02, -0.26, 1.15, 0.15, 0.035], fr: [-0.46, 0.18, 1.05, 0.15, 0], g: [0.22, 1.20, 0.18], d: [0.88, -0.14, 0.44], f: [0.42, -0.08, -0.90], el: [0.3, -0.2, -0.9], er: [0.0, -0.9, 0.5] }),
    K(0.09, { pel: [-0.18, 0.90, 0.00], pr: [1.45, 0.10, 0], ch: [1.65, 0.20, 0.0], fl: [-0.02, -0.34, 1.45, 0.05, 0], fr: [-0.44, 0.16, 1.25, 0.45, 0], g: [0.20, 1.26, -0.18], d: [0.52, 0.10, -0.85], f: [-0.84, 0.14, -0.50], el: [-0.1, -0.3, -0.9], er: [0.5, -0.7, 0.4] }),
    K(0.30, { pel: [-0.15, 0.91, -0.03], pr: [1.75, 0.08, 0], ch: [2.15, 0.12, 0.0], fl: [-0.02, -0.34, 1.55, 0, 0], fr: [-0.42, 0.12, 1.55, 0.75, 0], g: [-0.04, 1.44, -0.40], d: [-0.62, 0.42, -0.66], f: [-0.70, 0.10, 0.70], el: [-0.6, -0.4, -0.7], er: [0.7, -0.5, -0.4] }),
    K(1.10, { pel: [-0.14, 0.91, -0.04], pr: [1.78, 0.08, 0], ch: [2.18, 0.10, 0.0], fl: [-0.02, -0.34, 1.55, 0, 0], fr: [-0.42, 0.12, 1.55, 0.75, 0], g: [-0.06, 1.42, -0.40], d: [-0.66, 0.36, -0.66], f: [-0.70, 0.05, 0.70], el: [-0.6, -0.4, -0.7], er: [0.7, -0.5, -0.4] })] };
  SH.cut = { a: 82, s: 30, vy: 1.6, L: 64, H: 0, keys: [
    K(-0.30, { pel: [-0.10, 0.87, 0.00], pr: [-0.10, 0.26, 0], ch: [-0.20, 0.42, 0.06], fl: [0.17, 0.02, 0.10, 0.2, 0.0], fr: [-0.32, 0.18, -0.15, 0.1, 0.05], g: [-0.30, 1.24, 0.24], d: [-0.36, 0.90, -0.10], f: [-0.55, -0.20, 0.80], el: LIFT.el, er: LIFT.er }),
    K(-0.12, { pel: [-0.14, 0.86, 0.12], pr: [-0.18, 0.32, 0], ch: [-0.22, 0.52, 0.02], fl: [0.17, 0.02, 0.10, 0.45, 0.0], fr: [-0.32, 0.30, -0.25, 0, 0], g: [-0.16, 1.22, 0.42], d: [-0.86, 0.48, -0.10], f: [0.34, 0.45, 0.82], el: [0.7, 0.1, 0.5], er: [-0.8, -0.4, 0.1] }),
    K(0, { pel: [-0.12, 0.85, 0.16], pr: [-0.06, 0.36, 0], ch: [0.02, 0.60, 0.0], fl: [0.17, 0.03, 0.10, 0.50, 0.0], fr: [-0.32, 0.30, -0.25, 0, 0], g: [0.10, 1.06, 0.74], d: [-0.42, -0.22, 0.88], f: [0.84, -0.22, 0.46], el: [0.8, 0.1, 0.2], er: [-0.7, -0.7, -0.1] }),
    K(0.09, { pel: [-0.10, 0.85, 0.16], pr: [0.06, 0.34, 0], ch: [0.30, 0.54, 0.0], fl: [0.17, 0.03, 0.10, 0.50, 0.0], fr: [-0.32, 0.30, -0.25, 0, 0], g: [0.30, 1.10, 0.66], d: [0.66, -0.12, 0.74], f: [0.62, 0.55, -0.50], el: [0.8, 0.0, 0.1], er: [-0.5, -0.8, 0.0] }),
    K(0.30, { pel: [-0.07, 0.86, 0.13], pr: [0.20, 0.28, 0], ch: [0.60, 0.40, 0.0], fl: [0.17, 0.03, 0.15, 0.40, 0.0], fr: [-0.32, 0.30, -0.25, 0.1, 0], g: [0.38, 1.34, 0.34], d: [0.66, 0.66, -0.34], f: [-0.40, 0.62, -0.66], el: [0.6, -0.4, -0.6], er: [0.0, -0.9, 0.4] }),
    K(1.10, { pel: [-0.06, 0.87, 0.12], pr: [0.20, 0.26, 0], ch: [0.62, 0.36, 0.0], fl: [0.17, 0.03, 0.15, 0.40, 0.0], fr: [-0.32, 0.30, -0.25, 0.1, 0], g: [0.36, 1.34, 0.30], d: [0.52, 0.74, -0.40], f: [-0.50, 0.55, -0.66], el: [0.6, -0.4, -0.6], er: [0.0, -0.9, 0.4] })] };

  function batQuat(d, f) { var y = v3(-d[0], -d[1], -d[2]).normalize(), z = v3(f[0], f[1], f[2]); z.addScaledVector(y, -z.dot(y)).normalize(); return new T.Quaternion().setFromRotationMatrix(new T.Matrix4().makeBasis(y.clone().cross(z), y, z)); }
  function BatMotion(name) {
    var s = SH[name] || SH.straight, ks = [K(-9, {}), K(-0.95, {}), K(-0.62, LIFT)].concat(s.keys), ts = ks.map(function (k) { return k.t; }), tr = {};
    ['pel', 'pr', 'ch', 'fl', 'fr', 'g', 'el', 'er'].forEach(function (c) { tr[c] = track(ts, ks.map(function (k) { return k[c]; }), c === 'el' || c === 'er'); });
    var last = null, qs = ks.map(function (k) { var q = batQuat(k.d, k.f); if (last && q.dot(last) < 0) q.set(-q.x, -q.y, -q.z, -q.w); last = q; return [q.x, q.y, q.z, q.w]; }), qt = track(ts, qs, true);
    this.shot = s; this.name = name; var GT = window.GRIPS && window.GRIPS[name], gl = GT && track(GT.t, GT.l, true), gr = GT && track(GT.t, GT.r, true);
    this.pose = function (t, look) { var p = {}; for (var c in tr) p[c] = tr[c](t); var idle = t < -0.62 ? 1 : 0, br = Math.sin(t * 2.2) * 0.004 * idle; p.pel = p.pel.slice(); p.pel[1] += br; var q = qt(t); p.bq = new T.Quaternion(q[0], q[1], q[2], q[3]).normalize(); p.look = look; if (gl) p.hands = { l: gl(t), r: gr(t) }; return p; };
  }

  /* ---- the player's own swing ----
     The watch measures how the forearm turned at every moment, compared with the moment of impact (SwingPath in the app's core).
     The bat then goes where that forearm takes it. What a watch can't see is drawn from the typical shot: how the wrists hinge on
     the handle, the body, and the exact spot of the hands. Heading isn't measured either (no compass near steel nets), so the swing
     is turned about the vertical to line up best with the shot. */
  function readPath(text) {
    if (!text) return null; var raw; try { raw = atob(text); } catch (e) { return null; }
    if (raw.length < 24 || raw.charCodeAt(0) !== 1) return null; var i16 = function (i) { var v = raw.charCodeAt(i) << 8 | raw.charCodeAt(i + 1); return v > 32767 ? v - 65536 : v; }, n = raw.charCodeAt(4), o = { step: raw.charCodeAt(1) / 1000, from: i16(2) / 1000, h: [i16(5) / 32767, i16(7) / 32767, i16(9) / 32767], q: [] };
    if (raw.length < 11 + n * 6 || n < 12 || !(o.step > 0)) return null;
    for (var k = 0; k < n; k++) { var a = 11 + k * 6, x = i16(a) / 32767, y = i16(a + 2) / 32767, z = i16(a + 4) / 32767; o.q.push([x, y, z, Math.sqrt(Math.max(0, 1 - x * x - y * y - z * z))]); }
    o.to = o.from + (n - 1) * o.step; return o.from > -0.25 || o.to < 0.05 ? null : o;
  }
  var STEP = 0.02, FROM = -1.4, COUNT = 111;
  function RealMotion(rig, typical, text, lefty, top) {
    var d = readPath(text), self = this; this.shot = typical.shot; this.real = false; this.pose = function (t, look) { return typical.pose(t, look); }; if (!d) return;
    var s = top === false ? 'r' : 'l', E = rig.ix['lowerarm_' + s], Hn = rig.ix['hand_' + s], len = rig.sides[s].b, look0 = v3(3.4, 1.25, 0.45), i, memo = rig.memo || (rig.memo = {}), key = typical.name + s, B = [], D = [];
    // the typical shot, sampled once: where its forearm points and how the bat lies
    if (memo[key]) { B = memo[key].B; D = memo[key].D; } else for (i = 0; i < COUNT; i++) { var p = typical.pose(FROM + i * STEP, look0); rig.solve(p); B.push(p.bq.clone()); D.push(rig.P[Hn].clone().sub(rig.P[E]).normalize()); }
    memo[key] = { B: B, D: D };
    function fi(u) { return clamp((u - FROM) / STEP, 0, COUNT - 1.001); }
    function Dat(u) { var f = fi(u), k = Math.floor(f); return D[k].clone().lerp(D[k + 1], f - k).normalize(); }
    function Bat(u) { var f = fi(u), k = Math.floor(f); return B[k].clone().slerp(B[k + 1], f - k); }
    // world with z up -> player space with y up; a left-hander's swing is mirrored, like the whole player
    var m = lefty ? -1 : 1, qs = d.q.map(function (q) { return new T.Quaternion(q[0], m * q[2], -m * q[1], q[3]); }), h0 = v3(m * d.h[0], d.h[2], -d.h[1]).normalize();
    function turn(t) { var f = clamp((t - d.from) / d.step, 0, qs.length - 1.001), k = Math.floor(f); return qs[k].clone().slerp(qs[k + 1], f - k); }
    // top of the backlift: the last moment the forearm is (nearly) furthest from where it is at impact
    function topOf(fn, a) { var z = fn(0), mx = 0, at = -0.3, t; for (t = a; t <= -0.05; t += 0.01) mx = Math.max(mx, fn(t).angleTo(z)); for (t = a; t <= -0.05; t += 0.01) if (fn(t).angleTo(z) >= 0.97 * mx) at = t; return clamp(at, -0.55, -0.06); }
    var tTop = topOf(function (t) { return h0.clone().applyQuaternion(turn(t)); }, Math.max(d.from, -0.7)), uTop = topOf(Dat, -0.7), warp = track([-2.4, -1.4, tTop, 0, 0.35, 1.35], [[-2.4], [-1.4], [uTop], [0], [0.35], [1.35]]);
    this.u = function (t) { return t <= -1.4 || t >= 0.35 ? t : warp(t)[0]; };
    // heading
    var c = 0, sn = 0; for (i = 0; i <= 50; i++) { var t = Math.max(d.from, -0.7) + i / 50 * (Math.min(d.to, 0.3) - Math.max(d.from, -0.7)), a = h0.clone().applyQuaternion(turn(t)), b = Dat(self.u(t)); c += a.x * b.x + a.z * b.z; sn += a.z * b.x - a.x * b.z; }
    var yaw = new T.Quaternion().setFromAxisAngle(Y, Math.atan2(sn, c)), back = yaw.clone().invert(), D0 = Dat(0), B0 = Bat(0), e0 = D0.clone().applyQuaternion(B0.clone().invert());
    function raw(t) { // bat and hand from the measured forearm, the wrist hinge from the typical shot
      var u = self.u(t), R = yaw.clone().multiply(turn(t)).multiply(back), bt = Bat(u), e = Dat(u).applyQuaternion(bt.clone().invert()), hinge = new T.Quaternion().setFromUnitVectors(e0, e);
      return { q: R.clone().multiply(B0).multiply(hinge.invert()), h: D0.clone().applyQuaternion(R), typ: bt, u: u };
    }
    // how far this swing is from the typical one: a person can only be so different, past that the drawing would go through the body
    var LIM = 1.45, far = 0, all = 0; for (t = Math.max(d.from, -0.6); t <= Math.min(d.to, 0.4); t += 0.02) { var w0 = raw(t); all++; if (w0.q.angleTo(w0.typ) > LIM) far++; }
    this.far = far / all; this.tTop = tTop; this.uTop = uTop; if (far > 0.45 * all) return; this.real = true;
    var tE = Math.min(d.to, 0.6), IN = Math.max(d.from, -1);
    function diff(t) { var x = raw(t), dq = x.q.clone().multiply(x.typ.clone().invert()), an = 2 * Math.acos(clamp(Math.abs(dq.w), 0, 1)); if (dq.w < 0) dq.set(-dq.x, -dq.y, -dq.z, -dq.w);
      if (an > 0.8 * LIM) dq = new T.Quaternion().slerp(dq, (0.8 * LIM + 0.2 * LIM * (1 - Math.exp(-(an - 0.8 * LIM) / (0.2 * LIM)))) / an); // eases off instead of stopping
      var off = x.h.sub(Dat(x.u)).multiplyScalar(len * 0.9), L = off.length(); if (L > 0.22) off.multiplyScalar((0.22 + 0.10 * (1 - Math.exp(-(L - 0.22) / 0.10))) / L); return { q: dq, off: off }; }
    this.pose = function (t, look) {
      var u = self.u(t), p = typical.pose(u, look), w = smooth((t - IN) / 0.25), x; if (w <= 0) return p;
      x = diff(Math.min(t, tE)); if (w < 1) { x.q = new T.Quaternion().slerp(x.q, w); x.off.multiplyScalar(w); }
      p.bq = x.q.multiply(p.bq).normalize(); p.g = [p.g[0] + x.off.x, p.g[1] + x.off.y, p.g[2] + x.off.z];
      var toe = v3(0, -0.70, 0).applyQuaternion(p.bq).y + p.g[1]; if (toe < 0.03) p.g[1] += 0.03 - toe; // never through the ground
      return p;
    };
  }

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
    this.k = BW; this.foot = foot;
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
  window.Human3D = { Rig: Rig, BatMotion: BatMotion, RealMotion: RealMotion, readPath: readPath, BowlMotion: BowlMotion, SHOTS: SH, SWEET: SWEET, smooth: smooth, clamp: clamp, track: track };
})();

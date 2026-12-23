package com.cricketcoach.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Finds running in the wrist's movement while the player bats, and works out how far and how fast.
 *
 * Running shakes the wrist hard and evenly, two and a half to four and a half times a second. Walking is slower and softer,
 * a swing isn't even, and tapping the bat doesn't last. How fast: the watch's own GPS speed when it has a good signal for the
 * stretch, otherwise step rate and height. Every stretch that has both teaches the step estimate this player's stride.
 */
public final class RunTracker {
    static final double RATE = 50, WINDOW = 1.5, STEP_MIN = 2.3, STEP_MAX = 4.8, SHAKE = 3.6, EVEN = 0.42;
    /** a run is at least this long and this many steps */
    static final double MIN_SEC = 1.7; static final int MIN_STEPS = 5;
    /** a pause up to this long is a turn at the crease, not the end */
    static final double JOIN_SEC = 1.3;
    private static final double KEEP_SEC = 90;

    private static final class Fix { final long t; final double speed; Fix(long t, double speed) { this.t = t; this.speed = speed; } }
    private final ArrayDeque<double[]> buf = new ArrayDeque<>(); // seconds, shake, heading; 50 a second
    private final ArrayDeque<Fix> fixes = new ArrayDeque<>();
    private volatile double heightM, stride; private long t0 = Long.MIN_VALUE, prev; private double heading, sum, next; private int cnt, tick;
    private double firstRun = -1, lastRun = -1;

    /** @param stride this player's real stride against the textbook one, from earlier sessions (1 = not known yet) */
    public RunTracker(double heightM, double stride) { this.heightM = heightM; this.stride = Vec.clamp(stride, 0.7, 1.4); }
    public double stride() { return stride; }
    public void setHeight(double m) { heightM = m; }
    /** running right now */
    public boolean running() { return firstRun >= 0; }

    /** the watch's GPS speed; poor readings are left out by the caller giving their accuracy (m/s, m), 0 = not known */
    public synchronized void fix(long tNanos, double speedMs, double speedAcc, double acc) {
        if (speedMs < 0 || speedMs > 11 || speedAcc > 1.2 || speedAcc <= 0 && (acc <= 0 || acc > 10)) return;
        fixes.addLast(new Fix(tNanos, speedMs)); while (tNanos - fixes.peekFirst().t > (long) (KEEP_SEC * 1.2e9)) fixes.removeFirst();
    }

    /** feed every reading, after the engine has put it in world terms. @return a finished run, or null */
    public synchronized Run push(ImuSample s) {
        if (t0 == Long.MIN_VALUE) { t0 = s.tNanos; prev = s.tNanos; next = 0; }
        double t = (s.tNanos - t0) / 1e9, dt = (s.tNanos - prev) / 1e9; prev = s.tNanos;
        if (dt < 0 || dt > 0.5) { boolean was = running(); Run r = was ? finish() : null; reset(s.tNanos); return r; } // the sensors stopped for a while
        if (s.hasWorld) heading += s.wz * dt;
        sum += Vec.clamp(s.accelMag() - 9.81, -40, 40); cnt++;
        if (t < next) return null;
        double v = sum / cnt; sum = 0; cnt = 0; while (next <= t) { buf.addLast(new double[]{next, v, heading}); next += 1 / RATE; }
        double from = running() ? Math.max(t - KEEP_SEC, firstRun - 3) : t - 4; while (buf.peekFirst()[0] < from) buf.removeFirst();
        if (++tick % 10 != 0) return null; // five looks a second
        boolean on = cadence(last((int) (WINDOW * RATE))) > 0;
        if (on) { if (firstRun < 0) firstRun = t; lastRun = t; }
        if (running() && (t - lastRun > JOIN_SEC + 0.4 || t - firstRun > KEEP_SEC - 5)) return finish();
        return null;
    }
    /** the session ends: a run still going counts too */
    public synchronized Run end() { return running() ? finish() : null; }

    private void reset(long tNanos) { t0 = tNanos; prev = tNanos; next = 0; buf.clear(); sum = 0; cnt = 0; heading = 0; firstRun = lastRun = -1; }
    private double[] last(int n) { double[] x = new double[Math.min(n, buf.size())]; int skip = buf.size() - x.length, i = 0; for (double[] b : buf) if (skip-- <= 0) x[i++] = b[1]; return x; }

    /** steps a second when this stretch is running, else 0 */
    static double cadence(double[] x) {
        int n = x.length; if (n < WINDOW * RATE * 0.9) return 0;
        double m = 0; for (double v : x) m += v / n; double e = 0; double[] y = new double[n]; for (int i = 0; i < n; i++) { y[i] = Vec.clamp(x[i] - m, -25, 25); e += y[i] * y[i] / n; }
        if (Math.sqrt(e) < SHAKE) return 0;
        // both halves must shake: one hard swing in a still stretch isn't running
        double e1 = 0, e2 = 0, e3 = 0; int k = n / 3; for (int i = 0; i < k; i++) { e1 += y[i] * y[i] / k; e2 += y[i + k] * y[i + k] / k; e3 += y[i + 2 * k] * y[i + 2 * k] / k; }
        if (Math.min(e1, Math.min(e2, e3)) < 0.18 * e) return 0;
        int lo = (int) Math.floor(RATE / STEP_MAX), hi = (int) Math.ceil(RATE / STEP_MIN); double best = 0; int at = 0; double[] r = new double[2 * hi + 3];
        for (int L = lo - 1; L < r.length && L < n - 5; L++) { double c = 0, a = 0, b = 0; for (int i = 0; i + L < n; i++) { c += y[i] * y[i + L]; a += y[i] * y[i]; b += y[i + L] * y[i + L]; } r[L] = c / Math.sqrt(a * b + 1e-9); }
        // left and right steps differ, so a step has to repeat after one step and again after two
        for (int L = lo; L <= hi; L++) { double c = 0.4 * r[L] + 0.6 * Math.max(r[2 * L - 1], Math.max(r[2 * L], r[2 * L + 1])); if (r[L] > 0.05 && r[L] >= r[L - 1] && r[L] >= r[L + 1] && c > best) { best = c; at = L; } }
        if (best < EVEN) return 0;
        double y0 = r[at - 1], y1 = r[at], y2 = r[at + 1], den = y0 - 2 * y1 + y2, f = RATE / (at + (den < -1e-9 ? Vec.clamp(0.5 * (y0 - y2) / den, -.5, .5) : 0));
        return f >= STEP_MIN && f <= STEP_MAX ? f : 0;
    }

    /** textbook step length (m): longer steps the faster the legs go */
    static double stepLength(double cadence, double heightM) { return heightM * Vec.clamp(0.55 + 0.23 * (cadence - 2.7), 0.42, 1.05); }

    private Run finish() {
        List<double[]> b = new ArrayList<>(buf); int n = b.size(), w = (int) (WINDOW * RATE); double seen = firstRun, lastSeen = lastRun; firstRun = lastRun = -1;
        // where the shaking starts and stops, to a fifth of a second
        int i0 = -1, i1 = -1; double[] env = new double[n]; int h = 6;
        for (int i = 0; i < n; i++) { double m = 0, e = 0; int a = Math.max(0, i - h), z = Math.min(n - 1, i + h), c = z - a + 1; for (int j = a; j <= z; j++) m += b.get(j)[1] / c; for (int j = a; j <= z; j++) e += (b.get(j)[1] - m) * (b.get(j)[1] - m) / c; env[i] = Math.sqrt(e); }
        for (int i = 0; i < n; i++) { double t = b.get(i)[0]; if (i0 < 0 && t >= seen - WINDOW - 0.1 && env[i] > SHAKE * 0.8) i0 = i; if (t <= lastSeen + 0.2 && env[i] > SHAKE * 0.8) i1 = i; }
        if (i0 < 0 || i1 <= i0) return null;
        double from = b.get(i0)[0], to = b.get(i1)[0], sec = to - from; if (sec < MIN_SEC) return null;
        // step rate through the stretch, and from it steps, distance and top speed
        double steps = 0, est = 0, top = 0, fast = 0; int looks = 0, on = 0; List<Double> v = new ArrayList<>();
        for (int i = i0; i < i1; i += 5) {
            int a = Math.max(0, Math.min(i - w / 2, n - w)); double[] x = new double[Math.min(w, n - a)]; for (int j = 0; j < x.length; j++) x[j] = b.get(a + j)[1];
            double f = cadence(x); looks++; if (f > 0) { on++; fast = f; } else f = fast; double dt = 5 / RATE, sp = f * stepLength(f, heightM) * stride;
            steps += f * dt; est += sp * dt; if (f > 0) v.add(sp);
        }
        if (on < 0.45 * looks || steps < MIN_STEPS) return null;
        for (int i = 0; i + 5 < v.size(); i++) { double m = 0; for (int j = 0; j < 6; j++) m += v.get(i + j) / 6; top = Math.max(top, m); } if (top == 0) top = est / sec;
        // the first and last steps are slower than the ones between
        est *= Math.max(0.8, 1 - 0.35 / sec);
        Run r = new Run(); r.startNanos = t0 + (long) (from * 1e9); r.endNanos = t0 + (long) (to * 1e9); r.durationMs = Math.round(sec * 1000); r.steps = (int) Math.round(steps); r.turns = turns(b, i0, i1);
        r.distanceM = est; r.avgKmh = est / sec * 3.6; r.topKmh = Math.max(top, est / sec) * 3.6;
        List<Fix> in = new ArrayList<>(); for (Fix f : fixes) if (f.t >= r.startNanos + 300_000_000L && f.t <= r.endNanos + 700_000_000L) in.add(f);
        if (in.size() >= 3 && in.size() >= sec * 0.7) {
            double m = 0, mx = 0; for (Fix f : in) { m += f.speed / in.size(); mx = Math.max(mx, f.speed); }
            if (mx < 1.3) return null; // shaking on the spot
            // average over the stretch, from standing still to standing still
            double d = 0, pt = from, pv = Math.min(in.get(0).speed, 1.0); for (Fix f : in) { double t = Math.min(to, (f.t - t0) / 1e9); d += Math.max(0, t - pt) * (f.speed + pv) / 2; pt = Math.max(pt, t); pv = f.speed; } d += Math.max(0, to - pt) * pv * 0.75;
            if (in.size() >= 5 && d > 15) stride = Vec.clamp(stride * (1 + 0.3 * (d / est - 1)), 0.7, 1.4);
            r.gps = true; r.distanceM = d; r.avgKmh = d / sec * 3.6; r.topKmh = Math.max(mx, d / sec) * 3.6;
        }
        return r;
    }

    /** right-about turns: the heading, averaged over a stride so the arm's swing cancels out, changes by more than 120 degrees inside 1.6 s */
    private static int turns(List<double[]> b, int i0, int i1) {
        int h = 18, n = i1 - i0 + 1; double[] y = new double[n]; for (int i = 0; i < n; i++) { int a = Math.max(0, i0 + i - h), z = Math.min(b.size() - 1, i0 + i + h); double m = 0; for (int j = a; j <= z; j++) m += b.get(j)[2] / (z - a + 1); y[i] = m; }
        int span = (int) (1.6 * RATE), count = 0; double last = -9;
        for (int i = (int) (0.6 * RATE); i + span < n - (int) (0.3 * RATE); i++) { double t = i / RATE; if (t - last < 2.2) continue; if (Math.abs(y[i + span] - y[i]) > Math.toRadians(120)) { count++; last = t + 0.8; } }
        return count;
    }
}

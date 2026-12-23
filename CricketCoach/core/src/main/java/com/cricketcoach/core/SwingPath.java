package com.cricketcoach.core;

import java.nio.ByteBuffer;
import java.util.Base64;
import java.util.List;

/**
 * How the player's forearm really turned through one ball: its rotation at every moment compared with the moment of impact.
 * This is what lets the 3D replay move the bat the way the player moved it, instead of playing a typical shot.
 *
 * World frame: z is up. Heading is unknown (no compass near steel nets), so whoever draws it has to choose the heading;
 * tilt, turn and timing are measured. The hinge between forearm and hand can't be seen from a watch and isn't in here.
 */
public final class SwingPath {
    public static final int FROM_MS = -1000, TO_MS = 600, STEP_MS = 20;
    /** time of the first frame, compared with impact */
    public int fromMs, stepMs = STEP_MS;
    /** which way the hand points from the elbow, at impact */
    public double[] hand = {0, 0, -1};
    /** rotation since impact, quaternions w x y z, one every stepMs */
    public double[][] turn = new double[0][];

    /** @return null when there isn't a steady run of readings around the ball */
    public static SwingPath of(List<ImuSample> raw, long keyNanos) {
        int n = raw.size(); if (n < 20) return null;
        Orientation o = new Orientation(); double[][] q = new double[n][]; long prev = Long.MIN_VALUE;
        for (int i = 0; i < n; i++) {
            ImuSample s = raw.get(i);
            if (!o.ready() && s.gyroMag() < 0.8 && Math.abs(s.accelMag() - 9.81) < 1.2) o.initFrom(s.ax, s.ay, s.az);
            // the turn between two readings is the average of both: at full bat speed one reading alone would be ten degrees behind
            ImuSample l = i > 0 ? raw.get(i - 1) : s; o.update((s.gx + l.gx) / 2.0, (s.gy + l.gy) / 2.0, (s.gz + l.gz) / 2.0, s.ax, s.ay, s.az, prev == Long.MIN_VALUE ? 0 : (s.tNanos - prev) / 1e9); prev = s.tNanos;
            q[i] = o.ready() ? o.quaternion() : null;
        }
        int a = FROM_MS, b = TO_MS;
        while (a < -300 && at(raw, q, keyNanos + a * 1_000_000L) == null) a += STEP_MS;
        while (b > 60 && at(raw, q, keyNanos + b * 1_000_000L) == null) b -= STEP_MS;
        double[] key = at(raw, q, keyNanos); if (key == null) return null;
        SwingPath p = new SwingPath(); p.fromMs = a; p.turn = new double[(b - a) / STEP_MS + 1][];
        double[] inv = {key[0], -key[1], -key[2], -key[3]}; double down = 0;
        for (int i = 0; i < p.turn.length; i++) {
            double[] x = at(raw, q, keyNanos + (a + i * STEP_MS) * 1_000_000L); if (x == null) return null; // a hole in the readings: no path is better than a wrong one
            p.turn[i] = mul(x, inv); if (a + i * STEP_MS <= 0) down += rotate(x, 1, 0, 0)[2];
        }
        // the watch's x axis runs along the forearm. In the stance the hands hang below the elbows, which tells which end is the hand,
        // whichever wrist and whichever way round the watch is worn
        p.hand = rotate(key, down <= 0 ? 1 : -1, 0, 0);
        return p;
    }

    /** older balls: the key moment is found by laying the ball's saved speed curve over the raw readings */
    public static SwingPath of(List<ImuSample> raw, BallEvent e) {
        double[] c = e.curveValues(); if (c.length < 20 || raw.size() < 20) return null;
        long t0 = raw.get(0).tNanos, end = raw.get(raw.size() - 1).tNanos; double best = Double.MAX_VALUE; long key = 0;
        for (long k = t0 - e.curveFromMs * 1_000_000L; k + (e.curveFromMs + (long) (c.length - 1) * e.curveStepMs) * 1_000_000L <= end; k += 5_000_000L) {
            double err = 0; int j = 0;
            for (int i = 0; i < c.length; i += 2) {
                long t = k + (e.curveFromMs + (long) i * e.curveStepMs) * 1_000_000L; while (j < raw.size() - 2 && raw.get(j + 1).tNanos < t) j++;
                ImuSample x = raw.get(j), y = raw.get(j + 1); double f = Vec.clamp((t - x.tNanos) / (double) Math.max(1, y.tNanos - x.tNanos), 0, 1), d = x.gyroMag() + f * (y.gyroMag() - x.gyroMag()) - c[i]; err += d * d;
            }
            if (err < best) { best = err; key = k; }
        }
        double size = 0; for (int i = 0; i < c.length; i += 2) size += c[i] * c[i];
        return best < 0.01 * size ? of(raw, key) : null; // not this ball's recording
    }

    /** orientation at a moment, or null outside the readings or inside a hole of more than 60 ms */
    private static double[] at(List<ImuSample> raw, double[][] q, long t) {
        int lo = 0, hi = raw.size() - 1; if (t < raw.get(0).tNanos || t > raw.get(hi).tNanos) return null;
        while (hi - lo > 1) { int m = (lo + hi) / 2; if (raw.get(m).tNanos <= t) lo = m; else hi = m; }
        long a = raw.get(lo).tNanos, b = raw.get(hi).tNanos; if (q[lo] == null || b - a > 60_000_000L) return null;
        return slerp(q[lo], q[hi], (t - a) / (double) Math.max(1, b - a));
    }

    /** rotation since impact at any moment; held still past either end */
    public double[] turnAt(double ms) {
        double x = Vec.clamp((ms - fromMs) / stepMs, 0, turn.length - 1); int i = (int) Math.min(x, turn.length - 2);
        return slerp(turn[i], turn[i + 1], x - i);
    }
    public double[] handAt(double ms) { return rotate(turnAt(ms), hand[0], hand[1], hand[2]); }

    public String encode() {
        ByteBuffer b = ByteBuffer.allocate(11 + turn.length * 6); b.put((byte) 1).put((byte) stepMs).putShort((short) fromMs).put((byte) turn.length);
        for (double v : hand) b.putShort((short) Math.round(v * 32767));
        for (double[] q : turn) { double s = q[0] < 0 ? -1 : 1; for (int k = 1; k < 4; k++) b.putShort((short) Math.round(Vec.clamp(q[k] * s, -1, 1) * 32767)); }
        return Base64.getEncoder().encodeToString(b.array());
    }
    public static SwingPath decode(String text) {
        try {
            ByteBuffer b = ByteBuffer.wrap(Base64.getDecoder().decode(text)); if (b.get() != 1) return null;
            SwingPath p = new SwingPath(); p.stepMs = b.get() & 0xff; p.fromMs = b.getShort(); int n = b.get() & 0xff; if (n < 2 || p.stepMs < 1) return null;
            for (int k = 0; k < 3; k++) p.hand[k] = b.getShort() / 32767.0;
            p.turn = new double[n][]; for (int i = 0; i < n; i++) { double x = b.getShort() / 32767.0, y = b.getShort() / 32767.0, z = b.getShort() / 32767.0; p.turn[i] = new double[]{Math.sqrt(Math.max(0, 1 - x * x - y * y - z * z)), x, y, z}; }
            return p;
        } catch (RuntimeException e) { return null; }
    }

    static double[] mul(double[] a, double[] b) { return new double[]{a[0] * b[0] - a[1] * b[1] - a[2] * b[2] - a[3] * b[3], a[0] * b[1] + a[1] * b[0] + a[2] * b[3] - a[3] * b[2], a[0] * b[2] - a[1] * b[3] + a[2] * b[0] + a[3] * b[1], a[0] * b[3] + a[1] * b[2] - a[2] * b[1] + a[3] * b[0]}; }
    static double[] rotate(double[] q, double x, double y, double z) { double[] r = mul(mul(q, new double[]{0, x, y, z}), new double[]{q[0], -q[1], -q[2], -q[3]}); return new double[]{r[1], r[2], r[3]}; }
    static double[] slerp(double[] a, double[] b, double k) {
        double d = a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + a[3] * b[3], s = d < 0 ? -1 : 1; d = Math.min(1, Math.abs(d)); double th = Math.acos(d), u = 1 - k, v = k;
        if (th > 1e-4) { u = Math.sin((1 - k) * th) / Math.sin(th); v = Math.sin(k * th) / Math.sin(th); }
        double[] r = new double[4]; double n = 0; for (int i = 0; i < 4; i++) { r[i] = u * a[i] + v * s * b[i]; n += r[i] * r[i]; } n = Math.sqrt(n); for (int i = 0; i < 4; i++) r[i] /= n; return r;
    }
}
